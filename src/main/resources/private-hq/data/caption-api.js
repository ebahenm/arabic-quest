// Send caption requests with the same cookie and request headers as the admin portal.
window.CaptionApi = {
    async jobs(showError) {
        const res = await window.CaptionApi.send('/api/admin/captions/jobs', {}, showError);
        return window.CaptionApi.readResult(res, showError);
    },
    async clear(courseId, episodeId, showError) {
        const scope = episodeId ? '/' + episodeId : '?courseId=' + encodeURIComponent(courseId);
        const res = await window.CaptionApi.send('/api/admin/captions' + scope, { method: 'DELETE' }, showError);
        if (!res) return null;
        if (!res.ok) {
            showError('Could not clear English captions (HTTP ' + res.status + ')', true);
            return null;
        }
        return res.json();
    },
    async queue(courseId, limit, showError) {
        const res = await window.CaptionApi.send('/api/admin/captions/courses/' + courseId + '/translate-next', {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ limit })
        }, showError);
        return window.CaptionApi.readResult(res, showError);
    },
    async readResult(res, showError) {
        if (!res) return null;
        const body = await res.json().catch(() => null);
        if (res.ok && body) return body;
        showError(body?.error || body?.message || 'Request failed (HTTP ' + res.status + ')', true);
        return null;
    },
    async upload({ files, courseId, arabic }, confirmSave, showError) {
        const path = arabic ? '/api/admin/transcripts/upload-multipart' : '/api/admin/captions/upload-multipart';
        const body = new FormData();
        files.forEach(file => body.append('files', file));
        if (courseId) body.append('playlistId', courseId);
        body.append('confirmSave', String(confirmSave));
        const res = await window.CaptionApi.send(path, { method: 'POST', body }, showError);
        return window.CaptionApi.readResult(res, showError);
    },
    async send(url, options, showError) {
        try {
            const response = await window.AdminApi.apiFetch(url, options);
            if (response.status !== 401) return response;
            showError('Your session expired. Please sign in again and retry.', true);
        } catch (_) {
            showError('Could not reach the server. Check your connection and retry.', true);
        }
        return null;
    }
};
