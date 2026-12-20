// Load one chapter at a time and serialize debounced saves for the signed-in reader.
import {open, change} from './reader-sync.js';
import {chunk} from './download.js';
export const book = new URLSearchParams(location.search).get('book');

export const openBook = () => {
  if (!book) throw new Error('اختر كتابًا من المكتبة لبدء القراءة.');
  return open(book);
};
export async function search(query) {
  const response = await fetch('/api/library/books/' + encodeURIComponent(book) +
    '/search?q=' + encodeURIComponent(query), {cache:'no-store'});
  if (!response.ok) throw new Error('Search unavailable');
  return response.json();
}
export const addMark = position => change('bookmarks', position);
export const removeMark = id => change('bookmarks', null, id);
export const addHighlight = selection => change('highlights', selection);
export const editHighlight = (id, edit) => change('highlights', edit, id);
export const removeHighlight = id => change('highlights', null, id);

export async function chapterText(chapter, signal) {
  const chunks = [];
  let next = 0;
  async function load() {
    while (next < chapter.chunkCount) {
      const index = next++;
      chunks[index] = await chunk(book, chapter.firstChunk + index, signal);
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
      const pending = await change('positions', position);
      status.textContent = pending ? 'حُفظ على الجهاز' : 'حُفظ موضعك';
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
