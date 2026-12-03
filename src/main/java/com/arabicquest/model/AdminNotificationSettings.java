// Singleton JPA entity storing admin channel toggles (IN_APP, TELEGRAM), enabled event types, and student inactivity threshold.
package com.arabicquest.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Entity
@Table(name = "admin_notification_settings")
public class AdminNotificationSettings {

    public static final Long SINGLETON_ID = 1L;
    public static final String DEFAULT_EVENTS =
            "EPISODE_PASSED,WRITTEN_ANSWER_SUBMITTED,COURSE_COMPLETED,STUDENT_INACTIVE,GENERATION_JOB_FAILED,SYSTEM_HEALTH_ALERT";

    @Id
    private Long id = SINGLETON_ID;

    @Column(name = "in_app_enabled", nullable = false)
    private Boolean inAppEnabled = true;

    @Column(name = "telegram_enabled", nullable = false)
    private Boolean telegramEnabled = true;

    @Column(name = "inactive_days_threshold", nullable = false)
    private Integer inactiveDaysThreshold = 3;

    @Column(name = "enabled_events_csv", nullable = false, length = 500)
    private String enabledEventsCsv = DEFAULT_EVENTS;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public AdminNotificationSettings() {
    }

    public boolean isEventEnabled(String eventType) {
        if ("TEST_NOTIFICATION".equalsIgnoreCase(eventType)) return true;
        if (eventType == null || enabledEventsCsv == null || enabledEventsCsv.isBlank()) return false;
        return getEnabledEventSet().contains(eventType.trim().toUpperCase(Locale.ROOT));
    }

    public Set<String> getEnabledEventSet() {
        if (enabledEventsCsv == null || enabledEventsCsv.isBlank()) return Set.of();
        return Arrays.stream(enabledEventsCsv.split(","))
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public boolean isInAppEnabled() { return inAppEnabled == null || Boolean.TRUE.equals(inAppEnabled); }
    public void setInAppEnabled(Boolean inAppEnabled) { this.inAppEnabled = inAppEnabled != null ? inAppEnabled : true; }
    public boolean isTelegramEnabled() { return telegramEnabled == null || Boolean.TRUE.equals(telegramEnabled); }
    public void setTelegramEnabled(Boolean telegramEnabled) { this.telegramEnabled = telegramEnabled != null ? telegramEnabled : true; }
    public int getInactiveDaysThreshold() { return inactiveDaysThreshold == null || inactiveDaysThreshold < 1 ? 3 : inactiveDaysThreshold; }
    public void setInactiveDaysThreshold(Integer days) { this.inactiveDaysThreshold = (days == null || days < 1) ? 3 : Math.min(90, days); }
    public String getEnabledEventsCsv() { return enabledEventsCsv; }
    public void setEnabledEventsCsv(String csv) { this.enabledEventsCsv = csv != null ? csv : ""; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
