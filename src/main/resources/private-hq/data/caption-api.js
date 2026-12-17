// Send caption requests with the same cookie and request headers as the admin portal.
window.CaptionApi = {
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
