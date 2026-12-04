// Verifies Phase D1 Starlit Journey design foundation: public /design/** & desert-night assets, CSS budget (<40 KB), perf guards, empty-bar fix, and zero innerHTML.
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
class PhaseD1DesignFoundationTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void designFoundationAssetsAndDesertImagesArePublicAndLightweight() throws Exception {
        for (String url : List.of(
                "/design/tokens.css",
                "/design/night-sky.css",
                "/design/components.css",
                "/design/night-sky.js",
                "/images/desert-night-512.webp",
                "/images/desert-night-bg-1600.webp",
                "/images/desert-night-wide-1600.webp")) {
            mockMvc.perform(get(url)).andExpect(status().isOk());
        }

        long totalDesignCssBytes = Files.size(Path.of("src/main/resources/static/design/tokens.css"))
                + Files.size(Path.of("src/main/resources/static/design/night-sky.css"))
                + Files.size(Path.of("src/main/resources/static/design/components.css"));
        assertTrue(totalDesignCssBytes < 40_960, "Design CSS must remain under 40 KB, was " + totalDesignCssBytes);
        assertTrue(Files.exists(Path.of("docs/DESIGN.md")));
    }

    @Test
    void nightSkyPerformanceGuardsAndEmptyBarFixArePresentAndCompliant() throws Exception {
        List<String> files = List.of(
                "src/main/resources/static/design/tokens.css",
                "src/main/resources/static/design/night-sky.css",
                "src/main/resources/static/design/components.css",
                "src/main/resources/static/design/night-sky.js"
        );
        for (String f : files) {
            String body = Files.readString(Path.of(f));
            assertFalse(body.contains("innerHTML"), "innerHTML forbidden in " + f);
            assertTrue(body.lines().count() <= 300, f + " exceeds 300 lines");
        }

        String nightSkyJs = Files.readString(Path.of("src/main/resources/static/design/night-sky.js"));
        assertTrue(nightSkyJs.contains("prefers-reduced-motion: reduce"));
        assertTrue(nightSkyJs.contains("saveData"));
        assertTrue(nightSkyJs.contains("hardwareConcurrency <= 4"));
        assertTrue(nightSkyJs.contains("visibilitychange"));

        String journeyJs = Files.readString(Path.of("src/main/resources/static/student-journey.js"));
        assertTrue(journeyJs.contains("section.hidden = true"));
        assertTrue(journeyJs.contains("credentials: 'same-origin'"));
    }
}
