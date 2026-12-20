// Check text, controls and keyboard focus against the reader theme colors without browser dependencies.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

const css = readFileSync(new URL('../../main/resources/static/library/reader.css', import.meta.url), 'utf8');

function luminance(hex) {
  const [r,g,b] = hex.match(/../g).map(pair => parseInt(pair, 16) / 255)
    .map(value => value <= .04045 ? value / 12.92 : ((value + .055) / 1.055) ** 2.4);
  return .2126 * r + .7152 * g + .0722 * b;
}

for (const theme of ['paper','sepia','parchment','night']) {
  test(theme + ' text and focus colors', () => {
    const block = css.split('[data-theme=' + theme + ']{')[1].split('}')[0];
    const colors = Object.fromEntries([...block.matchAll(/--(\w+):(#\w{6}|white)/g)]
      .map(([,key,value]) => [key, luminance(value === 'white' ? 'ffffff' : value.slice(1)) + .05]));
    for (const [fg,bg] of [['ink','paper'],['muted','paper'],['accent','paper'],['ink','desk'],
      ['accent','desk'],['invert','accent']]) {
      const ratio = Math.max(colors[fg] / colors[bg], colors[bg] / colors[fg]);
      assert.ok(ratio >= 4.5, fg + ' on ' + bg + ' has contrast ' + ratio.toFixed(2));
    }
  });
}
