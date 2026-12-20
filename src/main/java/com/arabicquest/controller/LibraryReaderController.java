// Resolve identity from Spring Security for book reads, bookmarks and reading positions.
package com.arabicquest.controller;

import com.arabicquest.model.ReaderState;
import com.arabicquest.model.LibraryHighlight;
import com.arabicquest.model.ReaderState.*;
import com.arabicquest.model.User;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.LibraryReadingService;
import com.arabicquest.service.LibraryReaderStateService;
import com.arabicquest.service.LibrarySyncService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/library/books/{bookId}")
public class LibraryReaderController {
    private final UserRepository users;
    private final LibraryReadingService reading;
    private final LibraryReaderStateService state;
    private final LibrarySyncService sync;

    public LibraryReaderController(UserRepository users, LibraryReadingService reading,
                                   LibraryReaderStateService state, LibrarySyncService sync) {
        this.users = users;
        this.reading = reading;
        this.state = state;
        this.sync = sync;
    }

    private User reader(Authentication auth) {
        if (auth == null) return null;
        return users.findByUsername(auth.getName()).orElseThrow(() -> new SecurityException("Sign in again."));
    }

    @GetMapping
    public ReaderState open(Authentication auth, @PathVariable UUID bookId) {
        return state.open(reader(auth), bookId);
    }

    @PutMapping("/sync")
    public ReaderState sync(Authentication auth, @PathVariable UUID bookId,
                            @Valid @RequestBody LibrarySyncService.Changes changes) {
        return sync.apply(reader(auth), bookId, changes);
    }

    @GetMapping("/chunks/{chunkId}")
    public Map<String, String> chunk(Authentication auth, @PathVariable UUID bookId, @PathVariable int chunkId) {
        return Map.of("html", reading.chunk(reader(auth), bookId, chunkId));
    }

    @GetMapping("/search")
    public List<Integer> search(Authentication auth, @PathVariable UUID bookId, @RequestParam String q) {
        return reading.search(reader(auth), bookId, q);
    }

    @PutMapping("/progress")
    public void save(Authentication auth, @PathVariable UUID bookId, @Valid @RequestBody Position position) {
        state.save(reader(auth), bookId, position);
    }

    @PutMapping("/bookmarks")
    public List<Bookmark> add(Authentication auth, @PathVariable UUID bookId, @Valid @RequestBody Position position) {
        return state.addBookmark(reader(auth), bookId, position);
    }

    @DeleteMapping("/bookmarks/{bookmarkId}")
    public List<Bookmark> remove(Authentication auth, @PathVariable UUID bookId, @PathVariable long bookmarkId) {
        return state.removeBookmark(reader(auth), bookId, bookmarkId);
    }

    @PostMapping("/highlights")
    public List<LibraryHighlight> addHighlight(Authentication auth, @PathVariable UUID bookId,
                                                @Valid @RequestBody LibraryHighlight.Selection selection) {
        return state.addHighlight(reader(auth), bookId, selection);
    }

    @PutMapping("/highlights/{id}")
    public List<LibraryHighlight> editHighlight(Authentication auth, @PathVariable UUID bookId, @PathVariable long id,
                                                 @Valid @RequestBody LibraryHighlight.Edit edit) {
        return state.editHighlight(reader(auth), bookId, id, edit);
    }

    @DeleteMapping("/highlights/{id}")
    public List<LibraryHighlight> deleteHighlight(Authentication auth, @PathVariable UUID bookId, @PathVariable long id) {
        return state.removeHighlight(reader(auth), bookId, id);
    }
}
