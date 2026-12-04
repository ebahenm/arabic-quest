// Organizes the Quiz Bank tab by Course: filters Episode Search, Select Episode, Transcript Upload, and Next-5 Queue by selected course, and defaults writer to DeepSeek when Claude is unset.
(function () {
    'use strict';

    let coursesCache = [];
    let episodesByCourse = new Map();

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

    function populateEpisodeSelect(selectEl, episodes) {
        if (!selectEl) return;
        const prev = selectEl.value;
        selectEl.textContent = '';
        if (!episodes.length) {
            const empty = el('option', '', 'No episodes in selected course');
            empty.value = '';
            selectEl.appendChild(empty);
            return;
        }
        episodes.forEach(ep => {
            const opt = el('option', '', 'Ep ' + ep.episodeNumber + ' — ' + ep.title);
            opt.value = String(ep.id);
            selectEl.appendChild(opt);
        });
        const keep = episodes.some(ep => String(ep.id) === String(prev));
        selectEl.value = keep ? prev : String(episodes[0].id);
        selectEl.dispatchEvent(new Event('change'));
    }

    function showFilterError(msg) {
        const err = document.getElementById('qbank-course-filter-error');
        if (!err) return;
        err.textContent = msg || '';
        err.style.display = msg ? 'block' : 'none';
    }

    async function loadEpisodesForCourse(courseId) {
        showFilterError('');
        if (!courseId) {
            const all = [];
            episodesByCourse.forEach(list => list.forEach(e => all.push(e)));
            return all;
        }
        if (episodesByCourse.has(String(courseId))) {
            return episodesByCourse.get(String(courseId));
        }
        try {
            const res = await fetch('/api/admin/courses/' + encodeURIComponent(courseId), { headers: authHeaders() });
            if (!res.ok) {
                showFilterError('Could not load episodes for selected course (HTTP ' + res.status + ').');
                return [];
            }
            const detail = await res.json();
            const eps = (detail.episodes || []).slice().sort((a, b) => (a.episodeNumber || 0) - (b.episodeNumber || 0));
            episodesByCourse.set(String(courseId), eps);
            return eps;
        } catch (_) {
            showFilterError('Network error loading episodes for selected course.');
            return [];
        }
    }

    async function applyCourseFilter(courseId) {
        const countLabel = document.getElementById('qbank-course-filter-count');
        const eps = await loadEpisodesForCourse(courseId);
        if (countLabel) {
            countLabel.textContent = eps.length + ' episode' + (eps.length === 1 ? '' : 's') + ' sorted by episode number';
        }
        ['ai-episode-select', 'qbank-episode-select', 'text-source-episode-select', 'transcript-episode-select'].forEach(id => {
            populateEpisodeSelect(document.getElementById(id), eps);
        });
        const trCourse = document.getElementById('transcript-course-select') || document.getElementById('transcript-playlist-select');
        if (trCourse && courseId) {
            trCourse.value = String(courseId);
            trCourse.dispatchEvent(new Event('change'));
        }
        const searchInput = document.getElementById('ai-episode-search');
        if (searchInput) searchInput.value = '';
    }

    async function syncDefaultWriterModel() {
        try {
            const res = await fetch('/api/admin/workspace/settings/runtime', { headers: authHeaders() });
            if (!res.ok) return;
            const data = await res.json();
            const ro = data.readOnlyConfig || {};
            if (ro.deepseekConfigured && !ro.claudeConfigured) {
                const writerSel = document.getElementById('ai-writer-model');
                if (writerSel) {
                    const hasDs = Array.from(writerSel.options).some(o => o.value.toLowerCase().indexOf('deepseek') !== -1);
                    if (hasDs) {
                        const dsOpt = Array.from(writerSel.options).find(o => o.value.toLowerCase().indexOf('deepseek') !== -1);
                        if (dsOpt) {
                            writerSel.value = dsOpt.value;
                            writerSel.dispatchEvent(new Event('change'));
                        }
                    }
                }
            }
        } catch (_) { /* ignore */ }
    }

    async function loadCourses() {
        const sel = document.getElementById('qbank-course-filter');
        if (!sel) return;
        try {
            const res = await fetch('/api/admin/courses', { headers: authHeaders() });
            if (!res.ok) {
                showFilterError('Could not load courses list (HTTP ' + res.status + ').');
                return;
            }
            coursesCache = await res.json();
            sel.textContent = '';
            coursesCache.forEach(c => {
                const opt = el('option', '', c.title + ' (' + (c.episodeCount || 0) + ' eps)');
                opt.value = String(c.id);
                sel.appendChild(opt);
            });
            if (coursesCache.length) {
                sel.value = String(coursesCache[0].id);
                await applyCourseFilter(sel.value);
            }
        } catch (_) {
            showFilterError('Network error loading courses.');
        }
    }

    function init() {
        const qbPanel = document.getElementById('tab-panel-question-bank');
        if (!qbPanel || document.getElementById('qbank-course-filter-bar')) return;

        const bar = el('div', 'admin-card-section');
        bar.id = 'qbank-course-filter-bar';
        bar.style.cssText = 'border-color:rgba(16,185,129,0.5);padding:1rem 1.25rem;margin-bottom:0.85rem;display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:0.75rem;';

        const left = el('div');
        left.appendChild(el('strong', '', '📚 Active Course Filter (Quiz Bank & Transcripts)'));
        const sub = el('div', '', 'Select a course to isolate its episodes for quiz generation, transcripts, and Next-5 Queue.');
        sub.id = 'qbank-course-filter-count';
        sub.style.cssText = 'font-size:0.8rem;color:var(--text-muted);margin-top:0.2rem;';
        left.appendChild(sub);

        const sel = el('select', 'select-input');
        sel.id = 'qbank-course-filter';
        sel.setAttribute('aria-label', 'Filter Quiz Bank by Course');
        sel.style.cssText = 'min-width:240px;max-width:360px;';
        sel.addEventListener('change', () => applyCourseFilter(sel.value));

        bar.appendChild(left);
        bar.appendChild(sel);
        const err = el('div', '', '');
        err.id = 'qbank-course-filter-error';
        err.setAttribute('role', 'alert');
        err.style.cssText = 'display:none;width:100%;padding:0.5rem 0.75rem;border-radius:8px;background:rgba(239,68,68,0.16);border:1px solid rgba(239,68,68,0.45);color:#fecaca;font-size:0.82rem;';
        bar.appendChild(err);
        qbPanel.insertBefore(bar, qbPanel.firstChild);

        window.addEventListener('admin:tab-changed', (e) => {
            if (e.detail && e.detail.tabId === 'question-bank' && !coursesCache.length) {
                loadCourses();
            }
        });
        setTimeout(() => {
            loadCourses();
            syncDefaultWriterModel();
        }, 450);
    }

    window.QuizBankCourseFilter = { refresh: loadCourses, applyCourseFilter };
    document.addEventListener('DOMContentLoaded', init);
})();
