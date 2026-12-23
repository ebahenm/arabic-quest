// Read library administration summaries and edit only the owner's unpublished metadata.
package com.arabicquest.repository;

import com.arabicquest.model.LibraryBook.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public class LibraryAdminRepository {
    public record Counts(long total, long published, long personal, long activeReaders) {}
    public record Popular(String book, String chapter, long highlights) {}
    public record Edition(UUID id, Metadata metadata, License license, Status status, boolean editable) {}

    private final JdbcTemplate db;

    public LibraryAdminRepository(JdbcTemplate db) {
        this.db = db;
    }

    public Counts counts() {
        return db.queryForObject("""
            SELECT COUNT(*), COUNT(CASE WHEN status='PUBLISHED' THEN 1 END),
                COUNT(CASE WHEN license_type='PRIVATE_PERSONAL_ONLY' THEN 1 END),
                (SELECT COUNT(DISTINCT reader_id) FROM library_reading_progress WHERE reading_day>=?)
            FROM library_book
            """, (rs, row) -> new Counts(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)),
                LocalDate.now().minusDays(29));
    }

    public List<Popular> popular() {
        return db.query("""
            SELECT b.title, c.title, COUNT(*) AS hits
            FROM library_highlight h JOIN library_chapter c ON c.book_id=h.book_id
              AND h.chunk_id>=c.first_chunk AND h.chunk_id<c.first_chunk+c.chunk_count
            JOIN library_book b ON b.id=c.book_id
            WHERE b.status='PUBLISHED'
            GROUP BY b.id, b.title, c.chapter_no, c.title
            ORDER BY hits DESC, b.title, c.chapter_no LIMIT 5
            """, (rs, row) -> new Popular(rs.getString(1), rs.getString(2), rs.getLong(3)));
    }

    public List<Edition> editions(Long owner) {
        return db.query("""
            SELECT id,title,author,category,license_type,source_url,edition_note,license_verified_by_admin,status,introduction
            FROM library_book WHERE owner_id=? OR status='PUBLISHED' ORDER BY created_at DESC, id
            """, (rs, row) -> {
            String type = rs.getString(5);
            Status status = Status.valueOf(rs.getString(9));
            return new Edition(UUID.fromString(rs.getString(1)),
                    new Metadata(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString("introduction")),
                    new License(type == null ? null : LicenseType.valueOf(type), rs.getString(6),
                            rs.getString(7), rs.getBoolean(8)), status, status == Status.DRAFT);
        }, owner);
    }

    public void lockDraft(UUID id, Long owner) {
        var rows = db.query("""
            SELECT id FROM library_book WHERE id=? AND owner_id=? AND status='DRAFT' FOR UPDATE
            """, (rs, row) -> rs.getString(1), id.toString(), owner);
        if (rows.isEmpty()) throw new SecurityException("Only your own drafts can be changed.");
    }

    public void edit(UUID id, Long owner, Metadata meta, License license) {
        int changed = db.update("""
            UPDATE library_book SET title=?, author=?, category=?, introduction=?, license_type=?, source_url=?, edition_note=?,
                license_verified_by_admin=FALSE WHERE id=? AND owner_id=? AND status='DRAFT'
            """, meta.title(), meta.author(), meta.category(), meta.introduction(), license.licenseType().name(),
                license.sourceUrl(), license.editionNote(), id.toString(), owner);
        if (changed != 1) throw new IllegalStateException("Reload the edition before saving.");
    }
}
