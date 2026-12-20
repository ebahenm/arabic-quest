// Apply one reader's offline changes atomically without replacing unrelated marks from another device.
package com.arabicquest.service;

import com.arabicquest.model.LibraryHighlight;
import com.arabicquest.model.LibraryHighlight.*;
import com.arabicquest.model.ReaderState;
import com.arabicquest.model.ReaderState.Position;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryHighlightRepository;
import com.arabicquest.repository.ReaderStateRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class LibrarySyncService {
    public record Changes(@NotNull Long readerId,
                          @NotNull List<@Valid @NotNull Position> positions,
                          @NotNull List<@Valid @NotNull Position> bookmarks,
                          @NotNull List<@NotNull @Positive Long> removedBookmarks,
                          @NotNull List<@Valid @NotNull Selection> highlights,
                          @NotNull Map<@NotNull @Positive Long, @Valid @NotNull Edit> edits,
                          @NotNull List<@NotNull @Positive Long> removedHighlights) {}

    private final LibraryReaderStateService state;
    private final ReaderStateRepository progress;
    private final LibraryHighlightRepository notes;

    public LibrarySyncService(LibraryReaderStateService state, ReaderStateRepository progress,
                              LibraryHighlightRepository notes) {
        this.state = state;
        this.progress = progress;
        this.notes = notes;
    }

    @Transactional
    public ReaderState apply(User actor, UUID id, Changes changes) {
        if (actor == null || !actor.isEnabled() || !changes.readerId().equals(actor.getId())) {
            throw new SecurityException("Sign in with the account that made these changes.");
        }
        Long reader = actor.getId();
        progress.lockReader(reader);
        var current = state.open(actor, id);
        for (Position position : changes.positions()) state.save(actor, id, position);
        for (long key : changes.removedBookmarks()) progress.remove(reader, id, key);
        for (Position mark : changes.bookmarks()) {
            requireChunk(current, mark.chunkId());
            progress.add(reader, id, mark);
        }
        for (long key : changes.removedHighlights()) notes.remove(reader, id, key);
        changes.edits().forEach((key, edit) -> notes.edit(reader, id, key, edit));
        if (!changes.highlights().isEmpty()) {
            // A successful PUT may have lost its response. Never duplicate an identical annotation on retry.
            Set<Selection> saved = new HashSet<>();
            for (LibraryHighlight item : notes.list(reader, id)) {
                saved.add(new Selection(item.chunkId(), item.normalizedQuote(), item.prefix(), item.suffix(),
                        item.color(), item.note()));
            }
            for (Selection item : changes.highlights()) {
                requireChunk(current, item.chunkId());
                if (saved.add(item)) notes.add(reader, id, item);
            }
        }
        return state.open(actor, id);
    }

    private void requireChunk(ReaderState state, int chunk) {
        if (state.chapters().stream().noneMatch(c -> chunk >= c.firstChunk() && chunk - c.firstChunk() < c.chunkCount())) {
            throw new IllegalArgumentException("Invalid chapter position.");
        }
    }
}
