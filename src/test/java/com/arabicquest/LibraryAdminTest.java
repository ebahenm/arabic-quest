// Exercise the admin editor, publication review, owner privacy and aggregate counts with signed sessions.
package com.arabicquest;

import com.arabicquest.model.Role;
import com.arabicquest.model.User;
import com.arabicquest.repository.UserRepository;
import com.arabicquest.service.JwtService;
import com.arabicquest.service.DeepSeekClient;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import com.arabicquest.service.S3LibraryStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:library_l1;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "ADMIN_SECRET_PATH=library-test-hq", "JWT_SECRET=${random.uuid}", "LIBRARY_PUBLIC_MODE=false"
})
@AutoConfigureMockMvc
@Transactional
class LibraryAdminTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;
    @MockitoBean S3LibraryStorage objects;
    @MockitoBean DeepSeekClient deepSeek;

    private static final String API = "/api/admin/library";
    private static final String BOOK = """
            {"metadata":{"title":"العلم","author":"مؤلف","category":"العقيدة والتأصيل"},
             "license":{"licenseType":"PUBLIC_DOMAIN","sourceUrl":"https://example.org/book",
                        "editionNote":"Original text","licenseVerifiedByAdmin":true}}
            """;

    private Cookie session(Role role) {
        User user = users.saveAndFlush(new User("lib" + UUID.randomUUID().toString().substring(0, 10),
                UUID.randomUUID().toString(), "Test", role));
        return new Cookie(JwtService.AUTH_COOKIE_NAME, jwt.generateToken(user));
    }

    private MockMultipartFile file() {
        return new MockMultipartFile("file", "book.html", "text/html",
                "<h2>باب</h2><p>العلم نور</p><script>bad()</script>".getBytes(UTF_8));
    }

    private MockMultipartFile part(String book) {
        return new MockMultipartFile("book", "book.json", "application/json", book.getBytes(UTF_8));
    }

    private String upload(Cookie admin, String book) throws Exception {
        when(objects.writable()).thenReturn(true);
        var result = mvc.perform(multipart(API + "/drafts").file(file()).file(part(book)).cookie(admin)
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).get("id").asText();
    }

    @Test
    void unconfiguredStorageAndStudentAccessFailCleanly() throws Exception {
        Cookie admin = session(Role.ROLE_ADMIN);
        Cookie student = session(Role.ROLE_STUDENT);
        mvc.perform(get(API).cookie(student)).andExpect(status().isForbidden());
        mvc.perform(get(API).cookie(admin)).andExpect(jsonPath("$.uploadsEnabled").value(false));
        for (String path : new String[]{"/drafts", "/preview", "/suggest-metadata"}) {
            mvc.perform(multipart(API + path).file(file()).file(part(BOOK)).cookie(admin)
                    .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isBadRequest());
            mvc.perform(multipart(API + path).file(file()).file(part(BOOK)).cookie(student)
                    .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isForbidden());
        }
        verify(objects, never()).write(anyString(), anyString());
    }

    @Test
    void suggestionsUseOnlyTheOpeningAndDoNotWriteOrPublish() throws Exception {
        Cookie admin = session(Role.ROLE_ADMIN);
        when(objects.writable()).thenReturn(true);
        when(deepSeek.isConfigured()).thenReturn(true);
        when(deepSeek.callChatJson(anyString(), anyString(), anyInt())).thenReturn("""
                {"title":"باب الحكمة","introduction":"في هذا الكتاب علم. وفيه حكمة.","licenseVerifiedByAdmin":true}
                """);
        String html = "<script>secret()</script><p>" + "حكمة ".repeat(1199) + "</p><h2>علم</h2><p>PRIVATE_TAIL</p>";
        var manuscript = new MockMultipartFile("file", "book.html", "text/html", html.getBytes(UTF_8));
        String route = API + "/suggest-metadata";
        mvc.perform(multipart(route).file(manuscript).cookie(session(Role.ROLE_STUDENT))
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isForbidden());
        verify(deepSeek, never()).callChatJson(anyString(), anyString(), anyInt());
        mvc.perform(multipart(route).file(manuscript).cookie(admin).header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("باب الحكمة"))
                .andExpect(jsonPath("$.introduction").value("في هذا الكتاب علم. وفيه حكمة."))
                .andExpect(jsonPath("$.licenseVerifiedByAdmin").doesNotExist());
        var sent = ArgumentCaptor.forClass(String.class);
        verify(deepSeek).callChatJson(anyString(), sent.capture(), anyInt());
        assertThat(sent.getValue()).isEqualTo("حكمة ".repeat(1199) + "علم");
        verify(objects, never()).write(anyString(), anyString());
        mvc.perform(get(API).cookie(admin)).andExpect(jsonPath("$.editions").isEmpty());
    }

    @Test
    void missingKeyAndInvalidSuggestionsLeaveManualDraftEditingAvailable() throws Exception {
        Cookie admin = session(Role.ROLE_ADMIN);
        when(objects.writable()).thenReturn(true);
        String route = API + "/suggest-metadata";
        mvc.perform(multipart(route).file(file()).cookie(admin).header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isConflict());
        when(deepSeek.isConfigured()).thenReturn(true);
        when(deepSeek.callChatJson(anyString(), anyString(), anyInt())).thenReturn("""
                {"title":"<script>مرفوض</script>","introduction":"جملة."}
                """);
        mvc.perform(multipart(route).file(file()).cookie(admin).header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isConflict());
        String draft = BOOK.replace("\"author\"", "\"introduction\":\"تمهيد\",\"author\"");
        String id = upload(admin, draft);
        mvc.perform(get(API).cookie(admin)).andExpect(jsonPath("$.editions[0].metadata.introduction").value("تمهيد"))
                .andExpect(jsonPath("$.editions[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.editions[0].license.licenseVerifiedByAdmin").value(false));
        mvc.perform(put(API + "/drafts/" + id).cookie(admin).contentType("application/json")
                .content(draft.replace("تمهيد","مقدمة"))).andExpect(status().isOk());
        mvc.perform(get(API).cookie(admin)).andExpect(jsonPath("$.editions[0].metadata.introduction").value("مقدمة"));
    }

    @Test
    void previewAndPublicationUseTheSanitizerAndSavedEvidence() throws Exception {
        Cookie admin = session(Role.ROLE_ADMIN);
        when(objects.writable()).thenReturn(true);
        mvc.perform(multipart(API + "/preview").file(file()).cookie(admin).header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.strippedTags").value(1))
                .andExpect(jsonPath("$.sample").value("باب العلم نور"));
        verify(objects, never()).write(anyString(), anyString());
        String id = upload(admin, BOOK);
        String path = API + "/drafts/" + id;
        mvc.perform(get(API).cookie(admin)).andExpect(jsonPath("$.counts.total").value(1))
                .andExpect(jsonPath("$.editions[0].license.licenseVerifiedByAdmin").value(false));
        String updated = BOOK.replace("Original text", "Reviewed text");
        mvc.perform(put(path).cookie(admin).contentType("application/json").content(updated)).andExpect(status().isOk());
        mvc.perform(post(path + "/publish").cookie(admin).contentType("application/json").content(BOOK))
                .andExpect(status().isConflict());
        mvc.perform(post(path + "/publish").cookie(admin).contentType("application/json")
                .content(updated.replace("true","false"))).andExpect(status().isBadRequest());
        mvc.perform(post(path + "/publish").cookie(admin).contentType("application/json").content(updated))
                .andExpect(status().isOk());
        Cookie student = session(Role.ROLE_STUDENT);
        mvc.perform(put("/api/library/books/" + id + "/progress").cookie(student).contentType("application/json")
                .content("{\"chunkId\":1,\"pageFraction\":0.25}")).andExpect(status().isOk());
        mvc.perform(post("/api/library/books/" + id + "/highlights").cookie(student).contentType("application/json")
                .content("""
                    {"chunkId":1,"normalizedQuote":"العلم","prefix":"","suffix":" نور","color":"GOLD","note":"private"}
                    """)).andExpect(status().isOk());
        mvc.perform(get(API).cookie(admin)).andExpect(jsonPath("$.counts.published").value(1))
                .andExpect(jsonPath("$.counts.activeReaders").value(1))
                .andExpect(jsonPath("$.popular[0].highlights").value(1))
                .andExpect(jsonPath("$.popular[0].note").doesNotExist());
    }

    @Test
    void personalBooksCannotBeRelabeledOrPublished() throws Exception {
        Cookie owner = session(Role.ROLE_ADMIN);
        Cookie other = session(Role.ROLE_ADMIN);
        String personal = BOOK.replace("PUBLIC_DOMAIN","PRIVATE_PERSONAL_ONLY").replace("https://example.org/book","");
        String path = API + "/drafts/" + upload(owner, personal);
        mvc.perform(get(API).cookie(other)).andExpect(jsonPath("$.editions").isEmpty());
        mvc.perform(put(path).cookie(other).contentType("application/json").content(personal))
                .andExpect(status().isForbidden());
        mvc.perform(put(path).cookie(owner).contentType("application/json").content(BOOK))
                .andExpect(status().isForbidden());
        mvc.perform(post(path + "/publish").cookie(owner).contentType("application/json").content(personal))
                .andExpect(status().isForbidden());
        mvc.perform(get(API).cookie(owner)).andExpect(jsonPath("$.counts.personal").value(1))
                .andExpect(jsonPath("$.counts.published").value(0));
    }
}
