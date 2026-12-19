// Exercise the four publication requirements, owner-only privacy and reading's limited write path.
package com.arabicquest.service;

import com.arabicquest.model.LibraryBook;
import com.arabicquest.model.LibraryBook.*;
import com.arabicquest.model.Role;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryBookRepository;
import com.arabicquest.repository.LibraryProgressRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class LibraryAccessTest {
    private final User admin = user(1, Role.ROLE_ADMIN);
    private final User owner = user(2, Role.ROLE_STUDENT);
    private final LibraryAccess closed = new LibraryAccess(false);
    private final LibraryAccess open = new LibraryAccess(true);
    private static final String SOURCE = "https://example.org/edition";
    private static final String EDITION = "Verified digital edition";
    private final License valid = new License(LicenseType.PUBLIC_DOMAIN, SOURCE, EDITION, true);

    private User user(long id, Role role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setEnabled(true);
        return user;
    }

    private LibraryBook book(Status status, License license) {
        return new LibraryBook(UUID.randomUUID(), owner.getId(), new Metadata("كتاب", "مؤلف", "علم"),
                Storage.CLASSPATH, status, license);
    }

    @Test
    void publicationRequiresAllFourFieldsAndAdministrator() {
        var draft = book(Status.DRAFT, null);
        for (License incomplete : List.of(
                new License(null, SOURCE, EDITION, true),
                new License(LicenseType.PUBLIC_DOMAIN, null, EDITION, true),
                new License(LicenseType.PUBLIC_DOMAIN, "javascript:void(0)", EDITION, true),
                new License(LicenseType.PUBLIC_DOMAIN, SOURCE, "  ", true),
                new License(LicenseType.PUBLIC_DOMAIN, SOURCE, EDITION, false),
                new License(LicenseType.PRIVATE_PERSONAL_ONLY, SOURCE, EDITION, true))) {
            assertThatThrownBy(() -> closed.requirePublication(admin, draft, incomplete))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> closed.requirePublication(owner, draft, valid)).isInstanceOf(SecurityException.class);
        for (var type : List.of(LicenseType.PUBLIC_DOMAIN, LicenseType.OPEN_ELECTRONIC_LICENSE, LicenseType.WRITTEN_PERMISSION)) {
            closed.requirePublication(admin, draft, new License(type, SOURCE, EDITION, true));
        }
    }

    @Test
    void privateBooksCannotBeRelabeledOrAccessedByAnotherAdmin() {
        var personal = book(Status.DRAFT, new License(LicenseType.PRIVATE_PERSONAL_ONLY, null, null, false));
        open.requireRead(owner, personal);
        assertThatThrownBy(() -> open.requireRead(null, personal)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> open.requireRead(admin, personal)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> open.requirePublication(admin, personal, valid)).isInstanceOf(SecurityException.class);
        var published = book(Status.PUBLISHED, valid);
        assertThatThrownBy(() -> closed.requireRead(null, published)).isInstanceOf(SecurityException.class);
        closed.requireRead(owner, published);
        open.requireRead(null, published);
    }

    @Test
    void readingWritesOnlyProgressAndSearchReadsOnlyIndex() {
        var book = book(Status.PUBLISHED, valid);
        var books = mock(LibraryBookRepository.class);
        var progress = mock(LibraryProgressRepository.class);
        var storage = mock(ClasspathLibraryStorage.class);
        var s3 = mock(S3LibraryStorage.class);
        var reading = new LibraryReadingService(books, progress, closed, storage, s3, new ObjectMapper());
        when(books.find(book.id())).thenReturn(book);
        when(books.chapters(book.id())).thenReturn(List.of(new Chapter("الفصل", 1, 2, 3000)));
        reading.recordReading(owner, book.id(), 2, .4);
        verify(progress).save(owner.getId(), book.id(), 2, .4);
        verifyNoMoreInteractions(progress);
        verifyNoInteractions(storage, s3);
        String key = book.id() + "/index.json";
        when(storage.read(key)).thenReturn("{\"حكمه\":[2]}");
        assertThat(reading.search(owner, book.id(), "حِكْمَة")).containsExactly(2);
        verify(storage).read(key);
        verifyNoMoreInteractions(storage);
        assertThatThrownBy(() -> reading.chunk(owner, book.id(), 3)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void storageRejectsTraversalAndMissingConfiguration() {
        var storage = new ClasspathLibraryStorage();
        assertThat(storage.read("00000000-0000-0000-0000-000000000001/1.html")).contains("بيت الحكمة");
        assertThat(storage.writable()).isFalse();
        for (String key : List.of("../application.yml", "/private-hq/admin.html", UUID.randomUUID() + "/%2e%2e/1.html")) {
            assertThatThrownBy(() -> storage.read(key)).hasMessageContaining("Invalid library object key");
        }
        var disabled = new S3LibraryStorage("", "", "", "", "us-east-1");
        assertThat(disabled.writable()).isFalse();
        assertThatThrownBy(() -> disabled.write("ignored", "ignored")).hasMessageContaining("disabled");
    }
}
