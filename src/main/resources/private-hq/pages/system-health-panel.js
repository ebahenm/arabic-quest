// Admin Settings panel card displaying live System Health, DB latency, AI usage vs caps, recent sanitized errors, and top payload endpoints.
(function () {
    'use strict';

    function doFetch(url) {
        if (window.AdminApi && typeof window.AdminApi.apiFetch === 'function') return window.AdminApi.apiFetch(url);
        if (typeof apiFetch === 'function') return apiFetch(url);
        return fetch(url, { credentials: 'same-origin' });
    }

    function el(tag, text, styles) {
        var node = document.createElement(tag);
        if (text !== undefined && text !== null) node.textContent = String(text);
        if (styles) Object.assign(node.style, styles);
        return node;
    }

    function formatUptime(sec) {
        var s = Math.max(0, Number(sec || 0));
        var h = Math.floor(s / 3600);
        var m = Math.floor((s % 3600) / 60);
        return h > 0 ? (h + 'h ' + m + 'm') : (m + 'm ' + (s % 60) + 's');
    }

    function mountSystemHealthCard() {
        var settingsPanel = document.getElementById('tab-panel-settings');
        if (!settingsPanel || document.getElementById('system-health-card')) return;

        var card = el('div', null, { borderColor: 'rgba(56, 189, 248, 0.45)', marginTop: '1.25rem' });
        card.id = 'system-health-card';
        card.className = 'admin-card-section';

        var header = document.createElement('div');
        header.className = 'card-header-bar';
        var titleWrap = document.createElement('div');
        titleWrap.appendChild(el('h3', '🩺 System Health & Diagnostics', { color: '#7dd3fc' }));
        titleWrap.appendChild(el('p', 'Live database status, server uptime, AI daily usage vs caps, recent sanitized server/client errors, and top endpoints by payload size.', {
            fontSize: '0.84rem', color: 'var(--text-muted)', marginTop: '0.2rem'
        }));

        var refreshBtn = el('button', '↻ Refresh Health', null);
        refreshBtn.type = 'button';
        refreshBtn.className = 'btn-ghost';
        refreshBtn.addEventListener('click', loadSystemHealth);

        header.append(titleWrap, refreshBtn);
        card.appendChild(header);

        var body = el('div', 'Click "Refresh Health" or open Settings to load diagnostics.', {
            fontSize: '0.85rem', color: '#cbd5e1'
        });
        body.id = 'system-health-body';
        card.appendChild(body);

        settingsPanel.appendChild(card);

        document.querySelectorAll('.admin-tab-btn[data-tab="settings"]').forEach(function (btn) {
            btn.addEventListener('click', loadSystemHealth);
        });
        setTimeout(loadSystemHealth, 900);
    }

    async function loadSystemHealth() {
        var body = document.getElementById('system-health-body');
        if (!body) return;
        body.textContent = 'Loading system diagnostics...';
        try {
            var res = await doFetch('/api/admin/system/health');
            if (!res || !res.ok) {
                body.textContent = 'System health unavailable (HTTP ' + (res ? res.status : 'error') + ').';
                return;
            }
            var data = await res.json();
            renderHealth(body, data);
        } catch (e) {
            body.textContent = 'Unable to reach /api/admin/system/health right now.';
        }
    }

    function renderHealth(container, data) {
        container.textContent = '';
        var db = data.database || {};
        var ai = data.aiUsage || {};

        var summaryGrid = el('div', null, {
            display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '0.75rem', marginBottom: '1rem'
        });

        var dbOk = db.status === 'UP';
        summaryGrid.append(
            metricBox('Database', (db.status || 'UNKNOWN') + ' (' + (db.latencyMs ?? 0) + ' ms)', dbOk ? '#6ee7b7' : '#fca5a5'),
            metricBox('Uptime / Version', formatUptime(data.uptimeSeconds) + ' • v' + (data.version || '1.0'), '#e2e8f0'),
            metricBox('AI Calls Today', ai.totalCalls !== undefined ? (ai.totalCalls + ' / ' + ai.dailyCallCap) : (ai.reason || 'Unavailable'), ai.capReached ? '#fca5a5' : '#93c5fd'),
            metricBox('Recent Errors', (data.recentServerErrors ? data.recentServerErrors.length : 0) + ' server • ' + (data.recentClientErrors ? data.recentClientErrors.length : 0) + ' client', '#fde68a')
        );
        container.appendChild(summaryGrid);

        container.appendChild(renderSimpleList('Top Endpoints by Max Payload Size', (data.topEndpointsByPayload || []).map(function (ep) {
            return ep.endpoint + ' — max ' + Number(ep.maxBytes || 0).toLocaleString() + ' B, avg ' + Number(ep.avgBytes || 0).toLocaleString() + ' B (' + ep.hits + ' hits)';
        }), 'No API payload samples recorded yet.'));

        container.appendChild(renderSimpleList('Recent Sanitized Server Errors', (data.recentServerErrors || []).slice(0, 8).map(function (err) {
            return '[' + err.status + ' ' + err.correlationId + '] ' + err.path + ' — ' + err.message + ' (' + err.timestamp + ')';
        }), 'Zero recent server errors.'));

        container.appendChild(renderSimpleList('Recent Student Client Errors', (data.recentClientErrors || []).slice(0, 8).map(function (ce) {
            return '[' + ce.browser + '] ' + ce.message + ' (' + ce.timestamp + ')';
        }), 'Zero recent student client errors.'));
    }

    function metricBox(label, value, color) {
        var box = el('div', null, {
            padding: '0.75rem 0.9rem', background: 'var(--bg-subtle)', border: '1px solid var(--border)', borderRadius: 'var(--radius-sm)'
        });
        box.appendChild(el('div', label, { fontSize: '0.74rem', textTransform: 'uppercase', color: 'var(--text-muted)', fontWeight: '700' }));
        box.appendChild(el('div', value, { fontSize: '0.95rem', fontWeight: '800', color: color, marginTop: '0.2rem' }));
        return box;
    }

    function renderSimpleList(heading, lines, emptyText) {
        var section = el('div', null, { marginTop: '0.85rem' });
        section.appendChild(el('h4', heading, { fontSize: '0.86rem', color: '#e2e8f0', marginBottom: '0.35rem' }));
        if (!lines || lines.length === 0) {
            section.appendChild(el('div', emptyText, { fontSize: '0.8rem', color: 'var(--text-muted)' }));
            return section;
        }
        var ul = el('ul', null, { listStyle: 'none', padding: '0', margin: '0', display: 'flex', flexDirection: 'column', gap: '0.25rem' });
        lines.forEach(function (line) {
            ul.appendChild(el('li', line, {
                fontSize: '0.79rem', padding: '0.35rem 0.6rem', background: 'var(--bg-subtle)', borderRadius: '6px', wordBreak: 'break-word'
            }));
        });
        section.appendChild(ul);
        return section;
    }

    document.addEventListener('DOMContentLoaded', mountSystemHealthCard);
})();
