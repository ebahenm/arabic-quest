// JPA entity recording admin notification events (episode pass, written reflection, course completed, inactive student, failed job, health alert).
package com.arabicquest.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "notification_events")
public class NotificationEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(name = "student_id")
    private Long studentId;

    @Column(name = "student_username", length = 100)
    private String studentUsername;

    @Column(name = "episode_id")
    private Long episodeId;

    @Column(name = "episode_title", length = 255)
    private String episodeTitle;

    @Column(name = "summary_text", nullable = false, length = 500)
    private String summaryText;

    @Column(name = "payload_json", columnDefinition = "TEXT")
    private String payloadJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    public NotificationEvent() {
    }

    public NotificationEvent(
            String eventType,
            Long studentId,
            String studentUsername,
            Long episodeId,
            String episodeTitle,
            String summaryText,
            String payloadJson) {
        this.eventType = eventType;
        this.studentId = studentId;
        this.studentUsername = studentUsername;
        this.episodeId = episodeId;
        this.episodeTitle = episodeTitle;
        this.summaryText = summaryText;
        this.payloadJson = payloadJson;
        this.createdAt = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }
    public String getStudentUsername() { return studentUsername; }
    public void setStudentUsername(String studentUsername) { this.studentUsername = studentUsername; }
    public Long getEpisodeId() { return episodeId; }
    public void setEpisodeId(Long episodeId) { this.episodeId = episodeId; }
    public String getEpisodeTitle() { return episodeTitle; }
    public void setEpisodeTitle(String episodeTitle) { this.episodeTitle = episodeTitle; }
    public String getSummaryText() { return summaryText; }
    public void setSummaryText(String summaryText) { this.summaryText = summaryText; }
    public String getPayloadJson() { return payloadJson; }
    public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReadAt() { return readAt; }
    public void setReadAt(Instant readAt) { this.readAt = readAt; }
    public boolean isUnread() { return readAt == null; }
}
