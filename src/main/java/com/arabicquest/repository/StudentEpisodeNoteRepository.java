package com.arabicquest.repository;

import com.arabicquest.model.StudentEpisodeNote;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface StudentEpisodeNoteRepository extends JpaRepository<StudentEpisodeNote, Long> {
    Optional<StudentEpisodeNote> findByStudentIdAndEpisodeId(Long studentId, Long episodeId);
}
