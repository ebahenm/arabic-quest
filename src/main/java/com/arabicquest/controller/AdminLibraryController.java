// Authenticate library administrators and receive multipart books or JSON draft changes.
package com.arabicquest.controller;

import com.arabicquest.model.User;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.LibraryAdminService;
import com.arabicquest.service.LibraryMetadataService;
import com.arabicquest.service.LibraryAdminService.*;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/api/admin/library")
@PreAuthorize("hasRole('ADMIN')")
public class AdminLibraryController {
    private final LibraryAdminService library;
    private final UserRepository users;
    private final LibraryMetadataService metadata;

    public AdminLibraryController(LibraryAdminService library, UserRepository users, LibraryMetadataService metadata) {
        this.metadata = metadata;
        this.library = library;
        this.users = users;
    }

    private User actor(Authentication auth) {
        return users.findByUsername(auth.getName()).orElseThrow(() -> new SecurityException("Sign in again."));
    }

    @GetMapping
    public Dashboard dashboard(Authentication auth) {
        return library.dashboard(actor(auth));
    }

    @PostMapping(value = "/preview", consumes = "multipart/form-data")
    public Preview preview(Authentication auth, @RequestPart("file") MultipartFile file) throws IOException {
        return library.preview(actor(auth), file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping(value = "/suggest-metadata", consumes = "multipart/form-data")
    public LibraryMetadataService.Suggestion suggest(Authentication auth, @RequestPart("file") MultipartFile file)
            throws IOException {
        return metadata.suggest(actor(auth), file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping(value = "/drafts", consumes = "multipart/form-data")
    public Map<String, UUID> upload(Authentication auth, @RequestPart("file") MultipartFile file,
                                    @Valid @RequestPart("book") Draft book) throws IOException {
        return Map.of("id", library.upload(actor(auth), book, file.getOriginalFilename(), file.getBytes()));
    }

    @PutMapping("/drafts/{id}")
    public void edit(Authentication auth, @PathVariable UUID id, @Valid @RequestBody Draft book) {
        library.edit(actor(auth), id, book);
    }

    @PostMapping("/drafts/{id}/publish")
    public void publish(Authentication auth, @PathVariable UUID id, @Valid @RequestBody Draft book) {
        library.publish(actor(auth), id, book);
    }
}
