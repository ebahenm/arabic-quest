// Course/playlist entity storing title, YouTube playlist ID, unified episode reward rate, and completion bonus.
package com.arabicquest.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "playlists")
public class Playlist {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "youtube_playlist_id", nullable = false, unique = true, length = 100)
    private String youtubePlaylistId;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "cover_image_url", length = 1000)
    private String coverImageUrl;

    @Column(name = "published")
    private Boolean published = false;

    @Column(name = "archived")
    private Boolean archived = false;

    @Column(name = "sort_order")
    private Integer sortOrder = 0;

    @Column(name = "arabic_reward_rate", nullable = false, precision = 10, scale = 2)
    private BigDecimal arabicRewardRate = new BigDecimal("15.00");

    @Column(name = "english_reward_rate", nullable = false, precision = 10, scale = 2)
    private BigDecimal englishRewardRate = new BigDecimal("15.00");

    @Column(name = "completion_bonus", nullable = false, precision = 10, scale = 2)
    private BigDecimal completionBonus = new BigDecimal("100.00");

    @Column(name = "min_episodes_for_bonus")
    private Integer minEpisodesForBonus = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "completion_mode", length = 32)
    private CourseCompletionMode completionMode = CourseCompletionMode.QUIZ_AND_REFLECTION;

    @JsonIgnore
    @OneToMany(mappedBy = "playlist", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("episodeNumber ASC")
    private List<Episode> episodes = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public Playlist() {
    }

    public Playlist(String title, String youtubePlaylistId, String description) {
        this.title = title;
        this.youtubePlaylistId = youtubePlaylistId;
        this.description = description;
        this.published = false;
        this.archived = false;
        this.sortOrder = 0;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.published == null) {
            this.published = false;
        }
        if (this.archived == null) {
            this.archived = false;
        }
        if (this.sortOrder == null) {
            this.sortOrder = 0;
        }
        if (this.arabicRewardRate == null) {
            this.arabicRewardRate = new BigDecimal("15.00");
        }
        if (this.englishRewardRate == null) {
            this.englishRewardRate = new BigDecimal("15.00");
        }
        if (this.completionBonus == null) {
            this.completionBonus = new BigDecimal("100.00");
        }
        if (this.minEpisodesForBonus == null) {
            this.minEpisodesForBonus = 1;
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getYoutubePlaylistId() {
        return youtubePlaylistId;
    }

    public void setYoutubePlaylistId(String youtubePlaylistId) {
        this.youtubePlaylistId = youtubePlaylistId;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCoverImageUrl() {
        return coverImageUrl;
    }

    public void setCoverImageUrl(String coverImageUrl) {
        this.coverImageUrl = coverImageUrl;
    }

    public boolean isPublished() {
        return Boolean.TRUE.equals(published);
    }

    public void setPublished(Boolean published) {
        this.published = published != null ? published : false;
    }

    public boolean isArchived() {
        return Boolean.TRUE.equals(archived);
    }

    public void setArchived(Boolean archived) {
        this.archived = archived != null ? archived : false;
    }

    public int getSortOrder() {
        return sortOrder != null ? sortOrder : 0;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder != null ? sortOrder : 0;
    }

    /** Single unified episode reward rate, synced with legacy dual-mode columns for backward compatibility. */
    public BigDecimal getEpisodeReward() {
        if (arabicRewardRate != null) {
            return arabicRewardRate;
        }
        return englishRewardRate != null ? englishRewardRate : new BigDecimal("15.00");
    }

    public void setEpisodeReward(BigDecimal episodeReward) {
        BigDecimal resolved = episodeReward != null ? episodeReward : new BigDecimal("15.00");
        this.arabicRewardRate = resolved;
        this.englishRewardRate = resolved;
    }

    public BigDecimal getArabicRewardRate() {
        return arabicRewardRate;
    }

    public void setArabicRewardRate(BigDecimal arabicRewardRate) {
        this.arabicRewardRate = arabicRewardRate;
    }

    public BigDecimal getRateArabicSub() {
        return arabicRewardRate;
    }

    public void setRateArabicSub(BigDecimal rateArabicSub) {
        this.arabicRewardRate = rateArabicSub;
    }

    public BigDecimal getEnglishRewardRate() {
        return englishRewardRate;
    }

    public void setEnglishRewardRate(BigDecimal englishRewardRate) {
        this.englishRewardRate = englishRewardRate;
    }

    public BigDecimal getRateEnglishDub() {
        return englishRewardRate;
    }

    public void setRateEnglishDub(BigDecimal rateEnglishDub) {
        this.englishRewardRate = rateEnglishDub;
    }

    public BigDecimal getCompletionBonus() {
        return completionBonus;
    }

    public void setCompletionBonus(BigDecimal completionBonus) {
        this.completionBonus = completionBonus;
    }

    public int getMinEpisodesForBonus() {
        return minEpisodesForBonus != null && minEpisodesForBonus > 0 ? minEpisodesForBonus : 1;
    }

    public void setMinEpisodesForBonus(Integer minEpisodesForBonus) {
        this.minEpisodesForBonus = minEpisodesForBonus;
    }

    public CourseCompletionMode getCompletionMode() {
        return completionMode != null ? completionMode : CourseCompletionMode.QUIZ_AND_REFLECTION;
    }

    public void setCompletionMode(CourseCompletionMode completionMode) {
        this.completionMode = completionMode != null ? completionMode : CourseCompletionMode.QUIZ_AND_REFLECTION;
    }

    public List<Episode> getEpisodes() {
        return episodes;
    }

    public void setEpisodes(List<Episode> episodes) {
        this.episodes = episodes;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
