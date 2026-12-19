// Confirm that reading moves only the daily position and journey streak, never cash records.
package com.arabicquest;

import com.arabicquest.model.LibraryBook.*;
import com.arabicquest.model.Role;
import com.arabicquest.model.User;
import com.arabicquest.repository.LibraryBookRepository;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.*;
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

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:library_l1;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "ADMIN_SECRET_PATH=library-test-hq", "JWT_SECRET=${random.uuid}", "LIBRARY_PUBLIC_MODE=false"
})
@Transactional
class LibraryPersistenceTest {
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

    private User account(Role role) {
        return users.saveAndFlush(new User("library" + role, UUID.randomUUID().toString(), "Test", role));
    }
}
