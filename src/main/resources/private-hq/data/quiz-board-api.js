// Use the authenticated admin session for board queries, cleanup and retries.
const board = '/api/admin/workspace/generation-queue/board';

async function request(path, method = 'GET') {
    const response = await window.AdminApi.apiFetch(path, {method});
    const body = await response.json().catch(() => null);
    if (!response.ok) throw new Error(body?.message || body?.error || 'Request failed. Refresh and try again.');
    return body;
}

export const load = () => request(board);
export const clear = () => request(board + '/clear-finished', 'POST');
export const retry = job => request('/api/admin/episodes/' + job.episodeId
    + '/generation-jobs/' + job.jobId + '/retry', 'POST');
