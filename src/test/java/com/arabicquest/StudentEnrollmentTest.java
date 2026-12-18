// Verify course access, empty selections and preserved history through authenticated HTTP requests.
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:enrollment_test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "ADMIN_SECRET_PATH=enrollment-test-hq", "JWT_SECRET=${random.uuid}"
})
@AutoConfigureMockMvc
class StudentEnrollmentTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired PlaylistRepository courses;
    @Autowired EpisodeRepository episodes;
    @Autowired QuizAttemptRepository attempts;
    @Autowired QuizAttemptSessionRepository sessions;
    @Autowired WatchSessionRepository watches;
    @Autowired StudentFavoriteEpisodeRepository favorites;
    @Autowired EpisodeRewardClaimRepository rewards;
    @Autowired StudentBannerNotificationRepository banners;
    @Autowired JwtService jwt;
    private User learner;
    private String admin, student, endpoint;
    private Playlist first, second;
    private Episode lesson, hidden, unfinished;
    private final String key = UUID.randomUUID().toString().substring(0, 8);

    @BeforeEach
    void setup() {
        learner = account("learner", Role.ROLE_STUDENT);
        student = "Bearer " + jwt.generateToken(learner);
        admin = "Bearer " + jwt.generateToken(account("teacher", Role.ROLE_ADMIN));
        endpoint = "/api/admin/students/" + learner.getId() + "/courses";
        first = course("First");
        second = course("Second");
        lesson = episodes.save(new Episode(first, 1, "Visible", key + "001", 300));
        hidden = episodes.save(new Episode(second, 1, "Hidden", key + "002", 300));
        unfinished = episodes.save(new Episode(second, 2, "Resume", key + "003", 300));
    }

    private User account(String name, Role role) {
        return users.save(new User(name + key, UUID.randomUUID().toString(), name, role));
    }

    private Playlist course(String title) {
        Playlist course = new Playlist(title, "PL" + title + key, "Test");
        course.setPublished(true);
        return courses.save(course);
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get("/api/student/" + path).header("Authorization", student));
    }

    private ResultActions save(Long... ids) throws Exception {
        return mvc.perform(put(endpoint).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("courseIds", Arrays.asList(ids)))));
    }

    @Test
    void inheritedAccessThenExplicitEmptySelectionAndIsolation() throws Exception {
        read("courses").andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItems(first.getId().intValue(), second.getId().intValue())));
        mvc.perform(get(endpoint).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + second.getId() + ")].episodeCount", contains(2)));
        save().andExpect(status().isOk());
        course("Later");
        read("courses").andExpect(jsonPath("$").isEmpty());
        read("episodes").andExpect(jsonPath("$").isEmpty());
        read("journey").andExpect(jsonPath("$.courses").isEmpty()).andExpect(jsonPath("$.continueEpisode").isEmpty());
        read("courses/" + first.getId()).andExpect(status().isForbidden());
        student = "Bearer " + jwt.generateToken(account("other", Role.ROLE_STUDENT));
        read("courses").andExpect(jsonPath("$[*].id", hasItem(first.getId().intValue())));
    }

    @Test
    void visibilityChangesImmediatelyAndRestoresExistingProgress() throws Exception {
        attempts.save(new QuizAttempt(learner, hidden, WatchMode.ARABIC_SUB, 100.0, true, BigDecimal.ONE));
        rewards.save(new EpisodeRewardClaim(learner, hidden, WatchMode.ARABIC_SUB, BigDecimal.ONE));
        favorites.save(new StudentFavoriteEpisode(learner, hidden));
        banners.save(new StudentBannerNotification(learner.getId(), "QUIZ_READY", hidden.getId(), "Quiz", "Ready"));
        WatchSession session = new WatchSession(learner, unfinished, WatchMode.ARABIC_SUB);
        session.setLastPositionSeconds(72);
        session.setLastHeartbeatAt(LocalDateTime.now());
        watches.save(session);

        save(first.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + first.getId() + ")].assigned", contains(true)));
        read("courses").andExpect(jsonPath("$[*].id", contains(first.getId().intValue())));
        read("episodes").andExpect(jsonPath("$[*].id", contains(lesson.getId().intValue())));
        read("notifications/config").andExpect(jsonPath("$.banners").isEmpty());
        read("courses/" + first.getId()).andExpect(status().isOk());
        read("journey").andExpect(jsonPath("$.courses", hasSize(1)))
                .andExpect(jsonPath("$.continueEpisode.episodeId").value(lesson.getId()))
                .andExpect(jsonPath("$.totalPassed").value(0)).andExpect(jsonPath("$.streakDays").value(0))
                .andExpect(jsonPath("$.weeklyPassedCount").value(0)).andExpect(jsonPath("$.favorites").isEmpty())
                .andExpect(jsonPath("$.passedTimeline").isEmpty());
        read("earnings").andExpect(jsonPath("$.totalEpisodesCount").value(1))
                .andExpect(jsonPath("$.passedEpisodesCount").value(0)).andExpect(jsonPath("$.totalEarned").value(1.0));

        save(second.getId()).andExpect(status().isOk());
        read("courses/" + first.getId()).andExpect(status().isForbidden());
        read("courses/" + second.getId()).andExpect(status().isOk());
        read("notifications/config").andExpect(jsonPath("$.banners", hasSize(1)));
        read("journey").andExpect(jsonPath("$.totalPassed").value(1))
                .andExpect(jsonPath("$.continueEpisode.resumeSeconds").value(72))
                .andExpect(jsonPath("$.weeklyPassedCount").value(1)).andExpect(jsonPath("$.streakDays").value(1))
                .andExpect(jsonPath("$.favorites", hasSize(1)));
        assertThat(attempts.existsByStudentIdAndEpisodeIdAndPassedTrue(learner.getId(), hidden.getId())).isTrue();
        assertThat(watches.findByStudentIdAndEpisodeId(learner.getId(), unfinished.getId())
                .orElseThrow().getLastPositionSeconds()).isEqualTo(72);
    }

    @Test
    void directLinksAndPreviouslyIssuedQuizSessionsAreDenied() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        QuizAttemptSession session = sessions.save(new QuizAttemptSession(learner, hidden, List.of(1L), now, now.plusHours(1)));
        save(first.getId()).andExpect(status().isOk());
        String episode = "episodes/" + hidden.getId();
        for (String path : List.of("courses/" + second.getId(), "episodes?courseId=" + second.getId(),
                "quizzes/" + hidden.getId() + "?betaUnlock=true", episode + "/captions", episode + "/open-question",
                episode + "/recap", episode + "/notes", episode + "/completion-mode", episode + "/vocab-guide")) {
            read(path).andExpect(status().isForbidden());
        }
        for (String action : List.of("heartbeat", "reset-position", "reset-session", "favorite",
                "open-answer", "reflection-only", "captions/request")) {
            mvc.perform(post("/api/student/" + episode + "/" + action).header("Authorization", student)
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/student/quizzes/submit").header("Authorization", student)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("sessionId", session.getId(), "answers", Map.of()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyAdministratorsCanReadOrReplaceAssignments() throws Exception {
        mvc.perform(get(endpoint).header("Authorization", student)).andExpect(status().isForbidden());
        mvc.perform(put(endpoint).header("Authorization", student).contentType(MediaType.APPLICATION_JSON)
                .content("{\"courseIds\":[]}")).andExpect(status().isForbidden());
        save(first.getId()).andExpect(status().isOk());
        save(Long.MAX_VALUE).andExpect(status().isBadRequest());
        read("courses").andExpect(jsonPath("$[*].id", contains(first.getId().intValue())));
    }
}
