// Send caption requests with the same cookie and request headers as the admin portal.
window.CaptionApi = {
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
    upload(files, courseId, confirmSave, showError) {
        const body = new FormData();
        files.forEach(file => body.append('files', file));
        if (courseId) body.append('playlistId', courseId);
        body.append('confirmSave', String(confirmSave));
        return window.CaptionApi.send('/api/admin/captions/upload-multipart', { method: 'POST', body }, showError);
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
