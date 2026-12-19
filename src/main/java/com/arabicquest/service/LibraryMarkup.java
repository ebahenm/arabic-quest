// Convert untrusted markup into the reader's small set of inert text elements.
package com.arabicquest.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import java.util.Set;

final class LibraryMarkup {
    private static final Set<String> TAGS = Set.of("p", "h2", "h3", "blockquote", "em", "strong",
            "span", "br", "ol", "ul", "li");
    private static final Cleaner CLEANER = new Cleaner(new Safelist()
            .addTags(TAGS.toArray(String[]::new)).addAttributes("span", "data-note"));

    record Clean(Element body, int strippedTags, String title) {}

    static Clean clean(String html) {
        Document source = Jsoup.parse(html);
        int before = source.body().getAllElements().size();
        source.select("script,style,template,iframe,object,embed,svg,math,noscript,form").remove();
        for (Element heading : source.select("h1")) heading.tagName("h2");
        for (Element span : source.select("span")) {
            String note = span.attr("data-note");
            if (note.isBlank() || note.length() > 300) span.unwrap();
        }
        Element body = CLEANER.clean(source).body();
        return new Clean(body, Math.max(0, before - body.getAllElements().size()), source.title());
    }
}
