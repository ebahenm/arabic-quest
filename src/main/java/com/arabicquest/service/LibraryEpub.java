// Read the EPUB container and spine in memory with bounded inflation and no external entities.
package com.arabicquest.service;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.zip.ZipInputStream;

final class LibraryEpub {
    private static final int MAX_ENTRIES = 1500;
    private static final int MAX_INFLATED = 32 * 1024 * 1024;
    private final Map<String, byte[]> files = new HashMap<>();

    List<byte[]> chapters(byte[] archive) {
        try {
            unpack(archive);
            Document container = xml(required("META-INF/container.xml"));
            var roots = container.getElementsByTagNameNS("*", "rootfile");
            if (roots.getLength() == 0) throw new IllegalArgumentException("Missing EPUB package.");
            String opf = reference(((Element) roots.item(0)).getAttribute("full-path"));
            Document book = xml(required(opf));
            String folder = opf.substring(0, opf.lastIndexOf('/') + 1);
            Map<String, String> items = new HashMap<>();
            var manifest = book.getElementsByTagNameNS("*", "item");
            for (int i = 0; i < manifest.getLength(); i++) {
                Element item = (Element) manifest.item(i);
                if (Set.of("application/xhtml+xml", "text/html").contains(item.getAttribute("media-type"))) {
                    items.put(item.getAttribute("id"), folder + reference(item.getAttribute("href")));
                }
            }
            var spine = book.getElementsByTagNameNS("*", "itemref");
            List<byte[]> chapters = new ArrayList<>();
            Set<String> visited = new HashSet<>();
            for (int i = 0; i < spine.getLength(); i++) {
                Element ref = (Element) spine.item(i);
                if ("no".equals(ref.getAttribute("linear"))) continue;
                String path = items.get(ref.getAttribute("idref"));
                if (path == null) throw new IllegalArgumentException("Unsupported EPUB spine item.");
                if (visited.add(path)) chapters.add(required(path));
            }
            if (chapters.isEmpty()) throw new IllegalArgumentException("No readable EPUB chapters.");
            return chapters;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid EPUB container or package.", ex);
        }
    }

    private void unpack(byte[] archive) throws IOException {
        int remaining = MAX_INFLATED;
        int entries = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (++entries > MAX_ENTRIES) throw new IllegalArgumentException("Too many EPUB entries.");
                String path = entry.getName();
                checkPath(path);
                byte[] bytes = zip.readNBytes(remaining + 1);
                remaining -= bytes.length;
                if (remaining < 0) throw new IllegalArgumentException("Expanded EPUB exceeds 32 MiB.");
                if (!entry.isDirectory() && files.putIfAbsent(path, bytes) != null) {
                    throw new IllegalArgumentException("Duplicate EPUB path.");
                }
            }
        }
    }

    private static String reference(String href) {
        URI uri = URI.create(href);
        if (uri.isAbsolute() || uri.getAuthority() != null) throw new IllegalArgumentException("External EPUB path.");
        String path = uri.getPath();
        checkPath(path);
        return path;
    }

    private static void checkPath(String name) {
        if (name.isBlank() || name.startsWith("/") || name.contains("\\") || name.contains(":")
                || name.contains("%") || name.indexOf('\0') >= 0 || Arrays.asList(name.split("/")).contains("..")) {
            throw new IllegalArgumentException("Unsafe EPUB path.");
        }
    }

    private byte[] required(String path) {
        byte[] bytes = files.get(path);
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Missing EPUB entry.");
        return bytes;
    }

    private static Document xml(byte[] bytes) throws Exception {
        if (bytes.length > 1024 * 1024) throw new IllegalArgumentException("Oversized EPUB metadata.");
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
    }
}
