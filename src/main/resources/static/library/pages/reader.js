// Coordinate chapter loading, RTL navigation, reader shortcuts and account state.
import * as api from '../data/reader-api.js';
import * as pages from '../components/pagination.js';
import {setupDrawer} from '../components/drawer.js';
import {setupSettings} from '../components/settings.js';
import {setupNotes} from '../components/notes.js';
import {offlineControls} from '../components/offline.js';
import {setupBook, animateTurn} from '../components/book.js';

const byId = id => document.getElementById(id);
const message = byId('message');
const mark = byId('mark');
const slider = byId('page');
const sync = byId('sync');
const prev = byId('prev');
const next = byId('next');
let book, save, anchor, loading, frame, notes;
let chapterIndex = -1;
let updatingMark = false;

function marked() {
  return book.bookmarks.find(item => pages.visible(pages.pageFor(item)));
}

function updateMark() {
  mark.disabled = !book.signedIn || updatingMark || !!loading;
  const active = !!marked();
  mark.setAttribute('aria-pressed', String(active));
  byId('ribbonTab').hidden = !active;
}

function turn(page, persist = true, target = null) {
  pages.show(page);
  const chapter = book.chapters[chapterIndex];
  const remaining = chapter.wordCount * (1 - pages.current / pages.count);
  byId('remaining').textContent = 'متبقٍ نحو ' + Math.ceil(remaining / 180) + ' د في الفصل';
  const first = pages.current + 1;
  const label = pages.spread === 2 && first < pages.count ? first + '–' + (first + 1) : first;
  byId('number').textContent = label + ' / ' + pages.count;
  prev.disabled = pages.current === 0 && chapterIndex === 0;
  next.disabled = pages.visible(pages.count - 1) && chapterIndex === book.chapters.length - 1;
  byId('corner').disabled = next.disabled;
  slider.disabled = pages.count <= pages.spread;
  slider.step = pages.spread;
  slider.max = pages.count - (pages.count - 1) % pages.spread;
  slider.value = pages.current + 1;
  slider.setAttribute('aria-valuetext', byId('number').textContent);
  updateMark();
  if (persist) {
    // Keep the original fraction when restoring a saved place on a different screen.
    anchor = target ? {chunkId: target.chunkId, pageFraction: target.pageFraction} : pages.position();
    const first = chapter.firstChunk;
    const fraction = (anchor.chunkId - first + anchor.pageFraction) / chapter.chunkCount;
    book.completion[first] = Math.max(book.completion[first] || 0, fraction);
    save?.(anchor);
  }
}

function reflow() {
  cancelAnimationFrame(frame);
  frame = requestAnimationFrame(() => {
    if (loading || !anchor) return;
    pages.measure();
    turn(pages.pageFor(anchor), false);
  });
}

function showTarget(position, last) {
  if (position?.highlight) {
    const element = notes.find(position.highlight);
    if (element) return turn(pages.pageOfMark(element));
    notes.detached();
  }
  turn(last ? pages.count - 1 : position ? pages.pageFor(position) : 0, true, position);
}

async function navigate(index, position, last = false, direction = 0) {
  const chapter = book.chapters[index];
  if (!chapter) return;
  if (chapterIndex === index && !loading && message.hidden) {
    showTarget(position, false);
    return;
  }
  loading?.abort();
  const task = new AbortController();
  loading = task;
  message.hidden = false;
  message.textContent = 'جارٍ فتح الفصل…';
  prev.disabled = next.disabled = slider.disabled = mark.disabled = true;
  try {
    const chunks = await api.chapterText(chapter, task.signal);
    if (task.signal.aborted) return;
    pages.render(chapter, chunks);
    notes?.repaint();
    byId('chapterTitle').textContent = chapter.title;
    await document.fonts.ready;
    if (task.signal.aborted) return;
    pages.measure();
    chapterIndex = index;
    message.hidden = true;
    loading = null;
    showTarget(position, last);
    if (direction) animateTurn(direction);
  } catch {
    if (task.signal.aborted) return;
    task.abort();
    loading = null;
    anchor = null;
    message.textContent = navigator.onLine ? 'تعذّر فتح الفصل. اختره مجددًا من الفهرس.' :
      'الفصل غير محفوظ. اختر فصلًا آخر أو أعد الاتصال. · Chapter unavailable offline.';
  }
}

function move(step) {
  if (loading || !anchor) return;
  const page = pages.current + step * pages.spread;
  if (page < 0 || page >= pages.count) navigate(chapterIndex + step, null, step < 0, step);
  else {
    turn(page);
    animateTurn(step);
  }
}

async function toggleMark() {
  if (mark.disabled) return;
  updatingMark = true;
  updateMark();
  const item = marked();
  try {
    book.bookmarks = item ? await api.removeMark(item.id) : await api.addMark(pages.position());
    sync.textContent = item ? 'أُزيلت العلامة' : 'حُفظت العلامة';
  } catch {
    sync.textContent = 'تعذّر تحديث العلامة';
  } finally {
    updatingMark = false;
    if (anchor) updateMark();
  }
}

function bindControls(openContents) {
  prev.onclick = () => move(-1);
  next.onclick = () => move(1);
  slider.oninput = () => turn(Number(slider.value) - 1);
  mark.onclick = toggleMark;
  const focus = byId('focus');
  focus.onclick = () => {
    const active = document.body.classList.toggle('focus');
    focus.setAttribute('aria-pressed', String(active));
    reflow();
  };
  const commands = {
    arrowleft: next, arrowright: prev, b: mark, f: focus
  };
  document.addEventListener('keydown', event => {
    if (byId('drawer').open || event.altKey || event.metaKey || event.ctrlKey || event.shiftKey) return;
    if (event.target === slider && event.key.startsWith('Arrow')) return;
    const key = event.key.toLowerCase();
    if (key === 't') openContents();
    else if (key === 'escape' && document.body.classList.contains('focus')) focus.click();
    else if (Object.hasOwn(commands, key)) {
      event.preventDefault();
      commands[key].click();
    }
  });
}

async function start() {
  mark.disabled = true;
  setupBook();
  setupSettings(reflow, visible => {
    pages.vowels(visible);
    notes?.repaint();
  });
  try {
    book = await api.openBook();
    if (!book.chapters.length) throw new Error('لا توجد فصول لهذا الكتاب.');
    document.title = book.metadata.title + ' · بيت الحكمة';
    byId('bookTitle').textContent = book.metadata.title;
    if (book.signedIn) save = api.progressWriter(sync);
    else sync.textContent = 'سجّل الدخول لحفظ موضعك';
    const open = setupDrawer(book, navigate, () => chapterIndex);
    if (book.signedIn) notes = setupNotes(book, open, navigate);
    offlineControls(api.book, book);
    window.addEventListener('library-refreshed', () => {
      if (loading || !anchor) return;
      notes?.repaint();
      updateMark();
      sync.textContent = 'تمت المزامنة';
    });
    bindControls(() => open('toc'));
    new ResizeObserver(reflow).observe(byId('frame'));
    document.fonts.addEventListener('loadingdone', reflow);
    const index = book.chapters.findLastIndex(chapter => chapter.firstChunk <= book.resume?.chunkId);
    await navigate(Math.max(0, index), book.resume);
  } catch (error) {
    message.textContent = error.message;
  }
}
start();
