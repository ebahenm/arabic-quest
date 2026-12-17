// Reset only the saved position via the existing student endpoint.
window.PlaybackApi = {
    async reset(id) {
        const response = await fetch('/api/student/episodes/' + encodeURIComponent(id) + '/reset-position', {
            method: 'POST', credentials: 'same-origin', headers: apiHeaders()
        });
        if (!response.ok) throw new Error('Position reset failed');
    }
};
