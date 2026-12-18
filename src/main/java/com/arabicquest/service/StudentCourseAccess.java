// Enforce enrollment on student resources and limit progress without changing earnings.
package com.arabicquest.service;

import com.arabicquest.dto.*;
import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class StudentCourseAccess {
    private final StudentCourseEnrollmentRepository enrollments;
    private final CourseService courses;
    private final EpisodeRepository episodes;
    private final EpisodeRewardClaimRepository claims;

    public StudentCourseAccess(StudentCourseEnrollmentRepository enrollments, CourseService courses,
                               EpisodeRepository episodes, EpisodeRewardClaimRepository claims) {
        this.enrollments = enrollments;
        this.courses = courses;
        this.episodes = episodes;
        this.claims = claims;
    }

    public List<CourseCatalogItemResponse> catalog(String username) {
        Set<Long> visible = enrollments.visibleCourseIds(username);
        return courses.getPublishedCourseCatalog(username).stream()
                .filter(course -> visible.contains(course.id())).toList();
    }

    public List<EpisodeStudentResponse> listEpisodes(String username, Long courseId, boolean beta) {
        if (enrollments.restrictedStudent(username).isEmpty()) {
            return courses.getStudentEpisodes(username, courseId, beta);
        }
        Set<Long> visible = enrollments.visibleCourseIds(username);
        if (courseId != null && !visible.contains(courseId)) throw denied();
        if (visible.isEmpty()) return List.of();
        return courses.getStudentEpisodes(username, courseId, beta).stream()
                .filter(ep -> visible.contains(ep.playlistId())).toList();
    }

    public void checkResource(String username, Long courseId, Long episodeId, Long questionId) {
        if (questionId != null) episodeId = enrollments.episodeForQuestion(questionId).orElseThrow(this::denied);
        if (episodeId != null && enrollments.episodeExcluded(username, null, episodeId)) throw denied();
        if (courseId != null && enrollments.restrictedStudent(username).isPresent()
                && !enrollments.visibleCourseIds(username).contains(courseId)) throw denied();
    }

    public void checkSubmission(String username, QuizSubmissionRequest submission) {
        if (enrollments.restrictedStudent(username).isEmpty()) return;
        // Never rely on the optional client episode ID to authorize a pre-existing session.
        Long episodeId = enrollments.episodeForSession(submission.getSessionId()).orElseThrow(this::denied);
        checkResource(username, null, episodeId, null);
    }

    public void filterProgress(String username, EarningsSummaryResponse summary) {
        Optional<Long> studentId = enrollments.restrictedStudent(username);
        if (studentId.isEmpty()) return;
        long total = 0, passed = 0;
        for (Long course : enrollments.visibleCourseIds(username)) {
            total += episodes.countActiveByPlaylistId(course);
            passed += claims.countClaimedActiveEpisodesByStudentAndPlaylist(studentId.get(), course);
        }
        summary.setTotalEpisodesCount(total);
        summary.setPassedEpisodesCount(passed);
    }

    private SecurityException denied() {
        return new SecurityException("Course is not available.");
    }
}
