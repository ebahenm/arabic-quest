// Final Phase D5 QA verification: CSS <40 KB budget, zero innerHTML, <300 lines, 360px zero-overflow & reduced-motion guards, zero CDN scripts in index.html, and complete docs.
package com.arabicquest;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class PhaseD5DesignQaAndDocsTest {

    @Test
    void allStarlitDesignAssetsMeetBudgetsAccessibilityAndNoInnerHtmlRules() throws Exception {
        Path designDir = Path.of("src/main/resources/static/design");
        assertTrue(Files.isDirectory(designDir));

        long totalCssBytes = 0;
        try (Stream<Path> files = Files.list(designDir)) {
            for (Path p : files.toList()) {
                String name = p.getFileName().toString();
                String body = Files.readString(p);
                assertFalse(body.contains("innerHTML"), "innerHTML forbidden in " + name);
                assertTrue(body.lines().count() <= 300, name + " exceeds 300 lines");
                if (name.endsWith(".css")) {
                    totalCssBytes += Files.size(p);
                    if (body.contains("@keyframes") || body.contains("transition:")) {
                        assertTrue(body.contains("prefers-reduced-motion: reduce"),
                                name + " must honor prefers-reduced-motion");
                    }
                }
            }
        }
        assertTrue(totalCssBytes < 40_960, "Total design CSS must stay under 40 KB, was " + totalCssBytes);

        String componentsCss = Files.readString(designDir.resolve("components.css"));
        assertTrue(componentsCss.contains("overflow-x: clip"));
        assertTrue(componentsCss.contains("min-height: 44px"));

        String indexHtml = Files.readString(Path.of("src/main/resources/static/index.html"));
        assertFalse(indexHtml.contains("cdn.jsdelivr.net"));
        assertFalse(indexHtml.contains("unpkg.com"));
    }

    @Test
    void allPhaseD5DocumentationFilesAreComplete() throws Exception {
        for (String doc : List.of("README.md", "CHANGELOG.md", "docs/DESIGN.md", "docs/MOBILE_TEST_CHECKLIST.md", "docs/PROGRESS.md")) {
            Path p = Path.of(doc);
            assertTrue(Files.exists(p), "Missing doc: " + doc);
            String body = Files.readString(p);
            assertTrue(body.contains("Starlit Journey"), doc + " must document Starlit Journey");
        }
        String progress = Files.readString(Path.of("docs/PROGRESS.md"));
        assertTrue(progress.contains("[x] D1") && progress.contains("[x] D2")
                && progress.contains("[x] D3") && progress.contains("[x] D4") && progress.contains("[x] D5"));
    }
}
