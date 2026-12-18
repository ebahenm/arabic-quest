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

export async function refresh(loadEpisodeStatus, showError, polling = false) {
    clearTimeout(timer);
    const current = ++version;
    const list = document.getElementById('captions-jobs-list');
    if (!list) return;
    const jobs = await window.CaptionApi.jobs(showError);
    if (current !== version || !jobs) return;
    list.textContent = jobs.length ? '' : 'No caption translation jobs yet.';
    for (const job of jobs) list.appendChild(renderJob(job));

    // Also refresh the episode rows on the final tick, after the last job saved its captions.
    if (polling) await loadEpisodeStatus();
    if (current === version && jobs.some(job => job.status === 'RUNNING' || job.status === 'QUEUED')) {
        timer = setTimeout(() => refresh(loadEpisodeStatus, showError, true), 5000);
    }
}
