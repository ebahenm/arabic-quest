// Persist edits before delivery and replay them in order under a per-book browser lock.
import * as store from './offline-store.js';

let currentId, live;
let serial = Promise.resolve();
const path = id => '/api/library/books/' + encodeURIComponent(id);
const announce = detail => window.dispatchEvent(new CustomEvent('library-sync', {detail}));

function exclusive(id, task) {
  if (navigator.locks) return navigator.locks.request('library-' + id, task);
  serial = serial.then(task, task);
  return serial;
}

function empty(readerId) {
  return {readerId, positions:[], bookmarks:[], removedBookmarks:[], highlights:[], edits:{}, removedHighlights:[]};
}

function applyLocal(record, type, data, id) {
  const {state} = record;
  const batch = record.pending ??= empty(state.readerId);
  if (type === 'positions') {
    // Preserve the furthest point reached per chapter, plus the exact last page.
    const chapter = state.chapters.findLast(item => item.firstChunk <= data.chunkId);
    const first = chapter.firstChunk;
    const fraction = (data.chunkId - first + data.pageFraction) / chapter.chunkCount;
    if (fraction > (state.completion[first] || 0)) {
      state.completion[first] = fraction;
      (record.furthest ??= {})[first] = data;
    }
    state.resume = data;
    batch.positions = [...Object.values(record.furthest || {}).filter(item => item !== data), data];
    return;
  }
  if (!id) {
    const key = record.nextId = (record.nextId || 0) - 1;
    state[type].push({...data, id:key});
  } else if (data) {
    Object.assign(state.highlights.find(item => item.id === id), data);
    if (id > 0) batch.edits[id] = data;
  } else {
    state[type] = state[type].filter(item => item.id !== id);
    if (id > 0 && type === 'highlights') {
      delete batch.edits[id];
      batch.removedHighlights.push(id);
    } else if (id > 0) batch.removedBookmarks.push(id);
  }
  batch[type] = state[type].filter(item => item.id < 0).map(({id, ...fields}) => fields);
}

async function send(id, pending) {
  return store.network(path(id) + '/sync', {
    method:'PUT', headers:{'Content-Type':'application/json','X-Requested-With':'XMLHttpRequest'},
    body:JSON.stringify(pending), keepalive:pending.positions.length > 0 && !pending.highlights.length
  });
}

async function deliver(id, record) {
  if (!record.pending) return record;
  const owner = record.pending.readerId;
  if (owner !== store.owner || owner !== await store.active()) throw new Error('Account changed');
  const result = await send(id, record.pending);
  if (!result) {
    announce('pending');
    return record;
  }
  const updated = {state:result};
  await store.write('books', [owner,id], updated);
  justSynced.add(id);
  announce('saved');
  return updated;
}

export async function change(type, data, key) {
  return exclusive(currentId, async () => {
    const owner = live.readerId;
    if (!owner || owner !== store.owner) throw new Error('Account changed');
    const identity = [owner,currentId];
    let record = await store.read('books', identity).catch(() => null);
    const active = await store.active().catch(() => null);
    if (active && active !== owner) throw new Error('Account changed');
    const persistent = record && active === owner;
    if (!persistent) record = {state:structuredClone(live)};
    applyLocal(record, type, data, key);
    if (persistent) {
      await store.write('books', identity, record);
      record = await deliver(currentId, record);
    } else {
      const result = await send(currentId, record.pending);
      if (!result) throw new Error('Offline storage unavailable');
      record = {state:result};
    }
    if (type === 'positions') {
      if (!record.pending && live.highlights.concat(live.bookmarks).some(item => item.id < 0)) {
        Object.assign(live, record.state);
        window.dispatchEvent(new Event('library-refreshed'));
      }
      return !!record.pending;
    }
    return record.state[type];
  });
}

export async function syncAll() {
  const owner = store.owner;
  if (!owner || !window.indexedDB) return false;
  let changed = false;
  const ids = await store.keys('books', IDBKeyRange.bound([owner], [owner,[]])).catch(() => []);
  for (const identity of ids) {
    const id = identity[1];
    await exclusive(id, async () => {
      const record = await store.read('books', identity);
      if (!record?.pending) return;
      const updated = await deliver(id, record);
      if (!updated.pending) changed = true;
      if (!updated.pending && currentId === id && live?.readerId === owner) {
        Object.assign(live, updated.state);
        window.dispatchEvent(new Event('library-refreshed'));
      }
    }).catch(() => announce('error'));
  }
  return changed;
}

export async function open(id) {
  currentId = id;
  const remote = await store.network(path(id));
  if (remote) {
    await store.connect(remote.readerId);
    if (!remote.signedIn) return remote;
    await syncAll();
  } else await store.restore();
  const key = [store.owner,id];
  return exclusive(id, async () => {
    const local = await store.read('books', key).catch(() => null);
    if (!remote && !local) throw new Error('افتح الكتاب أولًا أثناء الاتصال بالإنترنت.');
    if (remote && !local?.pending) {
      const state = local?.state;
      // An earlier sync can be newer than the initial GET.
      live = remote;
      if (state && justSynced.has(id)) live = state;
      await store.write('books', key, {state:live}).catch(() => announce('error'));
    } else live = local.state;
    return live;
  });
}

const justSynced = new Set();
window.addEventListener('online', async () => {
  await syncAll();
  if (!currentId && !document.getElementById('offlineShelf')?.hidden) location.reload();
});
window.addEventListener('pageshow', event => {
  if (event.persisted && currentId) location.reload();
});
