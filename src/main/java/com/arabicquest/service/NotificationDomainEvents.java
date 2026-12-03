// Lightweight decoupled event records published to trigger async admin and student notifications without blocking transactions.
package com.arabicquest.service;

import java.util.Map;

public final class NotificationDomainEvents {

    private NotificationDomainEvents() {}

    public static final String EPISODE_PASSED = "EPISODE_PASSED";
    public static final String WRITTEN_ANSWER_SUBMITTED = "WRITTEN_ANSWER_SUBMITTED";
    public static final String COURSE_COMPLETED = "COURSE_COMPLETED";
    public static final String STUDENT_INACTIVE = "STUDENT_INACTIVE";
    public static final String GENERATION_JOB_FAILED = "GENERATION_JOB_FAILED";
    public static final String SYSTEM_HEALTH_ALERT = "SYSTEM_HEALTH_ALERT";
    public static final String TEST_NOTIFICATION = "TEST_NOTIFICATION";

    public static final String NEXT_EPISODE_UNLOCKED = "NEXT_EPISODE_UNLOCKED";
    public static final String QUIZ_READY = "QUIZ_READY";
    public static final String PAYMENT_RECEIVED = "PAYMENT_RECEIVED";
    public static final String DAILY_REMINDER = "DAILY_REMINDER";

    public record AdminTriggerEvent(
            String eventType,
            Long studentId,
            String studentUsername,
            Long episodeId,
            String episodeTitle,
            String summaryText,
            Map<String, Object> payload,
            boolean dedupPerStudentEpisode
    ) {}

    public record StudentTriggerEvent(
            Long studentId,
            String eventType,
            Long episodeId,
            String title,
            String body,
            boolean dedupPerEpisode
    ) {}

    public static void publishPassAndReflectionEventsSafely(
            org.springframework.context.ApplicationEventPublisher publisher,
            com.arabicquest.model.User student,
            com.arabicquest.model.Episode episode,
            java.math.BigDecimal episodeRate,
            java.math.BigDecimal newEarned,
            boolean rewardCreated,
            boolean bonusAwarded,
            java.math.BigDecimal bonusAmount) {
        if (publisher == null) return;
        try {
            publisher.publishEvent(new AdminTriggerEvent(
                    WRITTEN_ANSWER_SUBMITTED,
                    student.getId(), student.getUsername(), episode.getId(), episode.getTitle(),
                    "Student '" + student.getUsername() + "' submitted a written reflection for Ep. " + episode.getEpisodeNumber() + " (" + episode.getTitle() + ").",
                    Map.of("studentUsername", student.getUsername(), "episodeNumber", episode.getEpisodeNumber()), false));
            if (rewardCreated) {
                publisher.publishEvent(new AdminTriggerEvent(
                        EPISODE_PASSED,
                        student.getId(), student.getUsername(), episode.getId(), episode.getTitle(),
                        "Student '" + student.getUsername() + "' passed Ep. " + episode.getEpisodeNumber() + " (+$" + episodeRate + ", Earned: $" + newEarned + ").",
                        Map.of("studentUsername", student.getUsername(), "episodeId", episode.getId(), "reward", episodeRate, "newBalance", newEarned), true));
                publisher.publishEvent(new StudentTriggerEvent(
                        student.getId(), NEXT_EPISODE_UNLOCKED, episode.getId(),
                        "Next episode unlocked!",
                        "Congratulations on passing Episode " + episode.getEpisodeNumber() + "! Your next episode is ready.", true));
            }
            if (bonusAwarded && episode.getPlaylist() != null) {
                publisher.publishEvent(new AdminTriggerEvent(
                        COURSE_COMPLETED,
                        student.getId(), student.getUsername(), episode.getId(), episode.getPlaylist().getTitle(),
                        "Student '" + student.getUsername() + "' completed course '" + episode.getPlaylist().getTitle() + "' (+$" + bonusAmount + " bonus)!",
                        Map.of("studentUsername", student.getUsername(), "courseTitle", episode.getPlaylist().getTitle(), "bonus", bonusAmount), true));
            }
        } catch (Exception ignored) {}
    }
}
