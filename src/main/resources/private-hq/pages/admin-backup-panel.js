// Admin Settings panel card for downloading full JSON and CSV backups (excluding password hashes and transcripts) with restore instructions.
(function () {
    'use strict';

    function doFetch(url) {
        if (window.AdminApi && typeof window.AdminApi.apiFetch === 'function') return window.AdminApi.apiFetch(url);
        if (typeof apiFetch === 'function') return apiFetch(url);
        return fetch(url, { credentials: 'same-origin' });
    }

    function mountBackupCard() {
        var settingsPanel = document.getElementById('tab-panel-settings');
        if (!settingsPanel || document.getElementById('admin-backup-card')) return;

        var card = document.createElement('div');
        card.id = 'admin-backup-card';
        card.className = 'admin-card-section';
        card.style.borderColor = 'rgba(16, 185, 129, 0.45)';
        card.style.marginTop = '1.25rem';

        var header = document.createElement('div');
        header.className = 'card-header-bar';
        var titleWrap = document.createElement('div');
        var h3 = document.createElement('h3');
        h3.style.color = '#6ee7b7';
        h3.textContent = '💾 Export All Data (Backups)';
        var desc = document.createElement('p');
        Object.assign(desc.style, { fontSize: '0.84rem', color: 'var(--text-muted)', marginTop: '0.2rem' });
        desc.textContent = 'Download a complete snapshot of students, watch progress, rewards, payouts, adjustments, questions, and episodes. Password hashes, secrets, and transcripts are never exported.';
        titleWrap.append(h3, desc);
        header.appendChild(titleWrap);
        card.appendChild(header);

        var btnRow = document.createElement('div');
        Object.assign(btnRow.style, { display: 'flex', gap: '0.75rem', flexWrap: 'wrap', marginBottom: '0.85rem' });

        var jsonBtn = document.createElement('button');
        Object.assign(jsonBtn, { type: 'button', id: 'btn-export-all-json', className: 'btn-primary', textContent: '⬇ Download Full Backup (JSON)' });
        jsonBtn.addEventListener('click', function () { downloadBackup('json'); });

        var csvBtn = document.createElement('button');
        Object.assign(csvBtn, { type: 'button', id: 'btn-export-all-csv', className: 'btn-ghost', textContent: '⬇ Download Full Backup (CSV)' });
        csvBtn.addEventListener('click', function () { downloadBackup('csv'); });

        btnRow.append(jsonBtn, csvBtn);
        card.appendChild(btnRow);

        var noteBox = document.createElement('div');
        Object.assign(noteBox.style, {
            fontSize: '0.81rem', color: '#cbd5e1', padding: '0.75rem 1rem',
            background: 'var(--bg-subtle)', border: '1px solid var(--border)', borderRadius: 'var(--radius-sm)'
        });
        noteBox.textContent = 'Restore Note: Keep downloaded backups in a secure private folder. Courses, episodes, and question banks can be restored via Question Bank -> Import JSON; student progress, rewards, payouts, and adjustments serve as an auditable ledger snapshot alongside Neon point-in-time recovery.';
        card.appendChild(noteBox);

        var statusEl = document.createElement('div');
        statusEl.id = 'backup-download-msg';
        statusEl.className = 'feedback-msg';
        card.appendChild(statusEl);

        settingsPanel.appendChild(card);
    }

    async function downloadBackup(format) {
        var msg = document.getElementById('backup-download-msg');
        if (msg) {
            msg.className = 'feedback-msg ok';
            msg.style.display = 'block';
            msg.textContent = 'Preparing ' + format.toUpperCase() + ' backup...';
        }
        try {
            var res = await doFetch('/api/admin/backups/export?format=' + encodeURIComponent(format));
            if (!res || !res.ok) {
                throw new Error('Export failed (HTTP ' + (res ? res.status : 'error') + ')');
            }
            var blob = await res.blob();
            var url = URL.createObjectURL(blob);
            var a = document.createElement('a');
            var today = new Date().toISOString().slice(0, 10);
            a.href = url;
            a.download = 'turathtona-backup-' + today + '.' + format;
            document.body.appendChild(a);
            a.click();
            a.remove();
            URL.revokeObjectURL(url);
            if (msg) msg.textContent = '✓ Downloaded ' + a.download + ' (' + blob.size.toLocaleString() + ' bytes).';
        } catch (err) {
            if (msg) {
                msg.className = 'feedback-msg err';
                msg.style.display = 'block';
                msg.textContent = err.message || 'Backup download failed.';
            }
        }
    }

    document.addEventListener('DOMContentLoaded', mountBackupCard);
})();
