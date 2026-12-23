// Book metadata, publication evidence and ordered chapter manifests without chapter bodies.
package com.arabicquest.model;

import java.util.UUID;

public record LibraryBook(UUID id, Long ownerId, Metadata metadata, Storage storage, Status status, License license) {
    public enum Storage { CLASSPATH, S3 }
    public enum Status { DRAFT, PUBLISHED }
    public enum LicenseType { PUBLIC_DOMAIN, OPEN_ELECTRONIC_LICENSE, WRITTEN_PERMISSION, PRIVATE_PERSONAL_ONLY }

    public record License(LicenseType licenseType, String sourceUrl, String editionNote, boolean licenseVerifiedByAdmin) {}
    public record Metadata(String title, String author, String category, String introduction) {
        public Metadata(String title, String author, String category) {
            this(title, author, category, null);
        }

        public Metadata {
            requireText(title, 300);
            requireText(author, 200);
            requireText(category, 120);
            if (introduction != null && introduction.isBlank()) introduction = null;
            if (introduction != null) requireText(introduction, 900);
        }
    }

    public record Chapter(String title, int firstChunk, int chunkCount, int wordCount) {
        public Chapter {
            requireText(title, 300);
            if (firstChunk < 1 || chunkCount < 1 || wordCount < 1) throw new IllegalArgumentException("Invalid chapter.");
        }
    }

    private static void requireText(String text, int limit) {
        if (text == null || text.isBlank() || text.length() > limit) {
            throw new IllegalArgumentException("Missing or oversized library metadata.");
        }
    }
}
