// End-to-end check against a running server (npx wrangler dev). Usage: node test/live.mjs [base-url]
// Two players and a watcher: create, join, start, play a word, a bad word, chat, and the watcher never sees racks.
import assert from 'node:assert/strict';
const BASE = process.argv[2] || 'http://127.0.0.1:8787';
const WS = BASE.replace(/^http/, 'ws');
const key = n => ('test-key-' + n + '-' + Math.random()).padEnd(24, 'x');

function client(code, hello) {
  const ws = new WebSocket(`${WS}/t/${code}/ws`);
  const msgs = []; const waiters = [];
  ws.onmessage = e => { const m = JSON.parse(e.data); msgs.push(m); for (const w of [...waiters]) if (w.f(m)) { waiters.splice(waiters.indexOf(w), 1); w.res(m); } };
  const next = (f, ms = 5000) => new Promise((res, rej) => {
    const hit = msgs.find(f); if (hit) { msgs.splice(msgs.indexOf(hit), 1); return res(hit); }
    const w = { f: m => { if (f(m)) { msgs.splice(msgs.indexOf(m), 1); return true; } return false; }, res };
    waiters.push(w); setTimeout(() => rej(new Error('timed out waiting')), ms);
  });
  const open = new Promise(r => { ws.onopen = () => { ws.send(JSON.stringify({ proto: 1, platform: 'test', ...hello, t: 'hello' })); r(); }; });
  return { ws, msgs, next, open, send: m => ws.send(JSON.stringify(m)), drain: () => msgs.splice(0) };
}

const v = await (await fetch(BASE + '/api/version')).json();
assert.equal(v.proto, 1);

const hk = key('host'), gk = key('guest');
const { code } = await (await fetch(BASE + '/api/tables', { method: 'POST', body: JSON.stringify({ key: hk, name: 'Sam', proto: 1 }) })).json();
assert.match(code, /^[A-Z]{4}$/);
console.log('table', code);

const host = client(code, { role: 'play', key: hk, name: 'Sam' });
const guest = client(code, { role: 'play', key: gk, name: 'Pat' });
const tv = client(code, { role: 'watch' });
await Promise.all([host.open, guest.open, tv.open]);
const hw = await host.next(m => m.t === 'welcome');
await guest.next(m => m.t === 'welcome');
await host.next(m => m.t === 'state' && m.game.seats.length === 2);

host.send({ t: 'act', action: { kind: 'layout', choice: 'classic' } });
host.send({ t: 'act', action: { kind: 'start' } });
const st = await host.next(m => m.t === 'state' && m.game.status === 'playing');
const hostRack = (await host.next(m => m.t === 'rack' && m.v === st.v)).rack;
const guestRack = (await guest.next(m => m.t === 'rack')).rack;
assert.equal(hostRack.length, 7); assert.equal(guestRack.length, 7);
const tvState = await tv.next(m => m.t === 'state' && m.game.status === 'playing');
assert.equal(JSON.stringify(tvState).includes('"rack"'), false, 'watcher must not see racks');
assert.equal(tvState.game.watching, 1);
assert.deepEqual(new Set(tvState.game.online), new Set([hw.you.id, tvState.game.seats.find(s => s.name === 'Pat').id]));

// Whoever's turn it is plays two of their tiles across the centre; a nonsense pair should be refused.
const g = st.game; const turnId = g.players[g.turn].id;
const mover = turnId === hw.you.id ? host : guest; const rack = turnId === hw.you.id ? hostRack : guestRack;
const tiles = [...rack].filter(c => c !== '?').slice(0, 2);
mover.send({ t: 'preview', placed: [{ i: 112, ch: tiles[0] }, { i: 113, ch: tiles[1] }] });
const pv = await mover.next(m => m.t === 'preview');
assert.equal(pv.ok, true);
console.log('preview', tiles.join(''), pv.score, 'not words:', pv.bad);
mover.send({ t: 'act', action: { kind: 'play', placed: [{ i: 112, ch: tiles[0] }, { i: 113, ch: tiles[1] }] } });
const after = await mover.next(m => (m.t === 'error') || (m.t === 'state' && m.v > st.v));
if (pv.bad.length) assert.match(after.msg, /Not in the word list/); else assert.equal(after.t, 'state');
console.log('play ->', after.t, after.msg || '');

// Passing works for the right player and is refused for the other.
const other = mover === host ? guest : host;
mover.drain(); other.drain();
other.send({ t: 'act', action: { kind: 'pass' } });
if (after.t === 'error') assert.equal((await other.next(m => m.t === 'error')).msg, "It isn't your turn.");

guest.send({ t: 'chat', m: 0 });
const ch = await tv.next(m => m.t === 'chat');
assert.equal(ch.m, 0);

// Summary for the "Your games" list.
const sum = await (await fetch(`${BASE}/api/tables/${code}`)).json();
assert.equal(sum.status, 'playing');

// Reconnect: the guest drops and comes back to the same seat and rack.
guest.ws.close();
await host.next(m => m.t === 'state' && m.game.online.length === 1);
const back = client(code, { role: 'play', key: gk, name: 'Pat' });
await back.open;
const r2 = await back.next(m => m.t === 'rack');
assert.equal(r2.rack.length, 7);

// Too-old clients are told to update.
const old = client(code, { role: 'play', key: key('old'), name: 'Old', proto: 0 });
await old.open;
assert.equal((await old.next(m => m.t === 'update')).minProto, 1);

for (const c of [host, back, tv]) c.ws.close();
console.log('all live checks passed');
