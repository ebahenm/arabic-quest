// JPA entity storing non-sensitive in-app banner fallback notifications for students without Web Push or on iOS browsers.
package com.arabicquest.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "student_banner_notifications")
public class StudentBannerNotification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(name = "episode_id")
    private Long episodeId;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "body", nullable = false, length = 350)
    private String body;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "dismissed_at")
    private Instant dismissedAt;

    public StudentBannerNotification() {
    }

    public StudentBannerNotification(Long studentId, String eventType, Long episodeId, String title, String body) {
        this.studentId = studentId;
        this.eventType = eventType;
        this.episodeId = episodeId;
        this.title = title;
        this.body = body;
        this.createdAt = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public Long getStudentId() { return studentId; }
    public String getEventType() { return eventType; }
    public Long getEpisodeId() { return episodeId; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDismissedAt() { return dismissedAt; }
    public void setDismissedAt(Instant dismissedAt) { this.dismissedAt = dismissedAt; }
}
