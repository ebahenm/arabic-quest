// Manages VAPID Web Push subscriptions, RFC 8291 encrypted push delivery, 404/410 cleanup, student mute state, and in-app banner fallback.
package com.arabicquest.service;

import com.arabicquest.model.StudentBannerNotification;
import com.arabicquest.model.StudentPushSubscription;
import com.arabicquest.model.StudentReminderSettings;
import com.arabicquest.repository.StudentBannerNotificationRepository;
import com.arabicquest.repository.StudentCourseEnrollmentRepository;
import com.arabicquest.repository.StudentPushSubscriptionRepository;
import com.arabicquest.repository.StudentReminderSettingsRepository;
import com.arabicquest.service.NotificationDomainEvents.StudentTriggerEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.Security;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class WebPushDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(WebPushDeliveryService.class);

    @FunctionalInterface
    public interface PushTransport {
        int send(StudentPushSubscription subscription, byte[] payloadBytes) throws Exception;
    }

    private final StudentPushSubscriptionRepository subscriptionRepository;
    private final StudentReminderSettingsRepository reminderSettingsRepository;
    private final StudentBannerNotificationRepository bannerRepository;
    private final StudentCourseEnrollmentRepository enrollments;
    private final ObjectMapper objectMapper;
    private final Executor notificationExecutor;
    private final AtomicInteger inFlight = new AtomicInteger(0);

    private volatile String vapidPublicKey;
    private volatile String vapidPrivateKey;
    private volatile String vapidSubject;
    private volatile PushService cachedPushService;
    private volatile PushTransport customTransportForTest;

    public WebPushDeliveryService(
            StudentPushSubscriptionRepository subscriptionRepository,
            StudentReminderSettingsRepository reminderSettingsRepository,
            StudentBannerNotificationRepository bannerRepository,
            StudentCourseEnrollmentRepository enrollments,
            ObjectMapper objectMapper,
            @Qualifier("notificationExecutor") Executor notificationExecutor,
            @Value("${VAPID_PUBLIC_KEY:}") String vapidPublicKey,
            @Value("${VAPID_PRIVATE_KEY:}") String vapidPrivateKey,
            @Value("${VAPID_SUBJECT:mailto:support@turathtona.site}") String vapidSubject) {
        ensureBouncyCastleRegistered();
        this.subscriptionRepository = subscriptionRepository;
        this.reminderSettingsRepository = reminderSettingsRepository;
        this.bannerRepository = bannerRepository;
        this.enrollments = enrollments;
        this.objectMapper = objectMapper;
        this.notificationExecutor = notificationExecutor;
        configureVapidKeys(vapidPublicKey, vapidPrivateKey, vapidSubject);
    }

    public static void ensureBouncyCastleRegistered() {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    public synchronized void configureVapidKeys(String publicKey, String privateKey, String subject) {
        this.vapidPublicKey = publicKey != null ? publicKey.trim() : "";
        this.vapidPrivateKey = privateKey != null ? privateKey.trim() : "";
        this.vapidSubject = (subject != null && !subject.isBlank()) ? subject.trim() : "mailto:support@turathtona.site";
        this.cachedPushService = null;
        if (!this.vapidPublicKey.isEmpty() && !this.vapidPrivateKey.isEmpty()) {
            try {
                PushService ps = new PushService();
                ps.setPublicKey(this.vapidPublicKey);
                ps.setPrivateKey(this.vapidPrivateKey);
                ps.setSubject(this.vapidSubject);
                this.cachedPushService = ps;
            } catch (Exception ex) {
                log.warn("Invalid VAPID key format configured; Web Push disabled until valid P-256 VAPID keys are supplied.");
                this.cachedPushService = null;
            }
        }
    }

    public void setCustomTransportForTest(PushTransport transport) {
        this.customTransportForTest = transport;
    }

    public boolean isVapidConfigured() {
        return cachedPushService != null || (customTransportForTest != null && !vapidPublicKey.isEmpty());
    }

    public String getVapidPublicKey() {
        return vapidPublicKey;
    }

    @EventListener
    public void onStudentTriggerEvent(StudentTriggerEvent event) {
        if (event == null || event.studentId() == null) return;
        inFlight.incrementAndGet();
        try {
            CompletableFuture.runAsync(() -> {
                try {
                    deliverToStudentSafely(event);
                } finally {
                    inFlight.decrementAndGet();
                }
            }, notificationExecutor);
        } catch (Exception ex) {
            inFlight.decrementAndGet();
        }
    }

    public void awaitAsyncDrain(long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(50L, timeoutMs);
        while (inFlight.get() > 0 && System.currentTimeMillis() < deadline) {
            try {
                TimeUnit.MILLISECONDS.sleep(15L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public int deliverToStudentSafely(StudentTriggerEvent event) {
        try {
            if (event.episodeId() != null && enrollments.episodeExcluded(null, event.studentId(), event.episodeId())) return 0;
            StudentReminderSettings settings = getOrCreateReminderSettings(event.studentId());
            if (settings.isStudentMuted()) {
                return 0;
            }
            if (event.dedupPerEpisode()
                    && event.episodeId() != null
                    && bannerRepository.existsByStudentIdAndEventTypeAndEpisodeId(
                            event.studentId(), event.eventType(), event.episodeId())) {
                return 0;
            }
            // Always save non-sensitive in-app banner fallback
            bannerRepository.save(new StudentBannerNotification(
                    event.studentId(),
                    event.eventType(),
                    event.episodeId(),
                    sanitizeClean(event.title(), 150),
                    sanitizeClean(event.body(), 320)
            ));

            List<StudentPushSubscription> subs = subscriptionRepository.findByStudentId(event.studentId());
            if (subs.isEmpty() || !isVapidConfigured()) {
                return 0;
            }
            byte[] payloadBytes = objectMapper.writeValueAsString(Map.of(
                    "title", sanitizeClean(event.title(), 120),
                    "body", sanitizeClean(event.body(), 240),
                    "tag", event.eventType(),
                    "url", "/student"
            )).getBytes(StandardCharsets.UTF_8);

            int sent = 0;
            for (StudentPushSubscription sub : subs) {
                try {
                    int status = sendSinglePush(sub, payloadBytes);
                    if (status == 404 || status == 410) {
                        subscriptionRepository.deleteByEndpoint(sub.getEndpoint());
                        log.info("Removed expired Web Push subscription (HTTP {}) for studentId={}", status, event.studentId());
                    } else if (status >= 200 && status < 300) {
                        sent++;
                    }
                } catch (Exception pushEx) {
                    String safe = AiErrorSanitizer.sanitizeText(
                            pushEx.getMessage() != null ? pushEx.getMessage() : pushEx.getClass().getSimpleName(),
                            vapidPrivateKey);
                    log.warn("Web Push delivery failed for studentId={}: {}", event.studentId(), safe);
                }
            }
            return sent;
        } catch (Exception ex) {
            log.warn("Student notification isolated error ({}): {}", event.eventType(), ex.getClass().getSimpleName());
            return 0;
        }
    }

    private int sendSinglePush(StudentPushSubscription sub, byte[] payloadBytes) throws Exception {
        PushTransport custom = this.customTransportForTest;
        if (custom != null) {
            return custom.send(sub, payloadBytes);
        }
        PushService ps = this.cachedPushService;
        if (ps == null) return 0;
        Notification notification = new Notification(sub.getEndpoint(), sub.getP256dhKey(), sub.getAuthKey(), payloadBytes);
        HttpResponse response = ps.send(notification);
        return response != null && response.getStatusLine() != null ? response.getStatusLine().getStatusCode() : 0;
    }

    @Transactional
    public StudentPushSubscription saveSubscription(Long studentId, String endpoint, String p256dh, String auth, String userAgent) {
        if (endpoint == null || endpoint.isBlank() || !endpoint.startsWith("http")) {
            throw new IllegalArgumentException("Valid HTTPS push endpoint is required.");
        }
        if (p256dh == null || p256dh.isBlank() || auth == null || auth.isBlank()) {
            throw new IllegalArgumentException("Push encryption keys (p256dh and auth) are required.");
        }
        StudentPushSubscription sub = subscriptionRepository.findByEndpoint(endpoint.trim())
                .orElseGet(StudentPushSubscription::new);
        sub.setStudentId(studentId);
        sub.setEndpoint(endpoint.trim());
        sub.setP256dhKey(p256dh.trim());
        sub.setAuthKey(auth.trim());
        sub.setUserAgent(sanitizeClean(userAgent, 180));
        return subscriptionRepository.save(sub);
    }

    @Transactional
    public void removeSubscription(Long studentId, String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            subscriptionRepository.deleteByStudentId(studentId);
            return;
        }
        subscriptionRepository.findByEndpoint(endpoint.trim())
                .filter(s -> Objects.equals(s.getStudentId(), studentId))
                .ifPresent(subscriptionRepository::delete);
    }

    @Transactional
    public StudentReminderSettings getOrCreateReminderSettings(Long studentId) {
        return reminderSettingsRepository.findByStudentId(studentId)
                .orElseGet(() -> reminderSettingsRepository.save(new StudentReminderSettings(studentId)));
    }

    @Transactional
    public StudentReminderSettings setStudentMuted(Long studentId, boolean muted) {
        StudentReminderSettings s = getOrCreateReminderSettings(studentId);
        s.setStudentMuted(muted);
        return reminderSettingsRepository.save(s);
    }

    @Transactional(readOnly = true)
    public List<StudentBannerNotification> listActiveBanners(Long studentId) {
        return bannerRepository.findByStudentIdAndDismissedAtIsNullOrderByCreatedAtDesc(studentId, PageRequest.of(0, 5))
                .stream().filter(b -> b.getEpisodeId() == null ||
                        !enrollments.episodeExcluded(null, studentId, b.getEpisodeId())).toList();
    }

    @Transactional
    public void dismissBanner(Long studentId, Long bannerId) {
        bannerRepository.findById(bannerId)
                .filter(b -> Objects.equals(b.getStudentId(), studentId))
                .ifPresent(b -> {
                    b.setDismissedAt(Instant.now());
                    bannerRepository.save(b);
                });
    }

    private static String sanitizeClean(String s, int max) {
        if (s == null) return "";
        String c = s.replaceAll("[\\r\\n\\t\\x00-\\x1F]", " ").replaceAll("\\s+", " ").trim();
        return c.length() > max ? c.substring(0, max) : c;
    }
}
