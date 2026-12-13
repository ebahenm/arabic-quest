// Student endpoints for windowed English caption reads (unlocked check, gzip, ETag, Cache-Control) and rate-limited caption requests (zero AI calls).
package com.arabicquest.controller;

import com.arabicquest.model.Episode;
import com.arabicquest.model.User;
import com.arabicquest.repository.EpisodeRepository;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.CaptionSanitizerSupport;
import com.arabicquest.service.CaptionUploadAndQueryService;
import com.arabicquest.service.WatchProgressService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/student/episodes/{episodeId}/captions")
@PreAuthorize("hasAnyRole('STUDENT', 'ADMIN')")
public class StudentCaptionController {

    private final EpisodeRepository episodeRepository;
    private final UserRepository userRepository;
    private final WatchProgressService watchProgressService;
    private final CaptionUploadAndQueryService captionService;
    private final ObjectMapper objectMapper;

    public StudentCaptionController(
            EpisodeRepository episodeRepository, UserRepository userRepository,
            WatchProgressService watchProgressService, CaptionUploadAndQueryService captionService,
            ObjectMapper objectMapper) {
        this.episodeRepository = episodeRepository;
        this.userRepository = userRepository;
        this.watchProgressService = watchProgressService;
        this.captionService = captionService;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    public ResponseEntity<byte[]> getCaptionWindow(
            @PathVariable Long episodeId,
            @RequestParam(value = "from", required = false) Integer from,
            @RequestParam(value = "to", required = false) Integer to,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            @RequestHeader(value = HttpHeaders.ACCEPT_ENCODING, required = false) String acceptEncoding,
            Authentication auth) throws IOException {
        User student = requireUser(auth);
        Episode ep = episodeRepository.findByIdWithPlaylist(episodeId)
                .orElseThrow(() -> new IllegalArgumentException("Episode not found"));
        watchProgressService.assertEpisodeUnlocked(student, ep, false);

        Map<String, Object> data = captionService.readStudentCaptionWindow(episodeId, from, to);
        String etag = String.valueOf(data.getOrDefault("etag", "\"cap-none\""));
        String cacheControl = "private, max-age=300";

        if (ifNoneMatch != null && ifNoneMatch.trim().equals(etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .header(HttpHeaders.ETAG, etag)
                    .header(HttpHeaders.CACHE_CONTROL, cacheControl)
                    .build();
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("available", data.get("available"));
        payload.put("source", data.get("source"));
        if (data.containsKey("fromSec")) payload.put("fromSec", data.get("fromSec"));
        if (data.containsKey("toSec")) payload.put("toSec", data.get("toSec"));
        payload.put("cues", data.get("cues"));

        byte[] rawJson = CaptionSanitizerSupport.toUtf8Bytes(objectMapper.writeValueAsString(payload));
        boolean wantsGzip = acceptEncoding != null && acceptEncoding.toLowerCase().contains("gzip");
        byte[] body = wantsGzip ? CaptionSanitizerSupport.gzipBytes(rawJson) : rawJson;

        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.ETAG, etag)
                .header(HttpHeaders.CACHE_CONTROL, cacheControl)
                .header(HttpHeaders.VARY, HttpHeaders.ACCEPT_ENCODING);
        if (wantsGzip) {
            builder.header(HttpHeaders.CONTENT_ENCODING, "gzip");
        }
        return builder.body(body);
    }

    @PostMapping("/request")
    public ResponseEntity<Map<String, Object>> requestCaptions(@PathVariable Long episodeId, Authentication auth) {
        User student = requireUser(auth);
        Episode ep = episodeRepository.findByIdWithPlaylist(episodeId)
                .orElseThrow(() -> new IllegalArgumentException("Episode not found"));
        watchProgressService.assertEpisodeUnlocked(student, ep, false);
        return ResponseEntity.ok(captionService.recordStudentCaptionRequest(student, ep));
    }

    private User requireUser(Authentication auth) {
        return userRepository.findByUsername(auth.getName())
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
