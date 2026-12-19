// Verify safe markup, Arabic index generation, bounded chunking and EPUB spine order.
package com.arabicquest.service;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;

class LibraryImportTest {
    private final LibraryImportService importer = new LibraryImportService();

    @Test
    void sanitizerRetainsOnlyInertFormattingAndNoteAttributes() {
        String html = """
            <h1>باب</h1><script>alert(1)</script><style>p{color:red}</style>
            <p onclick='evil()'><a href='javascript:evil()'>حكمة</a><img src=x onerror=evil()>
            <span data-note='١' style='color:red'>نص</span><span>بلا</span><br><em>علم</em></p>
            <svg><script>attack()</script></svg><iframe srcdoc='evil()'></iframe>
            """;
        var result = importer.prepare("book.html", html.getBytes(UTF_8));
        assertThat(result.strippedTags()).isPositive();
        assertThat(result.chunks()).hasSize(1);
        String safe = result.chunks().getFirst();
        assertThat(safe).contains("<h2>باب</h2>", "<span data-note=\"١\">نص</span>", "<em>علم</em>")
                .doesNotContain("script", "style", "evil", "alert", "attack", "href", "<img", "<svg", "<iframe", "<span>");
    }

    @Test
    void foldsArabicAndIndexesEachChunkOnceInOrder() {
        assertThat(ArabicBookIndex.normalize("أَ إِ آ ة ى")).isEqualTo("ا ا ا ه ي");
        String text = "## البداية\n\n**" + "حِكْمَةٌ ".repeat(3750).stripTrailing() + "**\n\n## آخر\n\nإِلَى العِلْم";
        var result = importer.prepare("sample.md", text.getBytes(UTF_8));
        assertThat(result.chapters()).hasSize(2);
        assertThat(result.chapters().getFirst().wordCount()).isEqualTo(3751);
        assertThat(result.chapters().getLast().firstChunk()).isEqualTo(4);
        assertThat(result.chunks()).hasSize(4);
        for (String chunk : result.chunks()) {
            assertThat(Jsoup.parse(chunk).text().split("\\s+").length).isLessThan(3000);
        }
        assertThat(ArabicBookIndex.search(result.index(), "حكمه")).containsExactly(1, 2, 3);
        assertThat(ArabicBookIndex.search(result.index(), "الي العلم")).containsExactly(4);
        assertThat(ArabicBookIndex.search(result.index(), "الحكمة المفقودة")).isEmpty();
    }

    @Test
    void readsSpineInsteadOfArchiveOrder() throws IOException {
        var result = importer.prepare("book.epub", epub("b.xhtml"));
        assertThat(result.chunks()).containsExactly("<p>الثاني</p>", "<p>الأول</p>");
    }

    @Test
    void rejectsUnsafeArchivePathsReferencesAndUnsupportedFormats() throws IOException {
        for (String path : List.of("../x.html", "C:\\x.html", "/x.html", "x/%2e%2e/y")) {
            byte[] archive = zip(Map.of(path, "x"));
            assertThatThrownBy(() -> importer.prepare("book.epub", archive)).hasMessageContaining("Unsafe EPUB path");
        }
        assertThatThrownBy(() -> importer.prepare("book.epub", epub("%2e%2e/b.xhtml"))).hasMessageContaining("Unsafe EPUB path");
        assertThatThrownBy(() -> importer.prepare("book.pdf", new byte[]{1})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> importer.prepare("../book.md", new byte[]{1})).isInstanceOf(IllegalArgumentException.class);
    }

    private byte[] epub(String second) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("META-INF/container.xml", "<container><rootfiles><rootfile full-path='OEBPS/book.opf'/></rootfiles></container>");
        files.put("OEBPS/book.opf", """
            <package xmlns="http://www.idpf.org/2007/opf"><manifest>
              <item id="a" href="a.xhtml" media-type="application/xhtml+xml"/>
              <item id="b" href="%s" media-type="application/xhtml+xml"/>
            </manifest><spine><itemref idref="b"/><itemref idref="a"/></spine></package>
            """.formatted(second));
        files.put("OEBPS/a.xhtml", "<p>الأول</p>");
        files.put("OEBPS/b.xhtml", "<p>الثاني</p>");
        return zip(files);
    }

    private byte[] zip(Map<String, String> files) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            for (var entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }
}
