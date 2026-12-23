// Mount the generation queue and the written-answer and quiz-draft tabs.
(function () {
    'use strict';

    const inboxModule = import(new URL('./review-inbox.js', document.currentScript.src).href);
    let inbox;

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

    const boardUrl = new URL('./quiz-board.js', document.currentScript.src);
    let board;
    async function loadGenerationBoard() {
        const list = document.getElementById('admin-gen-board-list');
        if (!list) return;
        try {
            const module = await import(boardUrl.href);
            board ??= module.mountBoard(list);
            await board.refresh();
        } catch {
            list.textContent = 'Unable to load the quiz board. Refresh to try again.';
        }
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
        const host = document.getElementById('admin-review-inbox-list');
        if (!host) return;
        try {
            const module = await inboxModule;
            inbox ??= module.mountInbox(host);
            await inbox.refresh();
        } catch {
            host.textContent = 'Could not load the review inbox. Refresh to try again.';
        }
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
        iHead.appendChild(el('h3', '', 'Review Inbox'));
        const iBtns = el('div');
        iBtns.style.cssText = 'display:flex;gap:0.5rem;flex-wrap:wrap;';
        const iRef = el('button', 'btn-ghost', '↻ Refresh');
        iRef.type = 'button';
        iRef.addEventListener('click', loadReviewInbox);
        iBtns.appendChild(iRef);
        iHead.appendChild(iBtns);
        inboxCard.appendChild(iHead);
        const iList = el('div');
        iList.id = 'admin-review-inbox-list';
        iList.style.cssText = 'display:flex;flex-direction:column;gap:0.55rem;';
        inboxCard.appendChild(iList);

        qbPanel.insertBefore(inboxCard, qbPanel.firstChild);
        qbPanel.insertBefore(boardCard, qbPanel.firstChild);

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
