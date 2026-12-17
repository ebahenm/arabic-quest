// Display the server's saved video position and seek the ready player for this episode.
(() => {
    let episodeId, player, saved, retry;
    const wrapper = document.getElementById('player-wrapper');
    const bar = document.createElement('div');
    bar.id = 'aq-saved-position-bar';
    bar.className = 'aq-saved-pos-bar';
    const label = document.createElement('strong');
    label.id = 'aq-saved-pos-text';
    function button(id, action) {
        const node = document.createElement('button');
        node.type = 'button';
        node.className = 'btn-ghost';
        node.id = id;
        node.addEventListener('click', action);
        return node;
    }
    const resume = button('aq-resume', () => seek(saved));
    const reset = button('aq-btn-restart-zero', async () => {
        const id = episodeId;
        clearTimeout(retry);
        try {
            await window.PlaybackApi.reset(id);
            if (id !== episodeId) return;
            seek(0);
            show(0);
        } catch {
            if (id === episodeId) label.textContent = 'Could not reset. Try again.';
        }
    });
    reset.textContent = '↺ Start from 0:00';
    bar.append(label, resume, reset);
    wrapper.after(bar);
    bar.hidden = true;

    function fmtMMSS(seconds) {
        const pad = value => String(value).padStart(2, '0');
        return pad(Math.floor(seconds / 60)) + ':' + pad(seconds % 60);
    }

    function show(seconds) {
        saved = Math.max(0, Math.floor(seconds || 0));
        bar.hidden = !saved;
        label.textContent = 'Saved at ' + fmtMMSS(saved);
        resume.textContent = 'Resume from ' + fmtMMSS(saved);
        resume.disabled = reset.disabled = !player;
    }

    function seek(seconds) {
        clearTimeout(retry);
        player?.seekTo(seconds, true);
        retry = setTimeout(() => window.StudentCaptions?.syncPlayback(), 450);
    }

    function onEpisodeOpened(id, seconds) {
        clearTimeout(retry);
        episodeId = id;
        player = null;
        show(seconds);
    }

    function ready(instance, seconds) {
        player = instance;
        show(seconds);
        if (!saved) return;
        const target = saved;
        let attempts = 0;
        function land() {
            if (instance !== player || attempts++ >= 4) return;
            try {
                const time = player.getCurrentTime();
                if (Math.abs(time - target) < 1 || (attempts > 1 && time > 1)) {
                    window.StudentCaptions?.syncPlayback();
                    return;
                }
                player.seekTo(target, true);
                window.StudentCaptions?.syncPlayback();
            } catch { /* The iframe can still be buffering. */ }
            retry = setTimeout(land, 450);
        }
        land();
    }

    window.addEventListener('aq:watch-heartbeat-ok', ({ detail }) => {
        if (detail.episodeId !== episodeId || detail.playing || !detail.positionSeconds) return;
        show(detail.positionSeconds);
    });
    window.StudentPlaybackPosition = { onEpisodeOpened, ready, fmtMMSS };
})();
