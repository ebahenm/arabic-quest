// Manage private margin notes and resolve their quotes only in the chapter currently loaded.
import {capture, clearInk, paint} from './quote-anchors.js';
import {addHighlight, editHighlight, removeHighlight} from '../data/reader-api.js';

const byId = id => document.getElementById(id);
const pages = byId('pages');
const editor = byId('noteEditor');
const status = byId('noteStatus');
const list = byId('noteList');
const annotate = byId('annotate');
const drawer = byId('drawer');
const detached = 'ملاحظة منفصلة · لم نتمكّن من تحديد موضع النص';

export function setupNotes(book, open, navigate) {
  const matches = new Map();
  const missing = new Set();
  let editing, busy = false, selection;
  const launch = document.querySelector('[data-panel=notes]');
  launch.hidden = false;

  function chapterIndex(item) {
    return book.chapters.findIndex(chapter => item.chunkId >= chapter.firstChunk &&
      item.chunkId < chapter.firstChunk + chapter.chunkCount);
  }

  function repaint() {
    clearInk();
    matches.clear();
    for (const section of pages.children) {
      const items = book.highlights.filter(item => item.chunkId === Number(section.dataset.chunk));
      paint(section, items, matches);
      for (const item of items) {
        if (matches.has(item.id)) missing.delete(item.id);
        else missing.add(item.id);
      }
    }
  }

  function startEdit(item) {
    if (busy) return;
    editing = item;
    byId('quote').textContent = item.normalizedQuote;
    byId('noteText').value = item.note || '';
    editor.elements.ink.value = item.color || 'GOLD';
    byId('removeNote').hidden = !item.id;
    status.textContent = missing.has(item.id) ? detached : '';
    list.hidden = true;
    editor.hidden = false;
    open('notes');
  }

  function row(item) {
    const article = document.createElement('article');
    const index = chapterIndex(item);
    const lost = missing.has(item.id) || index < 0;
    const label = document.createElement('small');
    label.textContent = lost ? detached : book.chapters[index].title;
    label.classList.toggle('detached', lost);
    const quote = document.createElement('blockquote');
    quote.textContent = item.normalizedQuote;
    quote.dataset.ink = item.color;
    const note = document.createElement('p');
    note.dir = 'auto';
    note.textContent = item.note || '';
    article.append(label, quote, note);
    if (!lost) {
      const go = document.createElement('button');
      go.textContent = 'عرض الموضع';
      go.onclick = () => {
        drawer.close();
        navigate(index, {chunkId: item.chunkId, pageFraction: 0, highlight: item.id});
      };
      article.append(go);
    }
    const edit = document.createElement('button');
    edit.textContent = 'تعديل';
    edit.onclick = () => startEdit(item);
    article.append(edit);
    return article;
  }

  function showList(message = '') {
    if (busy) return;
    editor.hidden = true;
    list.hidden = false;
    list.replaceChildren(...book.highlights.map(row));
    status.textContent = message || (book.highlights.length ? '' : 'حدّد نصًا في الصفحة لتظليله وكتابة ملاحظة خاصة.');
    open('notes');
  }

  async function save(remove) {
    if (busy || (remove && !confirm('هل تريد حذف التظليل والملاحظة؟'))) return;
    busy = true;
    const edit = {color: editor.elements.ink.value, note: byId('noteText').value.trim()};
    status.textContent = 'جارٍ الحفظ…';
    editor.inert = true;
    try {
      if (remove) book.highlights = await removeHighlight(editing.id);
      else if (editing.id) book.highlights = await editHighlight(editing.id, edit);
      else book.highlights = await addHighlight({...editing, ...edit});
      repaint();
      drawer.close();
    } catch {
      status.textContent = 'تعذّر الحفظ. حاول مرة أخرى.';
    } finally {
      editor.inert = false;
      busy = false;
    }
  }

  document.addEventListener('selectionchange', () => {
    const selected = window.getSelection();
    selection = !drawer.open && selected.rangeCount && !selected.isCollapsed &&
      pages.contains(selected.anchorNode) && pages.contains(selected.focusNode)
      ? selected.getRangeAt(0).cloneRange() : null;
    annotate.hidden = !selection;
  });
  annotate.onpointerdown = event => event.preventDefault();
  annotate.onclick = () => {
    if (!selection) return;
    try { startEdit(capture(selection)); }
    catch (error) { showList(error.message); }
    window.getSelection().removeAllRanges();
    annotate.hidden = true;
  };
  pages.addEventListener('click', event => {
    const mark = event.target.closest('mark[data-note-id]');
    if (!mark || !window.getSelection().isCollapsed) return;
    const item = book.highlights.find(note => note.id === Number(mark.dataset.noteId));
    if (item) startEdit(item);
  });
  launch.onclick = () => showList();
  drawer.addEventListener('cancel', event => {
    if (busy) event.preventDefault();
  });
  byId('discard').onclick = () => showList();
  byId('removeNote').onclick = () => save(true);
  editor.onsubmit = event => {
    event.preventDefault();
    save(false);
  };
  return {repaint, find: id => matches.get(id), detached: () => showList(detached)};
}
