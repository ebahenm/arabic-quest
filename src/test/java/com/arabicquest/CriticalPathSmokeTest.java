// End-to-end critical-path smoke test: login, open episode, heartbeat credit, pass quiz + written answer (1 reward), payout, password reset, and disabled user block.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:critical_smoke_db;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "ADMIN_USERNAME=smokeadmin",
        "ADMIN_PASSWORD=SmokeAdminPass!2026",
        "ADMIN_SECRET_PATH=smoke-secret-hq",
        "JWT_SECRET=smoke-test-jwt-secret-key-with-plenty-of-entropy-over-32-chars",
        "AUTO_QUIZ_GENERATION_ENABLED=false",
        "app.watch.required-cap-seconds=30"
})
class CriticalPathSmokeTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TransactionTemplate tx;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private OpenQuestionRepository openQuestionRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private WatchSessionRepository watchSessionRepository;
    @Autowired private EpisodeRewardClaimRepository rewardClaimRepository;

    @Test
    void fullCriticalPath_loginWatchPassRewardPayoutPasswordResetAndDisabledBlock() throws Exception {
        // 1. Admin login & setup course + episode + 10-question approved bank
        String adminRes = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.180.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"smokeadmin\",\"password\":\"SmokeAdminPass!2026\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String adminBearer = "Bearer " + objectMapper.readTree(adminRes).get("token").asText();

        Episode ep = Phase5GeminiTestSupport.createCourseAndEpisode(
                tx, playlistRepository, episodeRepository, "PL_SMOKE_01", "Smoke Episode 1", 60, null);
        Phase5GeminiTestSupport.seedApprovedBank(
                tx, episodeRepository, quizRepository, questionRepository, openQuestionRepository, ep.getId(), 12);

        String studentBearer = Phase5GeminiTestSupport.createStudentAndLogin(
                mockMvc, objectMapper, adminBearer, "smokestudent", "10.180.0.2");
        User student = userRepository.findByUsername("smokestudent").orElseThrow();

        // 2. Open episode (course catalog + episode list)
        mockMvc.perform(get("/api/student/courses").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("PL_SMOKE_01 Course"));
        mockMvc.perform(get("/api/student/episodes")
                        .param("courseId", String.valueOf(ep.getPlaylist().getId()))
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(ep.getId()));

        // 3. Heartbeat watch credit to unlock quiz (cap = 30s; seed 20s + 15s heartbeat)
        mockMvc.perform(post("/api/student/episodes/" + ep.getId() + "/heartbeat")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playing\":true,\"watchedDeltaSeconds\":0}"))
                .andExpect(status().isOk());

        WatchSession ws = watchSessionRepository.findByStudentIdAndEpisodeId(student.getId(), ep.getId()).orElseThrow();
        ws.setVerifiedWatchSeconds(20);
        ws.setLastHeartbeatAt(LocalDateTime.now().minusSeconds(16));
        watchSessionRepository.save(ws);

        mockMvc.perform(post("/api/student/episodes/" + ep.getId() + "/heartbeat")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playing\":true,\"watchedDeltaSeconds\":15}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quizUnlocked").value(true));

        // 4. Pass 10/10 MCQ quiz + submit 40+ word written answer -> creates exactly 1 reward
        JsonNode quizView = objectMapper.readTree(mockMvc.perform(get("/api/student/quizzes/" + ep.getId())
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String sessionId = quizView.get("sessionId").asText();

        Map<Long, Long> answers = new LinkedHashMap<>();
        for (JsonNode qNode : quizView.get("questions")) {
            long qId = qNode.get("id").asLong();
            long rightOptionId = -1L;
            for (JsonNode optNode : qNode.get("options")) {
                if (optNode.get("optionText").asText().startsWith("Seed Right")) {
                    rightOptionId = optNode.get("id").asLong();
                }
            }
            answers.put(qId, rightOptionId);
        }

        mockMvc.perform(post("/api/student/quizzes/submit")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "sessionId", sessionId,
                                "episodeId", ep.getId(),
                                "watchMode", "ARABIC_SUB",
                                "answers", answers))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passed").value(true));

        String reflection = "In this lecture we explored how scholars in Baghdad and Cordoba preserved, verified, and expanded scientific astronomy, mathematics, and optics through careful translation, institutional patronage, empirical observation, critical commentary, and rigorous cross-regional collaboration across multiple generations of thinkers and students.";
        mockMvc.perform(post("/api/student/episodes/" + ep.getId() + "/open-answer")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answerText", reflection))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rewardCreated").value(true));

        // Duplicate submission must NOT create a second reward
        mockMvc.perform(post("/api/student/episodes/" + ep.getId() + "/open-answer")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answerText", reflection))))
                .andExpect(status().isOk());
        assertThat(rewardClaimRepository.findClaimedEpisodeIdsByStudentId(student.getId())).hasSize(1);

        // 5. Payout reduces balance owed cleanly
        JsonNode beforePayout = objectMapper.readTree(mockMvc.perform(get("/api/student/earnings")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        BigDecimal earned = beforePayout.get("totalEarned").decimalValue();
        assertThat(earned).isGreaterThan(BigDecimal.ZERO);

        mockMvc.perform(post("/api/admin/payouts")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "studentId", student.getId(),
                                "amount", "10.00",
                                "note", "Smoke test payout"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/student/earnings").header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPaid").value(10.0));

        // 6. Password reset forces temporary password change on next login
        mockMvc.perform(post("/api/admin/students/" + student.getId() + "/password-reset")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customPassword\":\"TempSmokePass!99\",\"requireChangeOnNextLogin\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));

        String tempLogin = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.180.0.3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"smokestudent\",\"password\":\"TempSmokePass!99\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andReturn().getResponse().getContentAsString();
        String tempBearer = "Bearer " + objectMapper.readTree(tempLogin).get("token").asText();

        mockMvc.perform(get("/api/student/courses").header(HttpHeaders.AUTHORIZATION, tempBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mustChangePassword").value(true));

        mockMvc.perform(post("/api/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, tempBearer)
                        .header("X-Forwarded-For", "10.180.0.3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"TempSmokePass!99\",\"newPassword\":\"FreshStudentPass!2026\"}"))
                .andExpect(status().isOk());

        String freshLogin = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.180.0.4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"smokestudent\",\"password\":\"FreshStudentPass!2026\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andReturn().getResponse().getContentAsString();
        String freshBearer = "Bearer " + objectMapper.readTree(freshLogin).get("token").asText();

        // 7. Disabled user blocked from both API requests and login
        mockMvc.perform(put("/api/admin/students/" + student.getId() + "/enabled")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/student/courses").header(HttpHeaders.AUTHORIZATION, freshBearer))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.180.0.5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"smokestudent\",\"password\":\"FreshStudentPass!2026\"}"))
                .andExpect(status().isForbidden());
    }
}
