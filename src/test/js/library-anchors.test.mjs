// Run with node --test src/test/js/library-anchors.test.mjs on Node 22.12 or later.
import test from 'node:test';
import assert from 'node:assert/strict';
import {locate, normalize, stripVowels} from '../../main/resources/static/library/components/quote-anchors.js';

const passage = 'أَوَّلًا عِلْمٌ نَافِعٌ ثُمَّ عِلْمٌ وَعَمَلٌ';
const quote = 'عِلْمٌ';

test('a quote selected with either tashkeel setting resolves to the second occurrence in both views', () => {
  for (const view of [text => text, stripVowels]) {
    const anchor = {
      normalizedQuote: normalize(view(quote)),
      prefix: normalize(view('نَافِعٌ ثُمَّ ')),
      suffix: normalize(view(' وَعَمَلٌ'))
    };
    for (const displayed of [passage, stripVowels(passage)]) {
      const text = normalize(displayed);
      const second = text.lastIndexOf('علم');
      assert.ok(second > text.indexOf('علم'));
      assert.equal(locate(text, anchor), second);
    }
  }
});

test('a unique quote survives an insertion and whitespace changes', () => {
  const anchor = {normalizedQuote: normalize('حِكْمَةٌ بَالِغَةٌ'), prefix: 'قال ', suffix: ' هنا'};
  const changed = normalize('زاد المؤلف قبلها: حكمة   بالغة هنا');
  assert.equal(locate(changed, anchor), changed.indexOf('حكمه'));
});

test('missing and ambiguous matches remain detached', () => {
  const anchor = {normalizedQuote: 'علم', prefix: 'في ', suffix: ' نافع'};
  assert.equal(locate('غيّر المؤلف العبارة', anchor), -1);
  assert.equal(locate('في علم نافع وفي علم نافع', anchor), -1);
});
