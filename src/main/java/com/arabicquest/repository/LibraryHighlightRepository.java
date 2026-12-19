// Scope every highlight read and mutation to both the signed-in reader and the selected book.
package com.arabicquest.repository;

import com.arabicquest.model.LibraryHighlight;
import com.arabicquest.model.LibraryHighlight.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.UUID;

@Repository
public class LibraryHighlightRepository {
    private final JdbcTemplate db;

    public LibraryHighlightRepository(JdbcTemplate db) {
        this.db = db;
    }

    public List<LibraryHighlight> list(Long reader, UUID book) {
        return db.query("""
                SELECT id, chunk_id, normalized_quote, quote_prefix, quote_suffix, color, note
                FROM library_highlight WHERE reader_id=? AND book_id=? ORDER BY chunk_id, id
                """, (rs, row) -> new LibraryHighlight(rs.getLong(1), rs.getInt(2), rs.getString(3),
                rs.getString(4), rs.getString(5), Color.valueOf(rs.getString(6)), rs.getString(7)),
                reader, book.toString());
    }

    public void add(Long reader, UUID book, Selection selection) {
        db.update("""
                INSERT INTO library_highlight
                    (reader_id, book_id, chunk_id, normalized_quote, quote_prefix, quote_suffix, color, note)
                VALUES (?,?,?,?,?,?,?,?)
                """, reader, book.toString(), selection.chunkId(), selection.normalizedQuote(),
                selection.prefix(), selection.suffix(), selection.color().name(), selection.note());
    }

    public void edit(Long reader, UUID book, long id, Edit edit) {
        db.update("""
                UPDATE library_highlight SET color=?, note=? WHERE reader_id=? AND book_id=? AND id=?
                """, edit.color().name(), edit.note(), reader, book.toString(), id);
    }

    public void remove(Long reader, UUID book, long id) {
        db.update("DELETE FROM library_highlight WHERE reader_id=? AND book_id=? AND id=?",
                reader, book.toString(), id);
    }
}
