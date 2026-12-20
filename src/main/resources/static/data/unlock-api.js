// Fetch or submit an external watch request for the signed-in student.
export async function unlockRequest(id, method) {
    const response = await fetch('/api/student/episodes/' + id + '/unlock-request', {
        method, headers: apiHeaders(), credentials: 'same-origin'
    });
    const data = await response.json().catch(() => null);
    if (response.status === 403) return null;
    if (!response.ok || !data) throw new Error(response.status === 429
        ? 'Daily request limit reached. Try again after midnight UTC.'
        : data?.message || 'Could not check your request. Please try again.');
    return data;
}
