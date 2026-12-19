// Read prepackaged books from outside the public static resource tree.
package com.arabicquest.service;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.io.IOException;

@Component
public class ClasspathLibraryStorage implements LibraryStorage {
    @Override
    public String read(String key) {
        var resource = new ClassPathResource("library-books/" + LibraryStorage.safeKey(key));
        try (var stream = resource.getInputStream()) {
            return LibraryStorage.readUtf8(stream);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Bundled library object not found.", ex);
        }
    }
}
