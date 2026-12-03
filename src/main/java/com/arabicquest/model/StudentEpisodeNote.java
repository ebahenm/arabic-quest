// Stores a student's private per-episode study notes.
package com.arabicquest.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "student_episode_notes", uniqueConstraints = @UniqueConstraint(columnNames = {"student_id", "episode_id"}))
public class StudentEpisodeNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "episode_id", nullable = false)
    private Long episodeId;

    @Column(name = "note_text", columnDefinition = "TEXT")
    private String noteText;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public StudentEpisodeNote() {}

    public StudentEpisodeNote(Long studentId, Long episodeId) {
        this.studentId = studentId;
        this.episodeId = episodeId;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getStudentId() { return studentId; }
    public Long getEpisodeId() { return episodeId; }
    public String getNoteText() { return noteText; }
    public void setNoteText(String noteText) { this.noteText = noteText; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
