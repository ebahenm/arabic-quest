// Read resume positions and keep chapter progress and bookmarks isolated by reader and book.
package com.arabicquest.repository;

import com.arabicquest.model.ReaderState.Bookmark;
import com.arabicquest.model.ReaderState.Position;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
public class ReaderStateRepository {
    private final JdbcTemplate db;

    public ReaderStateRepository(JdbcTemplate db) { this.db = db; }

    public Position latest(Long reader, UUID book) {
        return db.query("""
            SELECT chunk_id, page_fraction FROM library_reading_progress
            WHERE reader_id=? AND book_id=? ORDER BY reading_day DESC LIMIT 1
            """, (rs, row) -> new Position(rs.getInt(1), rs.getDouble(2)), reader, book.toString())
                .stream().findFirst().orElse(null);
    }

    public Map<Integer, Double> completion(Long reader, UUID book) {
        Map<Integer, Double> result = new HashMap<>();
        db.query("""
            SELECT first_chunk, reached FROM library_chapter_progress WHERE reader_id=? AND book_id=?
            """, rs -> { result.put(rs.getInt(1), rs.getDouble(2)); }, reader, book.toString());
        return result;
    }

    // The daily progress write already holds the reader row lock for this transaction.
    public void advance(Long reader, UUID book, Position position) {
        db.query("""
            SELECT first_chunk, chunk_count FROM library_chapter
            WHERE book_id=? AND first_chunk <= ? AND first_chunk + chunk_count > ?
            """, rs -> {
                int first = rs.getInt(1);
                double reached = (position.chunkId() - first + position.pageFraction()) / rs.getInt(2);
                int changed = db.update("""
                    UPDATE library_chapter_progress SET reached=GREATEST(reached, ?)
                    WHERE reader_id=? AND book_id=? AND first_chunk=?
                    """, reached, reader, book.toString(), first);
                if (changed == 0) db.update("""
                    INSERT INTO library_chapter_progress (reader_id, book_id, first_chunk, reached) VALUES (?,?,?,?)
                    """, reader, book.toString(), first, reached);
            }, book.toString(), position.chunkId(), position.chunkId());
    }

    public List<Bookmark> bookmarks(Long reader, UUID book) {
        return db.query("""
            SELECT id, chunk_id, page_fraction FROM library_bookmark
            WHERE reader_id=? AND book_id=? ORDER BY chunk_id,page_fraction
            """, (rs, row) -> new Bookmark(rs.getLong(1), rs.getInt(2), rs.getDouble(3)), reader, book.toString());
    }

    public void lockReader(Long reader) {
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE", Long.class, reader);
    }

    public void add(Long reader, UUID book, Position position) {
        lockReader(reader);
        db.update("""
            INSERT INTO library_bookmark (reader_id, book_id, chunk_id, page_fraction)
            SELECT ?,?,?,? WHERE NOT EXISTS (SELECT 1 FROM library_bookmark
            WHERE reader_id=? AND book_id=? AND chunk_id=? AND page_fraction=?)
            """, reader, book.toString(), position.chunkId(), position.pageFraction(),
                reader, book.toString(), position.chunkId(), position.pageFraction());
    }

    public void remove(Long reader, UUID book, long bookmark) {
        db.update("DELETE FROM library_bookmark WHERE reader_id=? AND book_id=? AND id=?",
                reader, book.toString(), bookmark);
    }
}
