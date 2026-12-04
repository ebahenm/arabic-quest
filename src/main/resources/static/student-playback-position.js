// Displays saved video timestamp ("Saved at MM:SS" / "Resuming from MM:SS") below the YouTube player with auto-seek and "Start from 0:00" reset (anti-cheat watch-credit timer stays hidden).
(function () {
    'use strict';

    let currentEpisodeId = null;
    let lastKnownPos = 0;
    let seekTimer = null;

    function el(tag, cls, text) {
        const n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function fmtMMSS(sec) {
        const s = Math.max(0, Math.floor(Number(sec || 0)));
        const h = Math.floor(s / 3600);
        const m = Math.floor((s % 3600) / 60);
        const rem = s % 60;
        if (h > 0) return h + ':' + String(m).padStart(2, '0') + ':' + String(rem).padStart(2, '0');
        return m + ':' + String(rem).padStart(2, '0');
    }

    function authHeaders() {
        const t = localStorage.getItem('aq_student_token');
        return t ? { 'Authorization': 'Bearer ' + t } : {};
    }

    function storageKey(epId) {
        return 'aq_saved_pos_ep_' + String(epId);
    }

    function ensureBar() {
        const playerWrap = document.getElementById('player-wrapper');
        if (!playerWrap) return null;
        let bar = document.getElementById('aq-saved-position-bar');
        if (!bar) {
            bar = el('div', 'aq-saved-pos-bar');
            bar.id = 'aq-saved-position-bar';
            bar.style.cssText = 'display:none;align-items:center;justify-content:space-between;gap:0.65rem;flex-wrap:wrap;margin-top:0.5rem;padding:0.5rem 0.85rem;border-radius:10px;background:rgba(15,23,42,0.82);border:1px solid rgba(245,158,11,0.38);font-size:0.84rem;color:#fde68a;';
            const textSpan = el('span', '', '');
            textSpan.id = 'aq-saved-pos-text';
            const resetBtn = el('button', 'btn-ghost', '↺ Start from 0:00');
            resetBtn.id = 'aq-btn-restart-zero';
            resetBtn.type = 'button';
            resetBtn.style.cssText = 'padding:0.25rem 0.65rem;font-size:0.78rem;min-height:36px;';
            resetBtn.addEventListener('click', () => {
                if (window.ytPlayer && typeof window.ytPlayer.seekTo === 'function') {
                    window.ytPlayer.seekTo(0, true);
                }
                if (currentEpisodeId) localStorage.setItem(storageKey(currentEpisodeId), '0');
                lastKnownPos = 0;
                showBadge('Started from 0:00', false);
            });
            bar.appendChild(textSpan);
            bar.appendChild(resetBtn);
            playerWrap.parentNode.insertBefore(bar, playerWrap.nextSibling);
        }
        return bar;
    }

    function showBadge(labelText, showReset) {
        const bar = ensureBar();
        if (!bar) return;
        const txt = document.getElementById('aq-saved-pos-text');
        const btn = document.getElementById('aq-btn-restart-zero');
        if (txt) txt.textContent = labelText;
        if (btn) btn.style.display = showReset ? 'inline-flex' : 'none';
        bar.style.display = 'flex';
    }

    function autoSeekWhenReady(targetSec) {
        if (!targetSec || targetSec < 5) return;
        clearInterval(seekTimer);
        let tries = 0;
        seekTimer = setInterval(() => {
            tries++;
            if (window.ytPlayer && typeof window.ytPlayer.seekTo === 'function') {
                try {
                    window.ytPlayer.seekTo(targetSec, true);
                    clearInterval(seekTimer);
                } catch (_) { /* player still initializing */ }
            }
            if (tries >= 25) clearInterval(seekTimer);
        }, 350);
    }

    function captureCurrentPosition(reason) {
        if (!currentEpisodeId) return;
        let pos = 0;
        if (window.ytPlayer && typeof window.ytPlayer.getCurrentTime === 'function') {
            try { pos = Math.floor(Number(window.ytPlayer.getCurrentTime() || 0)); } catch (_) { pos = 0; }
        }
        if (pos > 0) {
            lastKnownPos = pos;
            try { localStorage.setItem(storageKey(currentEpisodeId), String(pos)); } catch (_) {}
            showBadge('💾 Saved at ' + fmtMMSS(pos), true);
            if (reason === 'pause' && window.TeenUx && typeof window.TeenUx.showMiniToast === 'function') {
                window.TeenUx.showMiniToast('Progress saved at ' + fmtMMSS(pos) + ' — pick up right here anytime!');
            }
        }
    }

    async function onEpisodeOpened(episodeId) {
        if (!episodeId) return;
        currentEpisodeId = episodeId;
        const bar = ensureBar();
        if (bar) bar.style.display = 'none';

        let savedSec = Number(window.__aqPendingResumeSeconds || 0);
        window.__aqPendingResumeSeconds = 0;

        if (!savedSec && localStorage.getItem('aq_student_token')) {
            try {
                const res = await fetch('/api/student/episodes/' + episodeId + '/watch-status', { headers: authHeaders() });
                if (res.ok) {
                    const st = await res.json();
                    savedSec = Math.max(savedSec, Number(st.lastPositionSeconds || 0));
                }
            } catch (_) { /* ignore */ }
        }
        if (!savedSec) {
            try { savedSec = Number(localStorage.getItem(storageKey(episodeId)) || 0); } catch (_) { savedSec = 0; }
        }

        if (savedSec >= 5) {
            lastKnownPos = savedSec;
            showBadge('📍 Resuming from ' + fmtMMSS(savedSec), true);
            autoSeekWhenReady(savedSec);
        }
    }

    function init() {
        ensureBar();
        window.addEventListener('aq:episode-selected', (e) => {
            if (e.detail && e.detail.episodeId) onEpisodeOpened(e.detail.episodeId);
        });

        // Detect pause via watch-status-label updates (works with both student & beta views)
        const watchLabel = document.getElementById('watch-status-label');
        if (watchLabel) {
            new MutationObserver(() => {
                const txt = String(watchLabel.textContent || '');
                if (txt.indexOf('Paused') !== -1) {
                    captureCurrentPosition('pause');
                }
            }).observe(watchLabel, { childList: true, characterData: true, subtree: true });
        }

        document.addEventListener('visibilitychange', () => {
            if (document.hidden) captureCurrentPosition('leave');
        });
        window.addEventListener('pagehide', () => captureCurrentPosition('leave'));
    }

    window.StudentPlaybackPosition = { onEpisodeOpened, captureCurrentPosition, fmtMMSS };
    document.addEventListener('DOMContentLoaded', init);
})();
