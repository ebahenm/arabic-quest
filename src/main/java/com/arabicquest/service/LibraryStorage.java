// Constrain library objects to immutable book IDs, numbered HTML chunks and JSON metadata.
package com.arabicquest.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public interface LibraryStorage {
    int MAX_OBJECT_BYTES = 16 * 1024 * 1024;

    String read(String key);

    default boolean writable() { return false; }

    default void write(String key, String content) {
        throw new IllegalArgumentException("This library storage is read-only.");
    }

    static String safeKey(String key) {
        if (key == null || !key.matches("[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}/(?:(?:index|manifest)\\.json|[1-9][0-9]{0,8}\\.html)")) {
            throw new IllegalArgumentException("Invalid library object key.");
        }
        return key;
    }

    static String readUtf8(InputStream stream) throws IOException {
        byte[] bytes = stream.readNBytes(MAX_OBJECT_BYTES + 1);
        if (bytes.length > MAX_OBJECT_BYTES) throw new IllegalArgumentException("Library object too large.");
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
