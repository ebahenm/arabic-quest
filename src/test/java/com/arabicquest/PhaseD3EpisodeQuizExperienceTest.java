// Verifies Phase D3 Episode & Quiz presentation assets (<40 KB CSS, zero innerHTML) and proves the 10-question quiz submit payload & scoring remain 100% unchanged.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PhaseD3EpisodeQuizExperienceTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserRepository userRepository;
    @Autowired private PlaylistRepository playlistRepository;
    @Autowired private EpisodeRepository episodeRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private OpenQuestionRepository openQuestionRepository;
    @Autowired private WatchSessionRepository watchSessionRepository;

    @Test
    void phaseD3AssetsArePublicUnderBudgetAndPresentationOnly() throws Exception {
        mockMvc.perform(get("/design/episode-quiz.css")).andExpect(status().isOk());
        mockMvc.perform(get("/design/episode-quiz.js")).andExpect(status().isOk());

        long totalCssBytes = 0;
        for (String f : List.of(
                "src/main/resources/static/design/tokens.css",
                "src/main/resources/static/design/night-sky.css",
                "src/main/resources/static/design/components.css",
                "src/main/resources/static/design/catalog-home.css",
                "src/main/resources/static/design/episode-quiz.css")) {
            totalCssBytes += Files.size(Path.of(f));
        }
        assertTrue(totalCssBytes < 40_960, "Total design CSS must remain under 40 KB, was " + totalCssBytes);

        String js = Files.readString(Path.of("src/main/resources/static/design/episode-quiz.js"));
        assertFalse(js.contains("innerHTML"));
        assertTrue(js.lines().count() <= 300);
        assertTrue(js.contains("Question "));
        assertTrue(js.contains("/ 40 words"));
        assertFalse(js.contains("handleQuizSubmit"), "Presentation layer must not override submit handler");
    }

    @Test
    void quizSubmitPayloadAndScoringRemainUnchanged() throws Exception {
        User student = userRepository.findByUsername("d3_student").orElseGet(() -> {
            User u = new User();
            u.setUsername("d3_student");
            u.setFullName("D3 Tester");
            u.setPassword(passwordEncoder.encode("StudentPass123!"));
            u.setRole(Role.ROLE_STUDENT);
            u.setEnabled(true);
            return userRepository.save(u);
        });
        String token = jwtService.generateToken(student);

        Playlist c = new Playlist("PL_D3_REG", "D3 Regression Course", "Test");
        c.setPublished(true);
        c = playlistRepository.save(c);
        Episode ep = episodeRepository.save(new Episode(c, 1, "D3 Ep 1", "vidD3Reg001", 300));
        Quiz quiz = new Quiz();
        quiz.setEpisode(ep);
        quiz = quizRepository.save(quiz);

        Map<Long, Long> correctOptionByQuestion = new HashMap<>();
        for (int i = 1; i <= 10; i++) {
            Question q = new Question();
            q.setQuiz(quiz);
            q.setQuestionOrder(i);
            q.setQuestionText("D3 Question " + i + "?");
            q.setStatus(QuestionStatus.APPROVED);
            q.setActive(true);
            QuestionOption correct = new QuestionOption();
            correct.setQuestion(q);
            correct.setOptionText("Correct " + i);
            correct.setIsCorrect(true);
            QuestionOption wrong = new QuestionOption();
            wrong.setQuestion(q);
            wrong.setOptionText("Wrong " + i);
            wrong.setIsCorrect(false);
            q.setOptions(List.of(correct, wrong));
            q = questionRepository.save(q);
            Long corrId = q.getOptions().stream().filter(o -> Boolean.TRUE.equals(o.getIsCorrect())).findFirst().orElseThrow().getId();
            correctOptionByQuestion.put(q.getId(), corrId);
        }

        OpenQuestion oq = new OpenQuestion();
        oq.setEpisode(ep);
        oq.setPromptText("Summarize this episode.");
        oq.setStatus(QuestionStatus.APPROVED);
        oq.setActive(true);
        openQuestionRepository.save(oq);

        WatchSession ws = new WatchSession(student, ep, WatchMode.ARABIC_SUB);
        ws.setVerifiedWatchSeconds(300);
        watchSessionRepository.save(ws);

        MvcResult draw = mockMvc.perform(get("/api/student/quizzes/" + ep.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(draw.getResponse().getContentAsString());
        String sessionId = root.get("sessionId").asText();

        Map<Long, Long> answers = new LinkedHashMap<>();
        for (JsonNode qNode : root.get("questions")) {
            long qId = qNode.get("id").asLong();
            answers.put(qId, correctOptionByQuestion.get(qId));
        }
        assertEquals(10, answers.size());

        Map<String, Object> submitPayload = Map.of(
                "episodeId", ep.getId(),
                "sessionId", sessionId,
                "watchMode", "ARABIC_SUB",
                "answers", answers
        );

        mockMvc.perform(post("/api/student/quizzes/submit")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passed").value(true))
                .andExpect(jsonPath("$.correctCount").value(10))
                .andExpect(jsonPath("$.scorePercentage").value(100.0));
    }
}
