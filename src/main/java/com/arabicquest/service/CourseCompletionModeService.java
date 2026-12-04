// Handles flexible course completion modes (WATCH_ONLY & REFLECTION_ONLY), delegating to the real reward/notification/validation path with REQUIRES_NEW concurrency safety.
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.*;

@Service
public class CourseCompletionModeService {

    private final PlaylistRepository playlistRepo;
    private final EpisodeRepository episodeRepo;
    private final QuizAttemptRepository attemptRepo;
    private final WatchSessionRepository watchSessionRepo;
    private final OpenQuestionRepository openQuestionRepo;
    private final OpenAnswerSubmissionRepository openAnswerRepo;
    private final WatchProgressService watchProgressService;
    private final OpenAnswerReviewService openAnswerReviewService;
    private final TransactionTemplate requiresNewTx;

    public CourseCompletionModeService(
            PlaylistRepository playlistRepo, EpisodeRepository episodeRepo,
            QuizAttemptRepository attemptRepo, WatchSessionRepository watchSessionRepo,
            OpenQuestionRepository openQuestionRepo, OpenAnswerSubmissionRepository openAnswerRepo,
            @Lazy WatchProgressService watchProgressService,
            @Lazy OpenAnswerReviewService openAnswerReviewService,
            PlatformTransactionManager txManager) {
        this.playlistRepo = playlistRepo;
        this.episodeRepo = episodeRepo;
        this.attemptRepo = attemptRepo;
        this.watchSessionRepo = watchSessionRepo;
        this.openQuestionRepo = openQuestionRepo;
        this.openAnswerRepo = openAnswerRepo;
        this.watchProgressService = watchProgressService;
        this.openAnswerReviewService = openAnswerReviewService;
        this.requiresNewTx = new TransactionTemplate(txManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public static CourseCompletionMode resolveMode(Playlist playlist) {
        return (playlist != null && playlist.getCompletionMode() != null)
                ? playlist.getCompletionMode()
                : CourseCompletionMode.QUIZ_AND_REFLECTION;
    }

    @Transactional
    public Map<String, Object> updateCourseCompletionMode(Long courseId, CourseCompletionMode mode) {
        Playlist course = playlistRepo.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("Course not found"));
        course.setCompletionMode(mode != null ? mode : CourseCompletionMode.QUIZ_AND_REFLECTION);
        playlistRepo.save(course);
        // Never retroactively awards episodes already watched to target
        return Map.of(
                "courseId", course.getId(),
                "completionMode", course.getCompletionMode().name(),
                "studentsWithProgress", countStudentsWithProgressInCourse(course.getId()),
                "saved", true);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getCourseCompletionMode(Long courseId) {
        Playlist course = playlistRepo.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("Course not found"));
        return Map.of(
                "courseId", course.getId(),
                "completionMode", resolveMode(course).name(),
                "studentsWithProgress", countStudentsWithProgressInCourse(course.getId()));
    }

    public Map<String, Object> handleWatchTargetReached(User student, Episode episode, boolean verifiedWatchMet, boolean adminUnlockedOnly) {
        if (student == null || episode == null) return Map.of("autoCompleted", false);
        CourseCompletionMode mode = resolveMode(episode.getPlaylist());
        if (mode != CourseCompletionMode.WATCH_ONLY) {
            return Map.of("autoCompleted", false, "completionMode", mode.name());
        }
        // Admin unlock must NEVER create a reward; require real verified watch credit
        if (!verifiedWatchMet || adminUnlockedOnly) {
            return Map.of("autoCompleted", false, "reason", "Verified watch credit required");
        }
        return completeInIsolatedTx(student, episode);
    }

    public Map<String, Object> handleWatchTargetReached(User student, Episode episode) {
        if (student == null || episode == null) return Map.of("autoCompleted", false);
        int req = watchProgressService.computeRequiredWatchSeconds(episode);
        Optional<WatchSession> ws = watchSessionRepo.findByStudentIdAndEpisodeId(student.getId(), episode.getId());
        boolean verifiedMet = req <= 0 || (ws.isPresent() && ws.get().getVerifiedWatchSeconds() >= req);
        boolean adminOnly = ws.isPresent() && ws.get().isAdminUnlocked() && !verifiedMet;
        return handleWatchTargetReached(student, episode, verifiedMet, adminOnly);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getStudentEpisodeCompletionState(User student, Long episodeId) {
        Episode ep = episodeRepo.findByIdWithPlaylist(episodeId)
                .orElseThrow(() -> new IllegalArgumentException("Episode not found"));
        CourseCompletionMode mode = resolveMode(ep.getPlaylist());
        boolean passed = attemptRepo.existsByStudentIdAndEpisodeIdAndPassedTrue(student.getId(), episodeId);
        boolean watchUnlocked = passed || watchProgressService.isQuizUnlockedForSubmission(student.getId(), ep);
        String prompt = null;
        if (mode == CourseCompletionMode.REFLECTION_ONLY) {
            prompt = openQuestionRepo.findByEpisodeIdAndStatusAndActiveTrueOrderByIdAsc(episodeId, QuestionStatus.APPROVED)
                    .stream().findFirst().map(OpenQuestion::getPromptText)
                    .orElse("In at least 40 words, summarize the main lesson you learned from this episode and why it matters.");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("episodeId", ep.getId());
        out.put("courseId", ep.getPlaylist() != null ? ep.getPlaylist().getId() : null);
        out.put("completionMode", mode.name());
        out.put("watchUnlocked", watchUnlocked);
        out.put("passed", passed);
        out.put("reflectionPrompt", prompt);
        return out;
    }

    @Transactional
    public Map<String, Object> submitReflectionOnly(User student, Long episodeId, String rawAnswer) {
        Episode ep = episodeRepo.findByIdWithPlaylist(episodeId)
                .orElseThrow(() -> new IllegalArgumentException("Episode not found"));
        if (resolveMode(ep.getPlaylist()) != CourseCompletionMode.REFLECTION_ONLY) {
            throw new IllegalArgumentException("This course does not use Reflection-Only completion mode.");
        }
        if (!watchProgressService.isQuizUnlockedForSubmission(student.getId(), ep)) {
            throw new IllegalStateException("Please finish watching the required portion of the episode first.");
        }
        String trimmed = rawAnswer == null ? "" : rawAnswer.trim();
        openAnswerReviewService.validateWrittenAnswer(trimmed, episodeId, student.getId());

        OpenQuestion oq = openQuestionRepo.findByEpisodeIdAndStatusAndActiveTrueOrderByIdAsc(episodeId, QuestionStatus.APPROVED)
                .stream().findFirst().orElseGet(() -> {
                    OpenQuestion created = new OpenQuestion();
                    created.setEpisode(ep);
                    created.setPromptText("In at least 40 words, summarize the main lesson you learned from this episode and why it matters.");
                    created.setStatus(QuestionStatus.APPROVED);
                    created.setActive(true);
                    created.setSource("SYSTEM");
                    return openQuestionRepo.save(created);
                });
        openAnswerReviewService.validateAnswerNotCopyingPrompt(trimmed, oq.getPromptText());

        WatchMode effectiveMode = watchProgressService.resolveEffectiveWatchMode(student.getId(), episodeId, WatchMode.ARABIC_SUB);
        OpenAnswerSubmission sub = openAnswerRepo.findByStudentIdAndEpisodeId(student.getId(), episodeId)
                .orElseGet(() -> new OpenAnswerSubmission(student, ep, oq, effectiveMode, trimmed));
        sub.setAnswerText(trimmed);
        sub.setStatus(OpenAnswerStatus.APPROVED);
        sub.setReadByAdmin(false);
        openAnswerRepo.save(sub);

        Map<String, Object> completion = completeEpisodeInCurrentTx(student, ep, effectiveMode);
        Map<String, Object> out = new LinkedHashMap<>(completion);
        out.put("submissionId", sub.getId());
        out.put("message", "Reflection saved and episode completed!");
        return out;
    }

    @Transactional
    public Map<String, Object> resetSavedPlaybackPosition(User student, Long episodeId) {
        watchSessionRepo.findByStudentIdAndEpisodeId(student.getId(), episodeId).ifPresent(ws -> {
            ws.setLastPositionSeconds(0);
            watchSessionRepo.save(ws);
        });
        return Map.of("episodeId", episodeId, "lastPositionSeconds", 0, "reset", true);
    }

    private Map<String, Object> completeInIsolatedTx(User student, Episode episode) {
        try {
            WatchMode effectiveMode = watchProgressService.resolveEffectiveWatchMode(student.getId(), episode.getId(), WatchMode.ARABIC_SUB);
            Map<String, Object> res = requiresNewTx.execute(status -> completeEpisodeInCurrentTx(student, episode, effectiveMode));
            return res != null ? res : Map.of("autoCompleted", true, "passed", true, "rewardAmount", BigDecimal.ZERO, "courseBonusAwarded", false);
        } catch (DataIntegrityViolationException ex) {
            return Map.of("autoCompleted", true, "passed", true, "rewardAmount", BigDecimal.ZERO, "courseBonusAwarded", false);
        }
    }

    private Map<String, Object> completeEpisodeInCurrentTx(User student, Episode episode, WatchMode effectiveMode) {
        boolean alreadyPassed = attemptRepo.existsByStudentIdAndEpisodeIdAndPassedTrue(student.getId(), episode.getId());
        if (!alreadyPassed) {
            attemptRepo.saveAndFlush(new QuizAttempt(student, episode, effectiveMode, 100.0, true, BigDecimal.ZERO));
        }
        Map<String, Object> award = openAnswerReviewService.awardEpisodeCompletionIdempotently(student, episode, effectiveMode);
        return Map.of(
                "autoCompleted", true,
                "passed", true,
                "rewardAmount", award.getOrDefault("rewardAmount", BigDecimal.ZERO),
                "courseBonusAwarded", award.getOrDefault("bonusAwarded", false));
    }

    private long countStudentsWithProgressInCourse(Long courseId) {
        List<Episode> eps = episodeRepo.findActiveByPlaylistIdOrderByEpisodeNumberAsc(courseId);
        if (eps.isEmpty()) return 0L;
        Set<Long> epIds = new HashSet<>();
        for (Episode ep : eps) epIds.add(ep.getId());
        Set<Long> studentIds = new HashSet<>();
        for (WatchSession ws : watchSessionRepo.findAll()) {
            if (ws.getEpisode() != null && epIds.contains(ws.getEpisode().getId()) && ws.getStudent() != null) {
                studentIds.add(ws.getStudent().getId());
            }
        }
        return studentIds.size();
    }
}
