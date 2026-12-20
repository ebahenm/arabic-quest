// The reader receives only public book details and the current account's own reading state.
package com.arabicquest.model;

import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;

public record ReaderState(LibraryBook.Metadata metadata, List<LibraryBook.Chapter> chapters,
                          boolean signedIn, Long readerId, LibraryBook.LicenseType licenseType,
                          Position resume, Map<Integer, Double> completion,
                          List<Bookmark> bookmarks, List<LibraryHighlight> highlights) {
    public record Position(@Positive int chunkId, @NotNull @DecimalMin("0") @DecimalMax("1") Double pageFraction) {}
    public record Bookmark(long id, int chunkId, double pageFraction) {}
}
