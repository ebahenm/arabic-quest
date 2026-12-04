// Verifies Phase D4 Admin Polish: public admin-polish.css, total design CSS <40 KB, dark/light toggle, inline SVG sprite, sparkline & zero innerHTML.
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
class PhaseD4AdminPolishTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void phaseD4AdminPolishAssetsAreWithinBudgetAndCompliant() throws Exception {
        mockMvc.perform(get("/design/admin-polish.css")).andExpect(status().isOk());

        long totalCssBytes = 0;
        for (String f : List.of(
                "src/main/resources/static/design/tokens.css",
                "src/main/resources/static/design/night-sky.css",
                "src/main/resources/static/design/components.css",
                "src/main/resources/static/design/catalog-home.css",
                "src/main/resources/static/design/episode-quiz.css",
                "src/main/resources/static/design/admin-polish.css")) {
            totalCssBytes += Files.size(Path.of(f));
        }
        assertTrue(totalCssBytes < 40_960, "Total design CSS must remain under 40 KB, was " + totalCssBytes);

        String css = Files.readString(Path.of("src/main/resources/static/design/admin-polish.css"));
        String js = Files.readString(Path.of("src/main/resources/private-hq/components/admin-polish-ux.js"));
        assertFalse(css.contains("innerHTML"));
        assertFalse(js.contains("innerHTML"));
        assertTrue(css.lines().count() <= 300);
        assertTrue(js.lines().count() <= 300);
        assertTrue(css.contains("[data-admin-theme=\"light\"]"));
        assertTrue(css.contains("prefers-reduced-motion: reduce"));
        assertTrue(js.contains("aq_admin_theme"));
        assertTrue(js.contains("adm-svg-sprite"));
        assertTrue(js.contains("buildSparklineSvg"));
    }
}
