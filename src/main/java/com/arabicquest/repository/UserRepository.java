package com.arabicquest.repository;

import com.arabicquest.model.Role;
import com.arabicquest.model.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByUsernameIgnoreCase(String username);
    boolean existsByUsername(String username);
    boolean existsByUsernameIgnoreCase(String username);
    boolean existsByUsernameIgnoreCaseAndIdNot(String username, Long id);
    List<User> findByRole(Role role);
    List<User> findAllByOrderByIdAsc();

    @Query("SELECT COUNT(u) FROM User u WHERE u.role = :role AND (u.enabled IS NULL OR u.enabled = true) " +
           "AND ((u.lastLoginAt IS NOT NULL AND u.lastLoginAt < :cutoff) OR (u.lastLoginAt IS NULL AND u.createdAt < :cutoff))")
    long countInactiveStudents(@Param("role") Role role, @Param("cutoff") java.time.LocalDateTime cutoff);

    @Query("SELECT u FROM User u WHERE u.role = :role AND (LOWER(u.username) LIKE :q OR LOWER(u.fullName) LIKE :q) ORDER BY u.id ASC")
    List<User> searchByRole(@Param("role") Role role, @Param("q") String likeQuery,
                            org.springframework.data.domain.Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.username = :username")
    Optional<User> findByUsernameForUpdate(@Param("username") String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    @Modifying
    @Query("UPDATE User u SET u.enabled = true WHERE u.enabled IS NULL")
    int backfillNullEnabledToTrue();
}
