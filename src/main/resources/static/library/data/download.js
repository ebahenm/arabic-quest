// Cache opened chunks and allow an explicit complete download or eviction without deleting unsent edits.
import * as store from './offline-store.js';

export async function chunk(book, number, signal, download = false) {
  const owner = store.owner;
  const key = [owner,book,number];
  const cached = owner && await store.read('chunks', key).catch(() => null);
  if (cached && (download || !navigator.onLine)) return cached.html;
  const path = '/api/library/books/' + encodeURIComponent(book) + '/chunks/' + number;
  const response = await store.network(path, {signal});
  if (!response) {
    if (cached) return cached.html;
    throw new Error('هذا المقطع غير محفوظ على الجهاز.');
  }
  if (owner && owner === store.owner) {
    const bytes = new Blob([response.html]).size;
    try {
      await store.write('chunks', key, {html:response.html, bytes});
    } catch (error) {
      if (download) throw error;
    }
  }
  return response.html;
}

export async function usage(id, total) {
  const keys = await store.keys('chunks', store.chunkRange(id));
  let bytes = 0;
  for (const key of keys) bytes += (await store.read('chunks',key))?.bytes || 0;
  const pinned = await store.read('catalog', [store.owner,id]);
  return {count:keys.length, bytes, saved:!!pinned && keys.length === total};
}

export async function downloadBook(id, book, progress) {
  const owner = store.owner;
  if (!await store.shellReady || !await store.read('books',[owner,id])) throw new Error('Offline storage unavailable');
  let loaded = 0;
  for (const chapter of book.chapters) {
    for (let index = 0; index < chapter.chunkCount; index++) {
      if (owner !== store.owner) throw new Error('Account changed');
      await chunk(id, chapter.firstChunk + index, undefined, true);
      progress(++loaded);
    }
  }
  await store.write('catalog', [owner,id], true);
}

export async function forget(id) {
  await store.remove('catalog', [store.owner,id]);
  await store.remove('chunks', store.chunkRange(id));
}

export async function localShelf() {
  const books = [];
  const owner = store.owner;
  for (const key of await store.keys('books', IDBKeyRange.bound([owner], [owner,[]]))) {
    const {state} = await store.read('books', key);
    if (!(await store.keys('chunks',store.chunkRange(key[1]))).length) continue;
    const wordCount = state.chapters.reduce((sum,c) => sum + c.wordCount, 0);
    const reached = state.chapters.reduce((sum,c) => sum + c.wordCount * (state.completion[c.firstChunk] || 0), 0);
    books.push({...state.metadata, licenseType:state.licenseType, id:key[1], wordCount,
      started:!!state.resume, percent:Math.floor(100 * reached / wordCount)});
  }
  return {books, signedIn:false, offline:true};
}
