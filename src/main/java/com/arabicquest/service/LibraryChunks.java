// Split sanitized chapter nodes at word boundaries, reopening inline and list markup in the next chunk.
package com.arabicquest.service;

import org.jsoup.nodes.*;
import java.util.*;
import java.util.regex.Pattern;

final class LibraryChunks {
    private static final int TARGET = 1800;
    private static final Pattern WORDS = Pattern.compile("\\S+\\s*|\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    record Part(String html, String text, int words) {}
    private final List<Part> parts = new ArrayList<>();
    private final List<Element> ancestors = new ArrayList<>();
    private Element body;
    private Element parent;
    private int count;

    List<Part> split(List<Node> chapter) {
        reset();
        for (Node node : chapter) visit(node);
        flush();
        return parts;
    }

    private void reset() {
        Document document = Document.createShell("");
        document.outputSettings().prettyPrint(false).escapeMode(Entities.EscapeMode.xhtml);
        parent = body = document.body();
        count = 0;
        for (Element ancestor : ancestors) open(ancestor);
    }

    private void open(Element element) {
        Element copy = new Element(element.normalName());
        if (element.hasAttr("data-note")) copy.attr("data-note", element.attr("data-note"));
        parent.appendChild(copy);
        parent = copy;
    }

    private void visit(Node node) {
        if (node instanceof TextNode text) {
            append(text.getWholeText());
        } else if (node instanceof Element element) {
            if (ancestors.size() >= 64) throw new IllegalArgumentException("Book markup nested too deeply.");
            if (count == TARGET) {
                flush();
                reset();
            }
            open(element);
            ancestors.add(element);
            for (Node child : element.childNodes()) visit(child);
            ancestors.removeLast();
            parent = parent.parent();
        }
    }

    private void append(String text) {
        var tokens = WORDS.matcher(text);
        int start = 0;
        while (tokens.find()) {
            if (Character.isSpaceChar(text.charAt(tokens.start())) || Character.isWhitespace(text.charAt(tokens.start()))) continue;
            if (count == TARGET) {
                parent.appendText(text.substring(start, tokens.start()));
                flush();
                reset();
                start = tokens.start();
            }
            count++;
        }
        if (start < text.length()) parent.appendText(text.substring(start));
    }

    private void flush() {
        if (count != 0) parts.add(new Part(body.html(), body.text(), count));
    }
}
