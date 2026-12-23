// Next-5 quiz generation queue + live board, plain-language % progress, and unified Review Inbox with Approve All Safe & keyboard nav.
(function () {
    'use strict';

    let inboxItems = [];
    let selectedIdx = 0;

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

    let boardTimer;
    async function loadGenerationBoard() {
        clearTimeout(boardTimer);
        const list = document.getElementById('admin-gen-board-list');
        if (!list) return;
        try {
            const res = await fetch('/api/admin/workspace/generation-queue/board', { headers: authHeaders() });
            if (!res.ok) throw new Error('Queue unavailable');
            const rows = await res.json();
            list.textContent = '';
            if (!rows.length) {
                list.appendChild(el('div', '', 'No recent quiz generation jobs yet.'));
                return;
            }
            const failure = rows.find(job => job.status === 'FAILED');
            if (failure) {
                const reason = el('div', '', 'Last failure · Ep ' + failure.episodeNumber + ' · '
                    + (failure.errorMessage || 'No error details. Check provider configuration and retry.'));
                reason.style.cssText = 'color:#fca5a5;overflow-wrap:anywhere;padding:.5rem';
                list.appendChild(reason);
            }
            const active = job => job.status === 'QUEUED' || job.status === 'RUNNING';
            if (rows.some(active)) {
                boardTimer = setTimeout(() => {
                    if (!document.hidden && list.getClientRects().length) loadGenerationBoard();
                }, 15000);
            }
            rows.sort((a, b) => Number(active(b)) - Number(active(a))).slice(0, 10).forEach(r => {
                const row = el('div');
                row.style.cssText = 'display:flex;align-items:center;justify-content:space-between;gap:0.65rem;flex-wrap:wrap;padding:0.55rem 0.75rem;background:var(--bg-subtle);border:1px solid var(--border);border-radius:8px;font-size:0.84rem;';
                row.appendChild(el('strong', '', 'Ep ' + (r.episodeNumber || '?') + ' — ' + (r.episodeTitle || 'Episode')));
                const pct = Number(r.progress || 0);
                const statusText = r.stage === 'NEEDS_REVIEW' ? 'Review required · check draft questions'
                    : r.status === 'FAILED'
                    ? '❌ ' + (r.errorMessage || 'Failed')
                    : (['DONE', 'SUCCEEDED'].includes(r.status) ? '✅ Ready (100%)' : pct + '% • ' + (r.stageLabel || 'Working...'));
                const badge = el('span', '', statusText);
                if (r.stalled) badge.textContent = 'No progress for 5+ minutes · ' + statusText;
                badge.style.color = r.stalled || r.status === 'FAILED' ? '#fca5a5' : (['DONE', 'SUCCEEDED'].includes(r.status) ? '#6ee7b7' : '#fde68a');
                row.appendChild(badge);
                list.appendChild(row);
            });
        } catch (_) { list.textContent = 'Could not load generation jobs. Please refresh.'; }
    }

    async function enqueueNextFive() {
        const btn = document.getElementById('btn-enqueue-next-5');
        const msg = document.getElementById('enqueue-next-5-msg');
        if (!btn) return;
        btn.disabled = true;
        btn.textContent = 'Queueing next 5 episodes...';
        try {
            const courseSel = document.getElementById('qbank-course-filter');
            const courseId = courseSel && courseSel.value ? Number(courseSel.value) : null;
            const res = await fetch('/api/admin/workspace/generation-queue/next-5', {
                method: 'POST', headers: authHeaders(), body: JSON.stringify({ courseId })
            });
            const data = await res.json();
            if (msg) {
                msg.textContent = res.ok
                    ? 'Queued ' + (data.queuedCount || 0) + ' episode(s). Skipped: ' + ((data.skipped && data.skipped.length) || 0) + '.'
                    : (data.error || 'Could not queue episodes.');
            }
            loadGenerationBoard();
        } catch (_) {
            if (msg) msg.textContent = 'Network error queueing episodes.';
        } finally {
            btn.disabled = false;
            btn.textContent = '⚡ Generate quizzes for the next 5 episodes';
        }
    }

    async function loadReviewInbox() {
        const box = document.getElementById('admin-review-inbox-list');
        const safeBtn = document.getElementById('btn-approve-all-safe');
        if (!box) return;
        try {
            const res = await fetch('/api/admin/workspace/review-inbox', { headers: authHeaders() });
            if (!res.ok) return;
            const d = await res.json();
            inboxItems = [].concat(d.draftMcqs || [], d.draftOpenQuestions || [], d.unreadWrittenAnswers || []);
            if (safeBtn) {
                safeBtn.textContent = '✅ Approve all safe items (' + (d.safeDraftCount || 0) + ')';
                safeBtn.disabled = !(d.safeDraftCount > 0);
            }
            renderInboxList();
        } catch (_) { /* silent */ }
    }

    function renderInboxList() {
        const box = document.getElementById('admin-review-inbox-list');
        if (!box) return;
        box.textContent = '';
        if (!inboxItems.length) {
            box.appendChild(el('div', '', '🎉 Inbox zero! No pending drafts or unread written answers.'));
            return;
        }
        if (selectedIdx >= inboxItems.length) selectedIdx = 0;
        inboxItems.forEach((item, idx) => {
            const card = el('div');
            card.style.cssText = 'padding:0.75rem 0.9rem;border-radius:10px;border:1px solid '
                + (idx === selectedIdx ? '#f59e0b' : 'var(--border)')
                + ';background:var(--bg-subtle);display:flex;flex-direction:column;gap:0.4rem;';
            const meta = el('div');
            meta.style.cssText = 'font-size:0.76rem;color:var(--text-muted);display:flex;justify-content:space-between;gap:0.5rem;';
            meta.appendChild(el('span', '', item.kind + ' • ' + (item.episodeTitle || '')));
            if (item.safeToApprove) meta.appendChild(el('span', '', '✓ Verified & safe'));
            card.appendChild(meta);
            card.appendChild(el('div', '', item.questionText || item.promptText || item.answerText || ''));

            const act = el('div');
            act.style.cssText = 'display:flex;gap:0.45rem;flex-wrap:wrap;';
            if (item.kind === 'MCQ' || item.kind === 'OPEN_QUESTION') {
                const apBtn = el('button', 'btn-primary', 'Approve');
                apBtn.type = 'button';
                apBtn.style.padding = '0.3rem 0.7rem';
                apBtn.addEventListener('click', () => updateDraftStatus(item, 'APPROVED'));
                const rjBtn = el('button', 'btn-danger-outline', 'Reject');
                rjBtn.type = 'button';
                rjBtn.addEventListener('click', () => updateDraftStatus(item, 'REJECTED'));
                act.appendChild(apBtn);
                act.appendChild(rjBtn);
            } else {
                const readBtn = el('button', 'btn-ghost', 'Mark Read');
                readBtn.type = 'button';
                readBtn.addEventListener('click', async () => {
                    await fetch('/api/admin/open-answers/' + item.id + '/mark-read', { method: 'POST', headers: authHeaders() });
                    loadReviewInbox();
                });
                act.appendChild(readBtn);
            }
            card.appendChild(act);
            box.appendChild(card);
        });
    }

    async function updateDraftStatus(item, status) {
        const path = item.kind === 'MCQ'
            ? '/api/admin/questions/' + item.id + '/status'
            : '/api/admin/open-questions/' + item.id + '/status';
        const res = await fetch(path, { method: 'PATCH', headers: authHeaders(), body: JSON.stringify({ status }) });
        if (res.ok) {
            if (window.AdminGuardrails) {
                window.AdminGuardrails.showToast(status === 'APPROVED' ? 'Draft approved' : 'Draft rejected', {
                    onUndo: async () => {
                        await fetch(path, { method: 'PATCH', headers: authHeaders(), body: JSON.stringify({ status: 'DRAFT' }) });
                        loadReviewInbox();
                    }
                });
            }
            loadReviewInbox();
        }
    }

    async function approveAllSafe() {
        const res = await fetch('/api/admin/workspace/review-inbox/approve-safe', { method: 'POST', headers: authHeaders() });
        if (!res.ok) return;
        const d = await res.json();
        if (window.AdminGuardrails) {
            window.AdminGuardrails.showToast('Approved ' + (d.approvedTotal || 0) + ' safe draft(s).');
        }
        loadReviewInbox();
    }

    function init() {
        const qbPanel = document.getElementById('tab-panel-question-bank');
        if (!qbPanel || document.getElementById('admin-queue-board-card')) return;

        // Next-5 Queue & Status Board card
        const boardCard = el('div', 'admin-card-section');
        boardCard.id = 'admin-queue-board-card';
        const head = el('div', 'card-header-bar');
        head.appendChild(el('h3', '', '⚡ Quiz Generation Queue & Status Board'));
        const btnWrap = el('div');
        btnWrap.style.cssText = 'display:flex;gap:0.5rem;flex-wrap:wrap;';
        const next5Btn = el('button', 'btn-primary', '⚡ Generate quizzes for the next 5 episodes');
        next5Btn.id = 'btn-enqueue-next-5';
        next5Btn.type = 'button';
        next5Btn.addEventListener('click', enqueueNextFive);
        const refBtn = el('button', 'btn-ghost', '↻ Refresh Board');
        refBtn.type = 'button';
        refBtn.addEventListener('click', loadGenerationBoard);
        btnWrap.appendChild(next5Btn);
        btnWrap.appendChild(refBtn);
        head.appendChild(btnWrap);
        boardCard.appendChild(head);
        const msg = el('div', 'feedback-msg');
        msg.id = 'enqueue-next-5-msg';
        boardCard.appendChild(msg);
        const boardList = el('div');
        boardList.id = 'admin-gen-board-list';
        boardList.style.cssText = 'display:flex;flex-direction:column;gap:0.45rem;margin-top:0.65rem;';
        boardCard.appendChild(boardList);

        // Review Inbox card
        const inboxCard = el('div', 'admin-card-section');
        inboxCard.id = 'admin-review-inbox-card';
        const iHead = el('div', 'card-header-bar');
        iHead.appendChild(el('h3', '', '📥 Review Inbox (Drafts & Written Answers)'));
        const iBtns = el('div');
        iBtns.style.cssText = 'display:flex;gap:0.5rem;flex-wrap:wrap;';
        const safeBtn = el('button', 'btn-primary', '✅ Approve all safe items');
        safeBtn.id = 'btn-approve-all-safe';
        safeBtn.type = 'button';
        safeBtn.addEventListener('click', approveAllSafe);
        const iRef = el('button', 'btn-ghost', '↻ Refresh');
        iRef.type = 'button';
        iRef.addEventListener('click', loadReviewInbox);
        iBtns.appendChild(safeBtn);
        iBtns.appendChild(iRef);
        iHead.appendChild(iBtns);
        inboxCard.appendChild(iHead);
        const iList = el('div');
        iList.id = 'admin-review-inbox-list';
        iList.style.cssText = 'display:flex;flex-direction:column;gap:0.55rem;';
        inboxCard.appendChild(iList);

        qbPanel.insertBefore(inboxCard, qbPanel.firstChild);
        qbPanel.insertBefore(boardCard, qbPanel.firstChild);

        // Keyboard j/k navigation inside Review Inbox
        document.addEventListener('keydown', (e) => {
            const tag = (e.target && e.target.tagName) ? e.target.tagName.toLowerCase() : '';
            if (tag === 'input' || tag === 'textarea' || tag === 'select' || !inboxItems.length) return;
            if (!qbPanel.classList.contains('active')) return;
            if (e.key === 'j') { selectedIdx = (selectedIdx + 1) % inboxItems.length; renderInboxList(); }
            if (e.key === 'k') { selectedIdx = (selectedIdx - 1 + inboxItems.length) % inboxItems.length; renderInboxList(); }
        });

        window.addEventListener('admin:tab-changed', (e) => {
            if (e.detail && e.detail.tabId === 'question-bank') {
                loadGenerationBoard();
                loadReviewInbox();
            }
        });
        loadGenerationBoard();
        loadReviewInbox();
    }

    window.AdminQuizQueueAndInbox = { refreshBoard: loadGenerationBoard, refreshInbox: loadReviewInbox };
    document.addEventListener('DOMContentLoaded', init);
})();
