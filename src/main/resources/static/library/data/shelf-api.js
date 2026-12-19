// Load catalog metadata and the existing journey without requesting chapter text.
async function get(path) {
  const response = await fetch(path, {
    credentials: 'same-origin', cache: 'no-store', headers: {'X-Requested-With': 'XMLHttpRequest'}
  });
  if (response.status === 401) throw new Error('سجّل الدخول عبر بوابة الطالب لفتح المكتبة.');
  if (!response.ok) throw new Error('تعذّر تحميل المكتبة.');
  return response.json();
}

export const shelf = () => get('/api/library/books');
export const journey = () => get('/api/student/journey');
