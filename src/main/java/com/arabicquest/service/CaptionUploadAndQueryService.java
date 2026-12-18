// Handles English caption file upload, projection-only admin status/jobs/requests views, glossary CRUD, and student windowed reads.
package com.arabicquest.service;

import com.arabicquest.config.TooManyRequestsException;
import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.CaptionSanitizerSupport.CaptionCueDto;
import com.arabicquest.service.CaptionSanitizerSupport.MatchResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
public class CaptionUploadAndQueryService {

    public static final int MAX_BULK_FILES = 100;
    public static final int MAX_STUDENT_REQUESTS_PER_DAY = 3;

    private final EpisodeRepository episodeRepo;
    private final EpisodeTranscriptRepository transcriptRepo;
    private final EpisodeCaptionRepository captionRepo;
    private final TranslationGlossaryRepository glossaryRepo;
    private final CaptionRequestRepository requestRepo;
    private final CaptionTranslationJobRepository jobRepo;
    private final TranscriptParserService parserService;
    private final ObjectMapper objectMapper;

    public record RawFileInput(String clientName, byte[] bytes, Long itemEpisodeId) {}

    public CaptionUploadAndQueryService(
            EpisodeRepository episodeRepo, EpisodeTranscriptRepository transcriptRepo,
            EpisodeCaptionRepository captionRepo, TranslationGlossaryRepository glossaryRepo,
            CaptionRequestRepository requestRepo, CaptionTranslationJobRepository jobRepo,
            TranscriptParserService parserService, ObjectMapper objectMapper) {
        this.episodeRepo = episodeRepo;
        this.transcriptRepo = transcriptRepo;
        this.captionRepo = captionRepo;
        this.glossaryRepo = glossaryRepo;
        this.requestRepo = requestRepo;
        this.jobRepo = jobRepo;
        this.parserService = parserService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public int clearEpisode(Long id) { return captionRepo.clearEpisode(id); }

    @Transactional
    public int clearCourse(Long id) { return captionRepo.clearCourse(id); }

    @Transactional
    public Map<String, Object> processUpload(List<RawFileInput> inputs, Long playlistId, Long explicitEpisodeId, boolean confirmSave) {
        List<Episode> candidates = (playlistId != null)
                ? episodeRepo.findNonArchivedByPlaylistIdOrderBySortOrderAsc(playlistId)
                : episodeRepo.findAllNonArchivedOrderByCourseAndSortOrderAsc();
        List<Map<String, Object>> items = new ArrayList<>();
        int matched = 0, saved = 0, rejected = 0;

        for (RawFileInput input : inputs) {
            String safeLabel = CaptionSanitizerSupport.sanitizeFileLabel(input.clientName());
            String lower = safeLabel.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".srt") && !lower.endsWith(".vtt")) {
                rejected++;
                items.add(rejectedRow(safeLabel, "REJECTED_EXTENSION", "Only .srt and .vtt files are allowed."));
                continue;
            }
            if (lower.endsWith(".ar.srt") || lower.endsWith(".ar.vtt")) {
                rejected++;
                items.add(rejectedRow(safeLabel, "REJECTED_ARABIC", CaptionSanitizerSupport.ARABIC_WARNING));
                continue;
            }
            String utf8;
            try {
                utf8 = parserService.decodeStrictUtf8(input.bytes());
            } catch (IllegalArgumentException ex) {
                rejected++;
                items.add(rejectedRow(safeLabel, "REJECTED_INVALID_FILE", ex.getMessage()));
                continue;
            }
            TranscriptParserService.ParsedTranscript parsed;
            try {
                parsed = parserService.parseSrtOrVtt(utf8);
            } catch (IllegalArgumentException ex) {
                rejected++;
                items.add(rejectedRow(safeLabel, "REJECTED_PARSE_ERROR", ex.getMessage()));
                continue;
            }
            if (CaptionSanitizerSupport.mostlyArabic(parsed.plainText())) {
                rejected++;
                items.add(rejectedRow(safeLabel, "REJECTED_ARABIC", CaptionSanitizerSupport.ARABIC_WARNING));
                continue;
            }
            Long targetEpId = input.itemEpisodeId() != null ? input.itemEpisodeId() : (inputs.size() == 1 ? explicitEpisodeId : null);
            MatchResult match = CaptionSanitizerSupport.matchEpisode(safeLabel, candidates, targetEpId);
            if (match.episode() == null) {
                rejected++;
                items.add(rejectedRow(safeLabel, match.status(), match.reason()));
                continue;
            }
            List<CaptionCueDto> cleanCues = parsed.cues().stream()
                    .map(c -> new CaptionCueDto(c.startSeconds(), c.endSeconds(), CaptionSanitizerSupport.sanitizeCaptionLine(c.text())))
                    .filter(c -> !c.text().isEmpty())
                    .toList();
            if (cleanCues.isEmpty()) {
                rejected++;
                items.add(rejectedRow(safeLabel, "REJECTED_EMPTY", "No usable caption lines remained after cleaning."));
                continue;
            }
            matched++;
            Episode ep = match.episode();
            boolean didSave = false;
            if (confirmSave) {
                String json;
                try { json = objectMapper.writeValueAsString(cleanCues); } catch (Exception e) { json = "[]"; }
                int duration = ep.getDurationSeconds() > 0 ? ep.getDurationSeconds() : parsed.lastCueEndSeconds();
                EpisodeCaption entity = captionRepo.findByEpisodeId(ep.getId()).orElseGet(EpisodeCaption::new);
                entity.setEpisode(ep);
                entity.setCuesJson(json);
                entity.setCueCount(cleanCues.size());
                entity.setDurationSeconds(duration);
                entity.setSource("UPLOAD");
                entity.setCreatedAt(LocalDateTime.now());
                captionRepo.save(entity);
                didSave = true;
                saved++;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("fileName", safeLabel);
            row.put("matchStatus", "MATCHED");
            row.put("episodeId", ep.getId());
            row.put("episodeNumber", ep.getEpisodeNumber());
            row.put("episodeTitle", ep.getTitle());
            row.put("cueCount", cleanCues.size());
            row.put("durationSeconds", ep.getDurationSeconds() > 0 ? ep.getDurationSeconds() : parsed.lastCueEndSeconds());
            row.put("saved", didSave);
            items.add(row);
        }
        return Map.of("confirmed", confirmSave, "matchedCount", matched, "savedCount", saved, "rejectedCount", rejected, "files", items);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAdminCourseStatusRows(Long courseId, boolean missingOnly) {
        List<Episode> eps = courseId != null
                ? episodeRepo.findActiveByPlaylistIdOrderByEpisodeNumberAsc(courseId)
                : episodeRepo.findAllNonArchivedOrderByCourseAndSortOrderAsc();
        if (eps.isEmpty()) return List.of();

        List<Long> ids = eps.stream().map(Episode::getId).toList();
        Map<Long, EpisodeTranscriptSummaryProjection> trMap = new HashMap<>();
        transcriptRepo.findSummariesByEpisodeIdIn(ids).forEach(s -> trMap.put(s.getEpisodeId(), s));
        Map<Long, EpisodeCaptionSummaryProjection> capMap = new HashMap<>();
        captionRepo.findSummariesByEpisodeIdIn(ids).forEach(c -> capMap.put(c.getEpisodeId(), c));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Episode ep : eps) {
            EpisodeTranscriptSummaryProjection tr = trMap.get(ep.getId());
            EpisodeCaptionSummaryProjection cap = capMap.get(ep.getId());
            boolean hasTr = tr != null;
            boolean hasCap = cap != null;
            if (missingOnly && hasTr && hasCap) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("episodeId", ep.getId());
            m.put("episodeNumber", ep.getEpisodeNumber());
            m.put("title", ep.getTitle());
            m.put("courseId", ep.getPlaylist() != null ? ep.getPlaylist().getId() : null);
            m.put("courseTitle", ep.getPlaylist() != null ? ep.getPlaylist().getTitle() : "");
            m.put("hasTranscript", hasTr);
            m.put("transcriptSource", hasTr ? tr.getSource() : "NONE");
            m.put("transcriptWordCount", hasTr ? tr.getWordCount() : 0);
            m.put("hasCaptions", hasCap);
            m.put("captionSource", hasCap ? cap.getSource() : "NONE");
            m.put("captionCueCount", hasCap ? cap.getCueCount() : 0);
            rows.add(m);
        }
        return rows;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getRecentJobs() {
        int active = jobRepo.countByStatusIn(Set.of("QUEUED", "RUNNING"));
        return jobRepo.findRecentBoardRows(PageRequest.of(0, active + 25)).stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("jobId", r[0]);
            m.put("episodeId", r[1]);
            m.put("episodeNumber", r[2]);
            m.put("episodeTitle", r[3]);
            m.put("status", r[4]);
            m.put("stage", r[5]);
            m.put("progress", r[6]);
            m.put("provider", r[7]);
            m.put("completedBatches", r[8]);
            m.put("totalBatches", r[9]);
            m.put("cueCount", r[10]);
            m.put("sanitizedError", r[11]);
            m.put("createdAt", r[12] != null ? r[12].toString() : null);
            return m;
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<TranslationGlossaryEntry> listGlossary() {
        return glossaryRepo.findAllByOrderByArabicTermAsc();
    }

    @Transactional
    public TranslationGlossaryEntry upsertGlossary(String arabicTerm, String preferredEnglish) {
        String ar = arabicTerm == null ? "" : arabicTerm.trim();
        String en = CaptionSanitizerSupport.sanitizeCaptionLine(preferredEnglish);
        if (ar.isEmpty() || en.isEmpty()) throw new IllegalArgumentException("Both arabicTerm and preferredEnglish are required.");
        TranslationGlossaryEntry entry = glossaryRepo.findByArabicTermIgnoreCase(ar)
                .orElseGet(() -> new TranslationGlossaryEntry(ar, en));
        entry.setPreferredEnglish(en);
        return glossaryRepo.save(entry);
    }

    @Transactional
    public void deleteGlossary(Long id) {
        glossaryRepo.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getRecentRequests() {
        return requestRepo.findRecentSummaryRows(PageRequest.of(0, 50)).stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("studentId", r[1]);
            m.put("studentUsername", r[2]);
            m.put("studentName", r[3]);
            m.put("episodeId", r[4]);
            m.put("episodeNumber", r[5]);
            m.put("episodeTitle", r[6]);
            m.put("courseId", r[7]);
            m.put("courseTitle", r[8]);
            m.put("createdAt", r[9] != null ? r[9].toString() : null);
            return m;
        }).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> readStudentCaptionWindow(Long episodeId, Integer from, Integer to) {
        Optional<EpisodeCaption> opt = captionRepo.findByEpisodeId(episodeId);
        if (opt.isEmpty()) {
            return Map.of("available", false, "source", "", "cues", List.of(), "etag", "cap-none-" + episodeId);
        }
        EpisodeCaption cap = opt.get();
        int fromSec = Math.max(0, from != null ? from : 0);
        int requestedTo = to != null ? to : (fromSec + CaptionSanitizerSupport.MAX_WINDOW_SECONDS);
        int toSec = Math.min(fromSec + CaptionSanitizerSupport.MAX_WINDOW_SECONDS, Math.max(fromSec, requestedTo));

        List<CaptionCueDto> all;
        try {
            all = (cap.getCuesJson() == null || cap.getCuesJson().isBlank())
                    ? List.of()
                    : objectMapper.readValue(cap.getCuesJson(), new TypeReference<List<CaptionCueDto>>() {});
        } catch (Exception ex) {
            all = List.of();
        }
        List<CaptionCueDto> window = all.stream()
                .filter(c -> c.endSec() >= fromSec && c.startSec() <= toSec)
                .toList();
        String etag = "\"cap-" + cap.getId() + "-" + cap.getCueCount() + "-" + fromSec + "-" + toSec + "\"";
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("available", true);
        out.put("source", cap.getSource());
        out.put("fromSec", fromSec);
        out.put("toSec", toSec);
        out.put("cues", window);
        out.put("etag", etag);
        return out;
    }

    @Transactional
    public Map<String, Object> recordStudentCaptionRequest(User student, Episode episode) {
        long recent = requestRepo.countByStudentIdAndCreatedAtAfter(student.getId(), LocalDateTime.now().minusHours(24));
        if (recent >= MAX_STUDENT_REQUESTS_PER_DAY) {
            throw new TooManyRequestsException("Daily caption request limit reached (max 3 requests per day).", 3600);
        }
        requestRepo.save(new CaptionRequest(student, episode));
        return Map.of("requested", true, "episodeId", episode.getId(),
                "requestsRemainingToday", Math.max(0, MAX_STUDENT_REQUESTS_PER_DAY - (int) recent - 1));
    }

    private Map<String, Object> rejectedRow(String fileName, String status, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fileName", fileName);
        m.put("matchStatus", status);
        m.put("episodeId", null);
        m.put("episodeTitle", null);
        m.put("cueCount", 0);
        m.put("saved", false);
        m.put("reason", reason);
        return m;
    }
}
