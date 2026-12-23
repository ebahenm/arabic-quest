// Check structural approval, admin-only draft activation and immediate student readiness.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:library_l1;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "ADMIN_SECRET_PATH=library-test-hq", "JWT_SECRET=${random.uuid}", "LIBRARY_PUBLIC_MODE=false"
})
@AutoConfigureMockMvc
@Transactional
class QuizApprovalTest {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired PlaylistRepository courses;
    @Autowired EpisodeRepository episodes;
    @Autowired QuizRepository quizzes;
    @Autowired QuestionRepository questions;
    @Autowired OpenQuestionRepository prompts;
    @Autowired GeneratedQuizApproval approval;
    @MockitoBean S3LibraryStorage objects;

    private Cookie session(Role role) {
        var user = users.saveAndFlush(new User("approve" + role, UUID.randomUUID().toString(), "Test", role));
        return new Cookie(JwtService.AUTH_COOKIE_NAME, jwt.generateToken(user));
    }

    private Question question(Quiz quiz, int order, int size, int correct) {
        var question = new Question(quiz, "Question " + order, order);
        for (int i = 0; i < size; i++) {
            question.getOptions().add(new QuestionOption(question, "Option " + i, i < correct));
        }
        return question;
    }

    @Test
    void readinessExplainsBothRequirements() {
        assertThat(new QuizReadiness(9, 1).label()).contains("Need 1 more MCQ", "9/10");
        assertThat(new QuizReadiness(10, 0).label()).contains("Missing approved written question");
        assertThat(new QuizReadiness(9, 0).ready()).isFalse();
        assertThat(new QuizReadiness(10, 1).ready()).isTrue();
    }

    @Test
    void generatedQuestionsMustBeStructurallyValid() {
        for (var source : new String[]{"AUTO","MANUAL"}) {
            var valid = question(null, 1, 4, 1);
            approval.apply(valid, source);
            assertThat(valid.getStatus()).isEqualTo(QuestionStatus.APPROVED);
            assertThat(valid.isActive()).isTrue();
            new GeneratedQuizApproval(false).apply(valid, source);
            assertThat(valid.getStatus()).isEqualTo(QuestionStatus.DRAFT);
            valid.setQuestionText(" ");
            for (Question invalid : new Question[]{valid, question(null, 1, 3, 1),
                    question(null, 1, 4, 0), question(null, 1, 4, 2)}) {
                approval.apply(invalid, source);
                assertThat(invalid.isActive()).isFalse();
                assertThat(invalid.getStatus()).isEqualTo(QuestionStatus.DRAFT);
            }
            assertThat(approval.written("", source)).isEqualTo(QuestionStatus.DRAFT);
        }
    }

    @Test
    void bulkApprovalActivatesBothKindsImmediatelyAndSkipsBrokenKeys() throws Exception {
        var student = session(Role.ROLE_STUDENT);
        var admin = session(Role.ROLE_ADMIN);
        var course = new Playlist("Test", "PL_READY", "Test");
        course.setPublished(true);
        var ep = episodes.save(new Episode(courses.save(course), 1, "First", "readyVid001", 600));
        var quiz = quizzes.save(new Quiz(ep));
        for (int i = 1; i <= 11; i++) {
            var q = question(quiz, i, 4, i == 11 ? 0 : 1);
            if (i > 9) {
                q.setStatus(QuestionStatus.DRAFT);
                q.setActive(false);
            }
            questions.save(q);
        }
        var prompt = new OpenQuestion(ep, "Explain this", "Evidence", QuestionStatus.DRAFT);
        prompt.setActive(false);
        prompts.saveAndFlush(prompt);
        String path = "/api/admin/quiz-drafts";
        String view = "/api/student/quizzes/" + ep.getId();
        mvc.perform(get(view).cookie(student)).andExpect(jsonPath("$.ready").value(false));
        mvc.perform(get(path).cookie(student)).andExpect(status().isForbidden());
        mvc.perform(post(path + "/approve").cookie(student).header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isForbidden());
        mvc.perform(get(path).cookie(admin)).andExpect(jsonPath("$.waiting").value(3));
        mvc.perform(post(path + "/approve").cookie(admin).header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.approved").value(2))
                .andExpect(jsonPath("$.remaining").value(1)).andExpect(jsonPath("$.skipped").value(1));
        mvc.perform(get(view).cookie(student)).andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(true)).andExpect(jsonPath("$.questions.length()").value(10));
    }
}
