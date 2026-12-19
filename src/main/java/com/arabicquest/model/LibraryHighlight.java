// A private annotation uses a text quote and context within one chunk, never a page or offset.
package com.arabicquest.model;

import jakarta.validation.constraints.*;

public record LibraryHighlight(long id, int chunkId, String normalizedQuote, String prefix, String suffix,
                               Color color, String note) {
    public enum Color { GOLD, SAGE, ROSE, SKY }

    public record Selection(@Positive int chunkId, @NotBlank @Size(max = 1200) String normalizedQuote,
                            @NotNull @Size(max = 160) String prefix, @NotNull @Size(max = 160) String suffix,
                            @NotNull Color color, @Size(max = 2000) String note) {}

    public record Edit(@NotNull Color color, @Size(max = 2000) String note) {}
}
