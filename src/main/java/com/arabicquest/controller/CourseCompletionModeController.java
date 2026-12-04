// Endpoints for configuring course completion modes (admin) and completing WATCH_ONLY / REFLECTION_ONLY episodes (student).
package com.arabicquest.controller;

import com.arabicquest.model.CourseCompletionMode;
import com.arabicquest.model.User;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.CourseCompletionModeService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;

@RestController
public class CourseCompletionModeController {

    private final CourseCompletionModeService completionModeService;
    private final UserRepository userRepository;

    public CourseCompletionModeController(CourseCompletionModeService completionModeService, UserRepository userRepository) {
        this.completionModeService = completionModeService;
        this.userRepository = userRepository;
    }

    @GetMapping("/api/admin/courses/{courseId}/completion-mode")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> getAdminCourseMode(@PathVariable Long courseId) {
        return ResponseEntity.ok(completionModeService.getCourseCompletionMode(courseId));
    }

    @PutMapping("/api/admin/courses/{courseId}/completion-mode")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> updateAdminCourseMode(
            @PathVariable Long courseId, @RequestBody Map<String, Object> body) {
        String raw = body != null && body.get("completionMode") != null
                ? String.valueOf(body.get("completionMode")).trim().toUpperCase(Locale.ROOT)
                : "QUIZ_AND_REFLECTION";
        CourseCompletionMode mode = CourseCompletionMode.valueOf(raw);
        return ResponseEntity.ok(completionModeService.updateCourseCompletionMode(courseId, mode));
    }

    @GetMapping("/api/student/episodes/{episodeId}/completion-mode")
    @PreAuthorize("hasAnyRole('STUDENT', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getStudentEpisodeMode(@PathVariable Long episodeId, Authentication auth) {
        return ResponseEntity.ok(completionModeService.getStudentEpisodeCompletionState(requireUser(auth), episodeId));
    }

    @PostMapping("/api/student/episodes/{episodeId}/reflection-only")
    @PreAuthorize("hasAnyRole('STUDENT', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> submitReflectionOnly(
            @PathVariable Long episodeId, @RequestBody Map<String, Object> body, Authentication auth) {
        String answer = body != null && body.get("answerText") != null ? String.valueOf(body.get("answerText")) : "";
        return ResponseEntity.ok(completionModeService.submitReflectionOnly(requireUser(auth), episodeId, answer));
    }

    @PostMapping("/api/student/episodes/{episodeId}/reset-position")
    @PreAuthorize("hasAnyRole('STUDENT', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> resetSavedPosition(@PathVariable Long episodeId, Authentication auth) {
        return ResponseEntity.ok(completionModeService.resetSavedPlaybackPosition(requireUser(auth), episodeId));
    }

    private User requireUser(Authentication auth) {
        return userRepository.findByUsername(auth.getName())
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
