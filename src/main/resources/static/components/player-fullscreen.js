// Expand the existing player in place so playback and heartbeat listeners survive rotation.
globalThis.PlayerFullscreen = {
    bind(doc, button, panel) {
        const view = doc.getElementById('episode-player-view');
        const active = () => doc.fullscreenElement || doc.webkitFullscreenElement;
        const tip = doc.createElement('small');
        tip.className = 'fullscreen-tip';
        tip.setAttribute('role', 'status');
        tip.hidden = true;
        panel.append(tip);
        let expanded = false;
        let ownsScreen = false;
        let tipped = false;

        function render(open) {
            expanded = open;
            doc.body.classList.toggle('student-captions-expanded', open);
            button.textContent = open ? 'Close' : 'Expand with captions';
            button.setAttribute('aria-expanded', String(open));
            if (!open) tip.hidden = true;
        }

        function fallback() {
            if (!expanded || tipped || active()) return;
            tipped = true;
            try {
                if (localStorage.getItem('aq.homeScreenTip')) return;
                localStorage.setItem('aq.homeScreenTip', '1');
            } catch { /* Private browsing still gets one tip per page. */ }
            tip.hidden = false;
            tip.textContent = 'For more space on iPhone, add this site to your Home Screen and open it from the icon.';
        }

        function close(focus = true) {
            if (!expanded) return;
            render(false);
            ownsScreen = false;
            if (active() === view) {
                const exit = doc.exitFullscreen || doc.webkitExitFullscreen;
                Promise.resolve(exit.call(doc)).catch(sync);
            }
            if (focus) button.focus();
        }

        function sync() {
            if (active() === view) {
                ownsScreen = true;
                render(true);
            } else if (ownsScreen) {
                close();
            }
        }

        button.addEventListener('click', async () => {
            if (expanded) return close();
            render(true);
            const request = view.requestFullscreen || view.webkitRequestFullscreen;
            if (!request || doc.fullscreenEnabled === false) return fallback();
            try {
                await request.call(view);
                sync();
            } catch { fallback(); }
        });
        for (const name of ['fullscreenchange', 'webkitfullscreenchange']) doc.addEventListener(name, sync);
        for (const name of ['fullscreenerror', 'webkitfullscreenerror']) doc.addEventListener(name, fallback);
        doc.addEventListener('keydown', event => {
            if (event.key === 'Escape') close();
        });
        // The existing 100dvh layout resizes with the viewport, including CSS-only mode.
        return {close};
    }
};
