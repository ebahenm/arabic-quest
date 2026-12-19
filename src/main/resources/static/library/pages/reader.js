// Coordinate chapter loading, RTL navigation, reader shortcuts and account state.
import * as api from '../data/reader-api.js';
import * as pages from '../components/pagination.js';
import {setupDrawer} from '../components/drawer.js';
import {setupSettings} from '../components/settings.js';

const byId = id => document.getElementById(id);
const message = byId('message');
const mark = byId('mark');
const slider = byId('page');
const sync = byId('sync');
const prev = byId('prev');
const next = byId('next');
let book, save, anchor, loading, frame;
let chapterIndex = -1;
let updatingMark = false;

function marked() {
  return book.bookmarks.find(item => pages.pageFor(item) === pages.current);
}

function updateMark() {
  mark.disabled = !book.signedIn || updatingMark || !!loading;
  mark.setAttribute('aria-pressed', String(!!marked()));
}

function turn(page, persist = true, target = null) {
  pages.show(page);
  const chapter = book.chapters[chapterIndex];
  const remaining = chapter.wordCount * (1 - pages.current / pages.count);
  byId('remaining').textContent = 'متبقٍ نحو ' + Math.ceil(remaining / 180) + ' د في الفصل';
  byId('number').textContent = (pages.current + 1) + ' / ' + pages.count;
  prev.disabled = pages.current === 0 && chapterIndex === 0;
  next.disabled = pages.current === pages.count - 1 && chapterIndex === book.chapters.length - 1;
  slider.disabled = pages.count < 2;
  slider.max = pages.count;
  slider.value = pages.current + 1;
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

async function navigate(index, position, last = false) {
  const chapter = book.chapters[index];
  if (!chapter) return;
  if (chapterIndex === index && !loading && message.hidden) {
    turn(position ? pages.pageFor(position) : 0, true, position);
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
    byId('chapterTitle').textContent = chapter.title;
    await document.fonts.ready;
    if (task.signal.aborted) return;
    pages.measure();
    chapterIndex = index;
    message.hidden = true;
    loading = null;
    turn(last ? pages.count - 1 : position ? pages.pageFor(position) : 0, true, position);
  } catch {
    if (task.signal.aborted) return;
    task.abort();
    loading = null;
    anchor = null;
    message.textContent = 'تعذّر فتح الفصل. اختره مجددًا من الفهرس.';
  }
}

function move(step) {
  if (loading || !anchor) return;
  const page = pages.current + step;
  if (page < 0 || page >= pages.count) navigate(chapterIndex + step, null, step < 0);
  else turn(page);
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
    if (byId('drawer').open || event.altKey || event.metaKey || event.ctrlKey) return;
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
  setupSettings(reflow, pages.vowels);
  try {
    book = await api.openBook();
    if (!book.chapters.length) throw new Error('لا توجد فصول لهذا الكتاب.');
    document.title = book.metadata.title + ' · بيت الحكمة';
    byId('bookTitle').textContent = book.metadata.title;
    if (book.signedIn) save = api.progressWriter(sync);
    else sync.textContent = 'سجّل الدخول لحفظ موضعك';
    bindControls(setupDrawer(book, navigate, () => chapterIndex));
    new ResizeObserver(reflow).observe(byId('frame'));
    document.fonts.addEventListener('loadingdone', reflow);
    const index = book.chapters.findLastIndex(chapter => chapter.firstChunk <= book.resume?.chunkId);
    await navigate(Math.max(0, index), book.resume);
  } catch (error) {
    message.textContent = error.message;
  }
}
start();
