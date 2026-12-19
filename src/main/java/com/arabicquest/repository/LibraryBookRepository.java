// Persist book metadata and chunk ranges only. This repository never accepts book text or search data.
package com.arabicquest.repository;

import com.arabicquest.model.LibraryBook;
import com.arabicquest.model.LibraryBook.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Repository
public class LibraryBookRepository {
    private final JdbcTemplate db;

    public LibraryBookRepository(JdbcTemplate db) { this.db = db; }

    @Transactional
    public void insertDraft(LibraryBook book, List<Chapter> chapters) {
        if (chapters.isEmpty()) throw new IllegalArgumentException("A book needs chapters.");
        Metadata meta = book.metadata();
        License license = book.license();
        db.update("""
            INSERT INTO library_book (id,owner_id,title,author,category,storage_kind,license_type,source_url,edition_note)
            VALUES (?,?,?,?,?,?,?,?,?)
            """, book.id().toString(), book.ownerId(), meta.title(), meta.author(), meta.category(), book.storage().name(),
                license.licenseType() == null ? null : license.licenseType().name(), license.sourceUrl(), license.editionNote());
        int ordinal = 0;
        int next = 1;
        for (Chapter chapter : chapters) {
            if (chapter.firstChunk() != next) throw new IllegalArgumentException("Invalid chapter chunk range.");
            next = Math.addExact(next, chapter.chunkCount());
            db.update("""
                INSERT INTO library_chapter (book_id,chapter_no,title,first_chunk,chunk_count,word_count)
                VALUES (?,?,?,?,?,?)
                """, book.id().toString(), ++ordinal, chapter.title(), chapter.firstChunk(),
                    chapter.chunkCount(), chapter.wordCount());
        }
    }

    public LibraryBook find(UUID id) {
        return db.query("SELECT * FROM library_book WHERE id = ?", (rs, row) -> {
            String type = rs.getString("license_type");
            var license = new License(type == null ? null : LicenseType.valueOf(type), rs.getString("source_url"),
                    rs.getString("edition_note"), rs.getBoolean("license_verified_by_admin"));
            var meta = new Metadata(rs.getString("title"), rs.getString("author"), rs.getString("category"));
            return new LibraryBook(id, rs.getObject("owner_id", Long.class), meta,
                    Storage.valueOf(rs.getString("storage_kind")), Status.valueOf(rs.getString("status")), license);
        }, id.toString()).stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Book not found."));
    }

    public List<Chapter> chapters(UUID id) {
        return db.query("""
            SELECT title, first_chunk, chunk_count, word_count FROM library_chapter
            WHERE book_id = ? ORDER BY chapter_no
            """, (rs, row) -> new Chapter(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4)), id.toString());
    }

    public void publish(UUID id, License license) {
        int updated = db.update("""
            UPDATE library_book SET status='PUBLISHED', license_type=?, source_url=?, edition_note=?,
                license_verified_by_admin=?
            WHERE id=? AND status='DRAFT' AND (license_type IS NULL OR license_type <> 'PRIVATE_PERSONAL_ONLY')
            """, license.licenseType().name(), license.sourceUrl(), license.editionNote(),
                license.licenseVerifiedByAdmin(), id.toString());
        if (updated != 1) throw new IllegalStateException("Book is not a publishable draft.");
    }
}
