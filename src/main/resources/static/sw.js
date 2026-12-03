// Service worker: static-shell-only PWA cache (never caches /api/**), offline fallback page, and Web Push notifications.
var SHELL_CACHE = 'turathtona-shell-v2';
var SHELL_ASSETS = [
    '/offline.html',
    '/style.css',
    '/mobile.css',
    '/motion.css',
    '/icon-192.png',
    '/favicon-32x32.png'
];

self.addEventListener('install', function (event) {
    event.waitUntil(
        caches.open(SHELL_CACHE).then(function (cache) {
            return cache.addAll(SHELL_ASSETS).catch(function () {});
        })
    );
    self.skipWaiting();
});

self.addEventListener('activate', function (event) {
    event.waitUntil(
        caches.keys().then(function (keys) {
            return Promise.all(keys.filter(function (k) { return k !== SHELL_CACHE; }).map(function (k) { return caches.delete(k); }));
        }).then(function () { return self.clients.claim(); })
    );
});

self.addEventListener('fetch', function (event) {
    var req = event.request;
    if (req.method !== 'GET') return;
    var url = new URL(req.url);
    // NEVER cache API requests or admin routes
    if (url.origin !== self.location.origin || url.pathname.indexOf('/api/') === 0) {
        return;
    }
    if (req.mode === 'navigate') {
        event.respondWith(
            fetch(req).catch(function () { return caches.match('/offline.html'); })
        );
        return;
    }
    var isShellAsset = SHELL_ASSETS.indexOf(url.pathname) !== -1;
    if (isShellAsset) {
        event.respondWith(
            caches.match(req).then(function (cached) {
                return cached || fetch(req).then(function (resp) {
                    if (resp && resp.ok) {
                        var clone = resp.clone();
                        caches.open(SHELL_CACHE).then(function (c) { c.put(req, clone); });
                    }
                    return resp;
                });
            })
        );
    }
});

self.addEventListener('push', function (event) {
    var payload = {
        title: 'تراثُنا • Turathtona',
        body: 'Tap to open your learning portal.',
        tag: 'turathtona-update',
        url: '/student'
    };
    if (event.data) {
        try {
            var parsed = event.data.json();
            if (parsed && typeof parsed === 'object') {
                if (parsed.title) payload.title = String(parsed.title);
                if (parsed.body) payload.body = String(parsed.body);
                if (parsed.tag) payload.tag = String(parsed.tag);
                if (parsed.url && String(parsed.url).startsWith('/')) payload.url = String(parsed.url);
            }
        } catch (_) {
            var text = event.data.text();
            if (text) payload.body = String(text).slice(0, 220);
        }
    }
    event.waitUntil(
        self.registration.showNotification(payload.title, {
            body: payload.body,
            icon: '/icon-192.png',
            badge: '/favicon-32x32.png',
            tag: payload.tag,
            data: { url: payload.url }
        })
    );
});

self.addEventListener('notificationclick', function (event) {
    event.notification.close();
    var targetUrl = (event.notification.data && event.notification.data.url) || '/student';
    event.waitUntil(
        self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(function (windowClients) {
            for (var i = 0; i < windowClients.length; i++) {
                var client = windowClients[i];
                if ('focus' in client) return client.focus();
            }
            if (self.clients.openWindow) return self.clients.openWindow(targetUrl);
        })
    );
});
