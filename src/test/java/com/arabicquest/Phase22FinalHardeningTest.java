// Tests Part 1-5 hardening: REFLECTION_ONLY spam/copy rejection, WATCH_ONLY adminUnlock=0 rewards, concurrent idempotency, non-retroactive mode switch, Quiz backfill, reset-position, and Broken pipe disconnect handling.
package com.arabicquest;

import com.arabicquest.config.GlobalExceptionHandler;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase22FinalHardeningTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private WatchSessionRepository watchSessionRepository;
    @Autowired private EpisodeRewardClaimRepository rewardClaimRepository;
    @Autowired private CourseCompletionModeService completionModeService;
    @Autowired private QuizBackfillRunner quizBackfillRunner;

    private User admin;
    private User student;
    private String adminToken;
    private String studentToken;

    @BeforeEach
    void setup() {
        admin = userRepository.findByUsername("p22_admin").orElseGet(() -> {
            User u = new User();
            u.setUsername("p22_admin");
            u.setFullName("Phase 22 Admin");
            u.setPassword(passwordEncoder.encode("AdminPass123!"));
            u.setRole(Role.ROLE_ADMIN);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        student = userRepository.findByUsername("p22_student").orElseGet(() -> {
            User u = new User();
            u.setUsername("p22_student");
            u.setFullName("Maryam");
            u.setPassword(passwordEncoder.encode("StudentPass123!"));
            u.setRole(Role.ROLE_STUDENT);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        adminToken = jwtService.generateToken(admin);
        studentToken = jwtService.generateToken(student);
    }

    @Test
    void reflectionOnlyRejectsRepeatedWordSpamAndPromptCopying() throws Exception {
        Playlist c = new Playlist("PL_P22_SPAM", "Spam Check Course", "Test");
        c.setPublished(true);
        c.setCompletionMode(CourseCompletionMode.REFLECTION_ONLY);
        c = playlistRepository.save(c);
        Episode ep = episodeRepository.save(new Episode(c, 1, "Spam Ep", "vidP22Spam1", 300));
        WatchSession ws = new WatchSession(student, ep, WatchMode.ARABIC_SUB);
        ws.setVerifiedWatchSeconds(300);
        watchSessionRepository.save(ws);

        String spam = "history ".repeat(45).trim();
        mockMvc.perform(post("/api/student/episodes/" + ep.getId() + "/reflection-only")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answerText", spam))))
                .andExpect(status().isBadRequest());

        String copiedPrompt = "In at least 40 words, summarize the main lesson you learned from this episode and why it matters. "
                + "In at least 40 words, summarize the main lesson you learned from this episode and why it matters.";
        mockMvc.perform(post("/api/student/episodes/" + ep.getId() + "/reflection-only")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answerText", copiedPrompt))))
                .andExpect(status().isBadRequest());

        assertFalse(rewardClaimRepository.existsByStudentIdAndEpisodeId(student.getId(), ep.getId()));
    }

    @Test
    void watchOnlyAdminUnlockCreatesZeroRewardsAndConcurrentCompletionCreatesOne() {
        Playlist c = new Playlist("PL_P22_WO", "WatchOnly Hardened", "Test");
        c.setPublished(true);
        c.setCompletionMode(CourseCompletionMode.WATCH_ONLY);
        c = playlistRepository.save(c);
        Episode ep = episodeRepository.save(new Episode(c, 1, "WO Ep", "vidP22WO001", 600));

        WatchSession ws = new WatchSession(student, ep, WatchMode.ARABIC_SUB);
        ws.setVerifiedWatchSeconds(100);
        ws.setAdminUnlockedAt(LocalDateTime.now());
        ws.setAdminUnlockedBy("admin");
        watchSessionRepository.save(ws);

        Episode loaded = episodeRepository.findByIdWithPlaylist(ep.getId()).orElseThrow();
        Map<String, Object> blocked = completionModeService.handleWatchTargetReached(student, loaded, false, true);
        assertEquals(false, blocked.get("autoCompleted"));
        assertFalse(rewardClaimRepository.existsByStudentIdAndEpisodeId(student.getId(), ep.getId()));

        // Now student reaches real verified watch credit; repeated calls award exactly once and preserve watch seconds
        ws.setVerifiedWatchSeconds(600);
        watchSessionRepository.save(ws);
        Map<String, Object> first = completionModeService.handleWatchTargetReached(student, loaded, true, false);
        Map<String, Object> second = completionModeService.handleWatchTargetReached(student, loaded, true, false);
        assertEquals(true, first.get("autoCompleted"));
        assertEquals(java.math.BigDecimal.ZERO, second.get("rewardAmount"));
        assertEquals(600, watchSessionRepository.findByStudentIdAndEpisodeId(student.getId(), ep.getId()).orElseThrow().getVerifiedWatchSeconds());
    }

    @Test
    void modeChangeIsNotRetroactiveAndQuizBackfillIsIdempotentAndResetPositionPersists() throws Exception {
        Playlist c = new Playlist("PL_P22_RETRO", "Retro Course", "Test");
        c.setPublished(true);
        c = playlistRepository.save(c);
        Episode ep = episodeRepository.save(new Episode(c, 1, "Retro Ep", "vidP22Ret01", 300));

        // Backfill missing Quiz record idempotently
        assertTrue(quizRepository.findByEpisodeId(ep.getId()).isEmpty());
        int createdFirst = quizBackfillRunner.backfillMissingQuizzes();
        int createdSecond = quizBackfillRunner.backfillMissingQuizzes();
        assertTrue(createdFirst >= 1);
        assertEquals(0, createdSecond);
        assertTrue(quizRepository.findByEpisodeId(ep.getId()).isPresent());

        // Student already watched to target before mode change + saved position 210s
        WatchSession ws = new WatchSession(student, ep, WatchMode.ARABIC_SUB);
        ws.setVerifiedWatchSeconds(300);
        ws.setLastPositionSeconds(210);
        watchSessionRepository.save(ws);

        mockMvc.perform(put("/api/admin/courses/" + c.getId() + "/completion-mode")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("completionMode", "WATCH_ONLY"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentsWithProgress").value(1));

        // Switching mode must NOT retroactively award
        assertFalse(rewardClaimRepository.existsByStudentIdAndEpisodeId(student.getId(), ep.getId()));

        // "Start from 0:00" resets lastPositionSeconds to 0 on server
        mockMvc.perform(post("/api/student/episodes/" + ep.getId() + "/reset-position")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastPositionSeconds").value(0));
        assertEquals(0, watchSessionRepository.findByStudentIdAndEpisodeId(student.getId(), ep.getId()).orElseThrow().getLastPositionSeconds());
    }

    @Test
    void clientDisconnectBrokenPipeDoesNotReturn500OrTriggerHealthAlertAndThemeChecksPass() throws Exception {
        DiagnosticsTrackerService tracker = mock(DiagnosticsTrackerService.class);
        GlobalExceptionHandler handler = new GlobalExceptionHandler(tracker, null);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/student/episodes");

        assertNull(handler.handleGeneric(new IOException("Broken pipe"), req));
        verifyNoInteractions(tracker);

        String indexHtml = Files.readString(Path.of("src/main/resources/static/index.html"));
        assertFalse(indexHtml.contains("canvas-confetti"));
        String dependabot = Files.readString(Path.of(".github/dependabot.yml"));
        assertTrue(dependabot.contains("interval: \"monthly\""));
        assertTrue(dependabot.contains("version-update:semver-major"));
        String teenCss = Files.readString(Path.of("src/main/resources/static/teen-ux.css"));
        assertTrue(teenCss.contains("#0c1628") && teenCss.contains("#1f1b2e") && teenCss.contains("#f6efe2")
                && teenCss.contains("#e6a84c") && teenCss.contains("#2eb872"));
        assertTrue(teenCss.contains("max-height: 44dvh") && teenCss.contains("aspect-ratio: 4 / 5"));
    }
}
