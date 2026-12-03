// Student learning extras: post-pass "What you learned" recap (zero AI calls), private per-episode Notes, and friendly fail re-watch timestamps.
(function () {
    'use strict';

    let activeEpisodeId = null;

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

    function seekPlayerTo(seconds) {
        if (window.ytPlayer && typeof window.ytPlayer.seekTo === 'function') {
            window.ytPlayer.seekTo(seconds, true);
            const playerWrap = document.getElementById('player-wrapper');
            if (playerWrap) playerWrap.scrollIntoView({ behavior: 'smooth', block: 'center' });
        }
    }

    async function loadEpisodeExtras(episodeId) {
        if (!episodeId || !localStorage.getItem('aq_student_token')) return;
        activeEpisodeId = episodeId;
        loadNotes(episodeId);
        loadRecap(episodeId);
    }

    async function loadNotes(episodeId) {
        const area = document.getElementById('student-episode-note-input');
        const status = document.getElementById('student-episode-note-status');
        if (!area) return;
        try {
            const res = await fetch('/api/student/episodes/' + episodeId + '/notes', { headers: authHeaders() });
            if (!res.ok) return;
            const d = await res.json();
            area.value = d.noteText || '';
            if (status) status.textContent = '';
        } catch (_) { /* silent */ }
    }

    async function saveNotes() {
        const area = document.getElementById('student-episode-note-input');
        const status = document.getElementById('student-episode-note-status');
        if (!area || !activeEpisodeId) return;
        try {
            const res = await fetch('/api/student/episodes/' + activeEpisodeId + '/notes', {
                method: 'PUT', headers: authHeaders(), body: JSON.stringify({ noteText: area.value })
            });
            if (status) status.textContent = res.ok ? 'Saved privately ✓' : 'Could not save note.';
        } catch (_) {
            if (status) status.textContent = 'Offline — note not saved.';
        }
    }

    async function loadRecap(episodeId) {
        const card = document.getElementById('student-recap-card');
        const list = document.getElementById('student-recap-list');
        if (!card || !list) return;
        try {
            const res = await fetch('/api/student/episodes/' + episodeId + '/recap', { headers: authHeaders() });
            if (!res.ok) { card.style.display = 'none'; return; }
            const d = await res.json();
            if (!d.unlocked || !d.points || !d.points.length) {
                card.style.display = 'none';
                return;
            }
            list.textContent = '';
            d.points.forEach(pt => {
                const row = el('div');
                row.style.cssText = 'display:flex;justify-content:space-between;align-items:flex-start;gap:0.6rem;padding:0.55rem 0.75rem;background:var(--bg-subtle);border-radius:10px;border:1px solid var(--border);font-size:0.86rem;';
                row.appendChild(el('span', '', '• ' + pt.takeaway));
                if (pt.timestampFormatted && pt.timestampSeconds !== null) {
                    const jump = el('button', 'btn-ghost', '▶ ' + pt.timestampFormatted);
                    jump.type = 'button';
                    jump.style.cssText = 'padding:0.2rem 0.55rem;font-size:0.78rem;white-space:nowrap;min-height:36px;';
                    jump.addEventListener('click', () => seekPlayerTo(pt.timestampSeconds));
                    row.appendChild(jump);
                }
                list.appendChild(row);
            });
            card.style.display = 'block';
        } catch (_) { card.style.display = 'none'; }
    }

    function renderFailTimestamps(reviewTimestamps) {
        const msgEl = document.getElementById('modal-message');
        if (!msgEl) return;
        const old = document.getElementById('modal-fail-rewatch-box');
        if (old) old.remove();
        if (!Array.isArray(reviewTimestamps) || !reviewTimestamps.length) return;

        const box = el('div');
        box.id = 'modal-fail-rewatch-box';
        box.style.cssText = 'margin:0.85rem 0 1rem;padding:0.75rem;background:rgba(59,130,246,0.12);border:1px solid rgba(96,165,250,0.4);border-radius:12px;text-align:left;';
        const heading = el('div', '', '💡 You are close! Re-watch these parts before retrying:');
        heading.style.cssText = 'font-size:0.84rem;font-weight:700;color:#bfdbfe;margin-bottom:0.5rem;';
        box.appendChild(heading);
        const chips = el('div');
        chips.style.cssText = 'display:flex;flex-wrap:wrap;gap:0.45rem;';
        reviewTimestamps.forEach(item => {
            const btn = el('button', 'btn-ghost', '▶ Jump to ' + (item.formatted || '0:00'));
            btn.type = 'button';
            btn.style.minHeight = '44px';
            btn.addEventListener('click', () => {
                if (typeof window.closeModal === 'function') window.closeModal();
                seekPlayerTo(Number(item.seconds || 0));
            });
            chips.appendChild(btn);
        });
        box.appendChild(chips);
        msgEl.parentNode.insertBefore(box, msgEl.nextSibling);
    }

    function init() {
        const quizSec = document.getElementById('quiz-section');
        if (!quizSec || document.getElementById('student-notes-card')) return;

        // Post-pass "What you learned" recap card
        const recapCard = el('section', 'vocab-drawer');
        recapCard.id = 'student-recap-card';
        recapCard.style.display = 'none';
        recapCard.appendChild(el('h3', '', '✨ What You Learned (Episode Recap)'));
        const recapList = el('div');
        recapList.id = 'student-recap-list';
        recapList.style.cssText = 'display:flex;flex-direction:column;gap:0.45rem;margin-top:0.6rem;';
        recapCard.appendChild(recapList);

        // Private per-episode Notes card
        const notesCard = el('section', 'vocab-drawer');
        notesCard.id = 'student-notes-card';
        notesCard.style.marginTop = '1rem';
        notesCard.appendChild(el('h3', '', '📝 My Private Episode Notes'));
        const area = el('textarea');
        area.id = 'student-episode-note-input';
        area.rows = 3;
        area.maxLength = 4000;
        area.placeholder = 'Jot down key lessons, Arabic phrases, or reflections (private to you)...';
        area.style.cssText = 'width:100%;margin-top:0.55rem;padding:0.75rem;border-radius:10px;border:1px solid var(--border);background:var(--bg-subtle);color:#f8fafc;font-family:inherit;resize:vertical;';
        const foot = el('div');
        foot.style.cssText = 'display:flex;justify-content:space-between;align-items:center;margin-top:0.5rem;gap:0.5rem;';
        const status = el('span', '', '');
        status.id = 'student-episode-note-status';
        status.style.cssText = 'font-size:0.8rem;color:#6ee7b7;';
        const saveBtn = el('button', 'btn-ghost', '💾 Save Notes');
        saveBtn.type = 'button';
        saveBtn.style.minHeight = '44px';
        saveBtn.addEventListener('click', saveNotes);
        foot.appendChild(status);
        foot.appendChild(saveBtn);
        notesCard.appendChild(area);
        notesCard.appendChild(foot);

        quizSec.parentNode.insertBefore(recapCard, quizSec);
        quizSec.parentNode.insertBefore(notesCard, quizSec);

        // Hook episode switches via custom event or polling active episode
        window.addEventListener('aq:episode-selected', (e) => {
            if (e.detail && e.detail.episodeId) loadEpisodeExtras(e.detail.episodeId);
        });
    }

    window.StudentLearningExtras = { loadEpisodeExtras, renderFailTimestamps, seekPlayerTo };
    document.addEventListener('DOMContentLoaded', init);
})();
