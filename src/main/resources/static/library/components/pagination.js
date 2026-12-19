// Rebuild allowed text nodes and map RTL column fragments to portable chunk positions.
const pages = document.getElementById('pages');
const allowed = new Set(['p','h2','h3','blockquote','em','strong','span','br','ol','ul','li']);
const parser = new DOMParser();
const textNodes = new Map();
let ranges = [];
export let count = 0;
export let current = 0;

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
  for (const [node, text] of textNodes) {
    node.textContent = visible ? text : text.replace(/[\u0610-\u061a\u064b-\u065f\u0670\u06d6-\u06ed]/gu, '');
  }
}

export function measure() {
  const width = pages.parentElement.clientWidth;
  pages.style.width = width + 'px';
  pages.style.setProperty('--width', width + 'px');
  pages.scrollLeft = 0;
  count = Math.max(1, Math.round(pages.scrollWidth / width));
  const right = pages.getBoundingClientRect().right;
  ranges = Array.from(pages.children, section => {
    const rects = Array.from(section.getClientRects());
    const column = rect => Math.min(count - 1, Math.max(0, Math.round((right - rect.right) / width)));
    return {chunkId: Number(section.dataset.chunk), start: column(rects[0]), end: column(rects.at(-1))};
  });
}

export function pageFor(position) {
  const part = ranges.find(item => item.chunkId === position.chunkId);
  return part ? part.start + Math.round(position.pageFraction * (part.end - part.start)) : -1;
}

export function position() {
  const part = ranges.findLast(item => item.start <= current);
  const pageFraction = part.end === part.start ? 1 : (current - part.start) / (part.end - part.start);
  return {chunkId: part.chunkId, pageFraction: Math.min(pageFraction, 1)};
}

export function show(index) {
  current = Math.max(0, Math.min(count - 1, index));
  pages.scrollLeft = -current * pages.clientWidth;
}
