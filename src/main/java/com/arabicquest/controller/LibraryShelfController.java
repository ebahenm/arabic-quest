// Resolve the reader from the session for a non-cacheable, account-specific bookshelf.
package com.arabicquest.controller;

import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.LibraryShelfService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class LibraryShelfController {
    private final LibraryShelfService shelf;
    private final UserRepository users;

    public LibraryShelfController(LibraryShelfService shelf, UserRepository users) {
        this.shelf = shelf;
        this.users = users;
    }

    @GetMapping("/api/library/books")
    public ResponseEntity<LibraryShelfService.Shelf> list(Authentication auth) {
        var reader = auth == null ? null : users.findByUsername(auth.getName())
                .orElseThrow(() -> new SecurityException("Sign in again."));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(shelf.forReader(reader));
    }
}
