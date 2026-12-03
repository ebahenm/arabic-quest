package com.arabicquest.repository;

import com.arabicquest.model.StudentBadgeAward;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StudentBadgeAwardRepository extends JpaRepository<StudentBadgeAward, Long> {
    List<StudentBadgeAward> findByStudentIdOrderByAwardedAtAsc(Long studentId);
    boolean existsByStudentIdAndBadgeCode(Long studentId, String badgeCode);
}
