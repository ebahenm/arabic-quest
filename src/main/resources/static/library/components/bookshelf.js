// Assemble shelves in category order and link each binding to the authorized reader.
import {category, cover, order, rosette} from './cover.js';

export const licenses = {
  PUBLIC_DOMAIN: 'ملك عام', OPEN_ELECTRONIC_LICENSE: 'ترخيص إلكتروني مفتوح',
  WRITTEN_PERMISSION: 'إذن خطّي', PRIVATE_PERSONAL_ONLY: 'خاص'
};

export function readerUrl(book) {
  return './reader.html?book=' + encodeURIComponent(book.id);
}

export function groupBooks(books) {
  const groups = new Map();
  for (const book of books) {
    const name = category(book);
    if (!groups.has(name)) groups.set(name, []);
    groups.get(name).push(book);
  }
  return [...groups].sort(([a], [b]) => order(a) - order(b) || a.localeCompare(b, 'ar'));
}

function volume(book, spine) {
  const link = document.createElement('a');
  link.href = readerUrl(book);
  link.title = [book.title, book.author, licenses[book.licenseType]].join(' · ');
  if (book.started) link.title += ' · ' + book.percent + '٪';
  link.setAttribute('aria-label', link.title);
  link.append(cover(book, spine));
  if (book.started) {
    const ribbon = document.createElement('span');
    ribbon.className = 'ribbon';
    ribbon.textContent = book.percent === 100 ? '✓' : book.percent + '٪';
    link.append(ribbon);
  }
  return link;
}

export function renderShelves(cabinet, books, spine) {
  const content = document.createDocumentFragment();
  for (const [name, volumes] of groupBooks(books)) {
    const shelf = document.createElement('section');
    const plaque = document.createElement('h3');
    plaque.textContent = name;
    const row = document.createElement('div');
    row.className = spine ? 'row spines' : 'row';
    for (const book of volumes) row.append(volume(book, spine));
    shelf.append(plaque, row);
    content.append(shelf);
  }
  cabinet.replaceChildren(content);
  cabinet.hidden = books.length === 0;
}

export function emptyShelf(cabinet) {
  const shelf = document.createElement('section');
  const plaque = document.createElement('h3');
  plaque.textContent = 'مكتبة تراثُنا';
  const row = document.createElement('div');
  row.className = 'row emptyShelf';
  const message = document.createElement('p');
  message.textContent = 'ستظهر الكتب على هذا الرف عند إتاحتها للقراءة.';
  row.append(rosette(), message, rosette());
  shelf.append(plaque, row);
  cabinet.replaceChildren(shelf);
  cabinet.hidden = false;
}
