// Repository for private admin-only student notes.
package com.arabicquest.repository;

import com.arabicquest.model.StudentAdminNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
public interface StudentAdminNoteRepository extends JpaRepository<StudentAdminNote, Long> {

    Optional<StudentAdminNote> findByStudentId(Long studentId);

    @Transactional
    void deleteByStudentId(Long studentId);
}
