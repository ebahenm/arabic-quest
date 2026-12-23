// Ensure board cleanup preserves in-flight work, historical attempts and quiz drafts.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.JwtService;
import com.arabicquest.service.S3LibraryStorage;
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
class QuizBoardTest {
    static final String BOARD = "/api/admin/workspace/generation-queue/board";
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired PlaylistRepository courses;
    @Autowired EpisodeRepository episodes;
    @Autowired GenerationJobRepository jobs;
    @Autowired QuizRepository quizzes;
    @Autowired QuestionRepository questions;
    @MockitoBean S3LibraryStorage objects;

    Cookie session(Role role) {
        var user = users.saveAndFlush(new User("board" + role, UUID.randomUUID().toString(), "Test", role));
        return new Cookie(JwtService.AUTH_COOKIE_NAME, jwt.generateToken(user));
    }

    @Test
    void onlyAdminCanHideTerminalAttempts() throws Exception {
        var admin = session(Role.ROLE_ADMIN);
        var student = session(Role.ROLE_STUDENT);
        var course = courses.save(new Playlist("Test", "PL_BOARD", "Board"));
        var episode = episodes.save(new Episode(course, 1, "First", "boardVid001", 600));
        var quiz = quizzes.save(new Quiz(episode));
        var draft = new Question(quiz, "Draft question?", 1);
        draft.setStatus(QuestionStatus.DRAFT);
        questions.saveAndFlush(draft);
        for (String status : new String[]{"DONE","FAILED","QUEUED","RUNNING"}) {
            var job = new GenerationJob(episode, "deepseek-chat", true);
            job.setStatus(status);
            jobs.saveAndFlush(job);
        }
        mvc.perform(post(BOARD + "/clear-finished").cookie(student).header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isForbidden());
        mvc.perform(post(BOARD + "/clear-finished").cookie(admin).header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hidden").value(2));
        mvc.perform(get(BOARD).cookie(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].status").value(org.hamcrest.Matchers.containsInAnyOrder("RUNNING","QUEUED")));
        assertThat(jobs.findByEpisodeIdOrderByCreatedAtDesc(episode.getId())).hasSize(4);
        assertThat(questions.existsById(draft.getId())).isTrue();
    }
}
