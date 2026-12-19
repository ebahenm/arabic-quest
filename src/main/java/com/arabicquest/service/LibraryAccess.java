// Enforce exact-edition publication evidence, owner privacy and the authenticated-by-default reading policy.
package com.arabicquest.service;

import com.arabicquest.model.LibraryBook;
import com.arabicquest.model.LibraryBook.*;
import com.arabicquest.model.Role;
import com.arabicquest.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.util.Set;

@Service
public class LibraryAccess {
    private static final Set<LicenseType> PUBLISHABLE = Set.of(LicenseType.PUBLIC_DOMAIN,
            LicenseType.OPEN_ELECTRONIC_LICENSE, LicenseType.WRITTEN_PERMISSION);
    private final boolean publicMode;

    public LibraryAccess(@Value("${LIBRARY_PUBLIC_MODE:false}") boolean publicMode) {
        this.publicMode = publicMode;
    }

    public void requireAdmin(User actor) {
        if (actor == null || !actor.isEnabled() || actor.getId() == null || actor.getRole() != Role.ROLE_ADMIN) {
            throw new SecurityException("Library administration requires an administrator.");
        }
    }

    public void requirePublication(User actor, LibraryBook book, License evidence) {
        requireAdmin(actor);
        if (privateOnly(book)) throw new SecurityException("Personal books cannot be published.");
        if (!verified(evidence)) throw new IllegalArgumentException("Verify the license, source URL and exact edition first.");
    }

    public void requireRead(User actor, LibraryBook book) {
        if (!canRead(actor, book)) throw new SecurityException("Library book is unavailable.");
    }

    boolean canRead(User actor, LibraryBook book) {
        boolean signedIn = actor != null && actor.getId() != null && actor.isEnabled();
        if (privateOnly(book) || book.status() != Status.PUBLISHED) {
            return signedIn && actor.getId().equals(book.ownerId());
        }
        return verified(book.license()) && (signedIn || publicMode);
    }

    private boolean privateOnly(LibraryBook book) {
        return book.license() != null && book.license().licenseType() == LicenseType.PRIVATE_PERSONAL_ONLY;
    }

    private boolean verified(License evidence) {
        if (evidence == null || evidence.licenseType() == null || !PUBLISHABLE.contains(evidence.licenseType())
                || !evidence.licenseVerifiedByAdmin() || evidence.editionNote() == null || evidence.editionNote().isBlank()
                || evidence.editionNote().length() > 1000 || evidence.sourceUrl() == null || evidence.sourceUrl().length() > 2048) {
            return false;
        }
        try {
            URI source = URI.create(evidence.sourceUrl());
            return source.getHost() != null && source.getUserInfo() == null &&
                    ("https".equalsIgnoreCase(source.getScheme()) || "http".equalsIgnoreCase(source.getScheme()));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
