// Authorize each manifest, chunk, search and reading event without fetching unrelated book objects.
package com.arabicquest.service;

import com.arabicquest.model.LibraryBook;
import com.arabicquest.model.LibraryBook.Chapter;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryBookRepository;
import com.arabicquest.repository.LibraryProgressRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class LibraryReadingService {
    private final LibraryBookRepository books;
    private final LibraryProgressRepository progress;
    private final LibraryAccess access;
    private final ClasspathLibraryStorage bundled;
    private final S3LibraryStorage uploads;
    private final ObjectMapper json;

    public LibraryReadingService(LibraryBookRepository books, LibraryProgressRepository progress, LibraryAccess access,
                                 ClasspathLibraryStorage bundled, S3LibraryStorage uploads, ObjectMapper json) {
        this.books = books;
        this.progress = progress;
        this.access = access;
        this.bundled = bundled;
        this.uploads = uploads;
        this.json = json;
    }

    private LibraryStorage authorize(User reader, UUID id) {
        LibraryBook book = books.find(id);
        access.requireRead(reader, book);
        return book.storage() == LibraryBook.Storage.CLASSPATH ? bundled : uploads;
    }

    public List<Chapter> chapters(User reader, UUID id) {
        authorize(reader, id);
        return books.chapters(id);
    }

    private LibraryStorage requireChunk(User reader, UUID id, int chunk) {
        LibraryStorage storage = authorize(reader, id);
        boolean exists = books.chapters(id).stream().anyMatch(chapter ->
                chunk >= chapter.firstChunk() && chunk - chapter.firstChunk() < chapter.chunkCount());
        if (!exists) throw new IllegalArgumentException("Library chunk not found.");
        return storage;
    }

    public String chunk(User reader, UUID id, int chunk) {
        return requireChunk(reader, id, chunk).read(id + "/" + chunk + ".html");
    }

    public List<Integer> search(User reader, UUID id, String query) {
        LibraryStorage storage = authorize(reader, id);
        if (query == null || query.isBlank()) return List.of();
        if (query.length() > 256) throw new IllegalArgumentException("Search query too long.");
        try {
            Map<String, List<Integer>> index = json.readValue(storage.read(id + "/index.json"), new TypeReference<>() {});
            return ArabicBookIndex.search(index, query);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unreadable library index.", ex);
        }
    }

    public void recordReading(User reader, UUID id, int chunk, double fraction) {
        if (reader == null || reader.getId() == null || !reader.isEnabled()) throw new SecurityException("Sign in to save progress.");
        if (!Double.isFinite(fraction) || fraction < 0 || fraction > 1) throw new IllegalArgumentException("Invalid reading position.");
        requireChunk(reader, id, chunk);
        progress.save(reader.getId(), id, chunk, fraction);
    }
}
