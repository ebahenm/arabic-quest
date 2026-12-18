// Admin Courses/Captions UI: missing transcript/caption table, English .vtt/.srt upload, Gemini translation queue, glossary editor, and student caption requests.
(function () {
    'use strict';

    const state = { courseId: null, missingOnly: false };

    function el(tag, cls, text) {
        const n = document.createElement(tag);
        if (cls) n.className = cls;
        if (text !== undefined && text !== null) n.textContent = String(text);
        return n;
    }

    const request = (url, options) => window.CaptionApi.send(url, options, setBanner);

    function setBanner(msg, isError) {
        const box = document.getElementById('captions-mgr-status');
        if (!box) return;
        box.textContent = msg || '';
        box.style.display = msg ? 'block' : 'none';
        box.style.borderColor = isError ? 'rgba(239,68,68,0.5)' : 'rgba(16,185,129,0.45)';
        box.style.background = isError ? 'rgba(239,68,68,0.14)' : 'rgba(16,185,129,0.12)';
        box.style.color = isError ? '#fecaca' : '#d1fae5';
    }

    async function loadCourses() {
        const sel = document.getElementById('captions-course-select');
        if (!sel) return;
        const res = await request('/api/admin/courses');
        if (!res) return;
        if (!res.ok) { setBanner('Failed to load courses (HTTP ' + res.status + ')', true); return; }
        const courses = await res.json();
        sel.textContent = '';
        for (const c of courses) {
            const count = c.activeEpisodeCount ?? c.episodes?.length ?? '—';
            sel.add(new Option(c.title + ' (' + count + ' ep)', c.id, false, String(c.id) === state.courseId));
        }
        state.courseId = sel.value;
    }

    async function clearEnglish(select, ep) {
        const courseId = select.value;
        if (!courseId || (ep && (!ep.episodeId || String(ep.courseId) !== courseId))) return;
        const target = ep ? 'episode ' + ep.episodeNumber + ' — ' + ep.title : 'all episodes in ' + select.selectedOptions[0].textContent;
        if (!confirm('Clear English captions for ' + target + '? Arabic transcripts will be kept. This cannot be undone.')) return;
        const result = await window.CaptionApi.clear(courseId, ep?.episodeId, setBanner);
        if (!result) return;
        setBanner('Cleared English captions for ' + result.deletedCount + ' episode(s).', false);
        await loadEpisodeStatus();
    }

    async function refreshAll() {
        await loadCourses();
        await Promise.all([loadEpisodeStatus(), loadJobs(), loadGlossary(), loadRequests()]);
    }

    async function loadEpisodeStatus() {
        const tbody = document.getElementById('captions-status-body');
        const usageEl = document.getElementById('captions-usage-pill');
        if (!tbody) return;
        const { courseId, missingOnly } = state;
        if (!courseId) { tbody.textContent = ''; return; }
        const params = new URLSearchParams({ courseId, missingOnly });
        const res = await request('/api/admin/captions/status?' + params.toString());
        if (!res) return;
        if (!res.ok) { setBanner('Could not load caption status (HTTP ' + res.status + ')', true); return; }
        const data = await res.json();
        if (courseId !== state.courseId || missingOnly !== state.missingOnly) return;
        if (usageEl && data.captionUsage) {
            const u = data.captionUsage;
            usageEl.textContent = 'Caption AI calls today: ' + u.callsToday + ' / ' + u.dailyCap + (u.allowPaidFallback ? ' (paid fallback ON)' : ' (Gemini Free only)');
        }
        tbody.textContent = '';
        const rows = data.episodes || [];
        if (!rows.length) {
            const td = tbody.insertRow().insertCell();
            td.colSpan = 4;
            td.textContent = state.missingOnly ? 'All episodes in this course have both Arabic transcripts and English captions.' : 'No episodes found.';
            return;
        }
        rows.forEach((ep) => {
            const tr = el('tr');
            tr.appendChild(el('td', '', 'Ep ' + ep.episodeNumber + ': ' + ep.title));
            const arText = ep.hasTranscript ? ('Saved (' + (ep.transcriptWordCount || 0) + ' words, ' + (ep.transcriptSource || 'UPLOAD') + ')') : 'Missing';
            const enText = ep.hasCaptions ? ('Saved (' + (ep.captionCueCount || 0) + ' cues, ' + (ep.captionSource || 'UPLOAD') + ')') : 'Missing';
            const tdAr = el('td', '', arText);
            tdAr.style.color = ep.hasTranscript ? '#6ee7b7' : '#fcd34d';
            const tdEn = el('td', '', enText);
            tdEn.style.color = ep.hasCaptions ? '#6ee7b7' : '#fca5a5';
            if (ep.hasCaptions) {
                const clear = button('Clear', () => clearEnglish(document.getElementById('captions-course-select'), ep), 'btn-ghost');
                clear.style.cssText = 'margin-inline-start:.5rem;padding:.2rem .5rem;color:#fca5a5';
                tdEn.appendChild(clear);
            }
            tr.append(tdAr, tdEn, el('td', '', ep.courseTitle || ''));
            tbody.appendChild(tr);
        });
    }

    function chooseFiles(arabic) {
        const courseId = state.courseId;
        if (!courseId) return setBanner('Select a course first.', true);
        const input = el('input');
        input.type = 'file'; input.multiple = true; input.accept = '.vtt,.srt';
        input.onchange = () => handleUpload({ arabic, courseId, files: Array.from(input.files) }, false);
        input.click();
    }

    async function handleUpload(batch, save) {
        if (batch.courseId !== state.courseId) return;
        const out = document.getElementById('captions-upload-result');
        out.textContent = save ? 'Saving…' : 'Checking files…';
        state.batch = batch;
        const body = await window.CaptionApi.upload(batch, save, setBanner);
        if (state.batch !== batch) return;
        out.textContent = '';
        if (!body) return;
        const summary = save ? 'Saved ' + body.savedCount : 'Matched ' + body.matchedCount;
        setBanner(summary + ' file(s). Rejected ' + body.rejectedCount + '.', body.rejectedCount > 0);
        for (const f of body.files) {
            const detail = [f.fileName, f.episodeNumber && 'Ep ' + f.episodeNumber, f.matchStatus, f.qualityStatus, f.reason, ...(f.qualityReasons || [])];
            out.appendChild(el('div', '', detail.filter(Boolean).join(' — ')));
        }
        if (!save && body.matchedCount) {
            const label = batch.arabic ? 'Confirm & Save Arabic Transcripts' : 'Confirm & Save Captions';
            out.appendChild(button(label, () => handleUpload(batch, true)));
        } else if (save) {
            if (batch.arabic) window.TranscriptStatusCache?.invalidate();
            await loadEpisodeStatus();
        }
    }

    async function queueTranslation() {
        if (!state.courseId) { setBanner('Select a course first.', true); return; }
        const limitInput = document.getElementById('captions-translate-limit');
        const limit = Math.max(1, Math.min(20, parseInt((limitInput && limitInput.value) || '5', 10) || 5));
        const body = await window.CaptionApi.queue(state.courseId, limit, setBanner);
        if (!body) return;
        setBanner(body.message, body.queuedCount === 0);
        await Promise.all([loadJobs(), loadEpisodeStatus()]);
    }

    async function loadJobs() {
        const list = document.getElementById('captions-jobs-list');
        if (!list) return;
        const res = await request('/api/admin/captions/jobs');
        if (!res?.ok) return;
        const jobs = await res.json();
        list.textContent = '';
        if (!jobs.length) { list.appendChild(el('div', '', 'No caption translation jobs yet.')); return; }
        jobs.slice(0, 12).forEach((j) => {
            const msg = 'Ep ' + j.episodeNumber + ' (' + j.status + ' • ' + (j.progress || 0) + '% • ' + (j.completedBatches || 0) + '/' + (j.totalBatches || 0) + ' batches • ' + (j.provider || 'GEMINI') + ')' + (j.sanitizedError ? ' — ' + j.sanitizedError : '');
            list.appendChild(el('div', '', msg));
        });
    }

    async function loadGlossary() {
        const box = document.getElementById('captions-glossary-list');
        if (!box) return;
        const res = await request('/api/admin/captions/glossary');
        if (!res?.ok) return;
        const items = await res.json();
        box.textContent = '';
        if (!items.length) { box.appendChild(el('div', '', 'No glossary entries yet.')); return; }
        items.forEach((g) => {
            const row = el('div');
            row.style.cssText = 'display:flex;justify-content:space-between;align-items:center;gap:0.5rem;padding:0.25rem 0;';
            row.appendChild(el('span', '', g.arabicTerm + '  =>  ' + g.preferredEnglish));
            const del = el('button', 'btn-ghost', 'Remove');
            del.type = 'button';
            del.addEventListener('click', async () => {
                if (!await request('/api/admin/captions/glossary/' + g.id, { method: 'DELETE' })) return;
                await loadGlossary();
            });
            row.appendChild(del);
            box.appendChild(row);
        });
    }

    async function saveGlossaryEntry() {
        const ar = document.getElementById('captions-glossary-ar');
        const en = document.getElementById('captions-glossary-en');
        if (!ar || !en || !ar.value.trim() || !en.value.trim()) { setBanner('Enter both Arabic term and preferred English.', true); return; }
        const res = await request('/api/admin/captions/glossary', {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ arabicTerm: ar.value.trim(), preferredEnglish: en.value.trim() })
        });
        if (!res) return;
        if (!res.ok) { setBanner('Could not save glossary entry (HTTP ' + res.status + ')', true); return; }
        ar.value = ''; en.value = '';
        setBanner('Saved glossary entry.', false);
        await loadGlossary();
    }

    async function loadRequests() {
        const box = document.getElementById('captions-requests-list');
        if (!box) return;
        const res = await request('/api/admin/captions/requests');
        if (!res?.ok) return;
        const rows = await res.json();
        box.textContent = '';
        if (!rows.length) { box.appendChild(el('div', '', 'No student caption requests yet.')); return; }
        rows.slice(0, 20).forEach((r) => {
            box.appendChild(el('div', '', (r.studentName || r.studentUsername) + ' requested Ep ' + r.episodeNumber + ': ' + r.episodeTitle + ' (' + (r.courseTitle || '') + ')'));
        });
    }

    function button(label, action, style = 'btn-primary') {
        const btn = el('button', style, label);
        btn.type = 'button';
        btn.addEventListener('click', action);
        return btn;
    }

    function buildUi() {
        const panel = document.getElementById('tab-panel-course');
        if (!panel || document.getElementById('captions-manager-card')) return;
        const card = el('div', 'admin-card-section');
        card.id = 'captions-manager-card';

        const head = el('div', 'card-header-bar');
        const titleWrap = el('div');
        titleWrap.appendChild(el('h3', '', '🌐 English Captions, Translation Queue & Glossary'));
        const usagePill = el('div', '', 'Caption AI calls today: loading...');
        usagePill.id = 'captions-usage-pill';
        usagePill.style.cssText = 'font-size:0.8rem;color:var(--text-muted);';
        titleWrap.appendChild(usagePill);
        head.append(titleWrap, button('↻ Refresh', refreshAll, 'btn-ghost'));
        card.appendChild(head);

        const banner = el('div');
        banner.id = 'captions-mgr-status';
        banner.style.cssText = 'display:none;margin-bottom:0.75rem;padding:0.55rem 0.8rem;border-radius:8px;border:1px solid;font-size:0.84rem;';
        card.appendChild(banner);

        const controls = el('div', 'caption-flow');
        const courseSel = el('select', 'select-input');
        courseSel.id = 'captions-course-select';
        courseSel.addEventListener('change', () => {
            state.courseId = courseSel.value;
            state.batch = null;
            upOut.textContent = '';
            setBanner('');
            loadEpisodeStatus();
        });
        const missLbl = el('label', '', '');
        missLbl.style.cssText = 'display:flex;align-items:center;gap:0.35rem;font-size:0.85rem;';
        const missChk = el('input');
        missChk.type = 'checkbox';
        missChk.checked = state.missingOnly;
        missChk.addEventListener('change', () => { state.missingOnly = missChk.checked; loadEpisodeStatus(); });
        missLbl.append(missChk, document.createTextNode('Show missing only'));
        const limitIn = el('input', 'text-input');
        limitIn.id = 'captions-translate-limit';
        limitIn.type = 'number'; limitIn.min = '1'; limitIn.max = '20'; limitIn.value = '5';
        limitIn.style.width = '70px';
        limitIn.setAttribute('aria-label', 'Number of episodes to translate');
        const actions = el('div', 'caption-actions');
        actions.append(button('1. Upload Arabic .vtt/.srt', () => chooseFiles(true)), limitIn,
            button('2. Translate next N episodes', queueTranslation),
            button('Optional: Upload English .vtt/.srt (if already English)', () => chooseFiles(false), 'btn-ghost'));
        const upOut = el('div');
        upOut.id = 'captions-upload-result';
        upOut.setAttribute('aria-live', 'polite');
        const filters = el('div', 'caption-actions');
        filters.append(missLbl, button('Clear Course English Captions', () => clearEnglish(courseSel), 'btn-ghost'));
        controls.append(courseSel, el('small', '', 'Upload and confirm Arabic transcripts, then translate them into English.'), actions, upOut, filters);
        card.appendChild(controls);

        const tbl = el('table', 'admin-table'); const thead = el('thead'); const htr = el('tr');
        ['Episode', 'Arabic Transcript', 'English Captions', 'Course'].forEach((h) => htr.appendChild(el('th', '', h)));
        thead.appendChild(htr);
        const tbody = el('tbody'); tbody.id = 'captions-status-body';
        tbl.append(thead, tbody);
        const scroll = el('div', 'caption-scroll');
        scroll.appendChild(tbl);
        card.appendChild(scroll);

        const jobsList = el('div'); jobsList.id = 'captions-jobs-list'; jobsList.style.cssText = 'font-size:0.82rem;margin-bottom:0.75rem;';
        card.append(el('h4', '', 'Translation Job Status'), jobsList, el('h4', '', 'Translation Glossary'));

        const gRow = el('div'); gRow.style.cssText = 'display:flex;flex-wrap:wrap;gap:0.5rem;margin-bottom:0.4rem;';
        const arIn = el('input', 'text-input'); arIn.id = 'captions-glossary-ar'; arIn.placeholder = 'Arabic term';
        const enIn = el('input', 'text-input'); enIn.id = 'captions-glossary-en'; enIn.placeholder = 'Preferred English';
        const gBtn = el('button', 'btn-ghost', 'Add / Update Term'); gBtn.type = 'button'; gBtn.addEventListener('click', saveGlossaryEntry);
        gRow.append(arIn, enIn, gBtn);
        const gList = el('div'); gList.id = 'captions-glossary-list'; gList.style.cssText = 'font-size:0.82rem;margin-bottom:0.75rem;';
        const reqList = el('div'); reqList.id = 'captions-requests-list'; reqList.style.fontSize = '0.82rem';
        card.append(gRow, gList, el('h4', '', 'Student Caption Requests'), reqList);

        panel.appendChild(card);
        window.addEventListener('admin:tab-changed', (e) => { if (e.detail && e.detail.tabId === 'course') refreshAll(); });
        setTimeout(refreshAll, 700);
    }

    window.CaptionsManagerUi = { refresh: refreshAll };
    document.addEventListener('DOMContentLoaded', buildUi);
})();
