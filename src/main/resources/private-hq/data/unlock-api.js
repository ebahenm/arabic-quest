// Use the authenticated admin session for the pending queue and review actions.
export async function requests(id, action) {
    const suffix = action ? '/' + id + '/' + action : '';
    const response = await window.AdminApi.apiFetch('/api/admin/unlock-requests' + suffix,
        {method: action ? 'POST' : 'GET'});
    const body = await response.json().catch(() => null);
    if (!response.ok) throw new Error(body?.message || 'Cannot load or review requests. Refresh and try again.');
    return body;
}
