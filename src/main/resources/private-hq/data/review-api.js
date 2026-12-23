// Load one page of written submissions and manage waiting drafts in the admin session.
async function request(path, method = 'GET') {
    const response = await window.AdminApi.apiFetch('/api/admin/' + path, {method});
    const data = await response.json().catch(() => null);
    if (!response.ok) throw new Error(data?.message || 'Could not update the inbox. Try again.');
    return data;
}

export const inbox = page => request('quiz-drafts?page=' + page);
export const approve = id => request('quiz-drafts/approve' + (id ? '?episodeId=' + id : ''), 'POST');
export const read = id => request('open-answers/' + id + '/mark-read', 'POST');
