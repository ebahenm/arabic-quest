// Manages persisted background English caption translation jobs, single active job per episode, course next-N enqueue, and restart recovery.
package com.arabicquest.service;

import com.arabicquest.model.CaptionTranslationJob;
import com.arabicquest.model.Episode;
import com.arabicquest.repository.*;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

@Service
public class CaptionTranslationJobService {

    private static final Logger log = LoggerFactory.getLogger(CaptionTranslationJobService.class);
    private static final Set<String> ACTIVE_STATUSES = Set.of("QUEUED", "RUNNING");

    private final CaptionTranslationJobRepository jobRepo;
    private final EpisodeRepository episodeRepo;
    private final EpisodeTranscriptRepository transcriptRepo;
    private final EpisodeCaptionRepository captionRepo;
    private final CaptionTranslationService translationService;
    private final AiUsageGuard aiUsageGuard;
    private final GeminiTextClient geminiTextClient;
    private final TransactionTemplate requiresNewTx;
    private final ExecutorService workerExecutor;
    private final CaptionRetry retry;
    private long lastFinishedNanos;
    private final ConcurrentHashMap<Long, CompletableFuture<CaptionTranslationJob>> futures = new ConcurrentHashMap<>();

    public CaptionTranslationJobService(
            CaptionTranslationJobRepository jobRepo, EpisodeRepository episodeRepo,
            EpisodeTranscriptRepository transcriptRepo, EpisodeCaptionRepository captionRepo,
            CaptionTranslationService translationService, AiUsageGuard aiUsageGuard,
            GeminiTextClient geminiTextClient, TransactionTemplate transactionTemplate, CaptionRetry retry) {
        this.retry = retry;
        this.jobRepo = jobRepo;
        this.episodeRepo = episodeRepo;
        this.transcriptRepo = transcriptRepo;
        this.captionRepo = captionRepo;
        this.translationService = translationService;
        this.aiUsageGuard = aiUsageGuard;
        this.geminiTextClient = geminiTextClient;
        if (transactionTemplate.getTransactionManager() != null) {
            TransactionTemplate tx = new TransactionTemplate(transactionTemplate.getTransactionManager());
            tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = tx;
        } else {
            this.requiresNewTx = transactionTemplate;
        }
        this.workerExecutor = new ThreadPoolExecutor(
                1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(100),
                r -> { Thread t = new Thread(r, "caption-trans-worker-1"); t.setDaemon(true); return t; });
    }

    @PreDestroy
    public void shutdown() {
        workerExecutor.shutdownNow();
    }

    public int recoverStaleRunningJobs() {
        try {
            Integer count = requiresNewTx.execute(st -> {
                List<CaptionTranslationJob> stale = jobRepo.findByStatusIn(ACTIVE_STATUSES);
                LocalDateTime now = LocalDateTime.now();
                for (CaptionTranslationJob job : stale) {
                    job.setStatus("FAILED");
                    job.setStage("FAILED");
                    job.setSanitizedError("Server restarted while caption translation job was active. Run Translate again to retry.");
                    job.setCompletedAt(now);
                    job.setUpdatedAt(now);
                    jobRepo.save(job);
                }
                if (!stale.isEmpty()) log.warn("Marked {} stale caption translation job(s) as FAILED on startup.", stale.size());
                return stale.size();
            });
            return count != null ? count : 0;
        } catch (Exception ex) {
            log.warn("Skipped caption job recovery: {}", ex.getClass().getSimpleName());
            return 0;
        }
    }

    public Map<String, Object> enqueueNextForCourse(Long courseId, int requestedLimit) {
        int limit = Math.max(1, Math.min(25, requestedLimit));
        aiUsageGuard.assertCanCallCaption("gemini");

        List<Episode> eps = episodeRepo.findActiveByPlaylistIdOrderByEpisodeNumberAsc(courseId);
        List<Long> ids = eps.stream().map(Episode::getId).toList();
        Set<Long> hasTranscript = new HashSet<>();
        Set<Long> hasCaptions = new HashSet<>();
        if (!ids.isEmpty()) {
            transcriptRepo.findSummariesByEpisodeIdIn(ids).forEach(s -> hasTranscript.add(s.getEpisodeId()));
            captionRepo.findSummariesByEpisodeIdIn(ids).forEach(s -> hasCaptions.add(s.getEpisodeId()));
        }

        List<Map<String, Object>> queued = new ArrayList<>();
        List<Map<String, Object>> skipped = new ArrayList<>();
        int missing = 0;
        Set<String> failures = new LinkedHashSet<>();
        for (Episode ep : eps) {
            if (queued.size() >= limit) break;
            if (hasCaptions.contains(ep.getId())) {
                skipped.add(Map.of("episodeId", ep.getId(), "title", ep.getTitle(), "reason", "Already has English captions"));
                continue;
            }
            if (!hasTranscript.contains(ep.getId())) {
                missing++;
                skipped.add(Map.of("episodeId", ep.getId(), "title", ep.getTitle(), "reason", "Missing Arabic transcript"));
                continue;
            }
            try {
                CaptionTranslationJob job = enqueueEpisode(ep.getId());
                queued.add(Map.of("jobId", job.getId(), "episodeId", ep.getId(),
                        "episodeNumber", ep.getEpisodeNumber(), "title", ep.getTitle(), "status", job.getStatus()));
            } catch (Exception ex) {
                String reason = Objects.requireNonNullElse(ex.getMessage(), "Could not queue episode");
                failures.add(reason);
                skipped.add(Map.of("episodeId", ep.getId(), "title", ep.getTitle(), "reason", reason));
            }
        }
        String message = "Queued " + queued.size() + " episode(s) for Gemini translation.";
        if (queued.isEmpty()) {
            List<String> reasons = new ArrayList<>();
            if (eps.isEmpty()) reasons.add("no active episodes in this course");
            if (missing > 0) reasons.add(missing + " missing Arabic transcript");
            if (!hasCaptions.isEmpty()) {
                String verb = hasCaptions.size() == 1 ? " already has" : " already have";
                reasons.add(hasCaptions.size() + verb + " English captions — clear them first to re-translate");
            }
            reasons.addAll(failures);
            message = "Queued 0: " + String.join(", ", reasons);
        }
        return Map.of("queuedCount", queued.size(), "queued", queued, "skipped", skipped, "message", message);
    }

    public CaptionTranslationJob enqueueEpisode(Long episodeId) {
        aiUsageGuard.assertCanCallCaption("gemini");
        CaptionTranslationJob created = requiresNewTx.execute(st -> {
            if (captionRepo.existsByEpisodeId(episodeId)) {
                throw new IllegalStateException("Episode already has English captions.");
            }
            if (!transcriptRepo.existsByEpisodeId(episodeId)) {
                throw new IllegalStateException("Episode has no stored Arabic transcript.");
            }
            List<CaptionTranslationJob> active = jobRepo.findByEpisodeIdAndStatusInOrderByCreatedAtDesc(episodeId, ACTIVE_STATUSES);
            if (!active.isEmpty()) {
                throw new GenerationJobService.DuplicateEpisodeJobException(
                        "Caption translation already queued or running for episode " + episodeId, active.get(0).getId());
            }
            Episode ep = episodeRepo.findById(episodeId)
                    .orElseThrow(() -> new IllegalArgumentException("Episode not found"));
            return jobRepo.save(new CaptionTranslationJob(ep));
        });
        CompletableFuture<CaptionTranslationJob> future = CompletableFuture.supplyAsync(
                () -> executePaced(created.getId()), workerExecutor);
        futures.put(created.getId(), future);
        return created;
    }

    public CaptionTranslationJob awaitJob(Long jobId, long timeoutMs) {
        CompletableFuture<CaptionTranslationJob> f = futures.get(jobId);
        if (f != null) {
            try { return f.get(timeoutMs, TimeUnit.MILLISECONDS); } catch (Exception ignored) {}
        }
        return jobRepo.findByIdWithEpisode(jobId).orElseThrow(() -> new IllegalArgumentException("Caption job not found: " + jobId));
    }

    // Only the single caption worker reads or updates the previous finish time.
    private CaptionTranslationJob executePaced(Long jobId) {
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - lastFinishedNanos);
        if (lastFinishedNanos != 0 && elapsed < 1000) retry.pause(1000 - elapsed);
        try {
            return executeJob(jobId);
        } finally {
            lastFinishedNanos = System.nanoTime();
        }
    }

    CaptionTranslationJob executeJob(Long jobId) {
        CaptionTranslationJob running = requiresNewTx.execute(st -> {
            CaptionTranslationJob j = jobRepo.findByIdWithEpisode(jobId).orElseThrow();
            if (!ACTIVE_STATUSES.contains(j.getStatus())) return j;
            LocalDateTime now = LocalDateTime.now();
            j.setStatus("RUNNING");
            j.setStage("TRANSLATING");
            j.setProgress(5);
            j.setStartedAt(now);
            j.setUpdatedAt(now);
            return jobRepo.save(j);
        });
        if (running == null || !"RUNNING".equals(running.getStatus())) return running;
        try {
            var caption = translationService.translateEpisodeFromTranscript(
                    running.getEpisode().getId(),
                    (completedBatches, totalBatches, provider) -> updateProgress(jobId, completedBatches, totalBatches, provider));
            return requiresNewTx.execute(st -> {
                CaptionTranslationJob j = jobRepo.findByIdWithEpisode(jobId).orElseThrow();
                LocalDateTime now = LocalDateTime.now();
                j.setStatus("DONE");
                j.setStage("COMPLETED");
                j.setProgress(100);
                j.setProvider(caption.getSource());
                j.setCueCount(caption.getCueCount());
                j.setCompletedAt(now);
                j.setUpdatedAt(now);
                return jobRepo.save(j);
            });
        } catch (Throwable t) {
            String raw = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            String sanitized = AiErrorSanitizer.sanitizeText(raw, geminiTextClient.getApiKey());
            return requiresNewTx.execute(st -> {
                CaptionTranslationJob j = jobRepo.findByIdWithEpisode(jobId).orElseThrow();
                LocalDateTime now = LocalDateTime.now();
                j.setStatus("FAILED");
                j.setStage("FAILED");
                j.setSanitizedError(sanitized);
                j.setCompletedAt(now);
                j.setUpdatedAt(now);
                return jobRepo.save(j);
            });
        }
    }

    private void updateProgress(Long jobId, int completedBatches, int totalBatches, String provider) {
        requiresNewTx.executeWithoutResult(st -> jobRepo.findById(jobId).ifPresent(j -> {
            j.setCompletedBatches(completedBatches);
            j.setTotalBatches(totalBatches);
            j.setProvider(provider);
            int pct = totalBatches > 0 ? Math.min(95, 5 + (int) Math.round((completedBatches * 90.0) / totalBatches)) : 50;
            j.setProgress(pct);
            j.setUpdatedAt(LocalDateTime.now());
            jobRepo.save(j);
        }));
    }
}
