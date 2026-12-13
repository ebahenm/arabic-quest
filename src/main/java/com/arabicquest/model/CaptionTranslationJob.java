// Persisted background job tracking AI caption translation progress per episode across restarts.
package com.arabicquest.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "caption_translation_job")
public class CaptionTranslationJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "episode_id", nullable = false)
    @JsonIgnore
    private Episode episode;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "QUEUED";

    @Column(name = "stage", length = 60)
    private String stage = "QUEUED";

    @Column(name = "progress")
    private Integer progress = 0;

    @Column(name = "provider", length = 30)
    private String provider = "GEMINI";

    @Column(name = "total_batches")
    private Integer totalBatches = 0;

    @Column(name = "completed_batches")
    private Integer completedBatches = 0;

    @Column(name = "cue_count")
    private Integer cueCount = 0;

    @Column(name = "sanitized_error", columnDefinition = "TEXT")
    private String sanitizedError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    public CaptionTranslationJob() {}

    public CaptionTranslationJob(Episode episode) {
        this.episode = episode;
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public Episode getEpisode() { return episode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getStage() { return stage; }
    public void setStage(String stage) { this.stage = stage; }
    public Integer getProgress() { return progress; }
    public void setProgress(Integer progress) { this.progress = progress; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public Integer getTotalBatches() { return totalBatches; }
    public void setTotalBatches(Integer totalBatches) { this.totalBatches = totalBatches; }
    public Integer getCompletedBatches() { return completedBatches; }
    public void setCompletedBatches(Integer completedBatches) { this.completedBatches = completedBatches; }
    public Integer getCueCount() { return cueCount; }
    public void setCueCount(Integer cueCount) { this.cueCount = cueCount; }
    public String getSanitizedError() { return sanitizedError; }
    public void setSanitizedError(String sanitizedError) { this.sanitizedError = sanitizedError; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
}
