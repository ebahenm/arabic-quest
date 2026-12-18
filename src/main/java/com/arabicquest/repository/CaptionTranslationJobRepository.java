// Read translation jobs with active work first so the limited board can detect when to stop polling.
package com.arabicquest.repository;

import com.arabicquest.model.CaptionTranslationJob;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CaptionTranslationJobRepository extends JpaRepository<CaptionTranslationJob, Long> {

    @Query("SELECT j FROM CaptionTranslationJob j JOIN FETCH j.episode WHERE j.id = :id")
    Optional<CaptionTranslationJob> findByIdWithEpisode(@Param("id") Long id);

    List<CaptionTranslationJob> findByEpisodeIdAndStatusInOrderByCreatedAtDesc(Long episodeId, Collection<String> statuses);

    int countByStatusIn(Collection<String> statuses);

    List<CaptionTranslationJob> findByStatusIn(Collection<String> statuses);

    @Query("""
            SELECT j.id, j.episode.id, j.episode.episodeNumber, j.episode.title,
                   j.status, j.stage, j.progress, j.provider,
                   j.completedBatches, j.totalBatches, j.cueCount,
                   j.sanitizedError, j.createdAt
            FROM CaptionTranslationJob j
            ORDER BY CASE WHEN j.status = 'RUNNING' THEN 0 WHEN j.status = 'QUEUED' THEN 1 ELSE 2 END,
                     j.createdAt DESC, j.id DESC
            """)
    List<Object[]> findRecentBoardRows(Pageable pageable);
}
