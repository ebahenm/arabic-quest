// Coordinate safe import previews, draft edits and publication of the exact reviewed edition.
package com.arabicquest.service;

import com.arabicquest.model.LibraryBook.*;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryAdminRepository;
import com.arabicquest.repository.LibraryAdminRepository.*;
import com.arabicquest.repository.LibraryBookRepository;
import jakarta.validation.constraints.NotNull;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class LibraryAdminService {
    public record Dashboard(boolean uploadsEnabled, Counts counts, List<Popular> popular, List<Edition> editions) {}
    public record Preview(int strippedTags, int chapters, int chunks, String sample) {}
    public record Draft(@NotNull Metadata metadata, @NotNull License license) {}

    private final LibraryAccess access;
    private final LibraryCatalogService catalog;
    private final LibraryImportService importer;
    private final LibraryBookRepository books;
    private final LibraryAdminRepository admin;

    public LibraryAdminService(LibraryAccess access, LibraryCatalogService catalog, LibraryImportService importer,
                               LibraryBookRepository books, LibraryAdminRepository admin) {
        this.access = access;
        this.catalog = catalog;
        this.importer = importer;
        this.books = books;
        this.admin = admin;
    }

    public Dashboard dashboard(User actor) {
        access.requireAdmin(actor);
        return new Dashboard(catalog.uploadsEnabled(), admin.counts(), admin.popular(), admin.editions(actor.getId()));
    }

    private void requireStorage(User actor) {
        access.requireAdmin(actor);
        if (!catalog.uploadsEnabled()) throw new IllegalArgumentException("Uploads disabled. Configure library S3 storage.");
    }

    public Preview preview(User actor, String filename, byte[] file) {
        requireStorage(actor);
        var prepared = importer.prepare(filename, file);
        String text = Jsoup.parseBodyFragment(prepared.chunks().getFirst()).body().text();
        return new Preview(prepared.strippedTags(), prepared.chapters().size(), prepared.chunks().size(),
                text.substring(0, Math.min(900, text.length())));
    }

    private License evidence(Draft draft) {
        License license = draft.license();
        if (license.licenseType() == null) throw new IllegalArgumentException("Choose a license type.");
        if ((license.sourceUrl() != null && license.sourceUrl().length() > 2048)
                || (license.editionNote() != null && license.editionNote().length() > 1000)) {
            throw new IllegalArgumentException("Source URL or edition note is too long.");
        }
        return new License(license.licenseType(), license.sourceUrl(), license.editionNote(), false);
    }

    public UUID upload(User actor, Draft draft, String filename, byte[] file) {
        requireStorage(actor);
        return catalog.importDraft(actor, draft.metadata(), evidence(draft), filename, file);
    }

    @Transactional
    public void edit(User actor, UUID id, Draft draft) {
        access.requireAdmin(actor);
        admin.lockDraft(id, actor.getId());
        License next = evidence(draft);
        if (books.find(id).license().licenseType() == LicenseType.PRIVATE_PERSONAL_ONLY
                && next.licenseType() != LicenseType.PRIVATE_PERSONAL_ONLY) {
            throw new SecurityException("A personal edition cannot be unlocked.");
        }
        admin.edit(id, actor.getId(), draft.metadata(), next);
    }

    @Transactional
    public void publish(User actor, UUID id, Draft reviewed) {
        access.requireAdmin(actor);
        admin.lockDraft(id, actor.getId());
        var saved = books.find(id);
        if (!saved.metadata().equals(reviewed.metadata()) || !saved.license().equals(evidence(reviewed))) {
            throw new IllegalStateException("The edition changed. Save and review it before publishing.");
        }
        catalog.publish(actor, id, reviewed.license());
    }
}
