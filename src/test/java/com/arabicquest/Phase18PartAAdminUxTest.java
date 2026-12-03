// Tests Part A Admin Console: Home dashboard, global search, Student 360 + private notes, next-5 queue, review inbox, runtime toggles, and YouTube ID transcript matching.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.JwtService;
import com.arabicquest.service.RuntimeSettingsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase18PartAAdminUxTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private RuntimeSettingsService runtimeSettingsService;

    private String adminToken;
    private String studentToken;
    private User student;

    @BeforeEach
    void setup() {
        User admin = userRepository.findByUsername("p18_admin").orElseGet(() -> {
            User u = new User();
            u.setUsername("p18_admin");
            u.setFullName("Phase 18 Admin");
            u.setPassword(passwordEncoder.encode("AdminPass123!"));
            u.setRole(Role.ROLE_ADMIN);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        student = userRepository.findByUsername("p18_student").orElseGet(() -> {
            User u = new User();
            u.setUsername("p18_student");
            u.setFullName("Zayd Al-Mansur");
            u.setPassword(passwordEncoder.encode("StudentPass123!"));
            u.setRole(Role.ROLE_STUDENT);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        adminToken = jwtService.generateToken(admin);
        studentToken = jwtService.generateToken(student);
        runtimeSettingsService.updateToggles(true, true);
    }

    @Test
    void homeDashboardAndGlobalSearchWorkAndBlockStudents() throws Exception {
        mockMvc.perform(get("/api/admin/workspace/home").header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/workspace/home").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dbStatus").exists())
                .andExpect(jsonPath("$.unreadWrittenAnswers").isNumber())
                .andExpect(jsonPath("$.draftTotalCount").isNumber())
                .andExpect(jsonPath("$.aiDailyCallCap").isNumber());

        mockMvc.perform(get("/api/admin/workspace/search").param("q", "zayd")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.students[*].username", hasItem("p18_student")));
    }

    @Test
    void student360AndAdminOnlyNotePersistAndStayPrivate() throws Exception {
        mockMvc.perform(put("/api/admin/workspace/students/" + student.getId() + "/note")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("noteText", "hack"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/admin/workspace/students/" + student.getId() + "/note")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("noteText", "Prefers evening review"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(true));

        mockMvc.perform(get("/api/admin/workspace/students/" + student.getId() + "/360")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("p18_student"))
                .andExpect(jsonPath("$.adminNote").value("Prefers evening review"))
                .andExpect(jsonPath("$.timeline").isArray());
    }

    @Test
    void reviewInboxApproveAllSafeOnlyApprovesSafeDrafts() throws Exception {
        Playlist p = playlistRepository.save(new Playlist("PL_P18_INBOX", "Inbox Course", "Test"));
        Episode ep = new Episode(p, 1, "Inbox Episode", "vidP18Inbox1", 1200);
        ep = episodeRepository.save(ep);
        Quiz quiz = new Quiz();
        quiz.setEpisode(ep);
        quiz = quizRepository.save(quiz);

        Question safeQ = new Question();
        safeQ.setQuiz(quiz);
        safeQ.setQuestionOrder(1);
        safeQ.setQuestionText("Safe draft question?");
        safeQ.setStatus(QuestionStatus.DRAFT);
        safeQ.setSingleModel(false);
        safeQ.setEvidenceTimestamp(120);
        safeQ = questionRepository.save(safeQ);

        Question unsafeQ = new Question();
        unsafeQ.setQuiz(quiz);
        unsafeQ.setQuestionOrder(2);
        unsafeQ.setQuestionText("Single-model draft question?");
        unsafeQ.setStatus(QuestionStatus.DRAFT);
        unsafeQ.setSingleModel(true);
        unsafeQ.setEvidenceTimestamp(150);
        unsafeQ = questionRepository.save(unsafeQ);

        mockMvc.perform(get("/api/admin/workspace/review-inbox").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.safeDraftCount", greaterThanOrEqualTo(1)));

        mockMvc.perform(post("/api/admin/workspace/review-inbox/approve-safe")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedTotal", greaterThanOrEqualTo(1)));

        assertEquals(QuestionStatus.APPROVED, questionRepository.findById(safeQ.getId()).orElseThrow().getStatus());
        assertEquals(QuestionStatus.DRAFT, questionRepository.findById(unsafeQ.getId()).orElseThrow().getStatus());
    }

    @Test
    void runtimeSettingsTogglesPersistWithoutRedeploy() throws Exception {
        mockMvc.perform(put("/api/admin/workspace/settings/runtime")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("autoGenerationEnabled", false, "remindersEnabled", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toggles.autoGenerationEnabled").value(false))
                .andExpect(jsonPath("$.toggles.remindersEnabled").value(false));

        assertFalse(runtimeSettingsService.isAutoGenerationEnabled());
        assertFalse(runtimeSettingsService.isRemindersEnabled());

        mockMvc.perform(get("/api/admin/workspace/settings/runtime").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readOnlyConfig.dailyCallCap").isNumber());

        runtimeSettingsService.updateToggles(true, true);
    }

    @Test
    void transcriptUploaderPrioritizesExactYoutubeIdWithDigitsAcrossCourses() throws Exception {
        Playlist c1 = playlistRepository.save(new Playlist("PL_P18_TR1", "Seerah Course", "Course 1"));
        Playlist c2 = playlistRepository.save(new Playlist("PL_P18_TR2", "Fiqh Course", "Course 2"));
        Episode ep1 = episodeRepository.save(new Episode(c1, 1, "Seerah Ep 1", "a12b34c56dE", 900));
        episodeRepository.save(new Episode(c2, 1, "Fiqh Ep 1", "z98y76x54wV", 900));

        String srt = "1\n00:00:01,000 --> 00:00:05,000\nمرحبا بكم في هذا الدرس المفيد عن السيرة النبوية الشريفة.\n";
        String b64 = Base64.getEncoder().encodeToString(srt.getBytes(StandardCharsets.UTF_8));

        Map<String, Object> req = Map.of(
                "playlistId", c1.getId(),
                "confirmSave", false,
                "files", List.of(Map.of("fileName", "a12b34c56dE.ar.srt", "base64Bytes", b64))
        );

        mockMvc.perform(post("/api/admin/transcripts/upload")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchedCount").value(1))
                .andExpect(jsonPath("$.files[0].matchStatus").value("MATCHED"))
                .andExpect(jsonPath("$.files[0].episodeId").value(ep1.getId()));
    }
}
