// Test reader authorization, private state, journey progress and isolation from cash records.
package com.arabicquest;

import com.arabicquest.model.LibraryBook.*;
import com.arabicquest.model.Role;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryBookRepository;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.*;
import jakarta.servlet.http.Cookie;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:library_l1;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "ADMIN_SECRET_PATH=library-test-hq", "JWT_SECRET=${random.uuid}", "LIBRARY_PUBLIC_MODE=false"
})
@AutoConfigureMockMvc
@Transactional
class LibraryPersistenceTest {
    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired LibraryCatalogService catalog;
    @Autowired LibraryReadingService reading;
    @Autowired LibraryBookRepository books;
    @Autowired StudentJourneyService journey;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate db;
    @MockitoBean S3LibraryStorage objects;

    @Test
    void readingAddsToJourneyWithoutGeneratingRewardsOrPayouts() {
        User admin = account(Role.ROLE_ADMIN);
        User student = account(Role.ROLE_STUDENT);
        var license = new License(LicenseType.OPEN_ELECTRONIC_LICENSE, "https://example.org/test", "Test edition", true);
        UUID id = catalog.importDraft(admin, new Metadata("اختبار", "مؤلف", "علم"), license,
                "synthetic.md", "## الفصل الأول\n\nالعلم نور".getBytes(UTF_8));
        verify(objects).write(eq(id + "/1.html"), contains("العلم نور"));
        verify(objects).write(eq(id + "/index.json"), contains("العلم"));
        assertThat(books.find(id).license().licenseVerifiedByAdmin()).isFalse();
        assertThatThrownBy(() -> reading.chapters(student, id)).isInstanceOf(SecurityException.class);
        catalog.publish(admin, id, license);
        assertThat(books.find(id).status()).isEqualTo(Status.PUBLISHED);
        assertThat(reading.chapters(student, id)).hasSize(1);
        assertThat(journey.getJourney(student).get("streakDays")).isEqualTo(0);
        reading.recordReading(student, id, 1, .2);
        reading.recordReading(student, id, 1, .75);
        assertThat(journey.getJourney(student).get("streakDays")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT page_fraction FROM library_reading_progress WHERE reader_id=?",
                Double.class, student.getId())).isEqualTo(.75);
        for (String table : List.of("episode_reward_claims", "playlist_bonus_claims", "payouts")) {
            assertThat(db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE student_id=?",
                    Long.class, student.getId())).as(table).isZero();
        }
    }

    @Test
    void readerSearchesIndexAndResumesIndependentlyOfChapterHighWaterMark() throws Exception {
        User admin = account(Role.ROLE_ADMIN);
        Cookie reader = session(account(Role.ROLE_STUDENT));
        var evidence = new License(LicenseType.PUBLIC_DOMAIN, "https://example.org/test", "Original", true);
        UUID id = catalog.importDraft(admin, new Metadata("كتاب", "مؤلف", "علم"), evidence,
                "book.md", "## الأول\n\nالعلم\n\n## الثاني\n\nالحكمة".getBytes(UTF_8));
        catalog.publish(admin, id, evidence);
        String path = "/api/library/books/" + id;
        when(objects.read(id + "/index.json")).thenReturn("{\"الحكمه\":[2]}");
        when(objects.read(id + "/2.html")).thenReturn("<p>الحكمة</p>");
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path + "/search").param("q", "الحِكمة").cookie(reader))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0]").value(2));
        verify(objects, never()).read(endsWith(".html"));
        mvc.perform(get(path + "/chunks/2").cookie(reader)).andExpect(jsonPath("$.html").value("<p>الحكمة</p>"));
        for (double fraction : List.of(.85, .25)) {
            mvc.perform(put(path + "/progress").cookie(reader).contentType("application/json")
                    .content("{\"chunkId\":2,\"pageFraction\":" + fraction + "}")).andExpect(status().isOk());
        }
        mvc.perform(get(path).cookie(reader)).andExpect(jsonPath("$.signedIn").value(true))
                .andExpect(jsonPath("$.chapters.length()").value(2))
                .andExpect(jsonPath("$.resume.chunkId").value(2)).andExpect(jsonPath("$.resume.pageFraction").value(.25))
                .andExpect(jsonPath("$.completion['1']").doesNotExist()).andExpect(jsonPath("$.completion['2']").value(.85));
        mvc.perform(get(path).cookie(session(admin))).andExpect(jsonPath("$.resume").doesNotExist());
        mvc.perform(put(path + "/progress").cookie(reader).contentType("application/json")
                .content("{\"chunkId\":2,\"pageFraction\":1.5}")).andExpect(status().isBadRequest());
    }

    @Test
    void bookmarksArePrivateAndIdempotent() throws Exception {
        User admin = account(Role.ROLE_ADMIN);
        Cookie reader = session(account(Role.ROLE_STUDENT));
        var evidence = new License(LicenseType.PUBLIC_DOMAIN, "https://example.org/test", "Original", true);
        UUID id = catalog.importDraft(admin, new Metadata("كتاب", "مؤلف", "علم"), evidence,
                "book.md", "العلم".getBytes(UTF_8));
        catalog.publish(admin, id, evidence);
        String path = "/api/library/books/" + id;
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(path + "/bookmarks").cookie(reader).contentType("application/json")
                    .content("{\"chunkId\":1,\"pageFraction\":0.5}")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1));
        }
        Long key = db.queryForObject("SELECT id FROM library_bookmark WHERE book_id=?", Long.class, id.toString());
        String url = path + "/bookmarks/" + key;
        mvc.perform(delete(url).cookie(session(admin)).header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(get(path).cookie(reader)).andExpect(jsonPath("$.bookmarks[0].pageFraction").value(.5));
        mvc.perform(delete(url).cookie(reader).header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void privateChunksAndBookmarksStayWithOwner() throws Exception {
        User admin = account(Role.ROLE_ADMIN);
        Cookie other = session(account(Role.ROLE_STUDENT));
        var license = new License(LicenseType.PRIVATE_PERSONAL_ONLY, null, null, false);
        UUID id = catalog.importDraft(admin, new Metadata("كتاب", "مؤلف", "علم"), license,
                "book.md", "العلم".getBytes(UTF_8));
        String path = "/api/library/books/" + id;
        mvc.perform(get(path).cookie(session(admin))).andExpect(status().isOk());
        mvc.perform(get(path + "/chunks/1").cookie(other)).andExpect(status().isForbidden());
        mvc.perform(put(path + "/bookmarks").cookie(other).contentType("application/json")
                .content("{\"chunkId\":1,\"pageFraction\":0.5}")).andExpect(status().isForbidden());
        verify(objects, never()).read(anyString());
    }

    @Test
    void highlightsFollowTheSignedInAccountAndPreserveTheirQuoteOnEdit() throws Exception {
        User admin = account(Role.ROLE_ADMIN);
        Cookie reader = session(account(Role.ROLE_STUDENT));
        var evidence = new License(LicenseType.PUBLIC_DOMAIN, "https://example.org/test", "Original", true);
        UUID id = catalog.importDraft(admin, new Metadata("كتاب", "مؤلف", "علم"), evidence,
                "book.md", "إنّ العِلْمَ نورٌ".getBytes(UTF_8));
        catalog.publish(admin, id, evidence);
        String path = "/api/library/books/" + id;
        String url = path + "/highlights";
        String selection = """
                {"chunkId":1,"normalizedQuote":"العلم","prefix":"ان ","suffix":" نور","color":"SAGE","note":"ملاحظة"}
                """;
        mvc.perform(post(url).contentType("application/json").content(selection)).andExpect(status().isUnauthorized());
        mvc.perform(post(url).cookie(reader).contentType("application/json").content(selection))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].normalizedQuote").value("العلم"))
                .andExpect(jsonPath("$[0].prefix").value("ان ")).andExpect(jsonPath("$[0].suffix").value(" نور"));
        Long key = db.queryForObject("SELECT id FROM library_highlight WHERE book_id=?", Long.class, id.toString());
        String item = url + "/" + key;
        String edit = "{\"color\":\"ROSE\",\"note\":\"خاص\"}";
        mvc.perform(put(item).cookie(session(admin)).contentType("application/json").content(edit))
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(delete(item).cookie(session(admin)).header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(get(path).cookie(session(admin))).andExpect(jsonPath("$.highlights").isEmpty());
        mvc.perform(get(path).cookie(reader)).andExpect(jsonPath("$.highlights[0].note").value("ملاحظة"));
        mvc.perform(put(item).cookie(reader).contentType("application/json").content(edit))
                .andExpect(jsonPath("$[0].normalizedQuote").value("العلم"))
                .andExpect(jsonPath("$[0].color").value("ROSE")).andExpect(jsonPath("$[0].note").value("خاص"));
        mvc.perform(delete(item).cookie(reader).header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void highlightsRequireBookAccessAndAValidAnchor() throws Exception {
        User owner = account(Role.ROLE_ADMIN);
        Cookie reader = session(account(Role.ROLE_STUDENT));
        var license = new License(LicenseType.PRIVATE_PERSONAL_ONLY, null, null, false);
        UUID id = catalog.importDraft(owner, new Metadata("كتاب", "مؤلف", "علم"), license,
                "book.md", "العلم".getBytes(UTF_8));
        String url = "/api/library/books/" + id + "/highlights";
        String selection = """
                {"chunkId":1,"normalizedQuote":"العلم","prefix":"","suffix":"","color":"SKY"}
                """;
        mvc.perform(post(url).cookie(reader).contentType("application/json").content(selection))
                .andExpect(status().isForbidden());
        for (String invalid : List.of(selection.replace("1", "8"), selection.replace("العلم", " "),
                selection.replace("العلم", "ع".repeat(1201)))) {
            mvc.perform(post(url).cookie(session(owner)).contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest());
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM library_highlight WHERE book_id=?",
                Long.class, id.toString())).isZero();
    }

    @Test
    void shelfOnlyListsPublishedEditionsAndTheReadersOwnPrivateBooks() throws Exception {
        User admin = account(Role.ROLE_ADMIN);
        Cookie student = session(account(Role.ROLE_STUDENT));
        var evidence = new License(LicenseType.PUBLIC_DOMAIN, "https://example.org/source", "Original", true);
        var personal = new License(LicenseType.PRIVATE_PERSONAL_ONLY, null, null, false);
        UUID published = importBook(admin, "المنشور", evidence);
        catalog.publish(admin, published, evidence);
        importBook(admin, "مسودة", evidence);
        importBook(admin, "كتاب خاص", personal);
        String shelf = "/api/library/books";
        mvc.perform(get(shelf)).andExpect(status().isUnauthorized());
        mvc.perform(get("/library/index.html")).andExpect(status().isUnauthorized());
        mvc.perform(get("/library/index.html").cookie(student)).andExpect(status().isOk());
        mvc.perform(get(shelf).cookie(student)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.signedIn").value(true))
                .andExpect(jsonPath("$.books.length()").value(1))
                .andExpect(jsonPath("$.books[0].title").value("المنشور"))
                .andExpect(jsonPath("$.books[0].licenseType").value("PUBLIC_DOMAIN"))
                .andExpect(jsonPath("$.books[0].ownerId").doesNotExist())
                .andExpect(jsonPath("$.books[0].sourceUrl").doesNotExist());
        mvc.perform(get(shelf).cookie(session(admin))).andExpect(jsonPath("$.books.length()").value(2))
                .andExpect(jsonPath("$.books[?(@.licenseType == 'PRIVATE_PERSONAL_ONLY')].title")
                        .value(org.hamcrest.Matchers.contains("كتاب خاص")));
        verify(objects, never()).read(anyString());
    }

    @Test
    void shelfResumesOnlyMyLatestUnfinishedBookAndCannotPayCash() throws Exception {
        User admin = account(Role.ROLE_ADMIN);
        User student = account(Role.ROLE_STUDENT);
        Cookie reader = session(student);
        var evidence = new License(LicenseType.PUBLIC_DOMAIN, "https://example.org/source", "Original", true);
        UUID readingNow = importBook(admin, "كتاب أول", evidence);
        UUID finished = importBook(admin, "كتاب ثان", evidence);
        for (UUID id : List.of(readingNow, finished)) {
            catalog.publish(admin, id, evidence);
            double fraction = id.equals(readingNow) ? 0.65 : 1;
            mvc.perform(put("/api/library/books/" + id + "/progress").cookie(reader).contentType("application/json")
                    .content("{\"chunkId\":1,\"pageFraction\":" + fraction + "}")).andExpect(status().isOk());
        }
        String path = "/api/library/books";
        mvc.perform(get(path).cookie(reader)).andExpect(jsonPath("$.resumeId").value(readingNow.toString()))
                .andExpect(jsonPath("$.books[*].percent").value(org.hamcrest.Matchers.containsInAnyOrder(65, 100)));
        mvc.perform(get(path).cookie(session(admin))).andExpect(jsonPath("$.resumeId").doesNotExist())
                .andExpect(jsonPath("$.books[*].percent").value(org.hamcrest.Matchers.contains(0, 0)));
        mvc.perform(get("/api/student/journey").cookie(reader)).andExpect(jsonPath("$.streakDays").value(1))
                .andExpect(jsonPath("$.badges").isArray());
        for (String table : List.of("episode_reward_claims", "playlist_bonus_claims", "payouts")) {
            assertThat(db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE student_id=?",
                    Long.class, student.getId())).as(table).isZero();
        }
    }

    @Test
    void replayIsBoundToTheCurrentReaderAndDoesNotDuplicateMarksOrPayCash() throws Exception {
        User admin = account(Role.ROLE_ADMIN);
        User student = account(Role.ROLE_STUDENT);
        var license = new License(LicenseType.PUBLIC_DOMAIN, "https://example.org/source", "Original", true);
        UUID id = importBook(admin, "كتاب", license);
        catalog.publish(admin, id, license);
        String path = "/api/library/books/" + id + "/sync";
        String changes = """
                {"readerId":%d,"positions":[{"chunkId":1,"pageFraction":0.75},{"chunkId":1,"pageFraction":0.2}],
                 "bookmarks":[{"chunkId":1,"pageFraction":0.2}],"removedBookmarks":[],
                 "highlights":[{"chunkId":1,"normalizedQuote":"العلم","prefix":"","suffix":" نور",
                   "color":"GOLD","note":"offline"}],"edits":{},"removedHighlights":[]}
                """.formatted(student.getId());
        mvc.perform(put(path).cookie(session(admin)).contentType("application/json").content(changes))
                .andExpect(status().isForbidden());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put(path).cookie(session(student)).contentType("application/json").content(changes))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.resume.pageFraction").value(.2))
                    .andExpect(jsonPath("$.completion['1']").value(.75))
                    .andExpect(jsonPath("$.bookmarks.length()").value(1))
                    .andExpect(jsonPath("$.highlights.length()").value(1));
        }
        for (String table : List.of("episode_reward_claims", "playlist_bonus_claims", "payouts")) {
            assertThat(db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE student_id=?",
                    Long.class, student.getId())).isZero();
        }
    }

    private UUID importBook(User admin, String title, License license) {
        return catalog.importDraft(admin, new Metadata(title, "مؤلف", "علم"), license,
                "book.md", "العلم نور".getBytes(UTF_8));
    }

    private Cookie session(User user) {
        return new Cookie(JwtService.AUTH_COOKIE_NAME, jwt.generateToken(user));
    }

    private User account(Role role) {
        return users.saveAndFlush(new User("library" + role, UUID.randomUUID().toString(), "Test", role));
    }
}
