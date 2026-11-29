// Lightweight status projection for polling GenerationJob without joining Episode or Quiz entities.
package com.arabicquest.repository;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

public interface GenerationJobStatusProjection {
    Long getId();
    Long getEpisodeId();
    String getWriterModel();
    String getStatus();
    String getStage();
    Integer getProgress();
    Boolean getAutoTriggered();
    Integer getSavedCount();
    String getSanitizedError();
    LocalDateTime getCreatedAt();
    LocalDateTime getStartedAt();
    LocalDateTime getUpdatedAt();
    LocalDateTime getCompletedAt();

    default Map<String, Object> toDto() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("jobId", getId());
        map.put("episodeId", getEpisodeId());
        map.put("writerModel", getWriterModel());
        map.put("status", getStatus());
        map.put("stage", getStage());
        map.put("progress", getProgress() != null ? getProgress() : 0);
        map.put("autoTriggered", Boolean.TRUE.equals(getAutoTriggered()));
        map.put("savedCount", getSavedCount() != null ? getSavedCount() : 0);
        map.put("sanitizedError", getSanitizedError());
        map.put("createdAt", getCreatedAt() != null ? getCreatedAt().toString() : null);
        map.put("startedAt", getStartedAt() != null ? getStartedAt().toString() : null);
        map.put("updatedAt", getUpdatedAt() != null ? getUpdatedAt().toString() : null);
        map.put("completedAt", getCompletedAt() != null ? getCompletedAt().toString() : null);
        return map;
    }
}
