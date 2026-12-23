// Repository for querying and updating async quiz GenerationJob entities.
package com.arabicquest.repository;

import com.arabicquest.model.GenerationJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface GenerationJobRepository extends JpaRepository<GenerationJob, Long> {

    @Query("SELECT j FROM GenerationJob j JOIN FETCH j.episode WHERE j.id = :id")
    Optional<GenerationJob> findByIdWithEpisode(@Param("id") Long id);

    @Query("""
            SELECT j.id AS id,
                   j.episode.id AS episodeId,
                   j.writerModel AS writerModel,
                   j.status AS status,
                   j.stage AS stage,
                   j.progress AS progress,
                   j.autoTriggered AS autoTriggered,
                   j.savedCount AS savedCount,
                   j.sanitizedError AS sanitizedError,
                   j.createdAt AS createdAt,
                   j.startedAt AS startedAt,
                   j.updatedAt AS updatedAt,
                   j.completedAt AS completedAt
            FROM GenerationJob j
            WHERE j.id = :id
            """)
    Optional<GenerationJobStatusProjection> findStatusById(@Param("id") Long id);

    boolean existsByEpisodeIdAndStatusIn(Long episodeId, Collection<String> statuses);

    List<GenerationJob> findByEpisodeIdAndStatusInOrderByCreatedAtDesc(Long episodeId, Collection<String> statuses);

    List<GenerationJob> findByStatusIn(Collection<String> statuses);

    List<GenerationJob> findByEpisodeIdOrderByCreatedAtDesc(Long episodeId);

    long countByStatusAndStageNotAndCompletedAtAfter(String status, String stage, LocalDateTime since);

    @Query("SELECT j.id AS id, j.episode.id AS episodeId, j.episode.title AS episodeTitle, " +
           "j.episode.playlist.id AS courseId, j.episode.episodeNumber AS episodeNumber, j.status AS status, j.stage AS stage, " +
           "j.progress AS progress, j.sanitizedError AS sanitizedError, j.createdAt AS createdAt, j.updatedAt AS updatedAt " +
           "FROM GenerationJob j WHERE j.boardHidden IS NULL OR j.boardHidden = false " +
           "ORDER BY CASE WHEN j.status IN ('RUNNING','QUEUED') THEN 0 ELSE 1 END, j.createdAt DESC, j.id DESC")
    List<GenerationJobBoardRow> findRecentBoard(org.springframework.data.domain.Pageable pageable);

    long countByStatusIn(Collection<String> statuses);

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE GenerationJob j SET j.boardHidden=true WHERE (j.boardHidden IS NULL OR j.boardHidden=false) " +
           "AND j.status IN ('DONE','SUCCEEDED','COMPLETED','FAILED')")
    int hideFinished();

    @Query("SELECT COUNT(j) FROM GenerationJob j WHERE j.episode.id = :episodeId AND j.autoTriggered = true AND j.createdAt >= :since")
    long countAutoAttemptsSince(@Param("episodeId") Long episodeId, @Param("since") LocalDateTime since);
}
