// Render the latest quiz attempt per episode and pause live updates off the Question Bank tab.
import * as api from '../data/quiz-board-api.js';
import {states, state, groupAttempts, poller} from '../components/quiz-board-state.js';
import {styles} from '../components/quiz-board-style.js';

function el(tag, text = '', cls = '') {
    const node = document.createElement(tag);
    node.textContent = text;
    node.className = cls;
    return node;
}

function button(label, action) {
    const node = el('button', label);
    node.type = 'button';
    node.onclick = action;
    return node;
}

async function review(job) {
    const get = id => document.getElementById(id);
    const course = get('qbank-course-filter');
    const episode = get('ai-episode-select');
    get('qbank-filter-status').value = 'DRAFT';
    get('qbank-filter-type').value = 'ALL';
    get('qbank-filter-reported').checked = false;
    if (course && job.courseId) {
        course.value = job.courseId;
        await window.QuizBankCourseFilter.applyCourseFilter(job.courseId, job.episodeId);
    } else {
        episode.value = job.episodeId;
        episode.dispatchEvent(new Event('change'));
    }
    if (episode.value !== String(job.episodeId)) throw new Error('Episode unavailable. Refresh the course list.');
    get('qbank-summary-bar').scrollIntoView({block:'center'});
}

function progress(job) {
    const pct = Math.min(100, Math.max(0, Number(job.progress) || 0));
    const row = el('div', '', 'qb-progress');
    const track = el('div', '', 'qb-track');
    const bar = el('i');
    bar.style.width = pct + '%';
    track.append(bar);
    track.setAttribute('role', 'progressbar');
    track.setAttribute('aria-valuenow', String(pct));
    track.setAttribute('aria-label', 'Episode ' + job.episodeNumber);
    row.append(track, el('span', pct + '% · ' + (job.stageLabel || 'Generating…')));
    if (job.stalled) row.append(el('strong', 'No progress for 5+ minutes'));
    return row;
}

export function mountBoard(list) {
    const schedule = poller(refresh);
    const visible = () => !document.hidden && list.getClientRects().length > 0;
    let groups = [], filter = 'All', active = false, loading = false, again = false;
    const opened = new Set();
    const filters = el('div', '', 'qb-filter');
    const tools = el('div', '', 'qb-tools');
    const updated = el('span');
    const notice = el('span');
    notice.setAttribute('role','status');
    const clear = button('Clear Finished', () => {
        if (confirm('Hide all finished quiz jobs? Active jobs, questions and drafts will stay.')) {
            run(clear, api.clear);
        }
    });
    const rows = el('div');
    rows.style.cssText = 'display:grid;gap:.65rem;grid-template-columns:minmax(0,1fr)';
    tools.append(updated, notice, clear);
    list.replaceChildren(el('style', styles), filters, tools, rows);

    async function run(control, action) {
        control.disabled = true;
        notice.textContent = '';
        try {
            await action();
            await refresh();
        } catch (error) {
            notice.textContent = error.message;
        } finally {
            control.disabled = false;
        }
    }

    function details(key, label) {
        const box = el('details');
        box.open = opened.has(key);
        box.append(el('summary', label));
        box.ontoggle = () => box.open ? opened.add(key) : opened.delete(key);
        return box;
    }

    function attempt(job, canRetry) {
        const card = el('article', '', 'qb-attempt');
        const row = el('div', '', 'qb-row');
        const status = state(job);
        const badge = el('small', status);
        badge.dataset.state = status;
        const actions = el('div', '', 'qb-actions');
        actions.append(button('Review Drafts', event => run(event.currentTarget, () => review(job))));
        if (status === 'Failed' && canRetry) {
            actions.append(button('Retry', event => run(event.currentTarget, () => api.retry(job))));
        }
        row.append(el('strong', 'Ep ' + job.episodeNumber), el('bdi', job.episodeTitle), badge, actions);
        card.append(row);
        if (status === 'Active') card.append(progress(job));
        if (status === 'Review Required' && job.readinessLabel) card.append(el('small', job.readinessLabel));
        if (status === 'Failed') {
            const message = job.errorMessage || job.stageLabel || 'Generation failed';
            const short = message.split('\n')[0].split(' model=')[0];
            card.append(el('div', short.length > 110 ? short.slice(0,107) + '…' : short, 'qb-error'));
            const error = details('error-' + job.jobId, 'Details');
            error.append(el('p', message));
            card.append(error);
        }
        return card;
    }

    function render() {
        filters.replaceChildren();
        rows.replaceChildren();
        for (const label of ['All', ...states]) {
            const count = groups.filter(g => label === 'All' || state(g.latest) === label).length;
            const pill = button(label, () => { filter = label; render(); });
            pill.append(el('b', count));
            pill.setAttribute('aria-pressed', String(filter === label));
            filters.append(pill);
        }
        for (const {latest, earlier} of groups) {
            if (filter !== 'All' && state(latest) !== filter) continue;
            const card = attempt(latest, true);
            if (earlier.length) {
                const history = details('history-' + latest.episodeId,
                    'Show ' + earlier.length + ' earlier attempt' + (earlier.length === 1 ? '' : 's'));
                for (const job of earlier) history.append(attempt(job, state(latest) !== 'Active'));
                card.append(history);
            }
            rows.append(card);
        }
        if (!rows.childElementCount) rows.append(el('p', 'No jobs in this view.'));
    }

    async function refresh() {
        if (!visible()) return;
        if (loading) { again = true; return; }
        loading = true;
        schedule(false, false);
        try {
            const jobs = await api.load();
            active = jobs.some(job => state(job) === 'Active');
            groups = groupAttempts(jobs);
            updated.textContent = (active ? '● Live updating · ' : '') + 'Updated ' + new Date().toLocaleTimeString();
            render();
        } catch {
            updated.textContent = 'Refresh failed. Try again.';
        } finally {
            loading = false;
            if (again) { again = false; refresh(); }
            else schedule(active, visible());
        }
    }

    document.addEventListener('visibilitychange', () => {
        if (document.hidden) schedule(false, false);
        else if (active) refresh();
    });
    return {refresh};
}
