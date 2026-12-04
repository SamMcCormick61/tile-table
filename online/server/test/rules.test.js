import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import * as R from '../src/rules.js';

const words = new Set(readFileSync(new URL('../../../words.txt', import.meta.url), 'utf8').split(/\r?\n/));

function game(layout = 'classic', timer = 'off') {
  const d = R.newTable('ABCD', 'h', 'Host', 0);
  R.join(d, 'g', 'Guest', 0);
  assert.equal(R.act(d, 'h', { kind: 'layout', choice: layout }, words, 0), '');
  assert.equal(R.act(d, 'h', { kind: 'timer', choice: timer }, words, 0), '');
  assert.equal(R.act(d, 'h', { kind: 'start' }, words, 0), '');
  return d;
}
const cur = d => d.players[d.turn];
// Give the current player a known rack (taking the letters back out of the bag keeps the tile count right).
function rig(d, rack) { const p = cur(d); d.bag += p.rack; p.rack = rack; }

test('first word on classic doubles through the centre', () => {
  const d = game('classic');
  rig(d, 'CATSXYZ');
  const placed = [...'CAT'].map((ch, k) => ({ i: 112 + k, ch }));
  assert.deepEqual(R.preview(d, cur(d).id, placed, words), { ok: true, score: 10, words: [{ text: 'CAT', score: 10 }], bingo: false, bad: [] });
  const who = cur(d);
  assert.equal(R.act(d, who.id, { kind: 'play', placed }, words), '');
  assert.equal(who.score, 10);
  assert.equal(who.rack.length, 7);
});

test('first word must cover a start square, and must be a word', () => {
  const d = game('tiletable');
  rig(d, 'CATQQQQ');
  assert.match(R.act(d, cur(d).id, { kind: 'play', placed: [{ i: 0, ch: 'C' }, { i: 1, ch: 'A' }, { i: 2, ch: 'T' }] }, words), /start squares/);
  assert.match(R.act(d, cur(d).id, { kind: 'play', placed: [{ i: 119, ch: 'Q' }, { i: 120, ch: 'Q' }] }, words), /Not in the word list: QQ/);
});

test('only the current player can play, and racks are checked', () => {
  const d = game();
  const other = d.players[1 - d.turn];
  assert.equal(R.act(d, other.id, { kind: 'pass' }, words), "It isn't your turn.");
  rig(d, 'AAAAAAA');
  assert.equal(R.act(d, cur(d).id, { kind: 'play', placed: [{ i: 112, ch: 'Z' }, { i: 113, ch: 'A' }] }, words), "Those tiles aren't on your rack.");
});

test('public view hides racks and the bag', () => {
  const d = game();
  const v = R.publicView(d);
  assert.equal(v.bag, undefined);
  assert.equal(v.bagCount, d.bag.length);
  assert.ok(v.players.every(p => p.rack === undefined && p.rackCount === 7));
  assert.equal(JSON.stringify(v).includes(d.players[0].rack), false);
});

test('host approval: newcomers wait, blocked players stay out', () => {
  const d = R.newTable('ABCD', 'h', 'Host', 0);
  assert.equal(R.act(d, 'h', { kind: 'approve', on: true }, words), '');
  assert.equal(R.join(d, 'x', 'Xan', 0), true);
  assert.equal(d.seats.length, 1);
  assert.equal(d.waiting[0].id, 'x');
  assert.equal(R.act(d, 'h', { kind: 'refuse', id: 'x' }, words), '');
  assert.equal(R.join(d, 'x', 'Xan', 0), 'blocked');
  assert.equal(R.act(d, 'x', { kind: 'start' }, words), 'Only the host can start the game.');
});

test('six scoreless turns end the game', () => {
  const d = game();
  for (let k = 0; k < 6; k++) assert.equal(R.act(d, cur(d).id, { kind: 'pass' }, words), '');
  assert.equal(d.status, 'done');
  assert.equal(d.endReason, 'stalled');
});

test('pause and resume, host only, and no moves while paused', () => {
  const d = game('classic', 'quick');
  const g = d.players.find(p => p.id === 'g');
  assert.equal(R.act(d, 'g', { kind: 'pause' }, words, 1000), 'Only the host can pause the game.');
  assert.equal(R.act(d, 'h', { kind: 'pause' }, words, 1000), '');
  assert.equal(R.nextDeadline(d), null);
  assert.equal(R.act(d, cur(d).id, { kind: 'pass' }, words, 2000), 'The game is paused.');
  assert.equal(R.act(d, 'h', { kind: 'resume' }, words, 5000), '');
  assert.equal(d.turnStart, 5000);
  assert.ok(g);
});

test('move timer: alarm at the limit passes the turn', () => {
  const d = game('classic', 'move');
  const start = d.turnStart, first = d.turn;
  const due = R.nextDeadline(d);
  assert.equal(due, start + 2 * R.MIN);
  assert.equal(R.tick(d, due - 1), false);
  assert.equal(R.tick(d, due), true);
  assert.notEqual(d.turn, first);
  assert.equal(d.log.at(-1).kind, 'timepass');
});

test('chess clock: alarms land on main-time end and each overtime minute, then timeout', () => {
  const d = game('classic', 'quick');
  const p = cur(d);
  let now = d.turnStart, wakes = 0;
  while (d.status === 'playing' && !p.out && wakes < 20) { now = R.nextDeadline(d); R.tick(d, now); wakes++; }
  // 1 wake at the end of main time, 4 more minute marks inside the 5 overtime minutes, then the timeout.
  assert.equal(wakes, 6);
  assert.equal(p.out, true);
  assert.equal(p.penalty, 50);
  assert.equal(d.status, 'done'); // two players, one out
});
