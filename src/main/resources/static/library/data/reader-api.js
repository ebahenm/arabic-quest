// Load one chapter at a time and serialize debounced saves for the signed-in reader.
const book = new URLSearchParams(location.search).get('book');
async function request(path, method = 'GET', data, signal) {
  if (!book) throw new Error('اختر كتابًا من المكتبة لبدء القراءة.');
  const headers = {'X-Requested-With': 'XMLHttpRequest'};
  if (data) headers['Content-Type'] = 'application/json';
  const response = await fetch('/api/library/books/' + encodeURIComponent(book) + path, {
    method, headers, signal, body: data ? JSON.stringify(data) : undefined, cache: 'no-store',
    keepalive: path === '/progress'
  });
  if (response.status === 401) throw new Error('سجّل الدخول مجددًا للمتابعة.');
  if (response.status === 403) throw new Error('هذا الكتاب غير متاح لحسابك.');
  if (!response.ok) throw new Error('تعذّر إتمام الطلب. حاول مرة أخرى.');
  const text = await response.text();
  return text ? JSON.parse(text) : null;
}

export const openBook = () => request('');
export const search = query => request('/search?q=' + encodeURIComponent(query));
export const addMark = position => request('/bookmarks', 'PUT', position);
export const removeMark = id => request('/bookmarks/' + id, 'DELETE');
export const addHighlight = selection => request('/highlights', 'POST', selection);
export const editHighlight = (id, edit) => request('/highlights/' + id, 'PUT', edit);
export const removeHighlight = id => request('/highlights/' + id, 'DELETE');

export async function chapterText(chapter, signal) {
  const chunks = [];
  let next = 0;
  async function load() {
    while (next < chapter.chunkCount) {
      const index = next++;
      const chunk = await request('/chunks/' + (chapter.firstChunk + index), 'GET', null, signal);
      chunks[index] = chunk.html;
    }
  }
  await Promise.all(Array.from({length: Math.min(3, chapter.chunkCount)}, load));
  return chunks;
}

export function progressWriter(status) {
  let pending, timer, saving = false;
  async function flush() {
    if (!pending || saving) return;
    const position = pending;
    pending = null;
    saving = true;
    try {
      await request('/progress', 'PUT', position);
      status.textContent = 'حُفظ موضعك';
    } catch {
      status.textContent = 'تعذّر حفظ موضعك';
    } finally {
      saving = false;
      if (pending) flush();
    }
  }
  window.addEventListener('pagehide', flush);
  document.addEventListener('visibilitychange', () => { if (document.hidden) flush(); });
  return position => {
    pending = position;
    status.textContent = 'جارٍ الحفظ…';
    clearTimeout(timer);
    timer = setTimeout(flush, 650);
  };
}
