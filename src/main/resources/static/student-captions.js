// Adds windowed English captions and a CSS-based expanded player for students.
(function () {
    'use strict';

    const WINDOW_SECONDS = 600;
    const PREFETCH_SECONDS = 60;
    const STORAGE_PREFIX = 'student-caption:v1:';
    const PREFERENCE_KEY = 'student-caption-enabled';
    const state = {
        episodeId: null,
        player: null,
        playing: false,
        enabled: readPreference(),
        timer: null,
        windows: new Map(),
        pending: new Map(),
        retryAfter: new Map(),
        unavailableEpisodes: new Set(),
        prefetchStarted: new Set(),
        ui: null
    };
    function readPreference() {
        try { return localStorage.getItem(PREFERENCE_KEY) === 'on'; } catch (_) { return false; }
    }
    function windowKey(episodeId, start) {
        return STORAGE_PREFIX + episodeId + ':' + start;
    }
    function rememberWindow(episodeId, start, data) {
        if (episodeId !== state.episodeId) return data;
        state.windows.set(start, data);
        try {
            sessionStorage.setItem(windowKey(episodeId, start), JSON.stringify(data));
            trimStoredWindows();
        } catch (_) {}
        return data;
    }

    function trimStoredWindows() {
        const keys = [];
        for (let i = 0; i < sessionStorage.length; i += 1) {
            const key = sessionStorage.key(i);
            if (key && key.startsWith(STORAGE_PREFIX)) keys.push(key);
        }
        while (keys.length > 12) sessionStorage.removeItem(keys.shift());
    }
    function readStoredWindow(episodeId, start) {
        try {
            const raw = sessionStorage.getItem(windowKey(episodeId, start));
            if (!raw) return null;
            const data = JSON.parse(raw);
            if (data && data.available && Array.isArray(data.cues)) {
                state.windows.set(start, data);
                return data;
            }
        } catch (_) {}
        return null;
    }

    function endpoint(episodeId, suffix) {
        return '/api/student/episodes/' + encodeURIComponent(episodeId) + '/captions' + (suffix || '');
    }
    function loadWindow(start, prefetch) {
        const episodeId = state.episodeId;
        if (!episodeId) return Promise.resolve(null);
        if (state.windows.has(start)) return Promise.resolve(state.windows.get(start));
        const cached = readStoredWindow(episodeId, start);
        if (cached) return Promise.resolve(cached);

        const key = episodeId + ':' + start;
        if (state.unavailableEpisodes.has(episodeId)) {
            if (episodeId === state.episodeId) state.ui.request.hidden = false;
            return Promise.resolve({ available: false, cues: [] });
        }
        if (state.pending.has(key)) return state.pending.get(key);
        if ((state.retryAfter.get(key) || 0) > Date.now()) return Promise.resolve(null);

        const request = fetch(endpoint(episodeId) + '?from=' + start + '&to=' + (start + WINDOW_SECONDS), {
            headers: { 'X-Requested-With': 'XMLHttpRequest' }
        }).then(function (response) {
            if (!response.ok) throw new Error('HTTP ' + response.status);
            return response.json();
        }).then(function (payload) {
            const data = {
                available: payload.available === true,
                cues: Array.isArray(payload.cues) ? payload.cues : []
            };
            if (data.available) rememberWindow(episodeId, start, data);
            else state.unavailableEpisodes.add(episodeId);
            if (episodeId === state.episodeId && start === currentWindowStart()) {
                state.ui.request.hidden = data.available;
                state.ui.status.textContent = data.available ? '' : 'No English captions yet.';
            }
            return data;
        }).catch(function () {
            state.retryAfter.set(key, Date.now() + 10000);
            if (!prefetch && episodeId === state.episodeId) {
                state.ui.status.textContent = 'English captions could not load. Try again shortly.';
            }
            return null;
        }).finally(function () {
            state.pending.delete(key);
        });
        state.pending.set(key, request);
        return request;
    }
    function currentTime() {
        try {
            if (state.player && typeof state.player.getCurrentTime === 'function') {
                return Math.max(0, Number(state.player.getCurrentTime()) || 0);
            }
        } catch (_) {}
        return 0;
    }
    function currentWindowStart() {
        return Math.floor(currentTime() / WINDOW_SECONDS) * WINDOW_SECONDS;
    }
    function findCue(cues, time) {
        let low = 0;
        let high = cues.length - 1;
        while (low <= high) {
            const middle = Math.floor((low + high) / 2);
            const cue = cues[middle];
            if (Number(cue.startSec) <= time) low = middle + 1;
            else high = middle - 1;
        }
        if (high < 0) return null;
        const cue = cues[high];
        return Number(cue.endSec) >= time ? cue : null;
    }
    function renderCue(time, start) {
        if (!state.enabled || !state.ui) return;
        const data = state.windows.get(start);
        const cue = data && data.available ? findCue(data.cues, time) : null;
        const text = cue && typeof cue.text === 'string' ? cue.text.trim() : '';
        state.ui.captionText.textContent = text;
        state.ui.display.hidden = !text;
    }
    function syncPlayback() {
        if (!state.enabled || !state.episodeId || !state.player) return;
        const time = currentTime();
        const start = Math.floor(time / WINDOW_SECONDS) * WINDOW_SECONDS;
        const data = state.windows.get(start) || readStoredWindow(state.episodeId, start);
        if (!data) {
            loadWindow(start, false).then(function () { renderCue(currentTime(), start); });
        } else {
            renderCue(time, start);
        }

        if (start + WINDOW_SECONDS - time <= PREFETCH_SECONDS) {
            const nextStart = start + WINDOW_SECONDS;
            if (!state.prefetchStarted.has(nextStart)) {
                state.prefetchStarted.add(nextStart);
                loadWindow(nextStart, true);
            }
        }
    }
    function stopTimer() {
        if (state.timer !== null) window.clearInterval(state.timer);
        state.timer = null;
    }
    function updateTimer() {
        stopTimer();
        if (state.enabled && state.playing && state.player) {
            syncPlayback();
            state.timer = window.setInterval(syncPlayback, 250);
        } else if (state.enabled && state.player) {
            syncPlayback();
        }
    }
    function setEnabled(enabled) {
        state.enabled = enabled;
        state.ui.toggle.textContent = 'EN Captions: ' + (enabled ? 'On' : 'Off');
        state.ui.toggle.setAttribute('aria-pressed', String(enabled));
        state.ui.status.textContent = '';
        if (!enabled) {
            state.ui.display.hidden = true;
            state.ui.request.hidden = true;
        }
        try { localStorage.setItem(PREFERENCE_KEY, enabled ? 'on' : 'off'); } catch (_) {}
        updateTimer();
    }
    function setEpisode(episodeId) {
        if (String(episodeId || '') === String(state.episodeId || '')) return;
        state.episodeId = episodeId ? String(episodeId) : null;
        state.player = null;
        state.playing = false;
        stopTimer();
        state.windows.clear();
        state.retryAfter.clear();
        state.prefetchStarted.clear();
        state.ui.request.textContent = 'Request English captions';
        state.ui.request.disabled = false;
        state.ui.display.hidden = true;
        state.ui.request.hidden = true;
        state.ui.status.textContent = '';
        closeExpanded(false);
    }
    function setPlayer(player) {
        state.player = player || null;
        if (state.enabled && state.player && state.episodeId) syncPlayback();
        updateTimer();
    }
    function setPlaying(playing) {
        state.playing = Boolean(playing);
        updateTimer();
    }
    function closeExpanded(returnFocus) {
        const wasExpanded = document.body.classList.contains('student-captions-expanded');
        document.body.classList.remove('student-captions-expanded');
        if (state.ui) {
            state.ui.expand.textContent = 'Expand';
            state.ui.expand.setAttribute('aria-expanded', 'false');
            if (wasExpanded && returnFocus) state.ui.expand.focus();
        }
    }
    function toggleExpanded() {
        const expanded = document.body.classList.toggle('student-captions-expanded');
        state.ui.expand.textContent = expanded ? 'Close' : 'Expand';
        state.ui.expand.setAttribute('aria-expanded', String(expanded));
    }
    function requestCaptions() {
        state.ui.request.disabled = true;
        fetch(endpoint(state.episodeId, '/request'), {
            method: 'POST',
            headers: { 'X-Requested-With': 'XMLHttpRequest' }
        }).then(function (response) {
            if (!response.ok) throw new Error('HTTP ' + response.status);
            return response.json();
        }).then(function () {
            state.ui.request.textContent = 'Request sent';
            state.ui.status.textContent = 'Your request was recorded.';
        }).catch(function () {
            state.ui.status.textContent = 'Could not record the request. Try again.';
            state.ui.request.disabled = false;
        });
    }
    function makeButton(label, className) {
        const button = document.createElement('button');
        button.type = 'button';
        button.className = className;
        button.textContent = label;
        return button;
    }
    function mount() {
        const playerWrapper = document.getElementById('player-wrapper');
        if (!playerWrapper || document.getElementById('student-caption-panel')) return;

        const panel = document.createElement('section');
        panel.id = 'student-caption-panel';
        panel.className = 'student-caption-panel';
        panel.setAttribute('aria-label', 'English captions');

        const controls = document.createElement('div');
        controls.className = 'student-caption-controls';
        const toggle = makeButton('EN Captions: ' + (state.enabled ? 'On' : 'Off'), 'student-caption-toggle');
        toggle.setAttribute('aria-pressed', String(state.enabled));
        const machineLabel = document.createElement('span');
        machineLabel.className = 'student-caption-machine-label';
        machineLabel.textContent = 'Machine-translated';
        const expand = makeButton('Expand', 'student-caption-expand');
        expand.setAttribute('aria-expanded', 'false');
        const request = makeButton('Request English captions', 'student-caption-request');
        request.hidden = true;

        const display = document.createElement('div');
        display.id = 'student-caption-display';
        display.className = 'student-caption-display';
        display.setAttribute('role', 'status');
        display.setAttribute('aria-live', 'polite');
        display.setAttribute('aria-atomic', 'true');
        display.hidden = true;
        const captionText = document.createElement('span');
        captionText.className = 'student-caption-text';
        display.appendChild(captionText);

        const status = document.createElement('span');
        status.className = 'student-caption-status';
        status.setAttribute('aria-live', 'polite');

        controls.append(toggle, machineLabel, expand, request);
        panel.append(controls, display, status);
        playerWrapper.insertAdjacentElement('afterend', panel);
        state.ui = { panel: panel, toggle: toggle, expand: expand, request: request, display: display, captionText: captionText, status: status };

        toggle.addEventListener('click', function () { setEnabled(!state.enabled); });
        expand.addEventListener('click', toggleExpanded);
        request.addEventListener('click', requestCaptions);
        document.addEventListener('keydown', function (event) {
            if (event.key === 'Escape') closeExpanded(true);
        });
        if (state.enabled) updateTimer();
    }

    window.StudentCaptions = { setEpisode: setEpisode, setPlayer: setPlayer, setPlaying: setPlaying };
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', mount, { once: true });
    else mount();
})();
