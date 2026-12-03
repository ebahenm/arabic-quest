// Verifies Part B: Admin Telegram/In-App notifications, async failure isolation, bot token redaction, 403 guards, VAPID Web Push + 404/410 cleanup, quiet hours, restart idempotency, 3-day ignore stop, and mute.
package com.arabicquest;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import nl.martijndwars.webpush.Utils;
import org.bouncycastle.jce.ECNamedCurveTable;
import org.bouncycastle.jce.interfaces.ECPrivateKey;
import org.bouncycastle.jce.interfaces.ECPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:phase17_part_b_db;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "ADMIN_USERNAME=p17admin", "ADMIN_PASSWORD=Phase17StrongPass!2026", "ADMIN_SECRET_PATH=p17-secret-hq",
        "JWT_SECRET=phase17-part-b-jwt-secret-key-with-high-entropy-over-32-chars",
        "AUTO_QUIZ_GENERATION_ENABLED=false", "app.watch.required-cap-seconds=0",
        "app.reminders.initial-delay-ms=3600000"
})
class Phase17PartBNotificationsAndPushTest {

    private static final String FAKE_TG_TOKEN = "987654321:AAFakeSecretTelegramBotToken999999999";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TransactionTemplate tx;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private OpenQuestionRepository openQuestionRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private NotificationEventRepository notificationEventRepository;
    @Autowired private StudentPushSubscriptionRepository subscriptionRepository;
    @Autowired private StudentReminderSettingsRepository reminderSettingsRepository;
    @Autowired private NotificationService notificationService;
    @Autowired private TelegramNotificationChannel telegramChannel;
    @Autowired private WebPushDeliveryService webPushService;
    @Autowired private StudentReminderSchedulerService schedulerService;

    private String adminBearer;
    private String studentBearer;
    private User student;
    private Episode episode;
    private HttpServer mockPushServer;

    @BeforeEach
    void setUp() throws Exception {
        String adminRes = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.170.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"p17admin\",\"password\":\"Phase17StrongPass!2026\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        adminBearer = "Bearer " + objectMapper.readTree(adminRes).get("token").asText();

        if (playlistRepository.findAll().isEmpty()) {
            episode = Phase5GeminiTestSupport.createCourseAndEpisode(
                    tx, playlistRepository, episodeRepository, "PL_P17_NOTIF", "Episode Notify 1", 300, null);
            Playlist c = episode.getPlaylist();
            c.setMinEpisodesForBonus(1);
            playlistRepository.save(c);
            Phase5GeminiTestSupport.seedApprovedBank(
                    tx, episodeRepository, quizRepository, questionRepository, openQuestionRepository, episode.getId(), 10);
            studentBearer = Phase5GeminiTestSupport.createStudentAndLogin(
                    mockMvc, objectMapper, adminBearer, "p17student", "10.170.0.2");
        } else {
            episode = episodeRepository.findAll().get(0);
            String stLogin = mockMvc.perform(post("/api/auth/login")
                            .header("X-Forwarded-For", "10.170.0.2")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"p17student\",\"password\":\"Pass!123456\"}"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            studentBearer = "Bearer " + objectMapper.readTree(stLogin).get("token").asText();
        }
        student = userRepository.findByUsername("p17student").orElseThrow();
    }

    @AfterEach
    void tearDown() {
        schedulerService.setClock(Clock.systemUTC());
        webPushService.setCustomTransportForTest(null);
        telegramChannel.configureForTest("", "", "https://api.telegram.org", new RestTemplate());
        if (mockPushServer != null) { mockPushServer.stop(0); mockPushServer = null; }
    }

    @Test
    void adminNotificationsTelegramIsolationTokenRedaction403AndOnePerPassWork() throws Exception {
        // Student gets 403 on all admin notification endpoints
        mockMvc.perform(get("/api/admin/notifications").header(HttpHeaders.AUTHORIZATION, studentBearer)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/notifications/settings").header(HttpHeaders.AUTHORIZATION, studentBearer)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/notifications/test").header(HttpHeaders.AUTHORIZATION, studentBearer)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/students/" + student.getId() + "/reminder-settings").header(HttpHeaders.AUTHORIZATION, studentBearer)).andExpect(status().isForbidden());

        // Attach Logback appender to assert TELEGRAM_BOT_TOKEN is NEVER logged even on Telegram HTTP 500 failure
        Logger tgLogger = (Logger) LoggerFactory.getLogger(TelegramNotificationChannel.class);
        ListAppender<ILoggingEvent> logAppender = new ListAppender<>();
        logAppender.start();
        tgLogger.addAppender(logAppender);

        RestTemplate failingTg = mock(RestTemplate.class);
        when(failingTg.postForEntity(anyString(), any(), eq(String.class)))
                .thenThrow(HttpServerErrorException.create(HttpStatus.BAD_GATEWAY,
                        "Failed at https://api.telegram.org/bot" + FAKE_TG_TOKEN + "/sendMessage", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));
        telegramChannel.configureForTest(FAKE_TG_TOKEN, "1234567", "https://api.telegram.org", failingTg);

        // Pass quiz + written reflection while Telegram fails -> student still succeeds (async failure isolation) & 1 EPISODE_PASSED created
        JsonNode qv = objectMapper.readTree(mockMvc.perform(get("/api/student/quizzes/" + episode.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        Map<Long, Long> answers = new LinkedHashMap<>();
        for (JsonNode q : qv.get("questions")) {
            for (JsonNode o : q.get("options")) {
                if (o.get("optionText").asText().startsWith("Seed Right")) answers.put(q.get("id").asLong(), o.get("id").asLong());
            }
        }
        mockMvc.perform(post("/api/student/quizzes/submit").header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("sessionId", qv.get("sessionId").asText(), "episodeId", episode.getId(), "watchMode", "ARABIC_SUB", "answers", answers))))
                .andExpect(status().isOk());

        String essay = "Scholars across Baghdad, Damascus, Cairo, and Cordoba carefully translated, cross-checked, and expanded classical astronomical, mathematical, optical, and medical treatises through empirical observation, clinical hospital practice, geometric modeling, instrument design, institutional library patronage, and rigorous critical commentary that preserved and advanced human scientific knowledge across many generations and regions.";
        mockMvc.perform(post("/api/student/episodes/" + episode.getId() + "/open-answer")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answerText", essay)))).andExpect(status().isOk());
        // Duplicate reflection submit must NOT create a second EPISODE_PASSED event
        mockMvc.perform(post("/api/student/episodes/" + episode.getId() + "/open-answer")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answerText", essay)))).andExpect(status().isOk());

        notificationService.awaitAsyncDrain(3_000L);
        webPushService.awaitAsyncDrain(3_000L);

        assertThat(logAppender.list).extracting(ILoggingEvent::getFormattedMessage)
                .noneMatch(msg -> msg.contains(FAKE_TG_TOKEN));
        tgLogger.detachAppender(logAppender);

        List<NotificationEvent> events = notificationEventRepository.findAll();
        assertThat(events.stream().filter(e -> "EPISODE_PASSED".equals(e.getEventType())).count()).isEqualTo(1);
        assertThat(events).extracting(NotificationEvent::getEventType)
                .contains("EPISODE_PASSED", "WRITTEN_ANSWER_SUBMITTED", "COURSE_COMPLETED");

        // Mark-all-read & test notification with working mock Telegram
        RestTemplate okTg = mock(RestTemplate.class);
        AtomicReference<String> sentTgUrl = new AtomicReference<>();
        when(okTg.postForEntity(anyString(), any(), eq(String.class))).thenAnswer(inv -> {
            sentTgUrl.set(inv.getArgument(0));
            return ResponseEntity.ok("{\"ok\":true}");
        });
        telegramChannel.configureForTest(FAKE_TG_TOKEN, "1234567", "https://mock-tg.local", okTg);

        mockMvc.perform(post("/api/admin/notifications/test").header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.inAppSaved").value(true));
        assertThat(sentTgUrl.get()).startsWith("https://mock-tg.local/bot");

        mockMvc.perform(post("/api/admin/notifications/read-all").header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.unreadCount").value(0));
    }

    @Test
    void webPushVapidEncryption404And410CleanupQuietHoursRestartIdempotency3DayCapAndMuteWork() throws Exception {
        WebPushDeliveryService.ensureBouncyCastleRegistered();
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC", BouncyCastleProvider.PROVIDER_NAME);
        kpg.initialize(ECNamedCurveTable.getParameterSpec("prime256v1"));
        KeyPair vapidKp = kpg.generateKeyPair();
        KeyPair clientKp = kpg.generateKeyPair();

        String vapidPub = Base64.getUrlEncoder().withoutPadding().encodeToString(Utils.encode((ECPublicKey) vapidKp.getPublic()));
        String vapidPriv = Base64.getUrlEncoder().withoutPadding().encodeToString(Utils.encode((ECPrivateKey) vapidKp.getPrivate()));
        String clientP256dh = Base64.getUrlEncoder().withoutPadding().encodeToString(Utils.encode((ECPublicKey) clientKp.getPublic()));
        byte[] authBytes = new byte[16];
        new SecureRandom().nextBytes(authBytes);
        String clientAuth = Base64.getUrlEncoder().withoutPadding().encodeToString(authBytes);

        webPushService.configureVapidKeys(vapidPub, vapidPriv, "mailto:test@turathtona.site");

        AtomicInteger okPushes = new AtomicInteger(0);
        AtomicReference<String> authHeader = new AtomicReference<>();
        mockPushServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockPushServer.createContext("/push/ok", ex -> {
            authHeader.set(ex.getRequestHeaders().getFirst("Authorization"));
            ex.getRequestBody().readAllBytes();
            okPushes.incrementAndGet();
            ex.sendResponseHeaders(201, -1);
            ex.close();
        });
        mockPushServer.createContext("/push/gone410", ex -> { ex.getRequestBody().readAllBytes(); ex.sendResponseHeaders(410, -1); ex.close(); });
        mockPushServer.createContext("/push/notfound404", ex -> { ex.getRequestBody().readAllBytes(); ex.sendResponseHeaders(404, -1); ex.close(); });
        mockPushServer.start();
        String base = "http://127.0.0.1:" + mockPushServer.getAddress().getPort();

        subscriptionRepository.deleteByStudentId(student.getId());
        for (String path : List.of("/push/ok", "/push/gone410", "/push/notfound404")) {
            mockMvc.perform(post("/api/student/notifications/push-subscribe")
                            .header(HttpHeaders.AUTHORIZATION, studentBearer).contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("endpoint", base + path, "p256dh", clientP256dh, "auth", clientAuth))))
                    .andExpect(status().isOk());
        }
        assertThat(subscriptionRepository.findByStudentId(student.getId())).hasSize(3);

        // Configure student reminder schedule in UTC: preferred 19:00, quiet 22:00-08:00
        mockMvc.perform(put("/api/admin/students/" + student.getId() + "/reminder-settings")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"preferredTime\":\"19:00\",\"daysOfWeekCsv\":\"MON,TUE,WED,THU,FRI,SAT,SUN\",\"timezone\":\"UTC\",\"quietHoursStart\":\"22:00\",\"quietHoursEnd\":\"08:00\"}"))
                .andExpect(status().isOk());

        // Clear activity timestamps by moving student lastLoginAt to 10 days ago and evaluating in future days
        User u = userRepository.findById(student.getId()).orElseThrow();
        u.setLastLoginAt(LocalDateTime.of(2026, 1, 1, 10, 0));
        userRepository.save(u);

        // 1) Quiet hours (23:15 UTC on 2030-06-10) -> 0 reminders
        schedulerService.setClock(Clock.fixed(Instant.parse("2030-06-10T23:15:00Z"), ZoneOffset.UTC));
        assertThat(schedulerService.evaluateRemindersAndInactivity()).isEqualTo(0);

        // 2) Day 1 at 19:30 UTC -> sends 1 reminder; 404 & 410 subscriptions deleted; real VAPID header sent!
        schedulerService.setClock(Clock.fixed(Instant.parse("2030-06-11T19:30:00Z"), ZoneOffset.UTC));
        assertThat(schedulerService.evaluateRemindersAndInactivity()).isEqualTo(1);
        assertThat(okPushes.get()).isEqualTo(1);
        assertThat(authHeader.get()).contains("eyJ");
        assertThat(subscriptionRepository.findByStudentId(student.getId())).hasSize(1);

        // 3) Restart idempotency same day (19:35 UTC) -> 0 duplicate reminders!
        schedulerService.setClock(Clock.fixed(Instant.parse("2030-06-11T19:35:00Z"), ZoneOffset.UTC));
        assertThat(schedulerService.evaluateRemindersAndInactivity()).isEqualTo(0);

        // 4) Day 2 & Day 3 inactive -> sends reminders #2 and #3; Day 4 stops after 3 ignored days!
        schedulerService.setClock(Clock.fixed(Instant.parse("2030-06-12T19:30:00Z"), ZoneOffset.UTC));
        assertThat(schedulerService.evaluateRemindersAndInactivity()).isEqualTo(1);
        schedulerService.setClock(Clock.fixed(Instant.parse("2030-06-13T19:30:00Z"), ZoneOffset.UTC));
        assertThat(schedulerService.evaluateRemindersAndInactivity()).isEqualTo(1);
        schedulerService.setClock(Clock.fixed(Instant.parse("2030-06-14T19:30:00Z"), ZoneOffset.UTC));
        assertThat(schedulerService.evaluateRemindersAndInactivity()).isEqualTo(0);
        assertThat(reminderSettingsRepository.findByStudentId(student.getId()).orElseThrow().getConsecutiveIgnoredDays()).isEqualTo(3);

        // 5) Student mute switch suppresses pushes & banners
        mockMvc.perform(put("/api/student/notifications/mute").header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"muted\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.muted").value(true));
        int beforeMuteCount = okPushes.get();
        webPushService.deliverToStudentSafely(new NotificationDomainEvents.StudentTriggerEvent(
                student.getId(), NotificationDomainEvents.PAYMENT_RECEIVED, null, "Payment recorded", "Updated", false));
        assertThat(okPushes.get()).isEqualTo(beforeMuteCount);

        // 6) Static JS verification: sw.js, iPhone Home Screen guide, and zero innerHTML
        assertThat(Files.readString(Path.of("src/main/resources/static/sw.js"))).contains("showNotification").doesNotContain("innerHTML");
        assertThat(Files.readString(Path.of("src/main/resources/static/student-push.js"))).contains("Add to Home Screen").doesNotContain("innerHTML");
        assertThat(Files.readString(Path.of("src/main/resources/private-hq/components/admin-notification-bell.js"))).doesNotContain("innerHTML");
        assertThat(Files.readString(Path.of("src/main/resources/private-hq/pages/admin-notifications-panel.js"))).contains("BotFather").doesNotContain("innerHTML");
    }
}
