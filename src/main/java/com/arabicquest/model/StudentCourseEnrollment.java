// One explicitly assigned course for a student.
package com.arabicquest.model;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import java.time.LocalDateTime;

@Entity
@Table(name = "student_course_enrollment", uniqueConstraints =
        @UniqueConstraint(columnNames = {"student_id", "course_id"}))
public class StudentCourseEnrollment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Playlist course;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected StudentCourseEnrollment() {}

    public StudentCourseEnrollment(User student, Playlist course) {
        this.student = student;
        this.course = course;
    }

    public Long getId() { return id; }
    public User getStudent() { return student; }
    public Playlist getCourse() { return course; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
