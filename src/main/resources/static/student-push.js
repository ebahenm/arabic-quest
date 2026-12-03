// Student Web Push opt-in (user gesture), mute toggle, iPhone Home Screen guide, and in-app notification banner fallback.
(function () {
    'use strict';

    var currentConfig = null;

    function authHeaders() {
        var headers = { 'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest' };
        try {
            var tok = localStorage.getItem('aq_jwt_token') || localStorage.getItem('jwt_token');
            if (tok) headers['Authorization'] = 'Bearer ' + tok;
        } catch (_) {}
        return headers;
    }

    function urlBase64ToUint8Array(base64String) {
        var padding = '='.repeat((4 - (base64String.length % 4)) % 4);
        var base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');
        var rawData = window.atob(base64);
        var outputArray = new Uint8Array(rawData.length);
        for (var i = 0; i < rawData.length; ++i) {
            outputArray[i] = rawData.charCodeAt(i);
        }
        return outputArray;
    }

    function isIosBrowserWithoutHomeScreen() {
        var ua = navigator.userAgent || '';
        var isIos = /iPhone|iPad|iPod/i.test(ua);
        var isStandalone = Boolean(window.navigator.standalone) ||
            (window.matchMedia && window.matchMedia('(display-mode: standalone)').matches);
        return isIos && !isStandalone;
    }

    function ensureContainer() {
        var existing = document.getElementById('student-notifications-strip');
        if (existing) return existing;
        var main = document.querySelector('main') || document.body;
        var wrap = document.createElement('section');
        wrap.id = 'student-notifications-strip';
        Object.assign(wrap.style, {
            maxWidth: '1120px', margin: '0.65rem auto 0', padding: '0 1rem', display: 'none'
        });
        if (main.firstChild) main.insertBefore(wrap, main.firstChild);
        else main.appendChild(wrap);
        return wrap;
    }

    async function loadNotificationState() {
        try {
            var res = await fetch('/api/student/notifications/config', {
                credentials: 'same-origin',
                headers: authHeaders()
            });
            if (!res || !res.ok) return;
            currentConfig = await res.json();
            renderStrip(currentConfig);
        } catch (_) {}
    }

    function renderStrip(cfg) {
        var wrap = ensureContainer();
        wrap.textContent = '';
        wrap.style.display = 'block';

        // 1. In-app banner fallback notifications
        (cfg.banners || []).forEach(function (b) {
            var banner = document.createElement('div');
            Object.assign(banner.style, {
                display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.75rem',
                padding: '0.65rem 0.95rem', marginBottom: '0.5rem', borderRadius: '10px',
                background: 'rgba(16, 185, 129, 0.14)', border: '1px solid rgba(16, 185, 129, 0.4)', fontSize: '0.84rem'
            });
            var txt = document.createElement('div');
            var strong = document.createElement('strong');
            strong.style.color = '#6ee7b7';
            strong.textContent = (b.title || 'Update') + ': ';
            var span = document.createElement('span');
            span.textContent = b.body || '';
            txt.append(strong, span);

            var dismissBtn = document.createElement('button');
            dismissBtn.type = 'button';
            dismissBtn.className = 'btn-signout';
            dismissBtn.textContent = '✕';
            dismissBtn.addEventListener('click', async function () {
                await fetch('/api/student/notifications/banners/' + encodeURIComponent(b.id) + '/dismiss', {
                    method: 'POST', credentials: 'same-origin', headers: authHeaders()
                });
                banner.remove();
            });
            banner.append(txt, dismissBtn);
            wrap.appendChild(banner);
        });

        // 2. Compact controls row (Enable notifications + Mute switch + iPhone guide)
        var bar = document.createElement('div');
        Object.assign(bar.style, {
            display: 'flex', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between', gap: '0.6rem',
            padding: '0.55rem 0.9rem', borderRadius: '10px', background: 'var(--bg-card)',
            border: '1px solid var(--border)', fontSize: '0.8rem', marginBottom: '0.5rem'
        });

        var info = document.createElement('span');
        info.style.color = 'var(--text-muted)';
        var pushSupported = ('serviceWorker' in navigator) && ('PushManager' in window) && ('Notification' in window);

        var actions = document.createElement('div');
        Object.assign(actions.style, { display: 'flex', gap: '0.5rem', flexWrap: 'wrap', alignItems: 'center' });

        if (isIosBrowserWithoutHomeScreen()) {
            info.textContent = '📱 iPhone tip: To get push reminders, tap Share (⬆) in Safari → "Add to Home Screen", then open Turathtona from your Home Screen.';
        } else if (cfg.subscribed) {
            info.textContent = '🔔 Study notifications are active on this device.';
        } else if (pushSupported && cfg.vapidConfigured) {
            info.textContent = 'Get notified when quizzes unlock or reminders arrive.';
            var enableBtn = document.createElement('button');
            enableBtn.type = 'button';
            enableBtn.id = 'btn-enable-student-push';
            enableBtn.className = 'btn-signout';
            Object.assign(enableBtn.style, { borderColor: 'var(--gold)', color: 'var(--gold)' });
            enableBtn.textContent = '🔔 Enable notifications';
            enableBtn.addEventListener('click', handleEnablePushGesture);
            actions.appendChild(enableBtn);
        } else {
            info.textContent = 'In-app study updates enabled.';
        }

        var muteBtn = document.createElement('button');
        muteBtn.type = 'button';
        muteBtn.id = 'btn-toggle-student-mute';
        muteBtn.className = 'btn-signout';
        muteBtn.textContent = cfg.muted ? '🔕 Reminders Muted (Tap to Unmute)' : '🔔 Mute Reminders';
        muteBtn.addEventListener('click', function () { toggleMute(!cfg.muted); });
        actions.appendChild(muteBtn);

        var statusMsg = document.createElement('span');
        statusMsg.id = 'student-push-msg';
        statusMsg.style.color = '#93c5fd';
        actions.appendChild(statusMsg);

        bar.append(info, actions);
        wrap.appendChild(bar);
    }

    async function handleEnablePushGesture() {
        var msg = document.getElementById('student-push-msg');
        if (!currentConfig || !currentConfig.vapidPublicKey) return;
        try {
            var perm = await Notification.requestPermission();
            if (perm !== 'granted') {
                if (msg) msg.textContent = 'Permission declined — using in-app banners.';
                return;
            }
            var reg = await navigator.serviceWorker.register('/sw.js');
            await navigator.serviceWorker.ready;
            var sub = await reg.pushManager.subscribe({
                userVisibleOnly: true,
                applicationServerKey: urlBase64ToUint8Array(currentConfig.vapidPublicKey)
            });
            var json = sub.toJSON();
            var res = await fetch('/api/student/notifications/push-subscribe', {
                method: 'POST',
                credentials: 'same-origin',
                headers: authHeaders(),
                body: JSON.stringify({
                    endpoint: json.endpoint,
                    p256dh: json.keys ? json.keys.p256dh : '',
                    auth: json.keys ? json.keys.auth : ''
                })
            });
            if (res.ok) await loadNotificationState();
        } catch (err) {
            if (msg) msg.textContent = 'Could not enable push on this browser.';
        }
    }

    async function toggleMute(nextMuted) {
        try {
            var res = await fetch('/api/student/notifications/mute', {
                method: 'PUT',
                credentials: 'same-origin',
                headers: authHeaders(),
                body: JSON.stringify({ muted: Boolean(nextMuted) })
            });
            if (res.ok) await loadNotificationState();
        } catch (_) {}
    }

    document.addEventListener('DOMContentLoaded', function () {
        setTimeout(loadNotificationState, 700);
    });
})();
