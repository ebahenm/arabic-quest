// Stores cosmetic milestone badges earned by a student (FIRST_EPISODE, FIVE_PASSED, SEVEN_DAY_STREAK, TWENTY_FIVE_PASSED, COURSE_COMPLETE).
package com.arabicquest.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "student_badge_awards", uniqueConstraints = @UniqueConstraint(columnNames = {"student_id", "badge_code"}))
public class StudentBadgeAward {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "badge_code", nullable = false, length = 48)
    private String badgeCode;

    @Column(name = "awarded_at", nullable = false)
    private Instant awardedAt = Instant.now();

    public StudentBadgeAward() {}

    public StudentBadgeAward(Long studentId, String badgeCode) {
        this.studentId = studentId;
        this.badgeCode = badgeCode;
        this.awardedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getStudentId() { return studentId; }
    public String getBadgeCode() { return badgeCode; }
    public Instant getAwardedAt() { return awardedAt; }
}
