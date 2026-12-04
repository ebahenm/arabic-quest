// Tests Part 1-4: DeepSeek default writer routing, multi-course isolation, WATCH_ONLY & REFLECTION_ONLY completion modes, and Part 3/4 static assets.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.*;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase21MultiCourseModesAndTeenUxTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private WatchSessionRepository watchSessionRepository;
    @Autowired private EpisodeRewardClaimRepository rewardClaimRepository;
    @Autowired private PlaylistBonusClaimRepository bonusClaimRepository;
    @Autowired private CourseCompletionModeService completionModeService;

    private User admin;
    private User student;
    private String adminToken;
    private String studentToken;

    @BeforeEach
    void setup() {
        admin = userRepository.findByUsername("p21_admin").orElseGet(() -> {
            User u = new User();
            u.setUsername("p21_admin");
            u.setFullName("Phase 21 Admin");
            u.setPassword(passwordEncoder.encode("AdminPass123!"));
            u.setRole(Role.ROLE_ADMIN);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        student = userRepository.findByUsername("p21_student").orElseGet(() -> {
            User u = new User();
            u.setUsername("p21_student");
            u.setFullName("Yusuf");
            u.setPassword(passwordEncoder.encode("StudentPass123!"));
            u.setRole(Role.ROLE_STUDENT);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        adminToken = jwtService.generateToken(admin);
        studentToken = jwtService.generateToken(student);
    }

    @Test
    void pipelineModelRouterDefaultsToDeepSeekWhenClaudeUnset() {
        ClaudeClient claude = mock(ClaudeClient.class);
        GeminiTextClient gemini = mock(GeminiTextClient.class);
        DeepSeekClient deepSeek = mock(DeepSeekClient.class);

        when(claude.isConfigured()).thenReturn(false);
        when(gemini.isConfigured()).thenReturn(true);
        when(gemini.getModel()).thenReturn("gemini-3.8-flash");
        when(deepSeek.isConfigured()).thenReturn(true);
        when(deepSeek.getModel()).thenReturn("deepseek-flash");

        PipelineModelRouter.ProviderPlan plan = PipelineModelRouter.resolveProviders(null, claude, gemini, deepSeek);
        assertEquals(PipelineModelRouter.DEEPSEEK, plan.writerProvider());
        assertEquals(PipelineModelRouter.GEMINI, plan.verifierProvider());

        when(gemini.isConfigured()).thenReturn(false);
        PipelineModelRouter.ProviderPlan fallbackPlan = PipelineModelRouter.resolveProviders(null, claude, gemini, deepSeek);
        assertEquals(PipelineModelRouter.DEEPSEEK, fallbackPlan.writerProvider());
        assertEquals(PipelineModelRouter.DEEPSEEK, fallbackPlan.verifierProvider());
    }

    @Test
    void watchOnlyCompletionModeAutoCompletesAndAwardsRewardIdempotently() throws Exception {
        Playlist course = new Playlist("PL_P21_WO", "Watch-Only History", "No quiz");
        course.setPublished(true);
        course = playlistRepository.save(course);
        Episode ep = episodeRepository.save(new Episode(course, 1, "Watch Only Ep 1", "vidP21WO001", 600));

        mockMvc.perform(put("/api/admin/courses/" + course.getId() + "/completion-mode")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("completionMode", "WATCH_ONLY"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completionMode").value("WATCH_ONLY"));

        WatchSession woSession = new WatchSession(student, ep, WatchMode.ARABIC_SUB);
        woSession.setVerifiedWatchSeconds(600);
        watchSessionRepository.save(woSession);

        Episode reloaded = episodeRepository.findByIdWithPlaylist(ep.getId()).orElseThrow();
        Map<String, Object> first = completionModeService.handleWatchTargetReached(student, reloaded);
        Map<String, Object> second = completionModeService.handleWatchTargetReached(student, reloaded);

        assertEquals(true, first.get("autoCompleted"));
        assertTrue(rewardClaimRepository.existsByStudentIdAndEpisodeId(student.getId(), ep.getId()));
        assertTrue(bonusClaimRepository.existsByStudentIdAndPlaylistId(student.getId(), course.getId()));
        assertEquals(java.math.BigDecimal.ZERO, second.get("rewardAmount"));
    }

    @Test
    void reflectionOnlyModeSkipsMcqAndCompletesWith40WordReflection() throws Exception {
        Playlist course = new Playlist("PL_P21_RO", "Reflection Course", "No MCQs");
        course.setPublished(true);
        course.setCompletionMode(CourseCompletionMode.REFLECTION_ONLY);
        course = playlistRepository.save(course);
        Episode ep = episodeRepository.save(new Episode(course, 1, "Reflection Ep 1", "vidP21RO001", 300));

        WatchSession ws = new WatchSession(student, ep, WatchMode.ARABIC_SUB);
        ws.setVerifiedWatchSeconds(300);
        watchSessionRepository.save(ws);

        mockMvc.perform(get("/api/student/episodes/" + ep.getId() + "/completion-mode")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completionMode").value("REFLECTION_ONLY"))
                .andExpect(jsonPath("$.watchUnlocked").value(true))
                .andExpect(jsonPath("$.reflectionPrompt", not(emptyOrNullString())));

        String fortyFiveWords = "In this episode I learned how historical context shapes our understanding of Arabic heritage and resilience across generations. "
                + "The narrator highlighted the importance of seeking knowledge with humility, preserving primary sources, and applying timeless moral lessons "
                + "to our daily lives with consistency and gratitude.";

        mockMvc.perform(post("/api/student/episodes/" + ep.getId() + "/reflection-only")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answerText", fortyFiveWords))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passed").value(true));

        assertTrue(rewardClaimRepository.existsByStudentIdAndEpisodeId(student.getId(), ep.getId()));
    }

    @Test
    void part1To4StaticAssetsArePublicCleanAndUnder300Lines() throws Exception {
        for (String url : List.of("/student-completion-modes.js", "/student-playback-position.js", "/teen-ux.css", "/teen-ux.js")) {
            mockMvc.perform(get(url)).andExpect(status().isOk());
        }
        List<String> files = List.of(
                "src/main/resources/private-hq/pages/quiz-bank-course-filter.js",
                "src/main/resources/private-hq/pages/course-completion-mode-ui.js",
                "src/main/resources/static/student-completion-modes.js",
                "src/main/resources/static/student-playback-position.js",
                "src/main/resources/static/teen-ux.css",
                "src/main/resources/static/teen-ux.js"
        );
        for (String f : files) {
            Path p = Path.of(f);
            assertTrue(Files.exists(p), "Missing file: " + f);
            String body = Files.readString(p);
            assertFalse(body.contains("innerHTML"), "innerHTML forbidden in " + f);
            assertTrue(body.lines().count() <= 300, f + " exceeds 300 lines");
        }
        String teenCss = Files.readString(Path.of("src/main/resources/static/teen-ux.css"));
        assertTrue(teenCss.contains("@media (max-width: 768px)"));
        assertTrue(teenCss.contains("prefers-reduced-motion: reduce"));
    }
}
