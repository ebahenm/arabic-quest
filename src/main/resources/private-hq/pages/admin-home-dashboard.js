// Admin Dashboard Home: "Needs attention" cards with 1-click navigation links.
(function () {
    'use strict';
    const libraryModule = new URL('./library-admin.js', document.currentScript.src).href;
    const unlockModule = new URL('./unlock-requests.js', document.currentScript.src).href;

    function el(tag, cls, text) {
        const n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function authHeaders() {
        const t = localStorage.getItem('aq_admin_token');
        return t ? { 'Authorization': 'Bearer ' + t } : {};
    }

    function makeAttentionCard(title, valueText, subtitle, accentColor, onClick) {
        const btn = el('button', 'admin-card-section');
        btn.type = 'button';
        btn.style.cssText = 'text-align:left;cursor:pointer;border-left:4px solid ' + accentColor + ';transition:transform 0.16s ease,opacity 0.16s ease;padding:1.1rem 1.2rem;display:flex;flex-direction:column;gap:0.3rem;min-height:110px;';
        const top = el('div', '', title);
        top.style.cssText = 'font-size:0.8rem;font-weight:700;text-transform:uppercase;letter-spacing:0.04em;color:var(--text-muted);';
        const val = el('div', '', valueText);
        val.style.cssText = 'font-size:1.65rem;font-weight:900;color:' + accentColor + ';';
        const sub = el('div', '', subtitle);
        sub.style.cssText = 'font-size:0.82rem;color:var(--text-muted);';
        btn.appendChild(top);
        btn.appendChild(val);
        btn.appendChild(sub);
        btn.addEventListener('click', onClick);
        return btn;
    }

    async function loadHomeDashboard() {
        const grid = document.getElementById('admin-home-attention-grid');
        if (!grid) return;
        try {
            const res = await fetch('/api/admin/workspace/home', { headers: authHeaders() });
            if (!res.ok) return;
            const d = await res.json();
            grid.textContent = '';
            const go = (tab) => { if (window.AdminNavUx) window.AdminNavUx.activateTab(tab); };
            grid.appendChild(makeAttentionCard(
                'Unread Written Answers',
                String(d.unreadWrittenAnswers || 0),
                'Click to read and mark reviewed',
                (d.unreadWrittenAnswers || 0) > 0 ? '#f59e0b' : '#34d399',
                () => go('reviews')
            ));
            grid.appendChild(makeAttentionCard(
                'Drafts Waiting Approval',
                String(d.draftTotalCount || 0),
                (d.draftMcqCount || 0) + ' quiz + ' + (d.draftOpenCount || 0) + ' written prompts',
                (d.draftTotalCount || 0) > 0 ? '#60a5fa' : '#34d399',
                () => go('question-bank')
            ));
            grid.appendChild(makeAttentionCard(
                'Failed Jobs (24h)',
                String(d.failedJobs24h || 0),
                'Click to open quiz generation board',
                (d.failedJobs24h || 0) > 0 ? '#f87171' : '#34d399',
                () => go('question-bank')
            ));
            grid.appendChild(makeAttentionCard(
                'Inactive Students',
                String(d.inactiveStudents || 0),
                'No login in ' + (d.inactiveDaysThreshold || 3) + '+ days',
                (d.inactiveStudents || 0) > 0 ? '#fbbf24' : '#34d399',
                () => go('students')
            ));
            grid.appendChild(makeAttentionCard(
                'System Health',
                d.dbStatus || 'Healthy',
                'Database & backup status',
                d.dbAvailable === false ? '#f87171' : '#34d399',
                () => go('settings')
            ));
            grid.appendChild(makeAttentionCard(
                'AI Usage Today',
                (d.aiTotalCalls || 0) + ' / ' + (d.aiDailyCallCap || 150),
                'Daily AI safety cap',
                '#c084fc',
                () => go('question-bank')
            ));
        } catch (_) { /* silent fallback */ }
    }

    function init() {
        const overviewPanel = document.getElementById('tab-panel-overview');
        if (!overviewPanel || document.getElementById('tab-panel-home')) return;

        const homePanel = el('section', 'admin-tab-panel');
        homePanel.id = 'tab-panel-home';

        const card = el('div', 'admin-card-section');
        const head = el('div', 'card-header-bar');
        const titleWrap = el('div');
        titleWrap.appendChild(el('h3', '', '🏠 Needs Attention'));
        const sub = el('p', '', 'One-click overview of pending reviews, quiz drafts, student activity, and system health.');
        sub.style.cssText = 'font-size:0.84rem;color:var(--text-muted);margin-top:0.2rem;';
        titleWrap.appendChild(sub);
        const refreshBtn = el('button', 'btn-ghost', '↻ Refresh');
        refreshBtn.type = 'button';
        refreshBtn.addEventListener('click', loadHomeDashboard);
        head.appendChild(titleWrap);
        head.appendChild(refreshBtn);
        card.appendChild(head);

        const grid = el('div');
        grid.id = 'admin-home-attention-grid';
        grid.style.cssText = 'display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:0.9rem;';
        card.appendChild(grid);
        homePanel.appendChild(card);
        import(libraryModule).then(module => module.mountLibrary(homePanel));
        import(unlockModule).then(module => module.mountRequests(homePanel));

        overviewPanel.parentNode.insertBefore(homePanel, overviewPanel);
        window.addEventListener('admin:tab-changed', (e) => {
            if (e.detail && e.detail.tabId === 'home') loadHomeDashboard();
        });
        loadHomeDashboard();
    }

    window.AdminHomeDashboard = { refresh: loadHomeDashboard };
    document.addEventListener('DOMContentLoaded', init);
})();
