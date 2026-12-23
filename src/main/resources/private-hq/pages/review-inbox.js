// Separate ten-at-a-time written answers from episode-level draft approvals.
import * as api from '../data/review-api.js';
import {node, button, enhance, styles} from '../components/compact-bank.js';

if (typeof window !== 'undefined') {
    window.enhanceQuestionBankCards = enhance;
    document.head.append(node('style', styles));
}

export function mountInbox(host) {
    let draftTab = false, page = 0, data, busy = false;
    const tabs = node('div', '', 'review-tabs');
    const list = node('div');
    const message = node('small');
    message.setAttribute('role', 'status');
    const written = button('', () => { draftTab = false; render(); });
    const drafts = button('', () => { draftTab = true; render(); });
    const all = button('', () => approve(), 'btn-primary');
    tabs.append(written, drafts, all);
    host.replaceChildren(tabs, message, list);

    function render() {
        if (!data) return;
        written.textContent = 'Written Answers (' + data.unread + ')';
        drafts.textContent = 'Quiz Drafts (' + data.waiting + ')';
        written.setAttribute('aria-pressed', String(!draftTab));
        drafts.setAttribute('aria-pressed', String(draftTab));
        all.textContent = 'Approve all waiting drafts (' + data.waiting + ')';
        all.hidden = !data.waiting;
        list.replaceChildren();
        if (draftTab) {
            for (const group of data.drafts) {
                const row = node('div', '', 'review-line');
                row.append(node('small', 'Ep ' + group.number), node('bdi', group.title),
                    node('strong', String(group.count)), button('Approve Episode', () => approve(group.id)));
                list.append(row);
            }
            if (!data.waiting) list.append(node('small', 'No waiting drafts.'));
            return;
        }
        if (!data.unread) list.append(node('small', 'No unread written answers.'));
        for (const answer of data.answers) {
            const row = node('div', '', 'review-line');
            const text = node('p', answer.answer);
            text.dir = 'auto';
            row.append(node('strong', answer.student), node('bdi', answer.episode),
                button('Mark Read', () => run(async () => {
                    await api.read(answer.id);
                    await load(0);
                })), text);
            list.append(row);
        }
        if (data.answers.length < data.unread) {
            list.append(button('Load more', () => run(() => load(page + 1))));
        }
    }

    async function run(action) {
        if (busy) return;
        busy = true;
        host.setAttribute('aria-busy', 'true');
        host.querySelectorAll('button').forEach(b => b.disabled = true);
        message.textContent = 'Updating…';
        try {
            message.textContent = await action() || '';
        } catch (error) {
            message.textContent = error.message;
        } finally {
            busy = false;
            host.removeAttribute('aria-busy');
            host.querySelectorAll('button').forEach(b => b.disabled = false);
        }
    }

    async function load(next) {
        const batch = await api.inbox(next);
        if (next) batch.answers = data.answers.concat(batch.answers);
        page = next;
        data = batch;
        render();
    }

    function approve(id) {
        return run(async () => {
            const result = await api.approve(id);
            await load(0);
            await window.loadEpisodeQuestionBank?.();
            window.AdminQuizQueueAndInbox?.refreshBoard();
            return result.approved + ' approved · ' + result.remaining + ' waiting'
                + (result.skipped ? ' · ' + result.skipped + ' need editing' : '');
        });
    }

    return {refresh: () => run(() => load(0))};
}
