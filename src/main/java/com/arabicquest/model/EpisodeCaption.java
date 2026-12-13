// Stores English subtitle cues for an episode (cuesJson never selected in list/status queries).
package com.arabicquest.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "episode_english_captions")
public class EpisodeCaption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "episode_id", nullable = false, unique = true)
    @JsonIgnore
    private Episode episode;

    @JsonIgnore
    @Column(name = "cues_json", columnDefinition = "TEXT")
    private String cuesJson;

    @Column(name = "cue_count", nullable = false)
    private Integer cueCount = 0;

    @Column(name = "duration_seconds", nullable = false)
    private Integer durationSeconds = 0;

    @Column(name = "source", nullable = false, length = 20)
    private String source = "UPLOAD";

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public EpisodeCaption() {}

    public EpisodeCaption(Episode episode, String cuesJson, int cueCount, int durationSeconds, String source) {
        this.episode = episode;
        this.cuesJson = cuesJson;
        this.cueCount = Math.max(0, cueCount);
        this.durationSeconds = Math.max(0, durationSeconds);
        this.source = source != null ? source : "UPLOAD";
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Episode getEpisode() { return episode; }
    public void setEpisode(Episode episode) { this.episode = episode; }
    public String getCuesJson() { return cuesJson; }
    public void setCuesJson(String cuesJson) { this.cuesJson = cuesJson; }
    public Integer getCueCount() { return cueCount; }
    public void setCueCount(Integer cueCount) { this.cueCount = cueCount != null ? cueCount : 0; }
    public Integer getDurationSeconds() { return durationSeconds; }
    public void setDurationSeconds(Integer durationSeconds) { this.durationSeconds = durationSeconds != null ? durationSeconds : 0; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
