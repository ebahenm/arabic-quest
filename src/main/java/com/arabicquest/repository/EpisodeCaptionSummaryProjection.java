// Projection avoiding cues_json blob reads for episode English caption status and admin lists.
package com.arabicquest.repository;

import java.time.LocalDateTime;

public interface EpisodeCaptionSummaryProjection {
    Long getId();
    Long getEpisodeId();
    String getSource();
    Integer getCueCount();
    Integer getDurationSeconds();
    LocalDateTime getCreatedAt();
}
