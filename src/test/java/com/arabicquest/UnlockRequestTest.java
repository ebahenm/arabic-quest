// Verify external-watch requests against real session authentication, access checks and audit records.
package com.arabicquest;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.JwtService;
import com.arabicquest.service.S3LibraryStorage;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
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
class UnlockRequestTest {
    static final String ADMIN = "/api/admin/unlock-requests";
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired PlaylistRepository playlists;
    @Autowired EpisodeRepository episodes;
    @Autowired WatchSessionRepository sessions;
    @Autowired JdbcTemplate db;
    @MockitoBean S3LibraryStorage objects;
    User student;
    Cookie reader, teacher;
    Episode first;

    @BeforeEach
    void setup() {
        student = account(Role.ROLE_STUDENT);
        reader = session(student);
        teacher = session(account(Role.ROLE_ADMIN));
        first = episode(1);
    }

    User account(Role role) {
        return users.saveAndFlush(new User("external" + role, UUID.randomUUID().toString(), "Test", role));
    }

    Cookie session(User user) {
        return new Cookie(JwtService.AUTH_COOKIE_NAME, jwt.generateToken(user));
    }

    Episode episode(int n) {
        Playlist course = new Playlist("External " + n, "PL_EXTERNAL_" + n, "Test");
        course.setPublished(true);
        return episodes.saveAndFlush(new Episode(playlists.saveAndFlush(course), 1, "First", "extVideo00" + n, 1800));
    }

    String path(Episode episode) {
        return "/api/student/episodes/" + episode.getId() + "/unlock-request";
    }

    ResultActions submit(String path, Cookie cookie) throws Exception {
        return mvc.perform(post(path).cookie(cookie).header("X-Requested-With", "XMLHttpRequest"));
    }

    long requestId() {
        return db.queryForObject("SELECT id FROM unlock_request WHERE student_id=? AND episode_id=?",
                Long.class, student.getId(), first.getId());
    }

    int count(String table) {
        users.flush();
        return db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE student_id=?", Integer.class, student.getId());
    }

    void noRewards() {
        assertThat(count("episode_reward_claims")).isZero();
        assertThat(count("playlist_bonus_claims")).isZero();
        assertThat(count("payouts")).isZero();
    }

    @Test
    void duplicateNotifiesOnceAndApprovalUsesAuditedQuizUnlockOnly() throws Exception {
        submit(path(first), reader).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        long id = requestId();
        submit(path(first), reader).andExpect(status().isOk()).andExpect(jsonPath("$.id").value((int) id));
        assertThat(count("unlock_request")).isOne();
        assertThat(count("notification_events")).isOne();
        assertThat(sessions.findByStudentIdAndEpisodeId(student.getId(), first.getId())).isEmpty();
        noRewards();
        mvc.perform(get(ADMIN).cookie(teacher)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").value(student.getUsername()));
        submit(ADMIN + "/" + id + "/approve", teacher).andExpect(status().isOk());
        users.flush();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM admin_audit_events WHERE student_id=? AND action_type='UNLOCK_QUIZ'",
                Integer.class, student.getId())).isOne();
        mvc.perform(get(path(first)).cookie(reader)).andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.watchStatus.quizUnlocked").value(true));
        var session = sessions.findByStudentIdAndEpisodeId(student.getId(), first.getId()).orElseThrow();
        assertThat(session.isAdminUnlocked()).isTrue();
        assertThat(session.getVerifiedWatchSeconds()).isZero();
        noRewards();
    }

    @Test
    void threePerDayIncludingDismissalsButDuplicatesStillReturnPending() throws Exception {
        submit(path(first), reader).andExpect(status().isOk());
        submit(ADMIN + "/" + requestId() + "/dismiss", teacher).andExpect(status().isOk());
        mvc.perform(get(path(first)).cookie(reader)).andExpect(jsonPath("$.status").value("DISMISSED"));
        Episode second = episode(2);
        submit(path(second), reader).andExpect(status().isOk());
        submit(path(episode(3)), reader).andExpect(status().isOk());
        submit(path(second), reader).andExpect(status().isOk());
        submit(path(episode(4)), reader).andExpect(status().isTooManyRequests());
        assertThat(count("unlock_request")).isEqualTo(3);
    }

    @Test
    void lockedEpisodeIsRejected() throws Exception {
        Episode locked = episodes.saveAndFlush(new Episode(first.getPlaylist(), 2, "Locked", "extVideo999", 1800));
        submit(path(locked), reader).andExpect(status().isForbidden());
        assertThat(count("unlock_request")).isZero();
    }

    @Test
    void studentsCannotReview() throws Exception {
        mvc.perform(get(ADMIN).cookie(reader)).andExpect(status().isForbidden());
        submit(ADMIN + "/1/approve", reader).andExpect(status().isForbidden());
        submit(ADMIN + "/1/dismiss", reader).andExpect(status().isForbidden());
    }
}
