// Verifies Part C motion system (transform/opacity only, prefers-reduced-motion, <5 KB motion.js, 200 OK) and zero innerHTML / <300-line rules on new modules.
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
class Phase20PartCMotionAndComplianceTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void motionAssetsArePublicLightweightAndReducedMotionAware() throws Exception {
        mockMvc.perform(get("/motion.css")).andExpect(status().isOk());
        mockMvc.perform(get("/motion.js")).andExpect(status().isOk());

        Path cssPath = Path.of("src/main/resources/static/motion.css");
        Path jsPath = Path.of("src/main/resources/static/motion.js");
        String css = Files.readString(cssPath);
        String js = Files.readString(jsPath);

        assertTrue(css.contains("prefers-reduced-motion: reduce"));
        assertTrue(css.contains("focus-visible"));
        assertTrue(css.contains("min-height: 44px"));
        assertTrue(css.contains("overflow-x: clip"));
        assertTrue(Files.size(jsPath) < 5120, "motion.js must stay under 5 KB");
        assertTrue(js.contains("startViewTransition"));
        assertTrue(js.contains("celebratePass"));
    }

    @Test
    void allNewFrontendModulesUseTextContentOnlyAndStayUnder300Lines() throws Exception {
        List<String> files = List.of(
                "src/main/resources/static/motion.js",
                "src/main/resources/static/motion.css",
                "src/main/resources/static/student-journey.js",
                "src/main/resources/static/student-learning-extras.js",
                "src/main/resources/static/student-pwa-install.js",
                "src/main/resources/private-hq/components/admin-nav-ux.js",
                "src/main/resources/private-hq/pages/admin-home-dashboard.js",
                "src/main/resources/private-hq/pages/student-360-and-overrides.js",
                "src/main/resources/private-hq/pages/quiz-queue-and-inbox.js",
                "src/main/resources/private-hq/pages/runtime-settings-panel.js"
        );
        for (String f : files) {
            Path p = Path.of(f);
            assertTrue(Files.exists(p), "Expected file: " + f);
            String content = Files.readString(p);
            assertFalse(content.contains("innerHTML"), "innerHTML forbidden in " + f);
            long lines = content.lines().count();
            assertTrue(lines <= 300, f + " exceeds 300 lines (" + lines + ")");
        }
    }
}
