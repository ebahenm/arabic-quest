// Generate leather bindings and eight-point geometric foil ornaments from book metadata.
const categories = ['العقيدة والتأصيل', 'السياسة الشرعية والأموال', 'تزكية النفس والآداب', 'الفكر والحضارة', 'رفّي الخاص'];
const palettes = ['emerald', 'lapis', 'burgundy', 'ochre', 'teal'];
const svgNS = 'http://www.w3.org/2000/svg';

export function category(book) {
  return book.licenseType === 'PRIVATE_PERSONAL_ONLY' ? categories[4] : book.category.trim();
}

export function order(name) {
  const index = categories.indexOf(name);
  return index === -1 ? 4 : index === 4 ? 5 : index;
}

function palette(name) {
  const index = categories.indexOf(name);
  if (index >= 0) return palettes[index];
  let hash = 0;
  for (const letter of name) hash = (hash * 31 + letter.codePointAt(0)) >>> 0;
  return palettes[hash % palettes.length];
}

function svg(tag, attributes) {
  const node = document.createElementNS(svgNS, tag);
  for (const [key, value] of Object.entries(attributes)) node.setAttribute(key, value);
  return node;
}

function star(radius, inset) {
  const points = Array.from({length: 16}, (_, i) => {
    const angle = i * Math.PI / 8;
    const r = i % 2 ? inset : radius;
    return [Math.round(r * Math.cos(angle)), Math.round(r * Math.sin(angle))].join(',');
  });
  return svg('polygon', {points: points.join(' ')});
}

export function rosette() {
  const flower = svg('svg', {viewBox: '-52 -52 104 104', 'aria-hidden': 'true', class: 'rosette'});
  flower.append(star(50, 36), star(46, 32), svg('circle', {r: 32}));
  for (let angle = 0; angle < 360; angle += 45) {
    flower.append(svg('path', {
      d: 'M0-42 10-22 0-9-10-22Z M0-31 5-22 0-17-5-22Z M10-22 12-29 20-20 10-22',
      transform: 'rotate(' + angle + ')'
    }));
  }
  flower.append(star(16, 8), svg('circle', {r: 4, fill: 'currentColor'}));
  return flower;
}

function tooling() {
  const panel = svg('svg', {viewBox: '0 0 160 234', class: 'tooling', 'aria-hidden': 'true'});
  for (const [x, y, turn] of [[0,0,0],[160,0,90],[160,234,180],[0,234,270]]) {
    const corner = svg('g', {transform: 'translate(' + x + ' ' + y + ') rotate(' + turn + ')'});
    corner.append(svg('path', {d:'M11 46 23 34 23 25 35 25 47 13 M12 33 18 27 18 20 26 20 33 13'}));
    corner.append(svg('path', {d:'M26 30 32 27 39 30 32 33Z M27 32 24 38 27 44 30 38Z'}));
    panel.append(corner);
  }
  panel.append(svg('path', {d:'M45 96H73L80 92 87 96H115 M45 100H73L80 104 87 100H115 M59 177H101'}));
  return panel;
}

function label(text, className) {
  const span = document.createElement('span');
  span.className = className;
  span.textContent = text;
  return span;
}

export function cover(book, spine = false) {
  const binding = document.createElement('span');
  binding.className = (spine ? 'backbone ' : 'binding ') + palette(category(book));
  binding.setAttribute('aria-hidden', 'true');
  const title = label(book.title, 'coverTitle');
  if (spine) {
    const scale = Math.min(1, Math.sqrt(book.wordCount / 120000));
    binding.style.setProperty('--thickness', Math.round(44 + 39 * scale) + 'px');
    binding.style.setProperty('--height', Math.round(192 + 54 * scale) + 'px');
    binding.append(rosette(), title);
  } else {
    binding.classList.toggle('long', book.title.length > 23);
    binding.append(tooling(), title, rosette(), label(book.author, 'byline'));
  }
  return binding;
}
