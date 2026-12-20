// Provide a keyboard-accessible drawer for chapter navigation, bookmarks and index results.
import {search} from '../data/reader-api.js';

const byId = id => document.getElementById(id);
const drawer = byId('drawer');
const titles = {toc: 'فهرس الكتاب', settings: 'إعدادات القراءة', search: 'بحث في الكتاب', notes: 'هوامشي'};

export function setupDrawer(book, navigate, currentChapter) {
  function chapterOf(id) {
    return book.chapters.findLastIndex(chapter => chapter.firstChunk <= id);
  }

  function entry(container, index, position, detail) {
    const row = document.createElement('div');
    row.className = 'entry';
    const button = document.createElement('button');
    button.textContent = (index + 1) + ' · ' + book.chapters[index].title;
    if (detail) {
      const label = document.createElement('small');
      label.textContent = detail;
      button.append(label);
    }
    button.onclick = () => {
      drawer.close();
      navigate(index, position);
    };
    row.append(button);
    container.append(row);
    return button;
  }

  function renderContents() {
    const chapters = byId('chapters');
    chapters.replaceChildren();
    book.chapters.forEach((chapter, index) => {
      const progress = document.createElement('progress');
      progress.value = book.completion[chapter.firstChunk] || 0;
      progress.setAttribute('aria-label', 'تقدّم الفصل');
      const button = entry(chapters, index, null, Math.round(progress.value * 100) + '٪');
      button.setAttribute('aria-current', String(index === currentChapter()));
      button.append(progress);
    });
    const marks = byId('marks');
    marks.textContent = book.bookmarks.length ? '' : 'لا توجد علامات بعد';
    for (const mark of book.bookmarks) {
      entry(marks, chapterOf(mark.chunkId), mark, 'المقطع ' + mark.chunkId + ' · ' +
        Math.round(mark.pageFraction * 100) + '٪');
    }
  }

  function open(panel) {
    if (panel === 'toc') renderContents();
    byId('panelTitle').textContent = titles[panel];
    for (const section of drawer.querySelectorAll('section')) section.hidden = section.id !== panel;
    drawer.showModal();
    drawer.scrollTop = 0;
    if (panel === 'search') byId('query').focus();
  }

  let requestId = 0;
  byId('search').querySelector('form').onsubmit = async event => {
    event.preventDefault();
    const id = ++requestId;
    const results = byId('results');
    results.textContent = 'جارٍ البحث…';
    try {
      const hits = await search(byId('query').value.trim());
      if (id !== requestId) return;
      results.textContent = hits.length ? 'المقاطع المطابقة · ' + hits.length : 'لا توجد نتائج';
      for (const chunkId of hits) {
        entry(results, chapterOf(chunkId), {chunkId, pageFraction: 0}, 'المقطع ' + chunkId);
      }
    } catch {
      if (id === requestId) results.textContent = 'يتطلب البحث اتصالًا بالإنترنت. · Search requires a connection.';
    }
  };

  for (const button of document.querySelectorAll('[data-panel]')) {
    button.onclick = () => open(button.dataset.panel);
  }
  byId('close').onclick = () => drawer.close();
  drawer.onclick = event => {
    if (event.clientX < drawer.getBoundingClientRect().left) drawer.close();
  };
  return open;
}
