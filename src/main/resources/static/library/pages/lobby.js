// Coordinate the reading desk, catalog filters and the reader's preferred shelf view.
import {shelf, journey} from '../data/shelf-api.js';
import {category, cover, rosette} from '../components/cover.js';
import {emptyShelf, groupBooks, licenses, readerUrl, renderShelves} from '../components/bookshelf.js';
import {normalize} from '../components/quote-anchors.js';

const byId = id => document.getElementById(id);
const filters = byId('filters');
const notice = byId('notice');
let spine = false;
let books = [];
try { spine = localStorage.getItem('library.spines') === 'true'; } catch { /* Device storage is optional. */ }

function readingDesk(data) {
  const resume = books.find(item => item.id === data.resumeId);
  const book = resume || books[0];
  const preview = byId('preview');
  const link = byId('read');
  const ring = byId('completion');
  byId('desk').hidden = false;
  link.hidden = !book;
  ring.hidden = !resume;
  if (!book) {
    preview.replaceChildren(rosette());
    byId('eyebrow').textContent = 'مكتبة تراثُنا';
    byId('heroTitle').textContent = 'بيت الحكمة';
    byId('author').textContent = data.signedIn ? 'اقرأ واحفظ موضعك ودوّن هوامشك الخاصة.' : 'مكتبة عربية للقراءة والمطالعة';
    return;
  }
  preview.replaceChildren(cover(book));
  byId('eyebrow').textContent = resume ? 'متابعة القراءة' : 'من رفوف المكتبة';
  byId('heroTitle').textContent = book.title;
  byId('author').textContent = book.author;
  link.href = readerUrl(book);
  link.querySelector('span').textContent = resume ? 'استئناف القراءة' : 'افتح الكتاب';
  if (resume) {
    ring.style.setProperty('--progress', book.percent + '%');
    ring.setAttribute('aria-valuenow', book.percent);
    ring.textContent = book.percent + '٪';
  }
}

async function displayJourney() {
  try {
    const {streakDays, badges} = await journey();
    byId('days').textContent = streakDays;
    byId('tally').textContent = badges.filter(badge => badge.earned).length + ' / ' + badges.length;
    const medals = byId('medals');
    const list = byId('badges');
    medals.replaceChildren();
    list.replaceChildren();
    for (const badge of badges) {
      const medal = rosette();
      medal.classList.toggle('earned', badge.earned);
      const row = document.createElement('li');
      row.lang = 'en';
      row.dir = 'ltr';
      row.textContent = (badge.earned ? '✓ ' : '○ ') + badge.title;
      row.title = badge.description;
      list.append(row);
      medals.append(medal);
    }
    byId('journey').hidden = false;
  } catch {
    // A journey outage should not prevent opening a book.
    byId('journey').hidden = true;
  }
}

function update() {
  if (!books.length) {
    notice.hidden = true;
    byId('count').textContent = '';
    emptyShelf(byId('cabinet'));
    return;
  }
  const terms = normalize(byId('query').value).trim().split(' ');
  const selected = byId('category').value;
  const license = byId('license').value;
  const sort = byId('sort').value;
  const matches = books.filter(book => {
    if (selected && category(book) !== selected) return false;
    if (license && book.licenseType !== license) return false;
    const entry = normalize(book.title + ' ' + book.author);
    return terms.every(term => entry.includes(term));
  });
  if (sort === 'title' || sort === 'author') matches.sort((a, b) => a[sort].localeCompare(b[sort], 'ar'));
  if (sort === 'shortest') matches.sort((a, b) => a.wordCount - b.wordCount);
  if (sort === 'longest') matches.sort((a, b) => b.wordCount - a.wordCount);
  byId('front').setAttribute('aria-pressed', String(!spine));
  byId('spine').setAttribute('aria-pressed', String(spine));
  byId('count').textContent = matches.length + ' من ' + books.length;
  notice.hidden = matches.length > 0;
  notice.querySelector('p').textContent = 'لا توجد كتب مطابقة.';
  byId('reset').hidden = false;
  renderShelves(byId('cabinet'), matches, spine);
}

function setView(value) {
  spine = value;
  try { localStorage.setItem('library.spines', String(value)); } catch { /* Session only. */ }
  update();
}

function option(control, text, value) {
  const item = document.createElement('option');
  item.value = value;
  item.textContent = text;
  byId(control).append(item);
}

async function load() {
  byId('retry').hidden = true;
  try {
    const data = await shelf();
    books = data.books;
    readingDesk(data);
    byId('offlineShelf').hidden = !data.offline;
    if (data.signedIn) displayJourney();
    for (const [name] of groupBooks(books)) option('category', name, name);
    for (const type of new Set(books.map(book => book.licenseType))) {
      option('license', licenses[type], type);
    }
    filters.hidden = !books.length;
    document.querySelector('.modes').hidden = !books.length;
    update();
  } catch (error) {
    notice.hidden = false;
    notice.querySelector('p').textContent = error.message;
    byId('count').textContent = '';
    byId('retry').hidden = false;
  }
}

byId('front').onclick = () => setView(false);
byId('spine').onclick = () => setView(true);
byId('retry').onclick = load;
byId('reset').onclick = () => {
  filters.reset();
  update();
  byId('query').focus();
};
filters.oninput = update;
filters.onsubmit = event => event.preventDefault();
// Revalidate the session and saved position after returning from the reader via Back.
window.addEventListener('pageshow', event => { if (event.persisted) location.reload(); });
load();
