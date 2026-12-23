// Check automatic provider choice, transcript triggers, single-flight scheduling and job diagnostics.
package com.arabicquest;

import com.arabicquest.model.GenerationJob;
import com.arabicquest.repository.*;
import com.arabicquest.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class QuizAutoRoutingTest {
    private final DeepSeekClient deepSeek = mock(DeepSeekClient.class);
    private final EpisodeTranscriptRepository transcripts = mock(EpisodeTranscriptRepository.class);

    @Test
    void deepSeekIsPrimaryEvenWithLegacyConfiguration() {
        ClaudeClient retired = mock(ClaudeClient.class);
        GeminiTextClient gemini = mock(GeminiTextClient.class);
        when(retired.isConfigured()).thenReturn(true);
        when(gemini.isConfigured()).thenReturn(true);
        when(deepSeek.isConfigured()).thenReturn(true);
        when(deepSeek.getModel()).thenReturn("deepseek-flash");
        var plan = PipelineModelRouter.resolveProviders(null, retired, gemini, deepSeek);
        assertThat(plan.writerProvider()).isEqualTo("deepseek");
        assertThat(plan.verifierProvider()).isEqualTo("gemini");
        when(deepSeek.isConfigured()).thenReturn(false);
        assertThat(PipelineModelRouter.resolveProviders("claude", retired, gemini, deepSeek)
                .writerProvider()).isEqualTo("gemini");
        verify(retired, never()).getModel();
    }

    @Test
    void storedTranscriptTriggersOnlyOneConcurrentJob() {
        var worker = mock(AutoQuizAsyncWorker.class);
        var service = new AutoQuizGenerationService(mock(QuestionRepository.class), mock(OpenQuestionRepository.class),
                null, null, transcripts, mock(AiQuizService.class), worker);
        when(transcripts.existsByEpisodeId(3L)).thenReturn(true);
        service.onQuizNotReady(2L);
        service.onQuizNotReady(3L);
        service.onQuizNotReady(3L);
        verify(worker).executeAutoGeneration(eq(3L), eq(false), any());
        verifyNoMoreInteractions(worker);
    }

    @Test
    void missingAndFailedJobsLogReasonsAndReleaseLocks(CapturedOutput output) {
        var jobs = mock(GenerationJobService.class);
        var worker = new AutoQuizAsyncWorker(null, jobs, deepSeek, transcripts, null, null, null);
        var job = mock(GenerationJob.class);
        var release = mock(Runnable.class);
        when(transcripts.existsByEpisodeId(3L)).thenReturn(true);
        when(job.getId()).thenReturn(42L);
        when(job.getStatus()).thenReturn("FAILED");
        when(job.getSanitizedError()).thenReturn("DeepSeek returned HTTP 503");
        when(jobs.enqueueJob(3L, null, null, true)).thenReturn(job);
        when(jobs.awaitJob(eq(42L), anyLong())).thenReturn(null, job);
        worker.executeAutoGeneration(3L, false, release);
        worker.executeAutoGeneration(3L, false, release);
        verify(release, times(2)).run();
        assertThat(output.getAll()).contains("Generation job #42 is missing", "DeepSeek returned HTTP 503");
    }
}
