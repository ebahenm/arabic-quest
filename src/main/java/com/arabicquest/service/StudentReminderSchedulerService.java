// Runs every 5 minutes to send at most 1 daily student reminder (respecting timezone, days, quiet hours, activity, 3-day ignore cap, and restart idempotency) plus admin inactivity alerts.
package com.arabicquest.service;

import com.arabicquest.model.*;
import com.arabicquest.repository.*;
import com.arabicquest.service.NotificationDomainEvents.AdminTriggerEvent;
import com.arabicquest.service.NotificationDomainEvents.StudentTriggerEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class StudentReminderSchedulerService {

    private static final Logger log = LoggerFactory.getLogger(StudentReminderSchedulerService.class);
    public static final int MAX_CONSECUTIVE_IGNORED_DAYS = 3;

    private final DatabaseAvailabilityService databaseAvailabilityService;
    private final UserRepository userRepository;
    private final StudentReminderSettingsRepository reminderSettingsRepository;
    private final WatchSessionRepository watchSessionRepository;
    private final QuizAttemptRepository quizAttemptRepository;
    private final OpenAnswerSubmissionRepository openAnswerRepository;
    private final NotificationEventRepository notificationEventRepository;
    private final NotificationService notificationService;
    private final WebPushDeliveryService webPushDeliveryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RuntimeSettingsService runtimeSettingsService;

    private volatile Clock clock = Clock.systemUTC();

    public StudentReminderSchedulerService(
            DatabaseAvailabilityService databaseAvailabilityService,
            UserRepository userRepository,
            StudentReminderSettingsRepository reminderSettingsRepository,
            WatchSessionRepository watchSessionRepository,
            QuizAttemptRepository quizAttemptRepository,
            OpenAnswerSubmissionRepository openAnswerRepository,
            NotificationEventRepository notificationEventRepository,
            NotificationService notificationService,
            WebPushDeliveryService webPushDeliveryService) {
        this.databaseAvailabilityService = databaseAvailabilityService;
        this.userRepository = userRepository;
        this.reminderSettingsRepository = reminderSettingsRepository;
        this.watchSessionRepository = watchSessionRepository;
        this.quizAttemptRepository = quizAttemptRepository;
        this.openAnswerRepository = openAnswerRepository;
        this.notificationEventRepository = notificationEventRepository;
        this.notificationService = notificationService;
        this.webPushDeliveryService = webPushDeliveryService;
    }

    public void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Scheduled(fixedDelayString = "${app.reminders.poll-ms:300000}", initialDelayString = "${app.reminders.initial-delay-ms:60000}")
    public void runScheduledTick() {
        if (!databaseAvailabilityService.isAvailable()) {
            return;
        }
        try {
            evaluateRemindersAndInactivity();
        } catch (Exception ex) {
            log.warn("Scheduled reminder evaluation skipped due to error: {}", ex.getClass().getSimpleName());
        }
    }

    @Transactional
    public int evaluateRemindersAndInactivity() {
        Instant now = Instant.now(clock);
        List<User> students = userRepository.findByRole(Role.ROLE_STUDENT);
        AdminNotificationSettings adminSettings = notificationService.getOrCreateSettings();
        int inactiveDaysThreshold = adminSettings.getInactiveDaysThreshold();
        int remindersSent = 0;

        for (User student : students) {
            if (!student.isEnabled()) continue;
            StudentReminderSettings settings = reminderSettingsRepository.findByStudentId(student.getId())
                    .orElseGet(() -> reminderSettingsRepository.save(new StudentReminderSettings(student.getId())));

            ZoneId zone = parseZoneOrDefault(settings.getTimezone());
            ZonedDateTime studentNow = now.atZone(zone);
            LocalDate todayLocal = studentNow.toLocalDate();
            Instant latestActivity = resolveLatestStudentActivityInstant(student, zone);

            // 1. Admin STUDENT_INACTIVE alert check
            checkAdminInactivityAlert(student, latestActivity, now, inactiveDaysThreshold);

            // 2. If student was active today (or after lastReminderAt), reset consecutiveIgnoredDays
            boolean activeToday = latestActivity != null
                    && latestActivity.atZone(zone).toLocalDate().equals(todayLocal);
            boolean activeSinceLastReminder = latestActivity != null
                    && settings.getLastReminderAt() != null
                    && latestActivity.isAfter(settings.getLastReminderAt());

            if (activeToday || activeSinceLastReminder) {
                if (settings.getConsecutiveIgnoredDays() > 0) {
                    settings.setConsecutiveIgnoredDays(0);
                    reminderSettingsRepository.save(settings);
                }
                if (activeToday) {
                    continue;
                }
            }

            // 3. Respect global runtime toggle, admin enabled toggle & student mute switch
            if ((runtimeSettingsService != null && !runtimeSettingsService.isRemindersEnabled())
                    || !settings.isEnabled() || settings.isStudentMuted()) {
                continue;
            }

            // 4. Restart-safe max 1 reminder per local calendar day
            if (settings.getLastReminderAt() != null) {
                LocalDate lastSentLocalDate = settings.getLastReminderAt().atZone(zone).toLocalDate();
                if (!lastSentLocalDate.isBefore(todayLocal)) {
                    continue;
                }
            }

            // 5. Stop after 3 consecutive ignored days
            if (settings.getConsecutiveIgnoredDays() >= MAX_CONSECUTIVE_IGNORED_DAYS) {
                continue;
            }

            // 6. Check allowed day-of-week, preferred time, and quiet hours
            if (!isAllowedDayOfWeek(studentNow.getDayOfWeek(), settings.getDaysOfWeekCsv())) {
                continue;
            }
            LocalTime localTime = studentNow.toLocalTime();
            if (isWithinQuietHours(localTime, parseTime(settings.getQuietHoursStart(), LocalTime.of(22, 0)),
                    parseTime(settings.getQuietHoursEnd(), LocalTime.of(8, 0)))) {
                continue;
            }
            LocalTime preferred = parseTime(settings.getPreferredTime(), LocalTime.of(19, 0));
            if (localTime.isBefore(preferred)) {
                continue;
            }

            // Persist lastReminderAt + consecutiveIgnoredDays BEFORE delivery so restarts never duplicate
            settings.setLastReminderAt(now);
            settings.setConsecutiveIgnoredDays(settings.getConsecutiveIgnoredDays() + 1);
            reminderSettingsRepository.save(settings);

            webPushDeliveryService.deliverToStudentSafely(new StudentTriggerEvent(
                    student.getId(),
                    NotificationDomainEvents.DAILY_REMINDER,
                    null,
                    "تراثُنا • Ready for today's episode?",
                    "Take a few minutes to continue your Arabic history journey on Turathtona.",
                    false
            ));
            remindersSent++;
        }
        return remindersSent;
    }

    private void checkAdminInactivityAlert(User student, Instant latestActivity, Instant now, int thresholdDays) {
        Instant baseline = latestActivity != null ? latestActivity
                : (student.getCreatedAt() != null ? student.getCreatedAt().atZone(ZoneOffset.UTC).toInstant() : now);
        long daysInactive = ChronoUnit.DAYS.between(baseline, now);
        if (daysInactive < thresholdDays) return;

        Instant dedupWindow = now.minus(thresholdDays, ChronoUnit.DAYS);
        if (notificationEventRepository.existsByEventTypeAndStudentIdAndCreatedAtAfter(
                NotificationDomainEvents.STUDENT_INACTIVE, student.getId(), dedupWindow)) {
            return;
        }
        notificationService.processTriggerSafely(new AdminTriggerEvent(
                NotificationDomainEvents.STUDENT_INACTIVE,
                student.getId(),
                student.getUsername(),
                null,
                null,
                "Student '" + student.getUsername() + "' has been inactive for " + daysInactive + " day(s).",
                Map.of("studentUsername", student.getUsername(), "inactiveDays", daysInactive),
                false
        ));
    }

    private Instant resolveLatestStudentActivityInstant(User student, ZoneId fallbackZone) {
        LocalDateTime best = student.getLastLoginAt();
        for (WatchSession ws : watchSessionRepository.findByStudentId(student.getId())) {
            if (ws.getLastHeartbeatAt() != null && (best == null || ws.getLastHeartbeatAt().isAfter(best))) {
                best = ws.getLastHeartbeatAt();
            }
        }
        for (QuizAttempt qa : quizAttemptRepository.findByStudentIdOrderByAttemptedAtDesc(student.getId())) {
            if (qa.getAttemptedAt() != null && (best == null || qa.getAttemptedAt().isAfter(best))) {
                best = qa.getAttemptedAt();
            }
            break;
        }
        for (OpenAnswerSubmission oas : openAnswerRepository.findByStudentIdWithEpisodeAndPlaylist(student.getId())) {
            if (oas.getSubmittedAt() != null && (best == null || oas.getSubmittedAt().isAfter(best))) {
                best = oas.getSubmittedAt();
            }
        }
        return best != null ? best.atZone(ZoneId.systemDefault()).toInstant() : null;
    }

    public static boolean isWithinQuietHours(LocalTime current, LocalTime quietStart, LocalTime quietEnd) {
        if (quietStart.equals(quietEnd)) return false;
        if (quietStart.isBefore(quietEnd)) {
            return !current.isBefore(quietStart) && current.isBefore(quietEnd);
        }
        return !current.isBefore(quietStart) || current.isBefore(quietEnd);
    }

    private static boolean isAllowedDayOfWeek(DayOfWeek dow, String csv) {
        if (csv == null || csv.isBlank()) return true;
        String shortCode = dow.name().substring(0, 3);
        for (String token : csv.toUpperCase(Locale.ROOT).split(",")) {
            String t = token.trim();
            if (t.equals(shortCode) || t.equals(dow.name())) return true;
        }
        return false;
    }

    private static ZoneId parseZoneOrDefault(String tz) {
        try {
            return (tz != null && !tz.isBlank()) ? ZoneId.of(tz.trim()) : ZoneId.of("America/New_York");
        } catch (Exception e) {
            return ZoneId.of("America/New_York");
        }
    }

    private static LocalTime parseTime(String hhmm, LocalTime fallback) {
        try {
            return (hhmm != null && !hhmm.isBlank()) ? LocalTime.parse(hhmm.trim()) : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }
}
