// Keep static assets separate from account-scoped IndexedDB snapshots, pending edits and chapter text.
const assets = [
  'index.html','reader.html','reader.css','pages/reader.js','pages/lobby.js','pages/lobby.css',
  'data/reader-api.js','data/shelf-api.js','data/offline-store.js','data/reader-sync.js','data/download.js',
  'components/offline.js','components/book.js','components/book.css','components/notes.js','components/notes.css',
  'components/bookshelf.js','components/bookshelf.css','components/cover.js','components/cover.css',
  'components/quote-anchors.js','components/pagination.js','components/settings.js','components/drawer.js',
  'fonts/amiri.woff2','fonts/scheherazade-new.woff2'
].map(file => '/library/' + file).concat('/fonts/cairo-arabic.woff2','/fonts/amiri-arabic-700.woff2');

let dbPromise;
export let owner;
export let shellReady;
const access = 'library-access';
const marker = '/library/.reader';

async function warm() {
  await navigator.serviceWorker.register('/sw.js');
  await navigator.serviceWorker.ready;
  const cache = await caches.open('library-shell-v1');
  if (!await cache.match(assets[0])) await cache.addAll(assets);
  return true;
}

if ('serviceWorker' in navigator) {
  navigator.serviceWorker.addEventListener('message', event => {
    if (event.data === 'library-lock') {
      owner = null;
      document.body.textContent = 'تغيّر الحساب. افتح المكتبة من جديد. · Account changed. Reopen the library.';
    }
  });
}

function database() {
  dbPromise ??= new Promise((resolve, reject) => {
    const open = indexedDB.open('wisdom-library', 1);
    open.onupgradeneeded = () => {
      for (const name of ['books','chunks','catalog']) open.result.createObjectStore(name);
    };
    open.onsuccess = () => resolve(open.result);
    open.onerror = () => reject(open.error);
  });
  return dbPromise;
}

async function transaction(name, mode, action) {
  const db = await database();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(name, mode);
    tx.onabort = () => reject(tx.error);
    const request = action(tx.objectStore(name));
    tx.oncomplete = () => resolve(request.result);
  });
}

export const read = (store, key) => transaction(store, 'readonly', table => table.get(key));
export const write = (store, key, value) => transaction(store, 'readwrite', table => table.put(value, key));
export const remove = (store, key) => transaction(store, 'readwrite', table => table.delete(key));
export const keys = (store, range) => transaction(store, 'readonly', table => table.getAllKeys(range));
export const chunkRange = id => IDBKeyRange.bound([owner,id,0], [owner,id,Number.MAX_SAFE_INTEGER]);

export async function active() {
  if (!window.caches) return null;
  const item = await (await caches.open(access)).match(marker);
  return item ? item.json() : null;
}

export async function lock() {
  owner = null;
  if (window.caches) await caches.delete(access);
}

export async function connect(id) {
  if (!id) return lock();
  owner = id;
  try {
    await database();
    const cache = await caches.open(access);
    await cache.put(marker, new Response(JSON.stringify(id)));
    shellReady = warm().catch(() => false);
  } catch {
    shellReady = Promise.resolve(false);
  }
}

export async function restore() {
  owner = await active();
  if (!owner) throw new Error('سجّل الدخول وافتح المكتبة أولًا. · Sign in before reading offline.');
  shellReady = Promise.resolve(true);
}

export async function network(url, options = {}) {
  let response;
  try {
    response = await fetch(url, {cache:'no-store', ...options});
  } catch (error) {
    if (error.name === 'AbortError') throw error;
    return null;
  }
  if (response.status === 401) await lock();
  if ([403,404].includes(response.status)) {
    const id = url.split('/')[4];
    const reader = owner || await active().catch(() => null);
    if (reader && id) {
      // A denial is authoritative. Keep unsent edits isolated, never serve revoked text.
      await remove('chunks', IDBKeyRange.bound([reader,id,0],[reader,id,Number.MAX_SAFE_INTEGER])).catch(() => {});
      await remove('catalog', [reader,id]).catch(() => {});
    }
    await lock();
  }
  if (!response.ok) {
    const failure = new Error(response.status === 401 ? 'سجّل الدخول مجددًا.' : 'تعذّر الوصول إلى الكتاب.');
    failure.status = response.status;
    throw failure;
  }
  return response.json();
}
