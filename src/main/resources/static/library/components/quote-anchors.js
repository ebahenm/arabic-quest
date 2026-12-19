// Match normalized Arabic quotes by context. DOM coordinates exist only during selection and painting.
export const stripVowels = text => text.replace(/[\u0610-\u061a\u064b-\u065f\u0670\u06d6-\u06ed]/gu, '');

export function normalize(text) {
  return stripVowels(text).replace(/[أإآٱ]/g, 'ا').replace(/ى/g, 'ي').replace(/ة/g, 'ه')
    .replace(/\s+/gu, ' ').toLowerCase();
}

export function locate(text, {normalizedQuote: quote, prefix, suffix}) {
  if (!quote) return -1;
  let best = -1, score = -1;
  for (let at = text.indexOf(quote); at >= 0; at = text.indexOf(quote, at + 1)) {
    let left = 0, right = 0;
    while (left < prefix.length && prefix.at(-left - 1) === text[at - left - 1]) left++;
    while (right < suffix.length && suffix[right] === text[at + quote.length + right]) right++;
    const matched = left + right;
    if (matched > score) {
      score = matched;
      best = at;
    } else if (matched === score) best = -1;
  }
  return best;
}

// Build a temporary mapping back to the displayed glyphs, including their trailing diacritics.
function indexText(section, selection) {
  let text = '', first = -1, last = -1;
  const glyphs = [];
  function visit(node) {
    if (node.nodeType !== Node.TEXT_NODE) {
      if (node.classList?.contains('opener')) return;
      const block = node.matches?.('p,h2,h3,blockquote,li,br');
      if (block) space();
      node.childNodes.forEach(visit);
      if (block) space();
      return;
    }
    const selected = selection?.intersectsNode(node);
    const from = selection?.startContainer === node ? selection.startOffset : 0;
    const to = selection?.endContainer === node ? selection.endOffset : node.length;
    let start = 0;
    for (const char of node.data) {
      const end = start + char.length;
      const plain = normalize(char);
      if (!plain) {
        if (glyphs.at(-1)?.node === node) glyphs.at(-1).end = end;
      } else if (plain !== ' ' || !text.endsWith(' ')) {
        if (selected && start < to && end > from) {
          if (first < 0) first = text.length;
          last = text.length + plain.length;
        }
        text += plain;
        for (let i = 0; i < plain.length; i++) glyphs.push({node, start, end});
      }
      start = end;
    }
  }
  function space() {
    if (text && !text.endsWith(' ')) {
      text += ' ';
      glyphs.push(null);
    }
  }
  visit(section);
  return {text, glyphs, first, last};
}

export function capture(range) {
  const section = range.commonAncestorContainer.parentElement?.closest('[data-chunk]') ??
    range.commonAncestorContainer.closest?.('[data-chunk]');
  const opener = section?.querySelector('.opener');
  if (!section || (opener && range.intersectsNode(opener))) {
    throw new Error('اختر نصًا من مقطع واحد داخل الفصل.');
  }
  const {text, first, last} = indexText(section, range);
  const raw = text.slice(first, last);
  const normalizedQuote = raw.trim();
  if (!normalizedQuote || normalizedQuote.length > 1200) throw new Error('حدّد نصًا لا يتجاوز ١٢٠٠ حرف.');
  const at = first + raw.length - raw.trimStart().length;
  const end = at + normalizedQuote.length;
  const anchor = {
    chunkId: Number(section.dataset.chunk), normalizedQuote,
    prefix: Array.from(text.slice(0, at)).slice(-64).join(''),
    suffix: Array.from(text.slice(end)).slice(0, 64).join('')
  };
  if (locate(text, anchor) !== at) throw new Error('النص مكرّر. حدّد عبارة أطول لتمييزها.');
  return anchor;
}

const originals = new Map();
export function clearInk() {
  for (const [wrapper, original] of originals) wrapper.replaceWith(original);
  originals.clear();
}

// Split only affected text nodes. Overlapping quotes retain independent drawer entries.
export function paint(section, notes, matches) {
  if (!notes.length) return;
  const {text, glyphs} = indexText(section);
  const fragments = new Map();
  for (const note of notes) {
    const start = locate(text, note);
    if (start < 0) continue;
    const parts = new Map();
    for (const glyph of glyphs.slice(start, start + note.normalizedQuote.length)) {
      if (!glyph) continue;
      const {node} = glyph;
      if (!parts.has(node)) parts.set(node, {start: glyph.start, note});
      parts.get(node).end = glyph.end;
    }
    for (const [node, part] of parts) {
      if (!fragments.has(node)) fragments.set(node, []);
      fragments.get(node).push(part);
    }
  }
  for (const [node, parts] of fragments) {
    const wrapper = document.createElement('span');
    const cuts = new Set([0, node.length]);
    for (const part of parts) cuts.add(part.start).add(part.end);
    let start = 0;
    for (const end of [...cuts].sort((a, b) => a - b)) {
      if (end === start) continue;
      let fragment = document.createTextNode(node.data.slice(start, end));
      for (const part of parts) {
        if (part.start > start || part.end < end) continue;
        const mark = document.createElement('mark');
        mark.dataset.ink = part.note.color;
        mark.dataset.noteId = part.note.id;
        mark.append(fragment);
        fragment = mark;
        if (!matches.has(part.note.id)) matches.set(part.note.id, mark);
      }
      wrapper.append(fragment);
      start = end;
    }
    originals.set(wrapper, node);
    node.replaceWith(wrapper);
  }
}
