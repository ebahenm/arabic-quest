// Stores a student's chosen weekly episode goal (motivation without pressure).
package com.arabicquest.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "student_goal_profiles")
public class StudentGoalProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false, unique = true)
    private Long studentId;

    @Column(name = "weekly_goal_episodes", nullable = false)
    private int weeklyGoalEpisodes = 3;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public StudentGoalProfile() {}

    public StudentGoalProfile(Long studentId) {
        this.studentId = studentId;
        this.weeklyGoalEpisodes = 3;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }
    public int getWeeklyGoalEpisodes() { return weeklyGoalEpisodes; }
    public void setWeeklyGoalEpisodes(int weeklyGoalEpisodes) { this.weeklyGoalEpisodes = weeklyGoalEpisodes; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
