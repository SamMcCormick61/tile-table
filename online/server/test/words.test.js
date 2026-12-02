import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { wordList } from '../src/words.js';

test('binary search agrees with a Set for every word and some non-words', () => {
  const text = readFileSync(new URL('../../words/words.txt', import.meta.url), 'utf8');
  const all = text.split('\n').filter(Boolean);
  const set = new Set(all), list = wordList(text);
  for (const w of all) assert.ok(list.has(w), w);
  for (const w of ['', 'QX', 'AAA', 'ZZZZZZ', 'CATZ', 'A', 'ZZZ', 'ZOOKS', 'AARDVARKZ']) assert.equal(list.has(w), set.has(w), w);
});
