// Show download size, pending changes and offline availability inside reader settings.
import {usage, downloadBook, forget} from '../data/download.js';

export function offlineControls(id, book) {
  const panel = document.getElementById('offline');
  const toggle = document.getElementById('download');
  const info = document.getElementById('storage');
  const sync = document.getElementById('connection');
  const total = book.chapters.reduce((sum,c) => sum + c.chunkCount, 0);
  let busy = false;
  panel.hidden = !book.signedIn;
  if (!book.signedIn) return;

  function connection({detail} = {}) {
    if (detail === 'error') sync.textContent = 'تعذّرت المزامنة · Sync failed';
    else if (!navigator.onLine || detail === 'pending') sync.textContent = 'دون اتصال · Offline';
    else sync.textContent = '';
  }

  async function refresh() {
    if (busy) return;
    try {
      const {saved, count, bytes} = await usage(id,total);
      toggle.checked = saved;
      toggle.disabled = false;
      info.textContent = count + ' / ' + total + ' مقطع · ' + (bytes / 1048576).toFixed(2) + ' MiB';
    } catch {
      toggle.disabled = true;
      info.textContent = 'التخزين المحلي غير متاح · Storage unavailable';
    }
  }
  toggle.onchange = async () => {
    busy = toggle.disabled = true;
    let failed = false;
    try {
      if (toggle.checked) await downloadBook(id, book, n => { info.textContent = n + ' / ' + total; });
      else await forget(id);
    } catch { failed = true; }
    busy = false;
    await refresh();
    if (failed) info.textContent += ' · تعذّر الإكمال. تحقّق من الاتصال والمساحة.';
  };
  document.querySelector('[data-panel=settings]').addEventListener('click', refresh);
  window.addEventListener('library-sync', connection);
  window.addEventListener('library-refreshed', () => connection({detail:'saved'}));
  window.addEventListener('offline', connection);
  window.addEventListener('online', () => connection());
  connection();
}
