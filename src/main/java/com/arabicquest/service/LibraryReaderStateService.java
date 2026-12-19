// Combine authorized book metadata with account-specific progress and private bookmarks.
package com.arabicquest.service;

import com.arabicquest.model.ReaderState;
import com.arabicquest.model.ReaderState.*;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryBookRepository;
import com.arabicquest.repository.ReaderStateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@Transactional
public class LibraryReaderStateService {
    private final LibraryBookRepository books;
    private final LibraryReadingService reading;
    private final ReaderStateRepository state;

    public LibraryReaderStateService(LibraryBookRepository books, LibraryReadingService reading, ReaderStateRepository state) {
        this.books = books;
        this.reading = reading;
        this.state = state;
    }

    @Transactional(readOnly = true)
    public ReaderState open(User reader, UUID id) {
        var chapters = reading.chapters(reader, id);
        var metadata = books.find(id).metadata();
        if (reader == null) return new ReaderState(metadata, chapters, false, null, Map.of(), List.of());
        Long user = reader.getId();
        return new ReaderState(metadata, chapters, true, state.latest(user, id),
                state.completion(user, id), state.bookmarks(user, id));
    }

    private void requireAccount(User reader) {
        if (reader == null || reader.getId() == null || !reader.isEnabled()) throw new SecurityException("Sign in to save.");
    }

    public List<Bookmark> addBookmark(User reader, UUID id, Position position) {
        requireAccount(reader);
        boolean valid = reading.chapters(reader, id).stream().anyMatch(c ->
                position.chunkId() >= c.firstChunk() && position.chunkId() - c.firstChunk() < c.chunkCount());
        if (!valid) throw new IllegalArgumentException("Invalid reading position.");
        state.add(reader.getId(), id, position);
        return state.bookmarks(reader.getId(), id);
    }

    public List<Bookmark> removeBookmark(User reader, UUID id, long bookmarkId) {
        requireAccount(reader);
        reading.chapters(reader, id);
        state.remove(reader.getId(), id, bookmarkId);
        return state.bookmarks(reader.getId(), id);
    }

    public void save(User reader, UUID id, Position position) {
        reading.recordReading(reader, id, position.chunkId(), position.pageFraction());
        state.advance(reader.getId(), id, position);
    }
}
