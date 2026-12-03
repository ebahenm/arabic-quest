// Admin workspace endpoints for Home dashboard, global search, Student 360, next-5 quiz queue, review inbox, and runtime settings.
package com.arabicquest.controller;

import com.arabicquest.service.AdminReviewQueueService;
import com.arabicquest.service.AdminWorkspaceService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/workspace")
@PreAuthorize("hasRole('ADMIN')")
public class AdminWorkspaceController {

    private final AdminWorkspaceService workspaceService;
    private final AdminReviewQueueService reviewQueueService;

    public AdminWorkspaceController(AdminWorkspaceService workspaceService, AdminReviewQueueService reviewQueueService) {
        this.workspaceService = workspaceService;
        this.reviewQueueService = reviewQueueService;
    }

    @GetMapping("/home")
    public ResponseEntity<Map<String, Object>> getHomeDashboard() {
        return ResponseEntity.ok(workspaceService.getHomeDashboard());
    }

    @GetMapping("/search")
    public ResponseEntity<Map<String, Object>> globalSearch(@RequestParam(name = "q", defaultValue = "") String q) {
        return ResponseEntity.ok(workspaceService.globalSearch(q));
    }

    @GetMapping("/students/{studentId}/360")
    public ResponseEntity<Map<String, Object>> getStudent360(@PathVariable Long studentId) {
        return ResponseEntity.ok(workspaceService.getStudent360(studentId));
    }

    @PutMapping("/students/{studentId}/note")
    public ResponseEntity<Map<String, Object>> saveStudentNote(
            @PathVariable Long studentId,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication auth) {
        String note = body != null && body.get("noteText") != null ? String.valueOf(body.get("noteText")) : "";
        String admin = auth != null ? auth.getName() : "admin";
        return ResponseEntity.ok(workspaceService.saveStudentAdminNote(studentId, note, admin));
    }

    @PostMapping("/generation-queue/next-5")
    public ResponseEntity<Map<String, Object>> enqueueNextFive(@RequestBody(required = false) Map<String, Object> body) {
        Long courseId = null;
        String writerModel = null;
        if (body != null) {
            Object rawCourse = body.get("courseId");
            if (rawCourse instanceof Number n) courseId = n.longValue();
            else if (rawCourse != null && !String.valueOf(rawCourse).isBlank()) courseId = Long.parseLong(String.valueOf(rawCourse));
            if (body.get("writerModel") != null) writerModel = String.valueOf(body.get("writerModel"));
        }
        return ResponseEntity.ok(reviewQueueService.enqueueNextFiveEpisodes(courseId, writerModel));
    }

    @GetMapping("/generation-queue/board")
    public ResponseEntity<List<Map<String, Object>>> getGenerationBoard() {
        return ResponseEntity.ok(reviewQueueService.getGenerationBoard());
    }

    @GetMapping("/review-inbox")
    public ResponseEntity<Map<String, Object>> getReviewInbox() {
        return ResponseEntity.ok(reviewQueueService.getReviewInbox());
    }

    @PostMapping("/review-inbox/approve-safe")
    public ResponseEntity<Map<String, Object>> approveAllSafe() {
        return ResponseEntity.ok(reviewQueueService.approveAllSafeItems());
    }

    @GetMapping("/settings/runtime")
    public ResponseEntity<Map<String, Object>> getRuntimeSettings() {
        return ResponseEntity.ok(workspaceService.getRuntimeSettingsView());
    }

    @PutMapping("/settings/runtime")
    public ResponseEntity<Map<String, Object>> updateRuntimeSettings(
            @RequestBody(required = false) Map<String, Object> body) {
        Boolean autoGen = body != null && body.get("autoGenerationEnabled") instanceof Boolean b ? b : null;
        Boolean reminders = body != null && body.get("remindersEnabled") instanceof Boolean b ? b : null;
        return ResponseEntity.ok(workspaceService.updateRuntimeSettings(autoGen, reminders));
    }
}
