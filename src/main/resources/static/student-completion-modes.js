// Student UI handler for WATCH_ONLY and REFLECTION_ONLY courses: hides MCQ section cleanly and handles reflection-only submission.
(function () {
    'use strict';

    let currentModeState = null;

    function el(tag, cls, text) {
        const n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function authHeaders() {
        const t = localStorage.getItem('aq_student_token');
        return t ? { 'Authorization': 'Bearer ' + t, 'Content-Type': 'application/json' } : { 'Content-Type': 'application/json' };
    }

    function renderModeCard(state) {
        const quizSec = document.getElementById('quiz-section');
        if (!quizSec) return;
        let box = document.getElementById('student-completion-mode-card');
        if (!box) {
            box = el('section', 'vocab-drawer');
            box.id = 'student-completion-mode-card';
            box.style.marginTop = '1rem';
            quizSec.parentNode.insertBefore(box, quizSec);
        }

        if (!state || state.completionMode === 'QUIZ_AND_REFLECTION') {
            box.style.display = 'none';
            return;
        }

        // Never show MCQ section or "Quiz not ready yet" for WATCH_ONLY or REFLECTION_ONLY
        quizSec.style.display = 'none';
        box.style.display = 'block';
        box.textContent = '';

        if (state.completionMode === 'WATCH_ONLY') {
            box.appendChild(el('h3', '', state.passed ? '✅ Episode Completed (Watch-Only Mode)' : '🎬 Watch-Only Episode'));
            const p = el('p', '', state.passed
                ? 'You reached the watch target and earned your episode reward! No quiz is required for this course.'
                : 'No quiz needed for this course! Watch the episode in the player above and it will complete automatically once you reach the watch target.');
            p.style.cssText = 'font-size:0.88rem;color:var(--text-muted);margin-top:0.35rem;';
            box.appendChild(p);
            return;
        }

        if (state.completionMode === 'REFLECTION_ONLY') {
            box.appendChild(el('h3', '', state.passed ? '✅ Written Reflection Completed' : '✍️ Written Reflection (No MCQ Quiz Required)'));
            const prompt = el('p', '', state.reflectionPrompt || 'Summarize what you learned in at least 40 words.');
            prompt.style.cssText = 'font-size:0.9rem;color:#fde68a;margin:0.45rem 0 0.75rem;line-height:1.5;';
            box.appendChild(prompt);

            if (state.passed) {
                box.appendChild(el('div', '', 'Your reflection was saved and your episode reward has been credited!'));
                return;
            }
            if (!state.watchUnlocked) {
                const lockMsg = el('div', '', 'Watch the episode above to unlock the written reflection box.');
                lockMsg.style.cssText = 'font-size:0.84rem;color:var(--text-muted);';
                box.appendChild(lockMsg);
                return;
            }

            const area = el('textarea');
            area.rows = 4;
            area.maxLength = 2000;
            area.placeholder = 'Write your reflection in English (at least 40 words)...';
            area.style.cssText = 'width:100%;padding:0.8rem;border-radius:10px;border:1px solid var(--border);background:var(--bg-subtle);color:#f8fafc;font-family:inherit;resize:vertical;';
            const msg = el('div', '', '');
            msg.style.cssText = 'font-size:0.84rem;margin-top:0.45rem;font-weight:600;';
            const submitBtn = el('button', 'btn-primary', 'Submit Reflection & Complete Episode ➔');
            submitBtn.type = 'button';
            submitBtn.style.cssText = 'margin-top:0.65rem;min-height:44px;';
            submitBtn.addEventListener('click', async () => {
                submitBtn.disabled = true;
                msg.textContent = 'Submitting reflection...';
                try {
                    const res = await fetch('/api/student/episodes/' + state.episodeId + '/reflection-only', {
                        method: 'POST', headers: authHeaders(), body: JSON.stringify({ answerText: area.value })
                    });
                    const d = await res.json();
                    if (res.ok) {
                        msg.style.color = '#6ee7b7';
                        msg.textContent = d.message || 'Episode completed!';
                        if (window.TurathtonaMotion && typeof window.TurathtonaMotion.celebratePass === 'function') {
                            window.TurathtonaMotion.celebratePass(Boolean(d.courseBonusAwarded));
                        }
                        if (window.StudentJourneyUi && typeof window.StudentJourneyUi.refresh === 'function') {
                            window.StudentJourneyUi.refresh();
                        }
                        refreshForEpisode(state.episodeId);
                    } else {
                        msg.style.color = '#fca5a5';
                        msg.textContent = d.message || d.error || 'Please write at least 40 words.';
                    }
                } catch (_) {
                    msg.style.color = '#fca5a5';
                    msg.textContent = 'Network error — please try again.';
                } finally {
                    submitBtn.disabled = false;
                }
            });
            box.appendChild(area);
            box.appendChild(submitBtn);
            box.appendChild(msg);
        }
    }

    async function refreshForEpisode(episodeId) {
        if (!episodeId || !localStorage.getItem('aq_student_token')) return;
        try {
            const res = await fetch('/api/student/episodes/' + episodeId + '/completion-mode', { headers: authHeaders() });
            if (!res.ok) return;
            const prevPassed = currentModeState && currentModeState.episodeId === episodeId && currentModeState.passed;
            currentModeState = await res.json();
            renderModeCard(currentModeState);
            if (!prevPassed && currentModeState.passed && currentModeState.completionMode === 'WATCH_ONLY') {
                if (window.TurathtonaMotion && typeof window.TurathtonaMotion.celebratePass === 'function') {
                    window.TurathtonaMotion.celebratePass(false);
                }
            }
        } catch (_) { /* silent */ }
    }

    window.addEventListener('aq:episode-selected', (e) => {
        if (e.detail && e.detail.episodeId) refreshForEpisode(e.detail.episodeId);
    });
    window.StudentCompletionModes = { refreshForEpisode };
})();
