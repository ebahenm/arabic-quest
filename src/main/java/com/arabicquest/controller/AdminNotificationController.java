// Admin REST controller for notification bell feed, mark-as-read, Telegram/channel settings, test notification, and per-student reminder settings.
package com.arabicquest.controller;

import com.arabicquest.model.AdminNotificationSettings;
import com.arabicquest.model.NotificationEvent;
import com.arabicquest.model.StudentReminderSettings;
import com.arabicquest.repository.StudentReminderSettingsRepository;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.NotificationService;
import com.arabicquest.service.TelegramNotificationChannel;
import com.arabicquest.service.WebPushDeliveryService;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminNotificationController {

    public static final String BOTFATHER_GUIDE =
            "1) Open Telegram and message @BotFather -> send /newbot -> copy the HTTP API token into TELEGRAM_BOT_TOKEN on Render. " +
            "2) Start a chat with your new bot (or add it to your admin group) and send any message. " +
            "3) Open https://api.telegram.org/bot<TOKEN>/getUpdates once in your browser to copy chat.id into TELEGRAM_ADMIN_CHAT_ID on Render, then click Send Test Notification.";

    private final NotificationService notificationService;
    private final TelegramNotificationChannel telegramChannel;
    private final WebPushDeliveryService webPushDeliveryService;
    private final StudentReminderSettingsRepository reminderSettingsRepository;
    private final UserRepository userRepository;

    public AdminNotificationController(
            NotificationService notificationService,
            TelegramNotificationChannel telegramChannel,
            WebPushDeliveryService webPushDeliveryService,
            StudentReminderSettingsRepository reminderSettingsRepository,
            UserRepository userRepository) {
        this.notificationService = notificationService;
        this.telegramChannel = telegramChannel;
        this.webPushDeliveryService = webPushDeliveryService;
        this.reminderSettingsRepository = reminderSettingsRepository;
        this.userRepository = userRepository;
    }

    public record UpdateAdminSettingsRequest(
            Boolean inAppEnabled,
            Boolean telegramEnabled,
            Integer inactiveDaysThreshold,
            List<String> enabledEvents
    ) {}

    public record UpdateStudentReminderRequest(
            Boolean enabled,
            String preferredTime,
            String daysOfWeekCsv,
            String timezone,
            String quietHoursStart,
            String quietHoursEnd
    ) {}

    @GetMapping("/notifications")
    public ResponseEntity<Map<String, Object>> listNotifications(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "40") int limit) {
        return ResponseEntity.ok(notificationService.listNotifications(unreadOnly, limit));
    }

    @PostMapping("/notifications/{id}/read")
    public ResponseEntity<NotificationEvent> markNotificationRead(@PathVariable Long id) {
        return ResponseEntity.ok(notificationService.markAsRead(id));
    }

    @PostMapping("/notifications/read-all")
    public ResponseEntity<Map<String, Object>> markAllNotificationsRead() {
        int updated = notificationService.markAllAsRead();
        return ResponseEntity.ok(Map.of("markedRead", updated, "unreadCount", 0));
    }

    @GetMapping("/notifications/settings")
    public ResponseEntity<Map<String, Object>> getNotificationSettings() {
        AdminNotificationSettings s = notificationService.getOrCreateSettings();
        return ResponseEntity.ok(toSettingsMap(s));
    }

    @PutMapping("/notifications/settings")
    public ResponseEntity<Map<String, Object>> updateNotificationSettings(
            @RequestBody UpdateAdminSettingsRequest req) {
        AdminNotificationSettings updated = notificationService.updateSettings(
                req != null ? req.inAppEnabled() : null,
                req != null ? req.telegramEnabled() : null,
                req != null ? req.inactiveDaysThreshold() : null,
                req != null ? req.enabledEvents() : null
        );
        return ResponseEntity.ok(toSettingsMap(updated));
    }

    @PostMapping("/notifications/test")
    public ResponseEntity<Map<String, Object>> sendTestNotification() {
        return ResponseEntity.ok(notificationService.sendTestNotification());
    }

    @GetMapping("/students/{studentId}/reminder-settings")
    public ResponseEntity<Map<String, Object>> getStudentReminderSettings(@PathVariable Long studentId) {
        if (!userRepository.existsById(studentId)) {
            throw new IllegalArgumentException("Student not found: " + studentId);
        }
        StudentReminderSettings s = webPushDeliveryService.getOrCreateReminderSettings(studentId);
        return ResponseEntity.ok(toReminderMap(s));
    }

    @Transactional
    @PutMapping("/students/{studentId}/reminder-settings")
    public ResponseEntity<Map<String, Object>> updateStudentReminderSettings(
            @PathVariable Long studentId,
            @RequestBody UpdateStudentReminderRequest req) {
        if (!userRepository.existsById(studentId)) {
            throw new IllegalArgumentException("Student not found: " + studentId);
        }
        StudentReminderSettings s = webPushDeliveryService.getOrCreateReminderSettings(studentId);
        if (req != null) {
            if (req.enabled() != null) s.setEnabled(req.enabled());
            if (req.preferredTime() != null && !req.preferredTime().isBlank()) s.setPreferredTime(req.preferredTime().trim());
            if (req.daysOfWeekCsv() != null && !req.daysOfWeekCsv().isBlank()) s.setDaysOfWeekCsv(req.daysOfWeekCsv().trim());
            if (req.timezone() != null && !req.timezone().isBlank()) s.setTimezone(req.timezone().trim());
            if (req.quietHoursStart() != null && !req.quietHoursStart().isBlank()) s.setQuietHoursStart(req.quietHoursStart().trim());
            if (req.quietHoursEnd() != null && !req.quietHoursEnd().isBlank()) s.setQuietHoursEnd(req.quietHoursEnd().trim());
        }
        return ResponseEntity.ok(toReminderMap(reminderSettingsRepository.save(s)));
    }

    private Map<String, Object> toSettingsMap(AdminNotificationSettings s) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("inAppEnabled", s.isInAppEnabled());
        out.put("telegramEnabled", s.isTelegramEnabled());
        out.put("telegramConfigured", telegramChannel.isConfigured());
        out.put("vapidConfigured", webPushDeliveryService.isVapidConfigured());
        out.put("inactiveDaysThreshold", s.getInactiveDaysThreshold());
        out.put("enabledEvents", s.getEnabledEventSet());
        out.put("botFatherInstructions", BOTFATHER_GUIDE);
        return out;
    }

    private static Map<String, Object> toReminderMap(StudentReminderSettings s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("studentId", s.getStudentId());
        m.put("enabled", s.isEnabled());
        m.put("studentMuted", s.isStudentMuted());
        m.put("preferredTime", s.getPreferredTime());
        m.put("daysOfWeekCsv", s.getDaysOfWeekCsv());
        m.put("timezone", s.getTimezone());
        m.put("quietHoursStart", s.getQuietHoursStart());
        m.put("quietHoursEnd", s.getQuietHoursEnd());
        m.put("lastReminderAt", s.getLastReminderAt() != null ? s.getLastReminderAt().toString() : null);
        m.put("consecutiveIgnoredDays", s.getConsecutiveIgnoredDays());
        return m;
    }
}
