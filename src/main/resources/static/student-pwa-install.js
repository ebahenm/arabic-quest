// Installable PWA banner: native beforeinstallprompt on Android/Chrome + friendly iPhone Safari Add-to-Home-Screen guide.
(function () {
    'use strict';

    const DISMISS_KEY = 'aq_pwa_install_dismissed_v1';
    let deferredPrompt = null;

    function isStandalone() {
        return window.matchMedia('(display-mode: standalone)').matches || window.navigator.standalone === true;
    }

    function isIosSafari() {
        const ua = navigator.userAgent || '';
        return /iPad|iPhone|iPod/.test(ua) && !window.MSStream;
    }

    function el(tag, cls, text) {
        const n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function showBanner(mode) {
        if (isStandalone() || localStorage.getItem(DISMISS_KEY) === '1') return;
        if (document.getElementById('aq-pwa-install-banner')) return;

        const bar = el('div');
        bar.id = 'aq-pwa-install-banner';
        bar.style.cssText = 'position:fixed;bottom:0.85rem;left:50%;transform:translateX(-50%);z-index:9000;width:calc(100% - 1.5rem);max-width:460px;background:#0f172a;border:1px solid rgba(16,185,129,0.5);border-radius:14px;padding:0.85rem 1rem;box-shadow:0 12px 30px rgba(0,0,0,0.45);display:flex;align-items:center;justify-content:space-between;gap:0.75rem;';

        const copy = el('div');
        copy.appendChild(el('strong', '', '📲 Add Turathtona to Home Screen'));
        const sub = el('div', '', mode === 'ios'
            ? 'On iPhone Safari: tap Share (↑) at the bottom, then tap "Add to Home Screen".'
            : 'Open faster like an app with full-screen viewing and offline support.');
        sub.style.cssText = 'font-size:0.78rem;color:#cbd5e1;margin-top:0.2rem;';
        copy.appendChild(sub);
        bar.appendChild(copy);

        const actions = el('div');
        actions.style.cssText = 'display:flex;gap:0.4rem;align-items:center;flex-shrink:0;';
        if (mode === 'prompt' && deferredPrompt) {
            const installBtn = el('button', 'btn-primary', 'Install');
            installBtn.type = 'button';
            installBtn.style.minHeight = '44px';
            installBtn.addEventListener('click', async () => {
                deferredPrompt.prompt();
                await deferredPrompt.userChoice;
                deferredPrompt = null;
                bar.remove();
            });
            actions.appendChild(installBtn);
        }
        const closeBtn = el('button', 'btn-ghost', '✕');
        closeBtn.type = 'button';
        closeBtn.setAttribute('aria-label', 'Dismiss install prompt');
        closeBtn.style.cssText = 'min-width:44px;min-height:44px;';
        closeBtn.addEventListener('click', () => {
            localStorage.setItem(DISMISS_KEY, '1');
            bar.remove();
        });
        actions.appendChild(closeBtn);
        bar.appendChild(actions);
        document.body.appendChild(bar);
    }

    window.addEventListener('beforeinstallprompt', (e) => {
        e.preventDefault();
        deferredPrompt = e;
        showBanner('prompt');
    });

    document.addEventListener('DOMContentLoaded', () => {
        if ('serviceWorker' in navigator) {
            navigator.serviceWorker.register('/sw.js').catch(() => {});
        }
        if (isIosSafari()) {
            setTimeout(() => showBanner('ios'), 2500);
        }
    });
})();
