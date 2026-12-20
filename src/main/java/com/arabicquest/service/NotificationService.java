// Persists and asynchronously dispatches admin NotificationEvents across IN_APP and TELEGRAM channels with failure isolation and 1-per-pass deduplication.
package com.arabicquest.service;

import com.arabicquest.model.AdminNotificationSettings;
import com.arabicquest.model.NotificationEvent;
import com.arabicquest.repository.AdminNotificationSettingsRepository;
import com.arabicquest.repository.NotificationEventRepository;
import com.arabicquest.service.NotificationDomainEvents.AdminTriggerEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationEventRepository eventRepository;
    private final AdminNotificationSettingsRepository settingsRepository;
    private final TelegramNotificationChannel telegramChannel;
    private final TransactionTemplate txTemplate;
    private final ObjectMapper objectMapper;
    private final Executor notificationExecutor;
    private final AtomicInteger inFlightCount = new AtomicInteger(0);
    private final Object dedupLock = new Object();

    public NotificationService(
            NotificationEventRepository eventRepository,
            AdminNotificationSettingsRepository settingsRepository,
            TelegramNotificationChannel telegramChannel,
            TransactionTemplate txTemplate,
            ObjectMapper objectMapper,
            @Qualifier("notificationExecutor") Executor notificationExecutor) {
        this.eventRepository = eventRepository;
        this.settingsRepository = settingsRepository;
        this.telegramChannel = telegramChannel;
        this.txTemplate = txTemplate;
        this.objectMapper = objectMapper;
        this.notificationExecutor = notificationExecutor;
    }

    // A teacher decision belongs in the in-app inbox, in the same transaction as the request.
    public void unlockRequested(Long student, String username, Long episode, String title, long requestId) {
        eventRepository.save(new NotificationEvent("UNLOCK_REQUEST", student, username, episode, title,
                sanitizeLine(username + " requested a quiz unlock for " + title + ". Review on Admin Home.", 480),
                serializeSafePayload(Map.of("requestId", requestId))));
    }

    @EventListener
    public void onAdminTriggerEvent(AdminTriggerEvent trigger) {
        publishAsync(trigger);
    }

    public void publishAsync(AdminTriggerEvent trigger) {
        if (trigger == null) return;
        inFlightCount.incrementAndGet();
        try {
            CompletableFuture.runAsync(() -> {
                try {
                    processTriggerSafely(trigger);
                } finally {
                    inFlightCount.decrementAndGet();
                }
            }, notificationExecutor);
        } catch (Exception ex) {
            inFlightCount.decrementAndGet();
            log.warn("Failed to enqueue admin notification {}: {}", trigger.eventType(), ex.getClass().getSimpleName());
        }
    }

    public void awaitAsyncDrain(long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(50L, timeoutMs);
        while (inFlightCount.get() > 0 && System.currentTimeMillis() < deadline) {
            try {
                TimeUnit.MILLISECONDS.sleep(15L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public NotificationEvent processTriggerSafely(AdminTriggerEvent trigger) {
        try {
            AdminNotificationSettings settings = getOrCreateSettings();
            if (!settings.isEventEnabled(trigger.eventType())) {
                return null;
            }
            NotificationEvent saved;
            synchronized (dedupLock) {
                saved = txTemplate.execute(st -> {
                    if (trigger.dedupPerStudentEpisode()
                            && trigger.studentId() != null
                            && trigger.episodeId() != null
                            && eventRepository.existsByEventTypeAndStudentIdAndEpisodeId(
                                    trigger.eventType(), trigger.studentId(), trigger.episodeId())) {
                        return null;
                    }
                    String safeJson = serializeSafePayload(trigger.payload());
                    if (settings.isInAppEnabled() || "TEST_NOTIFICATION".equalsIgnoreCase(trigger.eventType())) {
                        return eventRepository.save(new NotificationEvent(
                                trigger.eventType(),
                                trigger.studentId(),
                                trigger.studentUsername(),
                                trigger.episodeId(),
                                trigger.episodeTitle(),
                                sanitizeLine(trigger.summaryText(), 480),
                                safeJson
                        ));
                    }
                    return new NotificationEvent(
                            trigger.eventType(), trigger.studentId(), trigger.studentUsername(),
                            trigger.episodeId(), trigger.episodeTitle(), sanitizeLine(trigger.summaryText(), 480), safeJson);
                });
            }
            if (saved == null) {
                return null;
            }
            if (settings.isTelegramEnabled()) {
                telegramChannel.deliver(saved);
            }
            return saved;
        } catch (Exception ex) {
            log.warn("Isolated admin notification failure for {}: {}", trigger.eventType(), ex.getClass().getSimpleName());
            return null;
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> listNotifications(boolean unreadOnly, int limit) {
        int cap = Math.max(1, Math.min(200, limit));
        List<NotificationEvent> rows = unreadOnly
                ? eventRepository.findByReadAtIsNullOrderByCreatedAtDesc(PageRequest.of(0, cap))
                : eventRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, cap));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("unreadCount", eventRepository.countByReadAtIsNull());
        out.put("telegramConfigured", telegramChannel.isConfigured());
        out.put("items", rows);
        return out;
    }

    @Transactional
    public NotificationEvent markAsRead(Long id) {
        NotificationEvent ev = eventRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Notification not found: " + id));
        if (ev.getReadAt() == null) {
            ev.setReadAt(Instant.now());
            ev = eventRepository.save(ev);
        }
        return ev;
    }

    @Transactional
    public int markAllAsRead() {
        return eventRepository.markAllUnreadAsRead(Instant.now());
    }

    @Transactional
    public AdminNotificationSettings getOrCreateSettings() {
        return settingsRepository.findById(AdminNotificationSettings.SINGLETON_ID)
                .orElseGet(() -> settingsRepository.save(new AdminNotificationSettings()));
    }

    @Transactional
    public AdminNotificationSettings updateSettings(
            Boolean inAppEnabled,
            Boolean telegramEnabled,
            Integer inactiveDaysThreshold,
            List<String> enabledEvents) {
        AdminNotificationSettings s = getOrCreateSettings();
        if (inAppEnabled != null) s.setInAppEnabled(inAppEnabled);
        if (telegramEnabled != null) s.setTelegramEnabled(telegramEnabled);
        if (inactiveDaysThreshold != null) s.setInactiveDaysThreshold(inactiveDaysThreshold);
        if (enabledEvents != null) {
            String csv = String.join(",", enabledEvents.stream()
                    .filter(Objects::nonNull)
                    .map(x -> x.trim().toUpperCase(Locale.ROOT))
                    .filter(x -> !x.isEmpty())
                    .distinct()
                    .toList());
            s.setEnabledEventsCsv(csv);
        }
        s.setUpdatedAt(Instant.now());
        return settingsRepository.save(s);
    }

    public Map<String, Object> sendTestNotification() {
        AdminTriggerEvent testTrigger = new AdminTriggerEvent(
                NotificationDomainEvents.TEST_NOTIFICATION,
                null, null, null, null,
                "Test notification from Turathtona Admin Command Center.",
                Map.of("test", true, "timestamp", Instant.now().toString()),
                false
        );
        NotificationEvent saved = processTriggerSafely(testTrigger);
        boolean tgDelivered = telegramChannel.isConfigured() && saved != null && telegramChannel.isConfigured();
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("inAppSaved", saved != null && saved.getId() != null);
        res.put("telegramConfigured", telegramChannel.isConfigured());
        res.put("telegramAttempted", tgDelivered && getOrCreateSettings().isTelegramEnabled());
        res.put("eventId", saved != null ? saved.getId() : null);
        return res;
    }

    private String serializeSafePayload(Map<String, Object> payload) {
        if (payload == null || payload.isEmpty()) return "{}";
        try {
            return AiErrorSanitizer.sanitizeText(objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            return "{}";
        }
    }

    private static String sanitizeLine(String s, int max) {
        if (s == null) return "";
        String c = AiErrorSanitizer.sanitizeText(s.replaceAll("[\\r\\n\\t]+", " ").trim());
        return c.length() > max ? c.substring(0, max) : c;
    }
}
