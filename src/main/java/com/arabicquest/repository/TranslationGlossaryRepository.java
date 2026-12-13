package com.arabicquest.repository;

import com.arabicquest.model.TranslationGlossaryEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TranslationGlossaryRepository extends JpaRepository<TranslationGlossaryEntry, Long> {
    List<TranslationGlossaryEntry> findAllByOrderByArabicTermAsc();
    Optional<TranslationGlossaryEntry> findByArabicTermIgnoreCase(String arabicTerm);
}
