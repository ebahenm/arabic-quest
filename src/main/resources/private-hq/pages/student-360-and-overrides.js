// Student 360 View (earned/paid/owed, timeline, private notes, 1-click actions) & Course-Grouped Episode Access Overrides.
(function () {
    'use strict';

    let currentStudentId = null;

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

    function fmtMoney(val) {
        const n = Number(val || 0);
        return '$' + n.toFixed(2);
    }

    async function loadStudent360(studentId) {
        if (!studentId) return;
        currentStudentId = studentId;
        const wrap = document.getElementById('student-360-content');
        if (!wrap) return;
        try {
            const res = await fetch('/api/admin/workspace/students/' + studentId + '/360', { headers: authHeaders() });
            if (!res.ok) return;
            const d = await res.json();
            wrap.textContent = '';

            // Metrics strip
            const stats = el('div');
            stats.style.cssText = 'display:grid;grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:0.65rem;margin-bottom:1rem;';
            [
                ['Earned', fmtMoney(d.earned), '#34d399'],
                ['Paid', fmtMoney(d.paid), '#60a5fa'],
                [Number(d.prepaid || 0) > 0 ? 'Prepaid' : 'Owed', Number(d.prepaid || 0) > 0 ? fmtMoney(d.prepaid) : fmtMoney(d.owed), '#fbbf24'],
                ['Passed', String(d.episodesPassed || 0) + ' eps', '#c084fc'],
                ['Last Active', d.lastActivityAt ? String(d.lastActivityAt).slice(0, 10) : 'Never', '#cbd5e1']
            ].forEach(([lbl, val, color]) => {
                const box = el('div');
                box.style.cssText = 'background:var(--bg-subtle);border:1px solid var(--border);border-radius:10px;padding:0.65rem 0.8rem;';
                const l = el('div', '', lbl);
                l.style.cssText = 'font-size:0.72rem;text-transform:uppercase;color:var(--text-muted);font-weight:700;';
                const v = el('div', '', val);
                v.style.cssText = 'font-size:1.08rem;font-weight:800;color:' + color + ';margin-top:0.15rem;';
                box.appendChild(l);
                box.appendChild(v);
                stats.appendChild(box);
            });
            wrap.appendChild(stats);

            // 1-Click Quick Actions
            const actions = el('div');
            actions.style.cssText = 'display:flex;flex-wrap:wrap;gap:0.5rem;margin-bottom:1rem;';
            const payBtn = el('button', 'btn-primary', '💳 Pay Student');
            payBtn.type = 'button';
            payBtn.addEventListener('click', () => {
                const sel = document.getElementById('admin-student-select');
                if (sel) { sel.value = String(d.studentId); sel.dispatchEvent(new Event('change')); }
                if (window.AdminNavUx) window.AdminNavUx.activateTab('overview');
            });
            const resetBtn = el('button', 'btn-ghost', '🔑 Reset Password');
            resetBtn.type = 'button';
            resetBtn.addEventListener('click', () => {
                const box = document.getElementById('reset-student-pw-box');
                if (box) box.scrollIntoView({ behavior: 'smooth', block: 'center' });
            });
            const toggleBtn = el('button', 'btn-danger-outline', d.enabled ? '⏸ Disable Account' : '▶ Enable Account');
            toggleBtn.type = 'button';
            toggleBtn.addEventListener('click', () => {
                const nextEnabled = !d.enabled;
                const doToggle = async () => {
                    const r = await fetch('/api/admin/students/' + d.studentId + '/status', {
                        method: 'PATCH', headers: authHeaders(), body: JSON.stringify({ enabled: nextEnabled })
                    });
                    if (r.ok) {
                        loadStudent360(d.studentId);
                        if (window.AdminGuardrails) {
                            window.AdminGuardrails.showToast(nextEnabled ? 'Student enabled' : 'Student disabled', {
                                onUndo: async () => {
                                    await fetch('/api/admin/students/' + d.studentId + '/status', {
                                        method: 'PATCH', headers: authHeaders(), body: JSON.stringify({ enabled: !nextEnabled })
                                    });
                                    loadStudent360(d.studentId);
                                }
                            });
                        }
                    }
                };
                if (!nextEnabled && window.AdminGuardrails) {
                    window.AdminGuardrails.confirmAction('Disable Student?', 'They will not be able to sign in until re-enabled.', doToggle, 'Disable');
                } else { doToggle(); }
            });
            actions.appendChild(payBtn);
            actions.appendChild(resetBtn);
            actions.appendChild(toggleBtn);
            wrap.appendChild(actions);

            // Private Admin-Only Notes
            const noteLabel = el('label', '', 'Private Admin Notes (never visible to student)');
            noteLabel.style.cssText = 'display:block;font-size:0.76rem;font-weight:700;text-transform:uppercase;color:var(--text-muted);margin-bottom:0.3rem;';
            const noteArea = el('textarea', 'text-input');
            noteArea.rows = 3;
            noteArea.value = d.adminNote || '';
            noteArea.placeholder = 'Add private parent/teacher notes for ' + (d.fullName || d.username) + '...';
            const saveNoteBtn = el('button', 'btn-ghost', '💾 Save Note');
            saveNoteBtn.type = 'button';
            saveNoteBtn.style.marginTop = '0.45rem';
            saveNoteBtn.addEventListener('click', async () => {
                const r = await fetch('/api/admin/workspace/students/' + d.studentId + '/note', {
                    method: 'PUT', headers: authHeaders(), body: JSON.stringify({ noteText: noteArea.value })
                });
                if (r.ok && window.AdminGuardrails) window.AdminGuardrails.showToast('Private note saved.');
            });
            wrap.appendChild(noteLabel);
            wrap.appendChild(noteArea);
            wrap.appendChild(saveNoteBtn);

            // Recent Activity Timeline
            const tlTitle = el('h4', '', 'Recent Activity Timeline');
            tlTitle.style.cssText = 'margin:1rem 0 0.45rem;font-size:0.9rem;color:var(--text-main);';
            wrap.appendChild(tlTitle);
            const list = el('div');
            list.style.cssText = 'display:flex;flex-direction:column;gap:0.35rem;max-height:220px;overflow-y:auto;';
            const items = d.timeline || [];
            if (!items.length) list.appendChild(el('div', '', 'No recent activity yet.'));
            items.forEach(ev => {
                const row = el('div');
                row.style.cssText = 'font-size:0.82rem;padding:0.4rem 0.65rem;background:var(--bg-subtle);border-radius:8px;display:flex;justify-content:space-between;gap:0.5rem;';
                row.appendChild(el('span', '', ev.summary || ''));
                const ts = el('span', '', ev.timestamp ? String(ev.timestamp).slice(0, 10) : '');
                ts.style.color = 'var(--text-muted)';
                row.appendChild(ts);
                list.appendChild(row);
            });
            wrap.appendChild(list);
        } catch (_) { /* silent */ }
    }

    // ---- Course-Grouped Per-Student Episode Access Overrides ----
    function rebuildCourseGroupedOverrides() {
        const tbody = document.getElementById('student-overrides-tbody');
        const groupWrap = document.getElementById('student-overrides-grouped');
        const filterSelect = document.getElementById('student-overrides-course-filter');
        if (!tbody || !groupWrap || !filterSelect) return;

        const rows = Array.from(tbody.querySelectorAll('tr'));
        if (!rows.length || (rows.length === 1 && rows[0].cells.length < 6)) {
            groupWrap.textContent = '';
            return;
        }
        const groups = new Map();
        rows.forEach(tr => {
            const courseName = (tr.cells[0] && tr.cells[0].textContent.trim()) || 'Course';
            if (!groups.has(courseName)) groups.set(courseName, []);
            groups.get(courseName).push(tr);
        });

        const prevFilter = filterSelect.value || 'ALL';
        filterSelect.textContent = '';
        const allOpt = el('option', '', 'All Courses (' + groups.size + ')');
        allOpt.value = 'ALL';
        filterSelect.appendChild(allOpt);
        groups.forEach((list, name) => {
            const opt = el('option', '', name + ' (' + list.length + ' eps)');
            opt.value = name;
            filterSelect.appendChild(opt);
        });
        if (Array.from(filterSelect.options).some(o => o.value === prevFilter)) filterSelect.value = prevFilter;

        renderGroups(groups, filterSelect.value);
        filterSelect.onchange = () => renderGroups(groups, filterSelect.value);
    }

    function renderGroups(groups, selectedCourse) {
        const groupWrap = document.getElementById('student-overrides-grouped');
        if (!groupWrap) return;
        groupWrap.textContent = '';
        let idx = 0;
        groups.forEach((trList, courseName) => {
            if (selectedCourse !== 'ALL' && selectedCourse !== courseName) return;
            const det = el('details');
            det.open = idx === 0 || selectedCourse !== 'ALL';
            det.style.cssText = 'border:1px solid var(--border);border-radius:10px;padding:0.65rem 0.85rem;margin-bottom:0.65rem;background:var(--bg-subtle);';
            const sum = el('summary', '', '📚 ' + courseName + ' — ' + trList.length + ' episodes');
            sum.style.cssText = 'cursor:pointer;font-weight:800;font-size:0.9rem;color:#bfdbfe;';
            det.appendChild(sum);
            const list = el('div');
            list.style.cssText = 'display:flex;flex-direction:column;gap:0.45rem;margin-top:0.65rem;';
            trList.forEach(tr => {
                const card = el('div');
                card.style.cssText = 'display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:0.5rem;padding:0.5rem 0.7rem;background:var(--bg-card);border:1px solid var(--border);border-radius:8px;';
                const info = el('div');
                info.style.cssText = 'font-size:0.84rem;';
                const epTitle = el('strong', '', tr.cells[1] ? tr.cells[1].textContent.trim() : '');
                const meta = el('div', '', (tr.cells[2] ? tr.cells[2].textContent.trim() : '') + ' • ' + (tr.cells[3] ? tr.cells[3].textContent.trim() : ''));
                meta.style.cssText = 'font-size:0.76rem;color:var(--text-muted);';
                info.appendChild(epTitle);
                info.appendChild(meta);
                card.appendChild(info);
                const btnCell = tr.cells[5];
                if (btnCell) {
                    const actWrap = el('div');
                    actWrap.style.cssText = 'display:flex;gap:0.35rem;flex-wrap:wrap;';
                    Array.from(btnCell.querySelectorAll('button')).forEach(origBtn => {
                        const clone = el('button', origBtn.className, origBtn.textContent);
                        clone.type = 'button';
                        clone.addEventListener('click', () => origBtn.click());
                        actWrap.appendChild(clone);
                    });
                    card.appendChild(actWrap);
                }
                list.appendChild(card);
            });
            det.appendChild(list);
            groupWrap.appendChild(det);
            idx++;
        });
    }

    function init() {
        const studentsPanel = document.getElementById('tab-panel-students');
        if (studentsPanel && !document.getElementById('student-360-card')) {
            const card = el('div', 'admin-card-section');
            card.id = 'student-360-card';
            card.style.borderColor = 'rgba(16, 185, 129, 0.45)';
            const head = el('div', 'card-header-bar');
            head.appendChild(el('h3', '', '🧭 Student 360 View'));
            card.appendChild(head);
            const body = el('div', '', 'Select a student from the dropdown or table to view their full 360 profile.');
            body.id = 'student-360-content';
            body.style.fontSize = '0.86rem';
            card.appendChild(body);
            studentsPanel.insertBefore(card, studentsPanel.firstChild);
        }

        const tbody = document.getElementById('student-overrides-tbody');
        if (tbody && !document.getElementById('student-overrides-grouped')) {
            const tableWrap = tbody.closest('.table-container');
            if (tableWrap) {
                const filterRow = el('div');
                filterRow.style.cssText = 'display:flex;align-items:center;gap:0.65rem;margin:0.5rem 0;flex-wrap:wrap;';
                filterRow.appendChild(el('label', '', 'Filter by Course:'));
                const sel = el('select', 'select-input');
                sel.id = 'student-overrides-course-filter';
                sel.style.maxWidth = '280px';
                filterRow.appendChild(sel);
                const grouped = el('div');
                grouped.id = 'student-overrides-grouped';
                tableWrap.parentNode.insertBefore(filterRow, tableWrap);
                tableWrap.parentNode.insertBefore(grouped, tableWrap);
                tableWrap.style.display = 'none';
                new MutationObserver(rebuildCourseGroupedOverrides).observe(tbody, { childList: true });
            }
        }

        const studentSelect = document.getElementById('admin-student-select');
        if (studentSelect) {
            studentSelect.addEventListener('change', () => loadStudent360(studentSelect.value));
            setTimeout(() => { if (studentSelect.value) loadStudent360(studentSelect.value); }, 1200);
        }
        window.addEventListener('admin:select-student', (e) => {
            if (e.detail && e.detail.studentId) {
                if (studentSelect) { studentSelect.value = String(e.detail.studentId); studentSelect.dispatchEvent(new Event('change')); }
                loadStudent360(e.detail.studentId);
            }
        });
    }

    window.Student360Ui = { load: loadStudent360 };
    document.addEventListener('DOMContentLoaded', init);
})();
