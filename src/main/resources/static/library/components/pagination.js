// Rebuild allowed text nodes and map RTL column fragments to portable chunk positions.
import {clearInk, stripVowels} from './quote-anchors.js';
const pages = document.getElementById('pages');
const allowed = new Set(['p','h2','h3','blockquote','em','strong','span','br','ol','ul','li']);
const parser = new DOMParser();
const textNodes = new Map();
let ranges = [];
export let count = 0;
export let current = 0;
export let spread = 1;
let stride = 0;

function copy(source, parent) {
  for (const node of source.childNodes) {
    if (node.nodeType === Node.TEXT_NODE) {
      const text = document.createTextNode(node.textContent);
      textNodes.set(text, node.textContent);
      parent.append(text);
    } else if (allowed.has(node.localName)) {
      const element = document.createElement(node.localName);
      if (node.localName === 'span' && node.hasAttribute('data-note')) {
        element.dataset.note = node.getAttribute('data-note');
      }
      copy(node, element);
      parent.append(element);
    }
  }
}

export function render(chapter, chunks) {
  clearInk();
  ranges = [];
  textNodes.clear();
  const content = document.createDocumentFragment();
  chunks.forEach((html, index) => {
    const section = document.createElement('div');
    section.dataset.chunk = chapter.firstChunk + index;
    const doc = parser.parseFromString(html, 'text/html');
    if (!index) {
      const heading = doc.body.firstElementChild;
      if (heading?.matches('h2,h3') && heading.textContent.trim() === chapter.title) heading.remove();
      const opener = document.getElementById('opener').content.cloneNode(true);
      opener.querySelector('h1').textContent = chapter.title;
      for (const item of opener.querySelectorAll('p,h1')) textNodes.set(item, item.textContent);
      section.append(opener);
    }
    copy(doc.body, section);
    content.append(section);
  });
  pages.replaceChildren(content);
  vowels(document.getElementById('vowels').checked);
}

export function vowels(visible) {
  clearInk();
  for (const [node, text] of textNodes) {
    node.textContent = visible ? text : stripVowels(text);
  }
}

export function measure() {
  // A partially rotated page would distort the measured column boundaries.
  pages.getAnimations().forEach(animation => animation.cancel());
  const width = pages.parentElement.clientWidth;
  spread = matchMedia('(min-width: 1024px) and (min-height: 560px)').matches ? 2 : 1;
  const gap = spread === 2 ? 80 + width % 2 : 0;
  stride = (width + gap) / spread;
  pages.classList.remove('pad');
  pages.style.width = width + 'px';
  pages.style.columnGap = gap + 'px';
  pages.style.setProperty('--width', stride - gap + 'px');
  pages.scrollLeft = 0;
  const sections = Array.from(pages.children);
  const last = sections.at(-1).getClientRects();
  count = column(last[last.length - 1]) + 1;
  // Let the last right-hand page align normally even without a facing page.
  pages.classList.toggle('pad', spread === 2 && count % 2 === 1);
  ranges = sections.map(section => {
    const rects = Array.from(section.getClientRects());
    return {chunkId: Number(section.dataset.chunk), start: column(rects[0]), end: column(rects.at(-1))};
  });
}

function column(rect) {
  return Math.max(0, Math.floor((pages.getBoundingClientRect().right - rect.right - pages.scrollLeft + 1) / stride));
}

export function pageOfMark(element) {
  return column(element.getClientRects()[0]);
}

export function visible(page) {
  return page >= current && page < current + spread;
}

export function pageFor(position) {
  const part = ranges.find(item => item.chunkId === position.chunkId);
  return part ? part.start + Math.round(position.pageFraction * (part.end - part.start)) : -1;
}

export function position() {
  const part = ranges.findLast(item => item.start <= current);
  if (visible(count - 1)) return {chunkId: ranges.at(-1).chunkId, pageFraction: 1};
  const pageFraction = part.end === part.start ? 1 : (current - part.start) / (part.end - part.start);
  return {chunkId: part.chunkId, pageFraction: Math.min(pageFraction, 1)};
}

export function show(index) {
  const page = Math.max(0, Math.min(count - 1, index));
  current = page - page % spread;
  pages.scrollLeft = -current * stride;
}
