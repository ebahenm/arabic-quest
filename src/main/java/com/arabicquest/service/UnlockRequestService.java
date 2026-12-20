// Serialize per-student submissions and route approvals through the audited quiz-only unlock.
package com.arabicquest.service;

import com.arabicquest.config.TooManyRequestsException;
import com.arabicquest.dto.WatchStatusResponse;
import com.arabicquest.model.*;
import com.arabicquest.model.UnlockRequest.Status;
import com.arabicquest.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.List;

@Service
@Transactional
public class UnlockRequestService {
    private final UserRepository users;
    private final EpisodeRepository episodes;
    private final UnlockRequestRepository requests;
    private final StudentCourseAccess access;
    private final WatchProgressService watch;
    private final AdminStudentToolsService tools;
    private final NotificationService notifications;

    public UnlockRequestService(UserRepository users, EpisodeRepository episodes, UnlockRequestRepository requests,
            StudentCourseAccess access, WatchProgressService watch, AdminStudentToolsService tools,
            NotificationService notifications) {
        this.users = users;
        this.episodes = episodes;
        this.requests = requests;
        this.access = access;
        this.watch = watch;
        this.tools = tools;
        this.notifications = notifications;
    }

    public record Result(Long id, Status status, WatchStatusResponse watchStatus) {}

    private Episode eligible(User student, long id) {
        if (!student.isEnabled() || student.getRole() != Role.ROLE_STUDENT) {
            throw new SecurityException("Student account required.");
        }
        access.checkResource(student.getUsername(), null, id, null);
        Episode episode = episodes.findByIdWithPlaylist(id)
                .orElseThrow(() -> new IllegalArgumentException("Episode not found."));
        watch.assertEpisodeUnlocked(student, episode, false);
        return episode;
    }

    private Result result(UnlockRequest request, User student, Episode episode) {
        if (request == null) return new Result(null, null, null);
        return new Result(request.id(), request.status(), request.status() == Status.APPROVED
                ? watch.getWatchStatus(student, episode, false) : null);
    }

    @Transactional(readOnly = true)
    public Result status(String username, long episodeId) {
        User student = users.findByUsername(username).orElseThrow();
        Episode episode = eligible(student, episodeId);
        return result(requests.latest(student.getId(), episodeId).orElse(null), student, episode);
    }

    public Result submit(String username, long episodeId) {
        User student = users.findByUsernameForUpdate(username).orElseThrow();
        Episode episode = eligible(student, episodeId);
        long id = student.getId();
        var last = requests.latest(id, episodeId).orElse(null);
        if (last != null && last.status() != Status.DISMISSED) return result(last, student, episode);

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime start = now.toLocalDate().atStartOfDay();
        LocalDateTime end = start.plusDays(1);
        if (requests.count(id, start, end) >= 3) {
            throw new TooManyRequestsException("Daily limit reached. Try again after midnight UTC.",
                    Math.max(1, Duration.between(now, end).getSeconds()));
        }
        var request = requests.create(id, episodeId, now);
        notifications.unlockRequested(id, username, episodeId, episode.getTitle(), request.id());
        return result(request, student, episode);
    }

    @Transactional(readOnly = true)
    public List<UnlockRequestRepository.Pending> pending() { return requests.pending(); }

    public void review(long id, String admin, boolean approve) {
        var request = requests.lock(id);
        if (request.status() != Status.PENDING) throw new IllegalStateException("Request already reviewed.");
        if (approve) {
            User student = users.findById(request.studentId()).orElseThrow();
            eligible(student, request.episodeId());
            tools.unlockEpisodeQuiz(request.studentId(), request.episodeId(), admin,
                    "Approved external YouTube request #" + id);
        }
        requests.finish(id, approve ? Status.APPROVED : Status.DISMISSED);
    }
}
