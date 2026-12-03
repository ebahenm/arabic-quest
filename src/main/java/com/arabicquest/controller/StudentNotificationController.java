// Student REST controller for Web Push VAPID config, subscription management, reminder mute switch, and in-app banner fallback.
package com.arabicquest.controller;

import com.arabicquest.model.StudentReminderSettings;
import com.arabicquest.model.User;
import com.arabicquest.repository.StudentPushSubscriptionRepository;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.WebPushDeliveryService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/student/notifications")
public class StudentNotificationController {

    private final WebPushDeliveryService webPushDeliveryService;
    private final StudentPushSubscriptionRepository subscriptionRepository;
    private final UserRepository userRepository;

    public StudentNotificationController(
            WebPushDeliveryService webPushDeliveryService,
            StudentPushSubscriptionRepository subscriptionRepository,
            UserRepository userRepository) {
        this.webPushDeliveryService = webPushDeliveryService;
        this.subscriptionRepository = subscriptionRepository;
        this.userRepository = userRepository;
    }

    public record PushSubscribeRequest(String endpoint, String p256dh, String auth) {}
    public record MuteRequest(Boolean muted) {}

    @GetMapping("/config")
    public ResponseEntity<Map<String, Object>> getStudentNotificationConfig(
            @AuthenticationPrincipal UserDetails userDetails) {
        User student = resolveUser(userDetails);
        StudentReminderSettings settings = webPushDeliveryService.getOrCreateReminderSettings(student.getId());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("vapidConfigured", webPushDeliveryService.isVapidConfigured());
        out.put("vapidPublicKey", webPushDeliveryService.getVapidPublicKey());
        out.put("muted", settings.isStudentMuted());
        out.put("remindersEnabled", settings.isEnabled());
        out.put("subscribed", subscriptionRepository.existsByStudentId(student.getId()));
        out.put("banners", webPushDeliveryService.listActiveBanners(student.getId()));
        return ResponseEntity.ok(out);
    }

    @PostMapping("/push-subscribe")
    public ResponseEntity<Map<String, Object>> subscribeWebPush(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody PushSubscribeRequest req,
            HttpServletRequest httpReq) {
        User student = resolveUser(userDetails);
        if (req == null) {
            throw new IllegalArgumentException("Push subscription body is required.");
        }
        String ua = httpReq != null ? httpReq.getHeader("User-Agent") : "";
        webPushDeliveryService.saveSubscription(student.getId(), req.endpoint(), req.p256dh(), req.auth(), ua);
        return ResponseEntity.ok(Map.of("subscribed", true));
    }

    @DeleteMapping("/push-subscribe")
    public ResponseEntity<Map<String, Object>> unsubscribeWebPush(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam(required = false) String endpoint) {
        User student = resolveUser(userDetails);
        webPushDeliveryService.removeSubscription(student.getId(), endpoint);
        return ResponseEntity.ok(Map.of("subscribed", subscriptionRepository.existsByStudentId(student.getId())));
    }

    @PutMapping("/mute")
    public ResponseEntity<Map<String, Object>> updateMutePreference(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody MuteRequest req) {
        User student = resolveUser(userDetails);
        boolean muted = req != null && Boolean.TRUE.equals(req.muted());
        StudentReminderSettings updated = webPushDeliveryService.setStudentMuted(student.getId(), muted);
        return ResponseEntity.ok(Map.of("muted", updated.isStudentMuted()));
    }

    @PostMapping("/banners/{bannerId}/dismiss")
    public ResponseEntity<Map<String, Object>> dismissBanner(
            @AuthenticationPrincipal UserDetails userDetails,
            @PathVariable Long bannerId) {
        User student = resolveUser(userDetails);
        webPushDeliveryService.dismissBanner(student.getId(), bannerId);
        return ResponseEntity.ok(Map.of("dismissed", true));
    }

    private User resolveUser(UserDetails userDetails) {
        return userRepository.findByUsername(userDetails.getUsername())
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
