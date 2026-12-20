// Load catalog metadata and the existing journey without requesting chapter text.
import * as store from './offline-store.js';
import {syncAll} from './reader-sync.js';
import {localShelf} from './download.js';

async function get(path) {
  const response = await fetch(path, {
    credentials: 'same-origin', cache: 'no-store', headers: {'X-Requested-With': 'XMLHttpRequest'}
  });
  if (response.status === 401) throw new Error('سجّل الدخول عبر بوابة الطالب لفتح المكتبة.');
  if (!response.ok) throw new Error('تعذّر تحميل المكتبة.');
  return response.json();
}

export async function shelf() {
  const result = await store.network('/api/library/books');
  if (!result) {
    await store.restore();
    return localShelf();
  }
  await store.connect(result.readerId);
  if (await syncAll()) return await store.network('/api/library/books') || result;
  return result;
}
export const journey = () => get('/api/student/journey');
