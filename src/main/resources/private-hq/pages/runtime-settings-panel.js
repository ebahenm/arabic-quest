// Read-only non-secret config display + DB-stored runtime toggles (Auto-Generation & Student Reminders) without redeploying.
(function () {
    'use strict';

    function el(tag, cls, text) {
        const n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = text;
        return n;
    }

    function authHeaders() {
        const t = localStorage.getItem('aq_admin_token');
        return t ? { 'Authorization': 'Bearer ' + t, 'Content-Type': 'application/json' } : { 'Content-Type': 'application/json' };
    }

    async function loadRuntimeSettings() {
        const roBox = document.getElementById('runtime-config-readonly');
        const autoCb = document.getElementById('toggle-runtime-autogen');
        const remCb = document.getElementById('toggle-runtime-reminders');
        if (!roBox || !autoCb || !remCb) return;
        try {
            const res = await fetch('/api/admin/workspace/settings/runtime', { headers: authHeaders() });
            if (!res.ok) return;
            const d = await res.json();
            const t = d.toggles || {};
            const ro = d.readOnlyConfig || {};
            autoCb.checked = t.autoGenerationEnabled !== false;
            remCb.checked = t.remindersEnabled !== false;
            roBox.textContent = '';
            [
                ['Daily AI Call Cap', String(ro.dailyCallCap || 150)],
                ['Claude API', ro.claudeConfigured ? 'Configured' : 'Not set'],
                ['DeepSeek Fallback', ro.deepseekConfigured ? 'Configured' : 'Not set'],
                ['Gemini API', ro.geminiConfigured ? 'Configured' : 'Not set'],
                ['Effective Auto-Generation', ro.autoGenerateEffective ? 'Active' : 'Paused']
            ].forEach(([k, v]) => {
                const chip = el('div');
                chip.style.cssText = 'background:var(--bg-subtle);border:1px solid var(--border);border-radius:8px;padding:0.55rem 0.75rem;font-size:0.82rem;';
                const kl = el('div', '', k);
                kl.style.cssText = 'font-size:0.72rem;color:var(--text-muted);text-transform:uppercase;font-weight:700;';
                const vl = el('div', '', v);
                vl.style.cssText = 'font-weight:800;margin-top:0.15rem;';
                chip.appendChild(kl);
                chip.appendChild(vl);
                roBox.appendChild(chip);
            });
        } catch (_) { /* silent */ }
    }

    async function saveToggle(field, value, prevValue) {
        const body = {};
        body[field] = value;
        const res = await fetch('/api/admin/workspace/settings/runtime', {
            method: 'PUT', headers: authHeaders(), body: JSON.stringify(body)
        });
        if (res.ok) {
            loadRuntimeSettings();
            if (window.AdminGuardrails) {
                window.AdminGuardrails.showToast('Runtime setting saved.', {
                    onUndo: async () => {
                        const undoBody = {};
                        undoBody[field] = prevValue;
                        await fetch('/api/admin/workspace/settings/runtime', {
                            method: 'PUT', headers: authHeaders(), body: JSON.stringify(undoBody)
                        });
                        loadRuntimeSettings();
                    }
                });
            }
        }
    }

    function init() {
        const settingsPanel = document.getElementById('tab-panel-settings');
        if (!settingsPanel || document.getElementById('runtime-settings-card')) return;

        const card = el('div', 'admin-card-section');
        card.id = 'runtime-settings-card';
        card.style.borderColor = 'rgba(99, 102, 241, 0.45)';
        const head = el('div', 'card-header-bar');
        head.appendChild(el('h3', '', '🎛️ Runtime Controls & System Config'));
        card.appendChild(head);

        const toggles = el('div');
        toggles.style.cssText = 'display:flex;flex-direction:column;gap:0.75rem;margin-bottom:1rem;';

        const makeToggleRow = (id, labelText, field) => {
            const lbl = el('label');
            lbl.style.cssText = 'display:flex;align-items:center;gap:0.65rem;cursor:pointer;font-size:0.9rem;font-weight:700;min-height:44px;';
            const cb = el('input');
            cb.type = 'checkbox';
            cb.id = id;
            cb.style.cssText = 'width:20px;height:20px;';
            cb.addEventListener('change', () => saveToggle(field, cb.checked, !cb.checked));
            lbl.appendChild(cb);
            lbl.appendChild(el('span', '', labelText));
            return lbl;
        };

        toggles.appendChild(makeToggleRow('toggle-runtime-autogen', 'Automatic quiz generation enabled (takes effect immediately, no redeploy)', 'autoGenerationEnabled'));
        toggles.appendChild(makeToggleRow('toggle-runtime-reminders', 'Daily student study reminders enabled (takes effect immediately, no redeploy)', 'remindersEnabled'));
        card.appendChild(toggles);

        const roTitle = el('div', '', 'Read-only Environment Configuration (no secrets shown)');
        roTitle.style.cssText = 'font-size:0.78rem;font-weight:700;text-transform:uppercase;color:var(--text-muted);margin-bottom:0.5rem;';
        card.appendChild(roTitle);
        const roGrid = el('div');
        roGrid.id = 'runtime-config-readonly';
        roGrid.style.cssText = 'display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:0.6rem;';
        card.appendChild(roGrid);

        settingsPanel.insertBefore(card, settingsPanel.firstChild);
        window.addEventListener('admin:tab-changed', (e) => {
            if (e.detail && e.detail.tabId === 'settings') loadRuntimeSettings();
        });
        loadRuntimeSettings();
    }

    document.addEventListener('DOMContentLoaded', init);
})();
