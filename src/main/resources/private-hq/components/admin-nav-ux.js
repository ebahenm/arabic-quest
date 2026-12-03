// Admin Console UX navigation, breadcrumbs, global search, keyboard shortcuts (? modal), and Undo/Confirm guardrails.
(function () {
    'use strict';

    function el(tag, cls, text) {
        const node = document.createElement(tag);
        if (cls) node.className = cls;
        if (text !== undefined && text !== null) node.textContent = text;
        return node;
    }

    function authHeaders() {
        const t = localStorage.getItem('aq_admin_token');
        return t ? { 'Authorization': 'Bearer ' + t, 'Content-Type': 'application/json' } : { 'Content-Type': 'application/json' };
    }

    function getTabLabel(tabId) {
        const labels = {
            home: 'Home', overview: 'Payments & Overview', students: 'Students',
            course: 'Courses', 'question-bank': 'Quiz Bank', reviews: 'Written Reviews',
            audit: 'Activity Log', settings: 'Health / Settings'
        };
        return labels[tabId] || tabId;
    }

    function activateTab(tabId) {
        if (window.TurathtonaMotion && typeof window.TurathtonaMotion.runViewTransition === 'function') {
            window.TurathtonaMotion.runViewTransition(() => doSwitchTab(tabId));
        } else {
            doSwitchTab(tabId);
        }
    }

    function doSwitchTab(tabId) {
        const btn = document.querySelector('.admin-tab-btn[data-tab="' + tabId + '"]');
        if (btn && tabId !== 'home') {
            btn.click();
        } else {
            document.querySelectorAll('.admin-tab-btn').forEach(b => b.classList.toggle('active', b.dataset.tab === tabId));
            document.querySelectorAll('.admin-tab-panel').forEach(p => p.classList.toggle('active', p.id === 'tab-panel-' + tabId));
        }
        const crumb = document.getElementById('admin-ux-breadcrumb-current');
        if (crumb) crumb.textContent = getTabLabel(tabId);
        window.dispatchEvent(new CustomEvent('admin:tab-changed', { detail: { tabId } }));
    }

    // ---- Guardrails: Undo Toast & Confirm Modal ----
    function ensureToastContainer() {
        let box = document.getElementById('admin-toast-stack');
        if (!box) {
            box = el('div', 'aq-toast-stack');
            box.id = 'admin-toast-stack';
            box.setAttribute('aria-live', 'polite');
            box.style.cssText = 'position:fixed;bottom:1.25rem;right:1.25rem;z-index:9999;display:flex;flex-direction:column;gap:0.5rem;max-width:360px;';
            document.body.appendChild(box);
        }
        return box;
    }

    function showToast(message, opts) {
        const o = opts || {};
        const box = ensureToastContainer();
        const toast = el('div', 'aq-toast');
        toast.style.cssText = 'background:#0f172a;color:#f8fafc;border:1px solid rgba(148,163,184,0.35);border-radius:10px;padding:0.75rem 1rem;display:flex;align-items:center;justify-content:space-between;gap:0.75rem;box-shadow:0 10px 28px rgba(0,0,0,0.4);font-size:0.86rem;';
        toast.appendChild(el('span', '', message));
        if (typeof o.onUndo === 'function') {
            const undoBtn = el('button', 'btn-ghost', o.undoLabel || 'Undo');
            undoBtn.type = 'button';
            undoBtn.style.cssText = 'padding:0.25rem 0.65rem;font-size:0.78rem;border-color:#f59e0b;color:#fde68a;';
            undoBtn.addEventListener('click', () => {
                o.onUndo();
                toast.remove();
            });
            toast.appendChild(undoBtn);
        }
        box.appendChild(toast);
        setTimeout(() => { if (toast.parentNode) toast.remove(); }, o.durationMs || 6000);
    }

    function confirmAction(title, body, onConfirm, confirmLabel) {
        const existing = document.getElementById('admin-confirm-modal');
        if (existing) existing.remove();
        const overlay = el('div');
        overlay.id = 'admin-confirm-modal';
        overlay.style.cssText = 'position:fixed;inset:0;background:rgba(2,6,23,0.72);z-index:10000;display:flex;align-items:center;justify-content:center;padding:1rem;';
        const card = el('div', 'admin-card-section');
        card.style.cssText = 'max-width:440px;width:100%;border-color:rgba(245,158,11,0.5);';
        card.appendChild(el('h3', '', title));
        const p = el('p', '', body);
        p.style.cssText = 'margin:0.75rem 0 1.25rem;font-size:0.9rem;color:var(--text-muted);';
        card.appendChild(p);
        const actions = el('div');
        actions.style.cssText = 'display:flex;justify-content:flex-end;gap:0.65rem;';
        const cancelBtn = el('button', 'btn-ghost', 'Cancel');
        cancelBtn.type = 'button';
        cancelBtn.addEventListener('click', () => overlay.remove());
        const okBtn = el('button', 'btn-primary', confirmLabel || 'Confirm');
        okBtn.type = 'button';
        okBtn.addEventListener('click', () => { overlay.remove(); if (typeof onConfirm === 'function') onConfirm(); });
        actions.appendChild(cancelBtn);
        actions.appendChild(okBtn);
        card.appendChild(actions);
        overlay.appendChild(card);
        document.body.appendChild(overlay);
    }

    function openShortcutsModal() {
        const existing = document.getElementById('admin-shortcuts-modal');
        if (existing) { existing.remove(); return; }
        const overlay = el('div');
        overlay.id = 'admin-shortcuts-modal';
        overlay.style.cssText = 'position:fixed;inset:0;background:rgba(2,6,23,0.72);z-index:10000;display:flex;align-items:center;justify-content:center;padding:1rem;';
        const card = el('div', 'admin-card-section');
        card.style.cssText = 'max-width:460px;width:100%;';
        card.appendChild(el('h3', '', 'Keyboard Shortcuts'));
        const list = el('div');
        list.style.cssText = 'display:grid;gap:0.45rem;margin:0.9rem 0;font-size:0.86rem;';
        [
            ['/ ', 'Focus global search (students & episodes)'],
            ['? ', 'Toggle this shortcuts help modal'],
            ['g h', 'Go to Home dashboard'],
            ['g s', 'Go to Students'],
            ['g c', 'Go to Courses'],
            ['g q', 'Go to Quiz Bank'],
            ['g p', 'Go to Payments & Overview'],
            ['g t', 'Go to Health / Settings'],
            ['j / k', 'Next / previous item in Review Inbox'],
            ['Esc', 'Close modals or search results']
        ].forEach(([key, desc]) => {
            const row = el('div');
            row.style.cssText = 'display:flex;justify-content:space-between;gap:1rem;border-bottom:1px solid var(--border);padding-bottom:0.35rem;';
            const kbd = el('kbd', '', key);
            kbd.style.cssText = 'background:var(--bg-subtle);border:1px solid var(--border);border-radius:5px;padding:0.1rem 0.45rem;font-family:monospace;';
            row.appendChild(kbd);
            row.appendChild(el('span', '', desc));
            list.appendChild(row);
        });
        card.appendChild(list);
        const closeBtn = el('button', 'btn-ghost', 'Close (Esc)');
        closeBtn.type = 'button';
        closeBtn.addEventListener('click', () => overlay.remove());
        card.appendChild(closeBtn);
        overlay.appendChild(card);
        overlay.addEventListener('click', (e) => { if (e.target === overlay) overlay.remove(); });
        document.body.appendChild(overlay);
    }

    function init() {
        const nav = document.querySelector('.admin-tabs-nav');
        if (!nav) return;

        // Relabel tabs into clean plain-language groups and prepend Home button
        const homeBtn = el('button', 'admin-tab-btn', '');
        homeBtn.type = 'button';
        homeBtn.dataset.tab = 'home';
        homeBtn.appendChild(el('span', '', '🏠 Home'));
        homeBtn.addEventListener('click', () => activateTab('home'));
        nav.insertBefore(homeBtn, nav.firstChild);

        const renameMap = {
            overview: '💳 Payments', students: '👨‍🎓 Students', course: '🎬 Courses',
            'question-bank': '🗂️ Quiz Bank', settings: '🩺 Health / Settings'
        };
        nav.querySelectorAll('.admin-tab-btn').forEach(b => {
            const label = renameMap[b.dataset.tab];
            if (label && b.firstElementChild) b.firstElementChild.textContent = label;
            b.addEventListener('click', () => {
                const crumb = document.getElementById('admin-ux-breadcrumb-current');
                if (crumb) crumb.textContent = getTabLabel(b.dataset.tab);
            });
        });

        // Build Breadcrumbs + Global Search + ? Help bar above nav
        const uxBar = el('div', 'admin-ux-topbar');
        uxBar.style.cssText = 'display:flex;align-items:center;justify-content:space-between;gap:0.75rem;flex-wrap:wrap;margin-bottom:0.85rem;background:var(--bg-card);border:1px solid var(--border);border-radius:var(--radius-md);padding:0.65rem 1rem;';

        const crumbWrap = el('div');
        crumbWrap.style.cssText = 'font-size:0.83rem;color:var(--text-muted);display:flex;align-items:center;gap:0.4rem;';
        crumbWrap.appendChild(el('span', '', 'Admin'));
        crumbWrap.appendChild(el('span', '', '›'));
        const crumbCur = el('strong', '', 'Payments & Overview');
        crumbCur.id = 'admin-ux-breadcrumb-current';
        crumbCur.style.color = 'var(--text-main)';
        crumbWrap.appendChild(crumbCur);
        uxBar.appendChild(crumbWrap);

        const searchWrap = el('div');
        searchWrap.style.cssText = 'position:relative;flex:1;min-width:220px;max-width:420px;display:flex;gap:0.5rem;';
        const searchInput = el('input', 'text-input');
        searchInput.id = 'admin-global-search';
        searchInput.type = 'search';
        searchInput.placeholder = 'Search students or episodes... (/)';
        searchInput.setAttribute('aria-label', 'Search students or episodes');
        searchInput.style.cssText = 'padding:0.45rem 0.75rem;font-size:0.85rem;';
        const resultsBox = el('div');
        resultsBox.id = 'admin-global-search-results';
        resultsBox.style.cssText = 'display:none;position:absolute;top:105%;left:0;right:0;z-index:200;background:#0f172a;border:1px solid var(--border);border-radius:10px;padding:0.5rem;max-height:300px;overflow-y:auto;box-shadow:0 12px 28px rgba(0,0,0,0.45);';
        searchWrap.appendChild(searchInput);
        searchWrap.appendChild(resultsBox);

        const helpBtn = el('button', 'btn-ghost', '? Shortcuts');
        helpBtn.type = 'button';
        helpBtn.style.cssText = 'padding:0.45rem 0.75rem;font-size:0.82rem;white-space:nowrap;';
        helpBtn.addEventListener('click', openShortcutsModal);
        uxBar.appendChild(searchWrap);
        uxBar.appendChild(helpBtn);
        nav.parentNode.insertBefore(uxBar, nav);

        // Global search debounced handler
        let timer = null;
        searchInput.addEventListener('input', () => {
            clearTimeout(timer);
            const q = searchInput.value.trim();
            if (!q) { resultsBox.style.display = 'none'; return; }
            timer = setTimeout(async () => {
                try {
                    const res = await fetch('/api/admin/workspace/search?q=' + encodeURIComponent(q), { headers: authHeaders() });
                    if (!res.ok) return;
                    const data = await res.json();
                    resultsBox.textContent = '';
                    const students = data.students || [];
                    const episodes = data.episodes || [];
                    if (!students.length && !episodes.length) {
                        resultsBox.appendChild(el('div', '', 'No matching students or episodes.'));
                    }
                    students.forEach(s => {
                        const item = el('button', 'btn-ghost', '👨‍🎓 ' + (s.fullName || s.username) + ' (@' + s.username + ')');
                        item.type = 'button';
                        item.style.cssText = 'display:block;width:100%;text-align:left;margin-bottom:0.3rem;padding:0.4rem 0.6rem;';
                        item.addEventListener('click', () => {
                            resultsBox.style.display = 'none';
                            activateTab('students');
                            window.dispatchEvent(new CustomEvent('admin:select-student', { detail: { studentId: s.id } }));
                        });
                        resultsBox.appendChild(item);
                    });
                    episodes.forEach(ep => {
                        const item = el('button', 'btn-ghost', '🎬 Ep ' + ep.episodeNumber + ': ' + ep.title + (ep.courseTitle ? ' (' + ep.courseTitle + ')' : ''));
                        item.type = 'button';
                        item.style.cssText = 'display:block;width:100%;text-align:left;margin-bottom:0.3rem;padding:0.4rem 0.6rem;';
                        item.addEventListener('click', () => {
                            resultsBox.style.display = 'none';
                            activateTab('question-bank');
                            const sel = document.getElementById('qbank-episode-select');
                            if (sel) { sel.value = String(ep.id); sel.dispatchEvent(new Event('change')); }
                        });
                        resultsBox.appendChild(item);
                    });
                    resultsBox.style.display = 'block';
                } catch (_) { /* ignore transient search errors */ }
            }, 220);
        });

        // Keyboard shortcuts
        let gPrefix = false;
        document.addEventListener('keydown', (e) => {
            const tag = (e.target && e.target.tagName) ? e.target.tagName.toLowerCase() : '';
            const editing = tag === 'input' || tag === 'textarea' || tag === 'select';
            if (e.key === 'Escape') {
                resultsBox.style.display = 'none';
                ['admin-shortcuts-modal', 'admin-confirm-modal'].forEach(id => {
                    const m = document.getElementById(id); if (m) m.remove();
                });
                return;
            }
            if (editing) return;
            if (e.key === '/') { e.preventDefault(); searchInput.focus(); return; }
            if (e.key === '?') { e.preventDefault(); openShortcutsModal(); return; }
            if (e.key === 'g') { gPrefix = true; setTimeout(() => { gPrefix = false; }, 900); return; }
            if (gPrefix) {
                gPrefix = false;
                const map = { h: 'home', s: 'students', c: 'course', q: 'question-bank', p: 'overview', t: 'settings' };
                if (map[e.key]) { e.preventDefault(); activateTab(map[e.key]); }
            }
        });
    }

    window.AdminNavUx = { activateTab, openShortcutsModal };
    window.AdminGuardrails = { showToast, confirmAction };
    document.addEventListener('DOMContentLoaded', init);
})();
