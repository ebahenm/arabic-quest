// Coalesce reading events into one position per reader, day and book for journey streaks.
package com.arabicquest.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.*;

@Repository
public class LibraryProgressRepository {
    private final JdbcTemplate db;

    public LibraryProgressRepository(JdbcTemplate db) { this.db = db; }

    @Transactional
    public void save(Long reader, UUID book, int chunk, double fraction) {
        LocalDate today = LocalDate.now();
        String id = book.toString();
        // Serialize concurrent first writes from two devices on both H2 and PostgreSQL.
        db.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, reader);
        int updated = db.update("""
                UPDATE library_reading_progress SET chunk_id=?, page_fraction=?, updated_at=CURRENT_TIMESTAMP
                WHERE reader_id=? AND book_id=? AND reading_day=?
                """, chunk, fraction, reader, id, today);
        if (updated == 0) {
            db.update("""
                INSERT INTO library_reading_progress (reader_id, book_id, reading_day, chunk_id, page_fraction)
                VALUES (?,?,?,?,?)
                """, reader, id, today, chunk, fraction);
        }
    }

    public List<LocalDate> activeDays(Long reader) {
        return db.query("SELECT DISTINCT reading_day FROM library_reading_progress WHERE reader_id=?",
                (rs, row) -> rs.getDate(1).toLocalDate(), reader);
    }
}
