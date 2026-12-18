// Load or replace one student's course choices using the authenticated admin client.
export async function studentCourses(studentId, courseIds) {
    const url = '/api/admin/students/' + encodeURIComponent(studentId) + '/courses';
    const options = courseIds === undefined ? {} : {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ courseIds })
    };
    const response = await window.AdminApi.apiFetch(url, options);
    if (response.status === 401) throw new Error('Sign in again to manage courses.');
    const data = await response.json().catch(() => null);
    if (!response.ok || !Array.isArray(data)) {
        throw new Error(data?.message || data?.error || 'Could not update course access. Please retry.');
    }
    return data;
}
