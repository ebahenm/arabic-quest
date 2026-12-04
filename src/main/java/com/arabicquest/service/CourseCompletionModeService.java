// Handles flexible course completion modes (WATCH_ONLY auto-completion & REFLECTION_ONLY without MCQs) with idempotent reward awarding.
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
public class CourseCompletionModeService {

    private final PlaylistRepository playlistRepo;
    private final EpisodeRepository episodeRepo;
    private final QuizAttemptRepository attemptRepo;
    private final EpisodeRewardClaimRepository rewardClaimRepo;
    private final PlaylistBonusClaimRepository bonusClaimRepo;
    private final OpenQuestionRepository openQuestionRepo;
    private final OpenAnswerSubmissionRepository openAnswerRepo;
    private final WatchProgressService watchProgressService;

    public CourseCompletionModeService(
            PlaylistRepository playlistRepo, EpisodeRepository episodeRepo,
            QuizAttemptRepository attemptRepo, EpisodeRewardClaimRepository rewardClaimRepo,
            PlaylistBonusClaimRepository bonusClaimRepo, OpenQuestionRepository openQuestionRepo,
            OpenAnswerSubmissionRepository openAnswerRepo,
            @org.springframework.context.annotation.Lazy WatchProgressService watchProgressService) {
        this.playlistRepo = playlistRepo;
        this.episodeRepo = episodeRepo;
        this.attemptRepo = attemptRepo;
        this.rewardClaimRepo = rewardClaimRepo;
        this.bonusClaimRepo = bonusClaimRepo;
        this.openQuestionRepo = openQuestionRepo;
        this.openAnswerRepo = openAnswerRepo;
        this.watchProgressService = watchProgressService;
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
        return Map.of("courseId", course.getId(), "completionMode", course.getCompletionMode().name(), "saved", true);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getCourseCompletionMode(Long courseId) {
        Playlist course = playlistRepo.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("Course not found"));
        return Map.of("courseId", course.getId(), "completionMode", resolveMode(course).name());
    }

    @Transactional
    public Map<String, Object> handleWatchTargetReached(User student, Episode episode) {
        if (student == null || episode == null) return Map.of("autoCompleted", false);
        CourseCompletionMode mode = resolveMode(episode.getPlaylist());
        if (mode != CourseCompletionMode.WATCH_ONLY) {
            return Map.of("autoCompleted", false, "completionMode", mode.name());
        }
        return completeEpisodeIdempotently(student, episode);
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
        String text = rawAnswer == null ? "" : rawAnswer.trim();
        String[] words = text.isEmpty() ? new String[0] : text.split("\\s+");
        if (words.length < 40 || text.length() > 2000) {
            throw new IllegalArgumentException("Written reflection must be at least 40 words (max 2,000 characters).");
        }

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

        OpenAnswerSubmission sub = openAnswerRepo.findByStudentIdAndEpisodeId(student.getId(), episodeId)
                .orElseGet(() -> new OpenAnswerSubmission(student, ep, oq, WatchMode.ARABIC_SUB, text));
        sub.setAnswerText(text);
        sub.setStatus(OpenAnswerStatus.APPROVED);
        openAnswerRepo.save(sub);

        Map<String, Object> completion = completeEpisodeIdempotently(student, ep);
        Map<String, Object> out = new LinkedHashMap<>(completion);
        out.put("submissionId", sub.getId());
        out.put("message", "Reflection saved and episode completed!");
        return out;
    }

    private Map<String, Object> completeEpisodeIdempotently(User student, Episode episode) {
        boolean alreadyPassed = attemptRepo.existsByStudentIdAndEpisodeIdAndPassedTrue(student.getId(), episode.getId());
        boolean alreadyClaimed = rewardClaimRepo.existsByStudentIdAndEpisodeId(student.getId(), episode.getId());
        BigDecimal reward = CourseService.resolveEpisodeReward(episode.getPlaylist());
        BigDecimal awarded = BigDecimal.ZERO;

        if (!alreadyClaimed) {
            rewardClaimRepo.save(new EpisodeRewardClaim(student, episode, WatchMode.ARABIC_SUB, reward));
            awarded = reward;
        }
        if (!alreadyPassed) {
            attemptRepo.save(new QuizAttempt(student, episode, WatchMode.ARABIC_SUB, 100.0, true, awarded));
        }

        boolean bonusAwarded = false;
        Playlist course = episode.getPlaylist();
        if (course != null && !bonusClaimRepo.existsByStudentIdAndPlaylistId(student.getId(), course.getId())) {
            List<Episode> activeEps = episodeRepo.findActiveByPlaylistIdOrderByEpisodeNumberAsc(course.getId());
            long passedInCourse = attemptRepo.countPassedEpisodesByStudentAndPlaylist(student.getId(), course.getId());
            if (!activeEps.isEmpty() && passedInCourse >= activeEps.size()) {
                BigDecimal bonus = CourseService.resolveCompletionBonus(course);
                bonusClaimRepo.save(new PlaylistBonusClaim(student, course, bonus));
                bonusAwarded = true;
            }
        }
        return Map.of("autoCompleted", true, "passed", true, "rewardAmount", awarded, "courseBonusAwarded", bonusAwarded);
    }
}
