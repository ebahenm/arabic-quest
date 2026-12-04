// Admin Courses UI: Completion Mode selector with confirmation dialog (showing student count & non-retroactive effect), Undo toast, and visible inline error banner.
(function () {
    'use strict';

    const MODE_OPTIONS = [
        ['QUIZ_AND_REFLECTION', 'Quiz + Written Reflection (Default) — Watch target + 10/10 MCQ quiz + 40-word reflection'],
        ['REFLECTION_ONLY', 'Written Reflection Only — Watch target + 40-word reflection (no MCQs needed)'],
        ['WATCH_ONLY', 'Watch Only — Auto-completes & awards reward when watch target is reached (no quiz)']
    ];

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

    function showInlineError(msg) {
        const err = document.getElementById('course-completion-modes-error');
        if (!err) return;
        err.textContent = msg || '';
        err.style.display = msg ? 'block' : 'none';
    }

    function describeMode(mode) {
        if (mode === 'WATCH_ONLY') return 'Watch Only (completes automatically once a student finishes watching)';
        if (mode === 'REFLECTION_ONLY') return 'Written Reflection Only (no MCQs required; requires a 40-word reflection after watching)';
        return 'Quiz + Written Reflection (requires 10/10 MCQ quiz + 40-word reflection)';
    }

    async function loadCoursesAndModes() {
        const list = document.getElementById('course-completion-modes-list');
        if (!list) return;
        showInlineError('');
        try {
            const res = await fetch('/api/admin/courses', { headers: authHeaders() });
            if (!res.ok) {
                showInlineError('Could not load courses (HTTP ' + res.status + '). Please refresh.');
                return;
            }
            const courses = await res.json();
            list.textContent = '';
            if (!courses.length) {
                list.appendChild(el('div', '', 'No courses yet. Import a YouTube playlist above first.'));
                return;
            }
            for (const c of courses) {
                let currentMode = 'QUIZ_AND_REFLECTION';
                let studentsWithProgress = 0;
                const mr = await fetch('/api/admin/courses/' + c.id + '/completion-mode', { headers: authHeaders() });
                if (mr.ok) {
                    const md = await mr.json();
                    if (md.completionMode) currentMode = md.completionMode;
                    studentsWithProgress = Number(md.studentsWithProgress || 0);
                } else {
                    showInlineError('Warning: could not load completion mode for "' + c.title + '" (HTTP ' + mr.status + ').');
                }

                const row = el('div');
                row.style.cssText = 'display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:0.75rem;padding:0.75rem 0.9rem;background:var(--bg-subtle);border:1px solid var(--border);border-radius:10px;';
                const info = el('div');
                info.appendChild(el('strong', '', c.title));
                const sub = el('div', '', (c.episodeCount || 0) + ' episodes • ' + studentsWithProgress + ' student(s) with progress');
                sub.style.cssText = 'font-size:0.78rem;color:var(--text-muted);';
                info.appendChild(sub);

                const sel = el('select', 'select-input');
                sel.setAttribute('aria-label', 'Completion mode for ' + c.title);
                sel.style.cssText = 'max-width:460px;min-width:240px;';
                MODE_OPTIONS.forEach(([val, label]) => {
                    const opt = el('option', '', label);
                    opt.value = val;
                    if (val === currentMode) opt.selected = true;
                    sel.appendChild(opt);
                });

                const applyChange = async (next, prev) => {
                    showInlineError('');
                    try {
                        const r = await fetch('/api/admin/courses/' + c.id + '/completion-mode', {
                            method: 'PUT', headers: authHeaders(), body: JSON.stringify({ completionMode: next })
                        });
                        if (!r.ok) {
                            sel.value = prev;
                            showInlineError('Failed to update completion mode for "' + c.title + '" (HTTP ' + r.status + ').');
                            return;
                        }
                        currentMode = next;
                        if (window.AdminGuardrails) {
                            window.AdminGuardrails.showToast('Completion mode updated for ' + c.title, {
                                onUndo: async () => {
                                    await fetch('/api/admin/courses/' + c.id + '/completion-mode', {
                                        method: 'PUT', headers: authHeaders(), body: JSON.stringify({ completionMode: prev })
                                    });
                                    loadCoursesAndModes();
                                }
                            });
                        }
                    } catch (_) {
                        sel.value = prev;
                        showInlineError('Network error updating completion mode for "' + c.title + '".');
                    }
                };

                sel.addEventListener('change', () => {
                    const prev = currentMode;
                    const next = sel.value;
                    if (next === prev) return;
                    const msg = 'Switch "' + c.title + '" to ' + describeMode(next) + '? '
                        + studentsWithProgress + ' student(s) currently have progress in this course. '
                        + 'This applies only to episodes not yet watched to target and will never retroactively award rewards.';
                    if (window.AdminGuardrails && typeof window.AdminGuardrails.confirmAction === 'function') {
                        sel.value = prev;
                        window.AdminGuardrails.confirmAction('Confirm Completion Mode Change', msg, () => {
                            sel.value = next;
                            applyChange(next, prev);
                        }, 'Apply Change');
                    } else {
                        applyChange(next, prev);
                    }
                });

                row.appendChild(info);
                row.appendChild(sel);
                list.appendChild(row);
            }
        } catch (_) {
            showInlineError('Network error loading course completion modes.');
        }
    }

    function init() {
        const coursePanel = document.getElementById('tab-panel-course');
        if (!coursePanel || document.getElementById('course-completion-modes-card')) return;

        const card = el('div', 'admin-card-section');
        card.id = 'course-completion-modes-card';
        card.style.borderColor = 'rgba(16, 185, 129, 0.45)';
        const head = el('div', 'card-header-bar');
        const left = el('div');
        left.appendChild(el('h3', '', '🎯 Course Completion Modes (Quiz / Reflection-Only / Watch-Only)'));
        const p = el('p', '', 'Choose how students complete episodes in each course. Applies only going forward (never retroactive).');
        p.style.cssText = 'font-size:0.83rem;color:var(--text-muted);margin-top:0.2rem;';
        left.appendChild(p);
        const refBtn = el('button', 'btn-ghost', '↻ Refresh');
        refBtn.type = 'button';
        refBtn.addEventListener('click', loadCoursesAndModes);
        head.appendChild(left);
        head.appendChild(refBtn);
        card.appendChild(head);

        const err = el('div', '', '');
        err.id = 'course-completion-modes-error';
        err.setAttribute('role', 'alert');
        err.style.cssText = 'display:none;margin-bottom:0.75rem;padding:0.6rem 0.85rem;border-radius:8px;background:rgba(239,68,68,0.16);border:1px solid rgba(239,68,68,0.45);color:#fecaca;font-size:0.84rem;';
        card.appendChild(err);

        const list = el('div');
        list.id = 'course-completion-modes-list';
        list.style.cssText = 'display:flex;flex-direction:column;gap:0.55rem;';
        card.appendChild(list);

        coursePanel.insertBefore(card, coursePanel.firstChild);
        window.addEventListener('admin:tab-changed', (e) => {
            if (e.detail && e.detail.tabId === 'course') loadCoursesAndModes();
        });
        setTimeout(loadCoursesAndModes, 600);
    }

    window.CourseCompletionModeUi = { refresh: loadCoursesAndModes };
    document.addEventListener('DOMContentLoaded', init);
})();
