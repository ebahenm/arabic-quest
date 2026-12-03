// Service worker handling encrypted Web Push notifications and click-to-open navigation for Turathtona students.
self.addEventListener('install', function () {
    self.skipWaiting();
});

self.addEventListener('activate', function (event) {
    event.waitUntil(self.clients.claim());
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
                if ('focus' in client) {
                    return client.focus();
                }
            }
            if (self.clients.openWindow) {
                return self.clients.openWindow(targetUrl);
            }
        })
    );
});
