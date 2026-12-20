// Read and write external-watch requests inside the service's student and review locks.
package com.arabicquest.repository;

import com.arabicquest.model.UnlockRequest;
import com.arabicquest.model.UnlockRequest.Status;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.*;

@Repository
public class UnlockRequestRepository {
    private final JdbcTemplate db;
    private final RowMapper<UnlockRequest> row = (rs, index) -> new UnlockRequest(
            rs.getLong("id"), rs.getLong("student_id"), rs.getLong("episode_id"),
            rs.getTimestamp("created_at").toLocalDateTime(), Status.valueOf(rs.getString("status")));

    public UnlockRequestRepository(JdbcTemplate db) { this.db = db; }

    public Optional<UnlockRequest> latest(long student, long episode) {
        return db.query("""
            SELECT * FROM unlock_request WHERE student_id=? AND episode_id=? ORDER BY id DESC LIMIT 1
            """, row, student, episode).stream().findFirst();
    }

    public int count(long student, LocalDateTime start, LocalDateTime end) {
        return db.queryForObject("""
            SELECT COUNT(*) FROM unlock_request WHERE student_id=? AND created_at>=? AND created_at<?
            """, Integer.class, student, start, end);
    }

    public UnlockRequest create(long student, long episode, LocalDateTime time) {
        db.update("INSERT INTO unlock_request(student_id,episode_id,created_at,status) VALUES (?,?,?,'PENDING')",
                student, episode, time);
        return latest(student, episode).orElseThrow();
    }

    public record Pending(long id, String username, String title, LocalDateTime createdAt) {}

    public List<Pending> pending() {
        return db.query("""
            SELECT r.id, u.username, e.title, r.created_at FROM unlock_request r
            JOIN users u ON u.id=r.student_id JOIN episodes e ON e.id=r.episode_id
            WHERE r.status='PENDING' ORDER BY r.id LIMIT 30
            """, (rs, index) -> new Pending(rs.getLong(1), rs.getString(2),
                rs.getString(3), rs.getTimestamp(4).toLocalDateTime()));
    }

    public UnlockRequest lock(long id) {
        return db.query("SELECT * FROM unlock_request WHERE id=? FOR UPDATE", row, id)
                .stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Request not found."));
    }

    public void finish(long id, Status status) {
        db.update("UPDATE unlock_request SET status=? WHERE id=?", status.name(), id);
    }
}
