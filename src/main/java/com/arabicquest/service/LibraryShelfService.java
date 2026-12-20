// Apply the reader's license checks and expose only shelf metadata, progress and the latest unfinished book.
package com.arabicquest.service;

import com.arabicquest.model.LibraryBook.LicenseType;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryBookRepository;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class LibraryShelfService {
    public record Entry(UUID id, String title, String author, String category, LicenseType licenseType,
                        long wordCount, int percent, boolean started) {}
    public record Shelf(boolean signedIn, Long readerId, UUID resumeId, List<Entry> books) {}

    private final LibraryBookRepository books;
    private final LibraryAccess access;

    public LibraryShelfService(LibraryBookRepository books, LibraryAccess access) {
        this.books = books;
        this.access = access;
    }

    public Shelf forReader(User reader) {
        if (reader != null && !reader.isEnabled()) throw new SecurityException("Sign in again.");
        List<Entry> entries = new ArrayList<>();
        UUID resume = null;
        for (var row : books.shelf(reader == null ? null : reader.getId())) {
            var book = row.book();
            if (!access.canRead(reader, book)) continue;
            var metadata = book.metadata();
            int percent = (int) Math.floor(100 * row.reachedWords() / row.words());
            if (resume == null && row.started() && percent < 100) resume = book.id();
            entries.add(new Entry(book.id(), metadata.title(), metadata.author(), metadata.category(),
                    book.license().licenseType(), row.words(), percent, row.started()));
        }
        return new Shelf(reader != null, reader == null ? null : reader.getId(), resume, entries);
    }
}
