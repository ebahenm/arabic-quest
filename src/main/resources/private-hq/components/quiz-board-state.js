// Group newest-first attempts and keep one refresh timer only while work is active.
export const states = ['Active', 'Review Required', 'Ready', 'Failed'];

export function state(job) {
    if (['RUNNING','QUEUED'].includes(job.status)) return 'Active';
    if (job.status === 'FAILED') return 'Failed';
    return job.stage === 'NEEDS_REVIEW' ? 'Review Required' : 'Ready';
}

export function groupAttempts(rows) {
    const groups = new Map();
    for (const job of rows) {
        const group = groups.get(job.episodeId);
        if (group) group.earlier.push(job);
        else groups.set(job.episodeId, {latest:job, earlier:[]});
    }
    return Array.from(groups.values());
}

export function poller(refresh, clock = window) {
    let timer;
    return (active, visible) => {
        clock.clearTimeout(timer);
        if (active && visible) timer = clock.setTimeout(refresh, 5000);
    };
}
