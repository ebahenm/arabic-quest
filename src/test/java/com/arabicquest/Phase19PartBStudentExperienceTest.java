// Tests Part B Student Experience: My Journey, weekly goal, badges, post-pass recap (zero AI), private notes isolation, and PWA static shell/offline page.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.JwtService;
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

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase19PartBStudentExperienceTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private QuizAttemptRepository attemptRepository;
    @Autowired private WatchSessionRepository watchSessionRepository;
    @Autowired private StudentFavoriteEpisodeRepository favoriteRepository;
    @Autowired private StudentBadgeAwardRepository badgeAwardRepository;

    private User studentA;
    private User studentB;
    private String tokenA;
    private String tokenB;

    @BeforeEach
    void setup() {
        studentA = userRepository.findByUsername("p19_student_a").orElseGet(() -> {
            User u = new User();
            u.setUsername("p19_student_a");
            u.setFullName("Amina");
            u.setPassword(passwordEncoder.encode("StudentPass123!"));
            u.setRole(Role.ROLE_STUDENT);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        studentB = userRepository.findByUsername("p19_student_b").orElseGet(() -> {
            User u = new User();
            u.setUsername("p19_student_b");
            u.setFullName("Bilal");
            u.setPassword(passwordEncoder.encode("StudentPass123!"));
            u.setRole(Role.ROLE_STUDENT);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        tokenA = jwtService.generateToken(studentA);
        tokenB = jwtService.generateToken(studentB);
    }

    @Test
    void journeyReturnsContinueCardRingsBadgesFavoritesAndPersistsWeeklyGoal() throws Exception {
        Playlist course = new Playlist("PL_P19_J", "Journey Course", "Test");
        course.setPublished(true);
        course = playlistRepository.save(course);

        Episode ep1 = episodeRepository.save(new Episode(course, 1, "Intro Lesson", "vidP19Ep001", 900));
        Episode ep2 = episodeRepository.save(new Episode(course, 2, "Second Lesson", "vidP19Ep002", 900));

        attemptRepository.save(new QuizAttempt(studentA, ep1, WatchMode.ARABIC_SUB, 100.0, true, BigDecimal.ONE));
        WatchSession ws = new WatchSession(studentA, ep2, WatchMode.ARABIC_SUB);
        ws.setLastPositionSeconds(345);
        watchSessionRepository.save(ws);
        favoriteRepository.save(new StudentFavoriteEpisode(studentA, ep1));

        mockMvc.perform(put("/api/student/journey/weekly-goal")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("weeklyGoalEpisodes", 5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weeklyGoalEpisodes").value(5));

        mockMvc.perform(get("/api/student/journey").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.continueEpisode.episodeId").value(ep2.getId()))
                .andExpect(jsonPath("$.continueEpisode.resumeSeconds").value(345))
                .andExpect(jsonPath("$.weeklyGoalEpisodes").value(5))
                .andExpect(jsonPath("$.streakDays", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.favorites[*].episodeId", hasItem(ep1.getId().intValue())))
                .andExpect(jsonPath("$.badges[?(@.code=='FIRST_EPISODE')].earned", hasItem(true)));

        assertTrue(badgeAwardRepository.existsByStudentIdAndBadgeCode(studentA.getId(), "FIRST_EPISODE"));
    }

    @Test
    void recapRequiresPassAndNotesStayPrivatePerStudent() throws Exception {
        Playlist course = playlistRepository.save(new Playlist("PL_P19_RN", "Recap Course", "Test"));
        Episode ep = episodeRepository.save(new Episode(course, 1, "Recap Lesson", "vidP19Rec01", 600));
        Quiz quiz = new Quiz();
        quiz.setEpisode(ep);
        quiz = quizRepository.save(quiz);

        Question q = new Question();
        q.setQuiz(quiz);
        q.setQuestionOrder(1);
        q.setQuestionText("What is the core theme?");
        q.setStatus(QuestionStatus.APPROVED);
        q.setActive(true);
        q.setEvidence("Sincerity of intention is the foundation of all good deeds.");
        q.setEvidenceTimestamp(185);
        questionRepository.save(q);

        // Before passing: recap is locked
        mockMvc.perform(get("/api/student/episodes/" + ep.getId() + "/recap")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unlocked").value(false));

        // After passing: recap returns evidence takeaways without AI calls
        attemptRepository.save(new QuizAttempt(studentB, ep, WatchMode.ARABIC_SUB, 100.0, true, BigDecimal.ONE));
        mockMvc.perform(get("/api/student/episodes/" + ep.getId() + "/recap")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unlocked").value(true))
                .andExpect(jsonPath("$.points[0].timestampFormatted").value("3:05"));

        // Private notes isolation
        mockMvc.perform(put("/api/student/episodes/" + ep.getId() + "/notes")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("noteText", "Amina private study note"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(true));

        mockMvc.perform(get("/api/student/episodes/" + ep.getId() + "/notes")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.noteText").value(""));
    }

    @Test
    void pwaOfflinePageAndStaticShellServiceWorkerAreSafe() throws Exception {
        mockMvc.perform(get("/offline.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("offline")));

        String sw = Files.readString(Path.of("src/main/resources/static/sw.js"));
        assertTrue(sw.contains("/offline.html"));
        assertTrue(sw.contains("/api/"));
    }
}
