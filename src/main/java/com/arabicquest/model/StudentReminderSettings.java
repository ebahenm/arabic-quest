// JPA entity storing admin-editable per-student reminder schedule, quiet hours, student mute flag, and restart-safe lastReminderAt state.
package com.arabicquest.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "student_reminder_settings", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"student_id"})
})
public class StudentReminderSettings {

    public static final String DEFAULT_DAYS = "MON,TUE,WED,THU,FRI,SAT,SUN";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false, unique = true)
    private Long studentId;

    @Column(name = "enabled", nullable = false)
    private Boolean enabled = true;

    @Column(name = "student_muted", nullable = false)
    private Boolean studentMuted = false;

    @Column(name = "preferred_time", nullable = false, length = 10)
    private String preferredTime = "19:00";

    @Column(name = "days_of_week_csv", nullable = false, length = 80)
    private String daysOfWeekCsv = DEFAULT_DAYS;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone = "America/New_York";

    @Column(name = "quiet_hours_start", nullable = false, length = 10)
    private String quietHoursStart = "22:00";

    @Column(name = "quiet_hours_end", nullable = false, length = 10)
    private String quietHoursEnd = "08:00";

    @Column(name = "last_reminder_at")
    private Instant lastReminderAt;

    @Column(name = "consecutive_ignored_days", nullable = false)
    private Integer consecutiveIgnoredDays = 0;

    public StudentReminderSettings() {
    }

    public StudentReminderSettings(Long studentId) {
        this.studentId = studentId;
    }

    public Long getId() { return id; }
    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }
    public boolean isEnabled() { return enabled == null || Boolean.TRUE.equals(enabled); }
    public void setEnabled(Boolean enabled) { this.enabled = enabled != null ? enabled : true; }
    public boolean isStudentMuted() { return Boolean.TRUE.equals(studentMuted); }
    public void setStudentMuted(Boolean studentMuted) { this.studentMuted = studentMuted != null ? studentMuted : false; }
    public String getPreferredTime() { return preferredTime != null ? preferredTime : "19:00"; }
    public void setPreferredTime(String preferredTime) { this.preferredTime = preferredTime; }
    public String getDaysOfWeekCsv() { return daysOfWeekCsv != null ? daysOfWeekCsv : DEFAULT_DAYS; }
    public void setDaysOfWeekCsv(String daysOfWeekCsv) { this.daysOfWeekCsv = daysOfWeekCsv; }
    public String getTimezone() { return timezone != null ? timezone : "America/New_York"; }
    public void setTimezone(String timezone) { this.timezone = timezone; }
    public String getQuietHoursStart() { return quietHoursStart != null ? quietHoursStart : "22:00"; }
    public void setQuietHoursStart(String quietHoursStart) { this.quietHoursStart = quietHoursStart; }
    public String getQuietHoursEnd() { return quietHoursEnd != null ? quietHoursEnd : "08:00"; }
    public void setQuietHoursEnd(String quietHoursEnd) { this.quietHoursEnd = quietHoursEnd; }
    public Instant getLastReminderAt() { return lastReminderAt; }
    public void setLastReminderAt(Instant lastReminderAt) { this.lastReminderAt = lastReminderAt; }
    public int getConsecutiveIgnoredDays() { return consecutiveIgnoredDays == null ? 0 : consecutiveIgnoredDays; }
    public void setConsecutiveIgnoredDays(Integer days) { this.consecutiveIgnoredDays = days == null ? 0 : Math.max(0, days); }
}
