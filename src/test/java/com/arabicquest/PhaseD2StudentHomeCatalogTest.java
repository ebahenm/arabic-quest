// Verifies Phase D2 Student Home & Catalog: public assets, <40 KB total design CSS, constellation progress, cosmetic levels, fallback description fix, personalization, and zero innerHTML.
package com.arabicquest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PhaseD2StudentHomeCatalogTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void phaseD2AssetsArePublicWithinBudgetAndCompliant() throws Exception {
        for (String url : List.of(
                "/design/constellation-progress.js",
                "/design/catalog-home.js",
                "/design/catalog-home.css")) {
            mockMvc.perform(get(url)).andExpect(status().isOk());
        }

        List<String> cssFiles = List.of(
                "src/main/resources/static/design/tokens.css",
                "src/main/resources/static/design/night-sky.css",
                "src/main/resources/static/design/components.css",
                "src/main/resources/static/design/catalog-home.css"
        );
        long totalCssBytes = 0;
        for (String f : cssFiles) {
            totalCssBytes += Files.size(Path.of(f));
        }
        assertTrue(totalCssBytes < 40_960, "Total design CSS must stay under 40 KB, was " + totalCssBytes);

        for (String f : List.of(
                "src/main/resources/static/design/constellation-progress.js",
                "src/main/resources/static/design/catalog-home.js",
                "src/main/resources/static/design/catalog-home.css")) {
            String body = Files.readString(Path.of(f));
            assertFalse(body.contains("innerHTML"), "innerHTML forbidden in " + f);
            assertTrue(body.lines().count() <= 300, f + " exceeds 300 lines");
        }

        String catalogJs = Files.readString(Path.of("src/main/resources/static/design/catalog-home.js"));
        assertTrue(catalogJs.contains("Seeker") && catalogJs.contains("Traveler")
                && catalogJs.contains("Explorer") && catalogJs.contains("Scholar") && catalogJs.contains("Sage"));
        assertTrue(catalogJs.contains("Master Arabic listening comprehension episode by episode."));
        assertTrue(catalogJs.contains("aq_sj_avatar") && catalogJs.contains("aq_sj_accent"));
        assertTrue(catalogJs.contains("Welcome back, "));
    }
}
