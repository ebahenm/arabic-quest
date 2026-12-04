// Idempotent startup backfill ensuring every active episode across all playlists has a Quiz record initialized.
package com.arabicquest.service;

import com.arabicquest.model.Episode;
import com.arabicquest.model.Quiz;
import com.arabicquest.repository.EpisodeRepository;
import com.arabicquest.repository.QuizRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class QuizBackfillRunner {

    private static final Logger log = LoggerFactory.getLogger(QuizBackfillRunner.class);

    private final EpisodeRepository episodeRepository;
    private final QuizRepository quizRepository;

    public QuizBackfillRunner(EpisodeRepository episodeRepository, QuizRepository quizRepository) {
        this.episodeRepository = episodeRepository;
        this.quizRepository = quizRepository;
    }

    @Transactional
    public int backfillMissingQuizzes() {
        List<Episode> activeEpisodes = episodeRepository.findAllNonArchivedOrderByCourseAndSortOrderAsc();
        int created = 0;
        for (Episode ep : activeEpisodes) {
            if (quizRepository.findByEpisodeId(ep.getId()).isEmpty()) {
                Quiz quiz = new Quiz();
                quiz.setEpisode(ep);
                quizRepository.save(quiz);
                created++;
            }
        }
        if (created > 0) {
            log.info("QuizBackfillRunner initialized {} missing Quiz record(s) across active playlists.", created);
        }
        return created;
    }
}
