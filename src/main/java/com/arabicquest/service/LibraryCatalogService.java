// Register bundled manifests, store imported drafts off-database and gate publication.
package com.arabicquest.service;

import com.arabicquest.model.LibraryBook;
import com.arabicquest.model.LibraryBook.*;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryBookRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class LibraryCatalogService {
    private final LibraryAccess access;
    private final LibraryBookRepository books;
    private final ClasspathLibraryStorage bundled;
    private final S3LibraryStorage uploads;
    private final LibraryImportService importer;
    private final ObjectMapper json;

    public LibraryCatalogService(LibraryAccess access, LibraryBookRepository books, ClasspathLibraryStorage bundled,
                                 S3LibraryStorage uploads, LibraryImportService importer, ObjectMapper json) {
        this.access = access;
        this.books = books;
        this.bundled = bundled;
        this.uploads = uploads;
        this.importer = importer;
        this.json = json;
    }

    public boolean uploadsEnabled() { return uploads.writable(); }

    public void registerBundled(User admin, UUID id, Metadata metadata, License evidence) {
        access.requireAdmin(admin);
        String manifest = bundled.read(id + "/manifest.json");
        try {
            List<Chapter> chapters = json.readValue(manifest, new TypeReference<>() {});
            books.insertDraft(draft(admin, id, metadata, Storage.CLASSPATH, evidence), chapters);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid bundled chapter manifest.", ex);
        }
    }

    public UUID importDraft(User admin, Metadata metadata, License evidence, String filename, byte[] bytes) {
        access.requireAdmin(admin);
        uploads.requireConfigured();
        UUID id = UUID.randomUUID();
        LibraryBook book = draft(admin, id, metadata, Storage.S3, evidence);
        var prepared = importer.prepare(filename, bytes);
        try {
            String index = json.writeValueAsString(prepared.index());
            String manifest = json.writeValueAsString(prepared.chapters());
            uploads.write(id + "/index.json", index);
            for (int i = 0; i < prepared.chunks().size(); i++) {
                uploads.write(id + "/" + (i + 1) + ".html", prepared.chunks().get(i));
            }
            uploads.write(id + "/manifest.json", manifest);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Could not create library manifest.", ex);
        }
        // Expose the book only when every object was stored successfully.
        books.insertDraft(book, prepared.chapters());
        return id;
    }

    private LibraryBook draft(User owner, UUID id, Metadata metadata, Storage storage, License evidence) {
        if (metadata == null) throw new IllegalArgumentException("Book metadata is required.");
        License unverified = evidence == null ? new License(null, null, null, false)
                : new License(evidence.licenseType(), evidence.sourceUrl(), evidence.editionNote(), false);
        return new LibraryBook(id, owner.getId(), metadata, storage, Status.DRAFT, unverified);
    }

    @Transactional
    public void publish(User admin, UUID id, License evidence) {
        access.requireAdmin(admin);
        access.requirePublication(admin, books.find(id), evidence);
        books.publish(id, evidence);
    }
}
