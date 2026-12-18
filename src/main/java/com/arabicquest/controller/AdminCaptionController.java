// Admin endpoints for English captions upload, course status, translation queue, glossary CRUD, and student requests.
package com.arabicquest.controller;

import com.arabicquest.model.TranslationGlossaryEntry;
import com.arabicquest.service.*;
import com.arabicquest.service.CaptionUploadAndQueryService.RawFileInput;
import com.fasterxml.jackson.annotation.JsonAlias;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

@RestController
@RequestMapping("/api/admin/captions")
@PreAuthorize("hasRole('ADMIN')")
public class AdminCaptionController {

    private final CaptionUploadAndQueryService captionService;
    private final CaptionTranslationJobService jobService;
    private final CaptionTranslationService translationService;
    private final AiUsageGuard aiUsageGuard;

    public AdminCaptionController(
            CaptionUploadAndQueryService captionService,
            CaptionTranslationJobService jobService,
            CaptionTranslationService translationService,
            AiUsageGuard aiUsageGuard) {
        this.captionService = captionService;
        this.jobService = jobService;
        this.translationService = translationService;
        this.aiUsageGuard = aiUsageGuard;
    }

    public record CaptionFileItem(@JsonAlias({"filename", "name"}) String fileName, String content, String base64Bytes, Long episodeId) {}
    public record BulkCaptionRequest(Long playlistId, Long episodeId, boolean confirmSave, List<CaptionFileItem> files) {}

    @DeleteMapping("/{episodeId}")
    public Map<String, Integer> clearEpisode(@PathVariable Long episodeId) {
        return Map.of("deletedCount", captionService.clearEpisode(episodeId));
    }

    @DeleteMapping
    public Map<String, Integer> clearCourse(@RequestParam Long courseId) {
        return Map.of("deletedCount", captionService.clearCourse(courseId));
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStatus(
            @RequestParam(value = "courseId", required = false) Long courseId,
            @RequestParam(value = "missingOnly", defaultValue = "false") boolean missingOnly) {
        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("callsToday", aiUsageGuard.getCaptionCallsToday());
        usage.put("dailyCap", aiUsageGuard.getCaptionDailyCallCap());
        usage.put("allowPaidFallback", translationService.isAllowPaidFallback());
        return ResponseEntity.ok(Map.of(
                "episodes", captionService.getAdminCourseStatusRows(courseId, missingOnly),
                "captionUsage", usage));
    }

    @PostMapping(value = "/upload", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> uploadCaptionsJson(@RequestBody BulkCaptionRequest request) {
        if (request == null || request.files() == null || request.files().isEmpty()) {
            throw new IllegalArgumentException("At least one .srt or .vtt file is required.");
        }
        if (request.files().size() > CaptionUploadAndQueryService.MAX_BULK_FILES) {
            throw new IllegalArgumentException("Bulk upload exceeds maximum of 100 files.");
        }
        List<RawFileInput> inputs = new ArrayList<>();
        for (CaptionFileItem item : request.files()) {
            byte[] bytes = (item.base64Bytes() != null && !item.base64Bytes().isBlank())
                    ? Base64.getDecoder().decode(item.base64Bytes())
                    : (item.content() != null ? item.content().getBytes(StandardCharsets.UTF_8) : new byte[0]);
            inputs.add(new RawFileInput(item.fileName(), bytes, item.episodeId()));
        }
        return ResponseEntity.ok(captionService.processUpload(inputs, request.playlistId(), request.episodeId(), request.confirmSave()));
    }

    @PostMapping(value = "/upload-multipart", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadCaptionsMultipart(
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "playlistId", required = false) Long playlistId,
            @RequestParam(value = "episodeId", required = false) Long episodeId,
            @RequestParam(value = "confirmSave", defaultValue = "false") boolean confirmSave) throws IOException {
        if (files == null || files.isEmpty()) throw new IllegalArgumentException("At least one .srt or .vtt file is required.");
        if (files.size() > CaptionUploadAndQueryService.MAX_BULK_FILES) throw new IllegalArgumentException("Bulk upload exceeds maximum of 100 files.");
        List<RawFileInput> inputs = new ArrayList<>();
        for (MultipartFile mf : files) inputs.add(new RawFileInput(mf.getOriginalFilename(), mf.getBytes(), null));
        return ResponseEntity.ok(captionService.processUpload(inputs, playlistId, episodeId, confirmSave));
    }

    @PostMapping("/courses/{courseId}/translate-next")
    public ResponseEntity<Map<String, Object>> translateNext(
            @PathVariable Long courseId, @RequestBody(required = false) Map<String, Object> body) {
        int limit = body != null && body.get("limit") instanceof Number n ? n.intValue() : 5;
        return ResponseEntity.ok(jobService.enqueueNextForCourse(courseId, limit));
    }

    @GetMapping("/jobs")
    public ResponseEntity<List<Map<String, Object>>> getJobs() {
        return ResponseEntity.ok(captionService.getRecentJobs());
    }

    @GetMapping("/glossary")
    public ResponseEntity<List<TranslationGlossaryEntry>> listGlossary() {
        return ResponseEntity.ok(captionService.listGlossary());
    }

    @PostMapping("/glossary")
    public ResponseEntity<TranslationGlossaryEntry> saveGlossary(@RequestBody Map<String, Object> body) {
        String ar = body != null && body.get("arabicTerm") != null ? String.valueOf(body.get("arabicTerm")) : "";
        String en = body != null && body.get("preferredEnglish") != null ? String.valueOf(body.get("preferredEnglish")) : "";
        return ResponseEntity.ok(captionService.upsertGlossary(ar, en));
    }

    @DeleteMapping("/glossary/{id}")
    public ResponseEntity<Map<String, Object>> deleteGlossary(@PathVariable Long id) {
        captionService.deleteGlossary(id);
        return ResponseEntity.ok(Map.of("deleted", true, "id", id));
    }

    @GetMapping("/requests")
    public ResponseEntity<List<Map<String, Object>>> listRequests() {
        return ResponseEntity.ok(captionService.getRecentRequests());
    }
}
