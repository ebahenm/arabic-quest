// Admin-only controller to unlock an episode's quiz for a student without faking watch seconds.
package com.arabicquest.controller;

import com.arabicquest.service.AdminStudentToolsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminStudentQuizUnlockController {

    private final AdminStudentToolsService adminStudentToolsService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    public AdminStudentQuizUnlockController(AdminStudentToolsService adminStudentToolsService) {
        this.adminStudentToolsService = adminStudentToolsService;
    }

    public record UnlockQuizRequest(String reason) {}

    @PostMapping("/students/{studentId}/episodes/{episodeId}/unlock-quiz")
    public ResponseEntity<Map<String, Object>> unlockQuizForStudent(
            @AuthenticationPrincipal UserDetails userDetails,
            @PathVariable Long studentId,
            @PathVariable Long episodeId,
            @RequestBody(required = false) UnlockQuizRequest request) {
        String adminUser = userDetails != null ? userDetails.getUsername() : "admin";
        String reason = request != null ? request.reason() : null;
        Map<String, Object> res = adminStudentToolsService.unlockEpisodeQuiz(studentId, episodeId, adminUser, reason);
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new com.arabicquest.service.NotificationDomainEvents.StudentTriggerEvent(
                    studentId, com.arabicquest.service.NotificationDomainEvents.QUIZ_READY, episodeId,
                    "Quiz unlocked!", "Your episode quiz has been unlocked and is ready to take.", true));
        }
        return ResponseEntity.ok(res);
    }
}
