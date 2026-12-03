// Admin header notification bell with unread count badge, dropdown feed, and mark-as-read actions.
(function () {
    'use strict';

    var dropdownOpen = false;

    function doFetch(url, opts) {
        if (window.AdminApi && typeof window.AdminApi.apiFetch === 'function') return window.AdminApi.apiFetch(url, opts);
        if (typeof apiFetch === 'function') return apiFetch(url, opts);
        return fetch(url, Object.assign({ credentials: 'same-origin' }, opts || {}));
    }

    function mountBell() {
        var navActions = document.querySelector('.admin-nav-actions');
        if (!navActions || document.getElementById('admin-notif-bell-wrap')) return;

        var wrap = document.createElement('div');
        wrap.id = 'admin-notif-bell-wrap';
        wrap.style.position = 'relative';

        var btn = document.createElement('button');
        btn.type = 'button';
        btn.id = 'btn-admin-notif-bell';
        btn.className = 'btn-ghost';
        var icon = document.createElement('span');
        icon.textContent = '🔔';
        var badge = document.createElement('span');
        badge.id = 'admin-notif-unread-badge';
        Object.assign(badge.style, {
            display: 'none', background: '#ef4444', color: '#fff', fontSize: '0.72rem',
            fontWeight: '800', padding: '0.08rem 0.42rem', borderRadius: '999px'
        });
        badge.textContent = '0';
        btn.append(icon, badge);

        var drawer = document.createElement('div');
        drawer.id = 'admin-notif-dropdown';
        Object.assign(drawer.style, {
            display: 'none', position: 'absolute', right: '0', top: 'calc(100% + 0.5rem)',
            width: 'min(380px, 92vw)', maxHeight: '420px', overflowY: 'auto', zIndex: '999',
            background: '#0f172a', border: '1px solid var(--border)', borderRadius: '12px',
            padding: '0.85rem', boxShadow: '0 18px 40px rgba(0,0,0,0.55)'
        });

        btn.addEventListener('click', function () {
            dropdownOpen = !dropdownOpen;
            drawer.style.display = dropdownOpen ? 'block' : 'none';
            if (dropdownOpen) refreshBellFeed();
        });

        wrap.append(btn, drawer);
        navActions.insertBefore(wrap, navActions.firstChild);

        refreshBellFeed();
        setInterval(function () {
            if (!document.hidden) refreshBellFeed();
        }, 30000);
    }

    async function refreshBellFeed() {
        var badge = document.getElementById('admin-notif-unread-badge');
        var drawer = document.getElementById('admin-notif-dropdown');
        if (!badge || !drawer) return;
        try {
            var res = await doFetch('/api/admin/notifications?limit=25');
            if (!res || !res.ok) return;
            var data = await res.json();
            var unread = Number(data.unreadCount || 0);
            badge.style.display = unread > 0 ? 'inline-block' : 'none';
            badge.textContent = String(unread);
            if (dropdownOpen) renderDrawer(drawer, data.items || [], unread);
        } catch (_) {}
    }

    function renderDrawer(drawer, items, unread) {
        drawer.textContent = '';
        var topRow = document.createElement('div');
        Object.assign(topRow.style, { display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.6rem' });
        var title = document.createElement('strong');
        title.style.fontSize = '0.88rem';
        title.textContent = 'Notifications (' + unread + ' unread)';
        topRow.appendChild(title);

        if (unread > 0) {
            var markAllBtn = document.createElement('button');
            markAllBtn.type = 'button';
            markAllBtn.className = 'btn-ghost';
            Object.assign(markAllBtn.style, { padding: '0.2rem 0.55rem', fontSize: '0.74rem' });
            markAllBtn.textContent = 'Mark all read';
            markAllBtn.addEventListener('click', async function () {
                await doFetch('/api/admin/notifications/read-all', { method: 'POST' });
                await refreshBellFeed();
            });
            topRow.appendChild(markAllBtn);
        }
        drawer.appendChild(topRow);

        if (items.length === 0) {
            var empty = document.createElement('p');
            Object.assign(empty.style, { fontSize: '0.8rem', color: 'var(--text-muted)' });
            empty.textContent = 'No notifications yet.';
            drawer.appendChild(empty);
            return;
        }

        items.forEach(function (item) {
            var row = document.createElement('div');
            var isUnread = !item.readAt;
            Object.assign(row.style, {
                padding: '0.55rem 0.65rem', marginBottom: '0.4rem', borderRadius: '8px',
                background: isUnread ? 'rgba(56, 189, 248, 0.12)' : 'var(--bg-subtle)',
                border: '1px solid ' + (isUnread ? 'rgba(56, 189, 248, 0.4)' : 'var(--border)'),
                fontSize: '0.79rem'
            });
            var tag = document.createElement('div');
            Object.assign(tag.style, { fontWeight: '800', color: '#93c5fd', fontSize: '0.72rem', marginBottom: '0.15rem' });
            tag.textContent = item.eventType || 'EVENT';

            var summary = document.createElement('div');
            summary.style.color = '#f1f5f9';
            summary.textContent = item.summaryText || '';

            var foot = document.createElement('div');
            Object.assign(foot.style, { display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '0.3rem', fontSize: '0.71rem', color: 'var(--text-muted)' });
            var ts = document.createElement('span');
            ts.textContent = item.createdAt ? String(item.createdAt).replace('T', ' ').slice(0, 19) : '';
            foot.appendChild(ts);

            if (isUnread) {
                var readBtn = document.createElement('button');
                readBtn.type = 'button';
                readBtn.className = 'btn-ghost';
                Object.assign(readBtn.style, { padding: '0.12rem 0.45rem', fontSize: '0.7rem' });
                readBtn.textContent = 'Mark read';
                readBtn.addEventListener('click', async function () {
                    await doFetch('/api/admin/notifications/' + encodeURIComponent(item.id) + '/read', { method: 'POST' });
                    await refreshBellFeed();
                });
                foot.appendChild(readBtn);
            }
            row.append(tag, summary, foot);
            drawer.appendChild(row);
        });
    }

    window.AdminNotificationBell = { refresh: refreshBellFeed };
    document.addEventListener('DOMContentLoaded', mountBell);
})();
