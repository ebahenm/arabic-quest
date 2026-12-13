package com.arabicquest.repository;

import com.arabicquest.model.EpisodeCaption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface EpisodeCaptionRepository extends JpaRepository<EpisodeCaption, Long> {

    Optional<EpisodeCaption> findByEpisodeId(Long episodeId);

    boolean existsByEpisodeId(Long episodeId);

    @Query("""
            select c.id as id,
                   c.episode.id as episodeId,
                   c.source as source,
                   c.cueCount as cueCount,
                   c.durationSeconds as durationSeconds,
                   c.createdAt as createdAt
            from EpisodeCaption c
            where c.episode.id = :episodeId
            """)
    Optional<EpisodeCaptionSummaryProjection> findSummaryByEpisodeId(@Param("episodeId") Long episodeId);

    @Query("""
            select c.id as id,
                   c.episode.id as episodeId,
                   c.source as source,
                   c.cueCount as cueCount,
                   c.durationSeconds as durationSeconds,
                   c.createdAt as createdAt
            from EpisodeCaption c
            where c.episode.id in :episodeIds
            """)
    List<EpisodeCaptionSummaryProjection> findSummariesByEpisodeIdIn(@Param("episodeIds") Collection<Long> episodeIds);
}
