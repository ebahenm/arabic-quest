// Prepare sanitized EPUB, HTML and Markdown chapters, chunk manifests and a separate Arabic search index.
package com.arabicquest.service;

import com.arabicquest.model.LibraryBook.Chapter;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.springframework.stereotype.Service;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class LibraryImportService {
    private static final Parser MARKDOWN = Parser.builder().build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder().build();

    public record Prepared(List<Chapter> chapters, List<String> chunks,
                           Map<String, List<Integer>> index, int strippedTags) {}

    java.util.stream.Stream<LibraryMarkup.Clean> pages(String filename, byte[] input) {
        if (filename == null || filename.contains("/") || filename.contains("\\") || filename.contains("..")
                || filename.indexOf('\0') >= 0 || filename.contains(":")) {
            throw new IllegalArgumentException("Unsafe book filename.");
        }
        if (input == null || input.length == 0 || input.length > LibraryStorage.MAX_OBJECT_BYTES) {
            throw new IllegalArgumentException("Book must be between 1 byte and 16 MiB.");
        }
        String name = filename.toLowerCase(Locale.ROOT);
        boolean markdown = name.endsWith(".md") || name.endsWith(".markdown");
        boolean epub = name.endsWith(".epub");
        if (!markdown && !epub && !name.endsWith(".html") && !name.endsWith(".htm")) {
            throw new IllegalArgumentException("Only EPUB, HTML and Markdown are supported.");
        }
        List<byte[]> sources = epub ? new LibraryEpub().chapters(input) : List.of(input);
        return sources.stream().map(this::decode)
                .map(text -> markdown ? RENDERER.render(MARKDOWN.parse(text)) : text)
                .map(LibraryMarkup::clean);
    }

    public Prepared prepare(String filename, byte[] input) {
        Assembly book = new Assembly();
        pages(filename, input).forEachOrdered(book::add);
        if (book.chapters.isEmpty()) throw new IllegalArgumentException("No readable book text.");
        return new Prepared(List.copyOf(book.chapters), List.copyOf(book.chunks),
                book.index.postings(), book.stripped);
    }

    private String decode(byte[] source) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(source)).toString();
            if (text.indexOf('\0') >= 0 || text.startsWith("%PDF-")) throw new IllegalArgumentException("Invalid book text.");
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("Book text must be UTF-8.", e);
        }
    }

    private static final class Assembly {
        final List<Chapter> chapters = new ArrayList<>();
        final List<String> chunks = new ArrayList<>();
        final ArabicBookIndex index = new ArabicBookIndex();
        int stripped;
        int elements;

        void add(LibraryMarkup.Clean page) {
            stripped += page.strippedTags();
            elements += page.body().getAllElements().size();
            if (elements > 150_000) throw new IllegalArgumentException("Too many book elements.");
            String title = page.title();
            List<Node> section = new ArrayList<>();
            for (Node node : page.body().childNodes()) {
                if (node instanceof Element heading && heading.normalName().equals("h2")) {
                    finish(section, title);
                    section.clear();
                    title = heading.text();
                }
                section.add(node);
            }
            finish(section, title);
        }

        void finish(List<Node> section, String title) {
            if (section.isEmpty()) return;
            int first = chunks.size() + 1;
            int words = 0;
            for (var part : new LibraryChunks().split(section)) {
                chunks.add(part.html());
                index.add(chunks.size(), part.text());
                words += part.words();
            }
            if (words == 0) return;
            String label = title.isBlank() ? "الفصل " + (chapters.size() + 1) : title;
            chapters.add(new Chapter(label, first, chunks.size() - first + 1, words));
        }
    }
}
