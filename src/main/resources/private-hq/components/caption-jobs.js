// Display translation progress and schedule a single refresh while the queue has work.
let timer;
let version = 0;

function renderJob(job) {
    const row = document.createElement('div');
    row.className = 'caption-job';
    row.dataset.status = job.status;
    const percent = Math.max(0, Math.min(100, Number(job.progress) || 0));
    const title = document.createElement('span');
    title.textContent = 'Ep ' + job.episodeNumber + ' · ' + job.episodeTitle;
    const status = document.createElement('strong');
    const label = job.status === 'DONE' ? 'COMPLETED' : job.status;
    const batches = (job.completedBatches || 0) + '/' + (job.totalBatches || 0) + ' batches';
    status.textContent = [label, percent + '%', batches, job.provider].filter(Boolean).join(' · ');
    const bar = document.createElement('progress');
    bar.max = 100;
    bar.value = percent;
    bar.setAttribute('aria-label', title.textContent + ' translation');
    row.append(title, bar, status);
    if (job.status === 'FAILED') {
        const error = document.createElement('p');
        error.textContent = job.sanitizedError || 'Translation failed.';
        row.appendChild(error);
    }
    return row;
}

function renderBoard(list, jobs) {
    const running = jobs.find(job => job.status === 'RUNNING');
    const queued = jobs.filter(job => job.status === 'QUEUED').length;
    const history = jobs.filter(job => ['DONE', 'COMPLETED', 'FAILED'].includes(job.status)).slice(0, 25);

    // Keep the disclosure in place so polling preserves keyboard focus and the open state.
    let details = list.querySelector('details');
    if (!details) {
        const current = document.createElement('div');
        const queue = document.createElement('span');
        queue.setAttribute('role', 'status');
        details = document.createElement('details');
        details.append(document.createElement('summary'), document.createElement('div'));
        list.append(current, queue, details);
    }
    const [current, queue] = list.children;
    current.textContent = '';
    if (running) current.appendChild(renderJob(running));
    queue.textContent = queued + ' queued';
    details.hidden = history.length === 0;
    const label = () => {
        details.firstElementChild.textContent = (details.open ? 'Hide' : 'Show') + ' job history (' + history.length + ')';
    };
    details.ontoggle = label;
    label();
    details.lastElementChild.textContent = '';
    for (const job of history) details.lastElementChild.appendChild(renderJob(job));
    return Boolean(running || queued);
}

export async function refresh(loadEpisodeStatus, showError, polling = false) {
    clearTimeout(timer);
    const current = ++version;
    const list = document.getElementById('captions-jobs-list');
    if (!list) return;
    const jobs = await window.CaptionApi.jobs(showError);
    if (current !== version || !jobs) return;
    const active = renderBoard(list, jobs);

    // Also refresh the episode rows on the final tick, after the last job saved its captions.
    if (polling) await loadEpisodeStatus();
    if (current === version && active) {
        timer = setTimeout(() => refresh(loadEpisodeStatus, showError, true), 5000);
    }
}
