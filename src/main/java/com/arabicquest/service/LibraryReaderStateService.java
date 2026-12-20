// Combine authorized book metadata with account-specific progress and private bookmarks.
package com.arabicquest.service;

import com.arabicquest.model.ReaderState;
import com.arabicquest.model.LibraryHighlight;
import com.arabicquest.repository.LibraryHighlightRepository;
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
    private final LibraryHighlightRepository highlights;

    public LibraryReaderStateService(LibraryBookRepository books, LibraryReadingService reading,
                                     ReaderStateRepository state, LibraryHighlightRepository highlights) {
        this.books = books;
        this.reading = reading;
        this.state = state;
        this.highlights = highlights;
    }

    @Transactional(readOnly = true)
    public ReaderState open(User reader, UUID id) {
        var chapters = reading.chapters(reader, id);
        var book = books.find(id);
        var type = book.license().licenseType();
        if (reader == null) return new ReaderState(book.metadata(), chapters, false, null, type, null, Map.of(), List.of(), List.of());
        Long user = reader.getId();
        return new ReaderState(book.metadata(), chapters, true, user, type, state.latest(user, id),
                state.completion(user, id), state.bookmarks(user, id), highlights.list(user, id));
    }

    private void requireAccount(User reader) {
        if (reader == null || reader.getId() == null || !reader.isEnabled()) throw new SecurityException("Sign in to save.");
    }

    private void requireChunk(User reader, UUID id, int chunk) {
        requireAccount(reader);
        boolean valid = reading.chapters(reader, id).stream().anyMatch(c ->
                chunk >= c.firstChunk() && chunk - c.firstChunk() < c.chunkCount());
        if (!valid) throw new IllegalArgumentException("Invalid reading position.");
    }

    public List<LibraryHighlight> addHighlight(User reader, UUID id, LibraryHighlight.Selection selection) {
        requireChunk(reader, id, selection.chunkId());
        highlights.add(reader.getId(), id, selection);
        return highlights.list(reader.getId(), id);
    }

    public List<LibraryHighlight> editHighlight(User reader, UUID id, long key, LibraryHighlight.Edit edit) {
        requireAccount(reader);
        reading.chapters(reader, id);
        highlights.edit(reader.getId(), id, key, edit);
        return highlights.list(reader.getId(), id);
    }

    public List<LibraryHighlight> removeHighlight(User reader, UUID id, long key) {
        requireAccount(reader);
        reading.chapters(reader, id);
        highlights.remove(reader.getId(), id, key);
        return highlights.list(reader.getId(), id);
    }

    public List<Bookmark> addBookmark(User reader, UUID id, Position position) {
        requireChunk(reader, id, position.chunkId());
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
