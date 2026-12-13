// Stores consistent Arabic-to-English glossary terms injected into caption translation prompts.
package com.arabicquest.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "translation_glossary")
public class TranslationGlossaryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "arabic_term", nullable = false, unique = true, length = 120)
    private String arabicTerm;

    @Column(name = "preferred_english", nullable = false, length = 160)
    private String preferredEnglish;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public TranslationGlossaryEntry() {}

    public TranslationGlossaryEntry(String arabicTerm, String preferredEnglish) {
        this.arabicTerm = arabicTerm;
        this.preferredEnglish = preferredEnglish;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getArabicTerm() { return arabicTerm; }
    public void setArabicTerm(String arabicTerm) { this.arabicTerm = arabicTerm; }
    public String getPreferredEnglish() { return preferredEnglish; }
    public void setPreferredEnglish(String preferredEnglish) { this.preferredEnglish = preferredEnglish; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
