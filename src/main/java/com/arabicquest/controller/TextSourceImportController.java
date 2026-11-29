// Admin-only REST controller for previewing, uploading, and saving structured written text sources per episode.
package com.arabicquest.controller;

import com.arabicquest.repository.EpisodeRepository;
import com.arabicquest.repository.EpisodeTranscriptRepository;
import com.arabicquest.repository.EpisodeTranscriptSummaryProjection;
import com.arabicquest.service.WrittenTextSourceService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class TextSourceImportController {

    private final WrittenTextSourceService writtenTextSourceService;
    private final EpisodeRepository episodeRepository;
    private final EpisodeTranscriptRepository transcriptRepository;

    public TextSourceImportController(
            WrittenTextSourceService writtenTextSourceService,
            EpisodeRepository episodeRepository,
            EpisodeTranscriptRepository transcriptRepository) {
        this.writtenTextSourceService = writtenTextSourceService;
        this.episodeRepository = episodeRepository;
        this.transcriptRepository = transcriptRepository;
    }

    public record TextSourceImportRequest(String text, String sourceUrl, boolean confirmSave) {}

    @PostMapping(value = "/episodes/{episodeId}/text-source", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> importTextSourceJson(
            @PathVariable Long episodeId,
            @RequestBody TextSourceImportRequest request) {
        if (request == null || request.text() == null || request.text().isBlank()) {
            throw new IllegalArgumentException("Written text source content is required.");
        }
        return ResponseEntity.ok(writtenTextSourceService.previewOrSave(
                episodeId, request.text(), request.sourceUrl(), request.confirmSave()));
    }

    @PostMapping(value = "/episodes/{episodeId}/text-source/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadTextSourceFile(
            @PathVariable Long episodeId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sourceUrl", required = false) String sourceUrl,
            @RequestParam(value = "confirmSave", defaultValue = "false") boolean confirmSave) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A .txt or .md file is required.");
        }
        String name = file.getOriginalFilename() != null ? file.getOriginalFilename().trim().toLowerCase(Locale.ROOT) : "";
        if (!name.endsWith(".txt") && !name.endsWith(".md")) {
            throw new IllegalArgumentException("Only .txt and .md files are allowed for written text sources.");
        }
        String utf8Text = writtenTextSourceService.decodeStrictUtf8(file.getBytes());
        return ResponseEntity.ok(writtenTextSourceService.previewOrSave(episodeId, utf8Text, sourceUrl, confirmSave));
    }

    @Transactional(readOnly = true)
    @GetMapping("/episodes/{episodeId}/text-source")
    public ResponseEntity<Map<String, Object>> getEpisodeTextSourceMeta(@PathVariable Long episodeId) {
        if (!episodeRepository.existsById(episodeId)) {
            throw new IllegalArgumentException("Episode not found: " + episodeId);
        }
        Optional<EpisodeTranscriptSummaryProjection> opt = transcriptRepository.findSummaryByEpisodeId(episodeId);
        if (opt.isEmpty() || !opt.get().isTextSource()) {
            return ResponseEntity.ok(Map.of(
                    "episodeId", episodeId,
                    "hasTextSource", false,
                    "source", opt.map(EpisodeTranscriptSummaryProjection::getSource).orElse("NONE")
            ));
        }
        EpisodeTranscriptSummaryProjection s = opt.get();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", s.getId());
        out.put("episodeId", s.getEpisodeId());
        out.put("hasTextSource", true);
        out.put("source", s.getSource());
        out.put("sourceUrl", s.getSourceUrl() != null ? s.getSourceUrl() : "");
        out.put("wordCount", s.safeWordCount());
        out.put("qualityStatus", s.getQualityStatus());
        out.put("useAnyway", s.isUseAnywayEnabled());
        out.put("usableForGeneration", s.isUsableForGeneration());
        out.put("uploadedAt", s.getUploadedAt() != null ? s.getUploadedAt().toString() : null);
        return ResponseEntity.ok(out);
    }
}
