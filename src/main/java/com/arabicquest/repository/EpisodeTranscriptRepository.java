// Repository for accessing admin-only EpisodeTranscript records by episode ID.
package com.arabicquest.repository;

import com.arabicquest.model.EpisodeTranscript;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EpisodeTranscriptRepository extends JpaRepository<EpisodeTranscript, Long> {
    Optional<EpisodeTranscript> findByEpisodeId(Long episodeId);

    boolean existsByEpisodeId(Long episodeId);

    @Query("""
            select t.id as id,
                   t.episode.id as episodeId,
                   t.source as source,
                   t.wordCount as wordCount,
                   t.qualityStatus as qualityStatus,
                   t.useAnyway as useAnyway,
                   t.sourceUrl as sourceUrl,
                   t.uploadedAt as uploadedAt
            from EpisodeTranscript t
            where t.episode.id = :episodeId
            """)
    Optional<EpisodeTranscriptSummaryProjection> findSummaryByEpisodeId(@Param("episodeId") Long episodeId);

    @Query("""
            select t.id as id,
                   t.episode.id as episodeId,
                   t.source as source,
                   t.wordCount as wordCount,
                   t.qualityStatus as qualityStatus,
                   t.useAnyway as useAnyway,
                   t.sourceUrl as sourceUrl,
                   t.uploadedAt as uploadedAt
            from EpisodeTranscript t
            where t.episode.id in :episodeIds
            """)
    java.util.List<EpisodeTranscriptSummaryProjection> findSummariesByEpisodeIdIn(@Param("episodeIds") java.util.Collection<Long> episodeIds);

    void deleteByEpisodeId(Long episodeId);
}
