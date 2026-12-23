// Handles Next-5 episode quiz queue, live generation board, and unified Review Inbox (drafts + written answers + Approve All Safe).
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class AdminReviewQueueService {

    private final EpisodeRepository episodeRepo;
    private final EpisodeTranscriptRepository transcriptRepo;
    private final GenerationJobRepository jobRepo;
    private final QuestionRepository questionRepo;
    private final OpenQuestionRepository openQuestionRepo;
    private final OpenAnswerSubmissionRepository openAnswerRepo;
    private final AutoQuizGenerationService autoQuizService;
    private final GenerationJobService generationJobService;

    public AdminReviewQueueService(
            EpisodeRepository episodeRepo, EpisodeTranscriptRepository transcriptRepo,
            GenerationJobRepository jobRepo, QuestionRepository questionRepo,
            OpenQuestionRepository openQuestionRepo, OpenAnswerSubmissionRepository openAnswerRepo,
            AutoQuizGenerationService autoQuizService, GenerationJobService generationJobService) {
        this.episodeRepo = episodeRepo;
        this.transcriptRepo = transcriptRepo;
        this.jobRepo = jobRepo;
        this.questionRepo = questionRepo;
        this.openQuestionRepo = openQuestionRepo;
        this.openAnswerRepo = openAnswerRepo;
        this.autoQuizService = autoQuizService;
        this.generationJobService = generationJobService;
    }

    @Transactional
    public Map<String, Object> enqueueNextFiveEpisodes(Long courseId, String writerModel) {
        List<Episode> candidates = courseId != null
                ? episodeRepo.findActiveByPlaylistIdOrderByEpisodeNumberAsc(courseId)
                : episodeRepo.findAllNonArchivedOrderByCourseAndSortOrderAsc();
        List<Map<String, Object>> queued = new ArrayList<>();
        List<Map<String, Object>> skipped = new ArrayList<>();
        for (Episode ep : candidates) {
            if (queued.size() >= 5) break;
            if (autoQuizService.isEpisodeBankReady(ep.getId())) continue;
            Optional<EpisodeTranscriptSummaryProjection> tr = transcriptRepo.findSummaryByEpisodeId(ep.getId());
            boolean usable = tr.isPresent() && ("PASS".equalsIgnoreCase(tr.get().getQualityStatus())
                    || "WARN".equalsIgnoreCase(tr.get().getQualityStatus())
                    || Boolean.TRUE.equals(tr.get().getUseAnyway()));
            if (!usable) {
                skipped.add(Map.of("episodeId", ep.getId(), "title", ep.getTitle(), "reason", "Missing usable transcript"));
                continue;
            }
            try {
                GenerationJob job = generationJobService.enqueueJob(ep.getId(), writerModel, null, false);
                queued.add(Map.of("jobId", job.getId(), "episodeId", ep.getId(),
                        "episodeNumber", ep.getEpisodeNumber(), "title", ep.getTitle(), "status", job.getStatus()));
            } catch (GenerationJobService.DuplicateEpisodeJobException ex) {
                skipped.add(Map.of("episodeId", ep.getId(), "title", ep.getTitle(), "reason", "Already generating"));
            } catch (Exception ex) {
                skipped.add(Map.of("episodeId", ep.getId(), "title", ep.getTitle(), "reason", "Could not start job"));
            }
        }
        return Map.of("queuedCount", queued.size(), "queued", queued, "skipped", skipped);
    }

    @Transactional
    public int clearFinished() {
        return jobRepo.hideFinished();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getGenerationBoard() {
        int active = Math.toIntExact(jobRepo.countByStatusIn(List.of("QUEUED", "RUNNING")));
        var jobs = jobRepo.findRecentBoard(PageRequest.of(0, active + 25));
        if (jobs.isEmpty()) return List.of();
        var counts = new HashMap<Long, Long>();
        var written = new HashMap<Long, Long>();
        for (var row : questionRepo.countActiveByStatusGroupedByEpisode(QuestionStatus.APPROVED)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        for (var row : openQuestionRepo.countActiveByStatusGroupedByEpisode(QuestionStatus.APPROVED)) {
            written.put((Long) row[0], (Long) row[1]);
        }
        return jobs.stream().map(row -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("jobId", row.getId());
            m.put("episodeId", row.getEpisodeId());
            m.put("courseId", row.getCourseId());
            m.put("episodeNumber", row.getEpisodeNumber());
            m.put("episodeTitle", row.getEpisodeTitle());
            m.put("status", row.getStatus() != null ? row.getStatus() : "QUEUED");
            var readiness = new QuizReadiness(counts.getOrDefault(row.getEpisodeId(), 0L),
                    written.getOrDefault(row.getEpisodeId(), 0L));
            m.put("readinessLabel", readiness.label());
            m.put("stage", "DONE".equals(row.getStatus())
                    ? (readiness.ready() ? "COMPLETED" : "NEEDS_REVIEW") : row.getStage());
            m.put("stageLabel", toPlainStageLabel(row.getStatus(), row.getStage()));
            m.put("progress", row.getProgress());
            m.put("errorMessage", row.getSanitizedError());
            var lastUpdate = row.getUpdatedAt() == null ? row.getCreatedAt() : row.getUpdatedAt();
            m.put("stalled", ("QUEUED".equals(row.getStatus()) || "RUNNING".equals(row.getStatus()))
                    && lastUpdate != null && lastUpdate.isBefore(java.time.LocalDateTime.now().minusMinutes(5)));
            m.put("createdAt", row.getCreatedAt() != null ? row.getCreatedAt().toString() : null);
            return m;
        }).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getReviewInbox() {
        List<Question> draftMcqs = questionRepo.findByStatusWithEpisode(QuestionStatus.DRAFT, PageRequest.of(0, 60));
        List<OpenQuestion> draftOpens = openQuestionRepo.findByStatusWithEpisode(QuestionStatus.DRAFT, PageRequest.of(0, 30));
        List<OpenAnswerSubmission> unreadAnswers = openAnswerRepo.findUnreadWithDetailsOrderBySubmittedAtAsc(PageRequest.of(0, 30));
        int safeCount = 0;
        List<Map<String, Object>> mcqItems = new ArrayList<>();
        for (Question q : draftMcqs) {
            boolean safe = !q.isSingleModel() && q.getEvidenceTimestamp() != null && q.getReportCount() == 0;
            if (safe) safeCount++;
            Episode ep = q.getQuiz() != null ? q.getQuiz().getEpisode() : null;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", q.getId());
            m.put("kind", "MCQ");
            m.put("episodeId", ep != null ? ep.getId() : null);
            m.put("episodeTitle", ep != null ? "Ep " + ep.getEpisodeNumber() + " — " + ep.getTitle() : "");
            m.put("questionText", q.getQuestionText());
            m.put("evidenceTimestamp", q.getEvidenceTimestamp());
            m.put("singleModel", q.isSingleModel());
            m.put("safeToApprove", safe);
            mcqItems.add(m);
        }
        List<Map<String, Object>> openItems = new ArrayList<>();
        for (OpenQuestion oq : draftOpens) {
            boolean safe = !oq.isSingleModel() && oq.getEvidenceTimestamp() != null;
            if (safe) safeCount++;
            Episode ep = oq.getEpisode();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", oq.getId());
            m.put("kind", "OPEN_QUESTION");
            m.put("episodeId", ep != null ? ep.getId() : null);
            m.put("episodeTitle", ep != null ? "Ep " + ep.getEpisodeNumber() + " — " + ep.getTitle() : "");
            m.put("promptText", oq.getPromptText());
            m.put("evidenceTimestamp", oq.getEvidenceTimestamp());
            m.put("singleModel", oq.isSingleModel());
            m.put("safeToApprove", safe);
            openItems.add(m);
        }
        List<Map<String, Object>> answerItems = unreadAnswers.stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("kind", "WRITTEN_ANSWER");
            m.put("studentName", a.getStudent() != null ? a.getStudent().getFullName() : "Student");
            m.put("episodeTitle", a.getEpisode() != null ? "Ep " + a.getEpisode().getEpisodeNumber() + " — " + a.getEpisode().getTitle() : "");
            m.put("answerText", a.getAnswerText());
            m.put("submittedAt", a.getSubmittedAt() != null ? a.getSubmittedAt().toString() : null);
            return m;
        }).toList();
        return Map.of("draftMcqs", mcqItems, "draftOpenQuestions", openItems,
                "unreadWrittenAnswers", answerItems, "safeDraftCount", safeCount);
    }

    @Transactional
    public Map<String, Object> approveAllSafeItems() {
        List<Long> approvedMcqIds = new ArrayList<>();
        for (Question q : questionRepo.findByStatusWithEpisode(QuestionStatus.DRAFT, PageRequest.of(0, 200))) {
            if (!q.isSingleModel() && q.getEvidenceTimestamp() != null && q.getReportCount() == 0) {
                q.setStatus(QuestionStatus.APPROVED);
                q.setActive(true);
                questionRepo.save(q);
                approvedMcqIds.add(q.getId());
            }
        }
        List<Long> approvedOpenIds = new ArrayList<>();
        for (OpenQuestion oq : openQuestionRepo.findByStatusWithEpisode(QuestionStatus.DRAFT, PageRequest.of(0, 100))) {
            if (!oq.isSingleModel() && oq.getEvidenceTimestamp() != null) {
                oq.setStatus(QuestionStatus.APPROVED);
                oq.setActive(true);
                openQuestionRepo.save(oq);
                approvedOpenIds.add(oq.getId());
            }
        }
        return Map.of("approvedMcqIds", approvedMcqIds, "approvedOpenIds", approvedOpenIds,
                "approvedTotal", approvedMcqIds.size() + approvedOpenIds.size());
    }

    public static String toPlainStageLabel(String status, String stage) {
        if ("DONE".equalsIgnoreCase(status) || "SUCCEEDED".equalsIgnoreCase(status)) return "Ready";
        if ("FAILED".equalsIgnoreCase(status)) return "CANCELLED".equalsIgnoreCase(stage) ? "Cancelled" : "Failed";
        if (stage == null) return "Starting...";
        String s = stage.toUpperCase(Locale.ROOT);
        if (s.contains("PASS_1") || s.contains("GENERAT")) return "Writing questions...";
        if (s.contains("PASS_2") || s.contains("VERIF")) return "Verifying...";
        if (s.contains("PASS_3") || s.contains("BLIND")) return "Final quality check...";
        if (s.contains("FETCH") || s.contains("TRANSCRIPT")) return "Reading transcript...";
        if (s.contains("SAV")) return "Saving quiz...";
        return "QUEUED".equals(s) ? "Waiting in queue..." : "Working...";
    }
}
