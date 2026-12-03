package com.arabicquest.repository;

import com.arabicquest.model.StudentGoalProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface StudentGoalProfileRepository extends JpaRepository<StudentGoalProfile, Long> {
    Optional<StudentGoalProfile> findByStudentId(Long studentId);
}
