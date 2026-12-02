// Tile Table game rules, run by the server. Copied from the v9 index.html (lines 433-753) so scores and
// checks match the current game exactly. Changes from v9 are marked "online:".
// The layout globals below describe one game at a time: every entry point calls useLayout() first, and nothing
// here awaits, so tables sharing a worker can't see each other's layout.
// Each game has a board layout, chosen by the host in the lobby and stored in the game as d.layout. Games from
// before v8 have no layout, so they count as classic. The globals below always describe the current game's
// layout; useLayout() switches them, and g() and applyRules() call it, so the rest of the code can use them as is.
function premiums(n, spec) {
  const P = new Array(n * n).fill(''), m = n - 1;
  for (const [type, base] of spec) for (const [r, c] of base) for (const [a, b] of [[r, c], [c, r]])
    for (const rr of [a, m - a]) for (const cc of [b, m - b]) P[rr * n + cc] = type;
  return P;
}
const LAYOUTS = {
  tiletable: {
    label: 'Tile Table 16×16', n: 16, centers: [119, 120, 135, 136],
    help: 'Our own board: 16×16, new premium squares, 112 tiles and new tile values. The first word must cover one of the four ◆ start squares.',
    prem: premiums(16, [['TW', [[0, 5]]], ['DW', [[1, 1], [2, 4], [5, 5]]], ['TL', [[0, 0], [4, 7]]], ['DL', [[0, 2], [2, 7], [6, 6], [7, 5]]]]),
    values: {A:1,B:3,C:3,D:2,E:1,F:4,G:3,H:3,I:1,J:9,K:5,L:1,M:3,N:1,O:1,P:3,Q:10,R:1,S:1,T:1,U:2,V:5,W:4,X:8,Y:3,Z:10,'?':0},
    counts: {A:10,B:2,C:3,D:4,E:13,F:2,G:3,H:3,I:10,J:1,K:1,L:5,M:3,N:7,O:8,P:3,Q:1,R:7,S:5,T:7,U:4,V:2,W:2,X:1,Y:2,Z:1,'?':2},
  },
  classic: {
    label: 'Classic 15×15', n: 15, centers: [112],
    help: 'The standard 15×15 board with 100 tiles and the usual tile values. The first word must cover the ◆ in the middle, which counts as 2W.',
    prem: premiums(15, [['TW', [[0, 0], [0, 7]]], ['DW', [[1, 1], [2, 2], [3, 3], [4, 4], [7, 7]]], ['TL', [[1, 5], [5, 5]]], ['DL', [[0, 3], [2, 6], [3, 7], [6, 6]]]]),
    values: {A:1,B:3,C:3,D:2,E:1,F:4,G:2,H:4,I:1,J:8,K:5,L:1,M:3,N:1,O:1,P:3,Q:10,R:1,S:1,T:1,U:1,V:4,W:4,X:8,Y:4,Z:10,'?':0},
    counts: {A:9,B:2,C:2,D:4,E:12,F:2,G:3,H:2,I:9,J:1,K:1,L:4,M:2,N:6,O:8,P:2,Q:1,R:6,S:4,T:6,U:4,V:2,W:2,X:1,Y:2,Z:1,'?':2},
  },
};
const DEFAULT_LAYOUT = 'tiletable';
const PREM_LABEL = { TW: '3W', DW: '2W', TL: '3L', DL: '2L' };
let LAYOUT = '', N, CELLS, CENTERS, EMPTY, PREM, VALUES, COUNTS;
const layoutKey = k => LAYOUTS[k] ? k : 'classic';
function useLayout(k) {
  k = layoutKey(k);
  if (k === LAYOUT) return;
  const L = LAYOUTS[k];
  LAYOUT = k; N = L.n; CELLS = N * N; CENTERS = L.centers; EMPTY = '.'.repeat(CELLS);
  PREM = L.prem; VALUES = L.values; COUNTS = L.counts;
}
useLayout(DEFAULT_LAYOUT);

function rand(n) { const a = new Uint32Array(1); crypto.getRandomValues(a); return a[0] % n; }
function shuffleStr(s) { const a = [...s]; for (let i = a.length - 1; i > 0; i--) { const j = rand(i + 1); [a[i], a[j]] = [a[j], a[i]]; } return a.join(''); }
function freshBag() { let s = ''; for (const [ch, n] of Object.entries(COUNTS)) s += ch.repeat(n); return shuffleStr(s); }
function removeOne(str, ch) { const k = str.indexOf(ch); return k < 0 ? null : str.slice(0, k) + str.slice(k + 1); }
function rackValue(rack) { let v = 0; for (const ch of rack) v += VALUES[ch] || 0; return v; }
const isBlankCh = ch => ch !== ch.toUpperCase();
// The host keeps the full game, but the copy it broadcasts has no racks and no bag order (see publicView), so these
// read either form.
const bagLeft = d => Array.isArray(d?.bag) || typeof d?.bag === 'string' ? d.bag.length : (Number(d?.bagCount) || 0);
const rackCount = p => p?.rack != null ? String(p.rack).length : (Number(p?.rackCount) || 0);

// ---------- Move evaluation ----------
function cellAt(board, pend, r, c) {
  if (r < 0 || c < 0 || r >= N || c >= N) return null;
  const i = r * N + c;
  if (pend.has(i)) return { ch: pend.get(i).ch, isNew: true, i };
  const b = board[i];
  return b === '.' ? null : { ch: b, isNew: false, i };
}
function wordThrough(board, pend, r, c, dr, dc) {
  while (cellAt(board, pend, r - dr, c - dc)) { r -= dr; c -= dc; }
  const cells = []; let x;
  while ((x = cellAt(board, pend, r, c))) { cells.push(x); r += dr; c += dc; }
  return cells;
}
function scoreWord(cells) {
  let sum = 0, wm = 1;
  for (const x of cells) {
    let v = isBlankCh(x.ch) ? 0 : VALUES[x.ch];
    if (x.isNew) {
      const p = PREM[x.i];
      if (p === 'DL') v *= 2; else if (p === 'TL') v *= 3; else if (p === 'DW') wm *= 2; else if (p === 'TW') wm *= 3;
    }
    sum += v;
  }
  return sum * wm;
}
function evaluate(board, pend) {
  const idx = [...pend.keys()];
  if (!idx.length) return { ok: false, reason: 'Drag tiles from your rack onto the board.' };
  for (const i of idx) if (board[i] !== '.') return { ok: false, reason: 'One of those squares is already taken.' };
  const rs = idx.map(i => Math.floor(i / N)), cs = idx.map(i => i % N);
  const sameRow = rs.every(r => r === rs[0]), sameCol = cs.every(c => c === cs[0]);
  if (!sameRow && !sameCol) return { ok: false, reason: 'New tiles must sit in a single row or column.' };
  const horiz = idx.length === 1 ? true : sameRow;
  const [dr, dc] = horiz ? [0, 1] : [1, 0];
  if (idx.length > 1) {
    const line = horiz ? cs : rs, fixed = horiz ? rs[0] : cs[0];
    for (let k = Math.min(...line); k <= Math.max(...line); k++) {
      if (!(horiz ? cellAt(board, pend, fixed, k) : cellAt(board, pend, k, fixed)))
        return { ok: false, reason: 'Fill the gap: your tiles must form one unbroken line.' };
    }
  }
  const words = [];
  const main = wordThrough(board, pend, rs[0], cs[0], dr, dc);
  if (main.length > 1) words.push(main);
  for (const i of idx) {
    const w = wordThrough(board, pend, Math.floor(i / N), i % N, dc, dr);
    if (w.length > 1) words.push(w);
  }
  if (!words.length) return { ok: false, reason: 'Words need at least two letters.' };
  if (!/[^.]/.test(board)) {
    if (!CENTERS.some(i => pend.has(i))) return { ok: false, reason: CENTERS.length > 1 ? 'The first word must cover one of the ◆ start squares.' : 'The first word must cover the ◆ in the middle.' };
  } else if (!words.some(w => w.some(x => !x.isNew))) {
    return { ok: false, reason: 'Connect your word to tiles already on the board.' };
  }
  const out = words.map(w => ({ text: w.map(x => x.ch.toUpperCase()).join(''), score: scoreWord(w) }));
  const bingo = idx.length === 7;
  const score = out.reduce((a, w) => a + w.score, 0) + (bingo ? 50 : 0);
  return { ok: true, words: out, score, bingo };
}

// ---------- Game rules applied by the host ----------
function drawInto(d, p) {
  const k = Math.min(Math.max(0, 7 - p.rack.length), d.bag.length);
  if (k) { p.rack += d.bag.slice(-k); d.bag = d.bag.slice(0, -k); }
}
// ---------- Timers ----------
// 'move' gives each turn a fixed limit (then an automatic pass). 'bank' is a chess clock: main time for the
// whole game plus overtime; overtime costs 10 points per minute or part, and running out of it puts you out.
const MIN = 60000 / (globalThis.TT_TIME_SCALE || 1);
const TIMERS = {
  off: { label: 'No timer' },
  move: { label: '2 min per move', mode: 'move', move: 2 * MIN },
  quick: { label: 'Quick 15 + 5', mode: 'bank', main: 15 * MIN, over: 5 * MIN },
  standard: { label: 'Standard 25 + 10', mode: 'bank', main: 25 * MIN, over: 10 * MIN },
  long: { label: 'Long 45 + 15', mode: 'bank', main: 45 * MIN, over: 15 * MIN },
};
const penaltyFor = usedOver => usedOver > 0 ? 10 * Math.ceil(usedOver / MIN) : 0;
function nextTurn(d, from) {
  const n = d.players.length;
  for (let k = 1; k <= n; k++) { const i = (from + k) % n; if (!d.players[i].out) return i; }
  return from;
}
// Moves the time used so far this turn off the current player's clock (host only).
function chargeClock(d, now) {
  const t = d.timer;
  if (!t || t.mode !== 'bank' || !d.turnStart || d.paused || d.status !== 'playing') return;
  const p = d.players[d.turn];
  p.clock = Math.max(0, p.clock - Math.max(0, now - d.turnStart));
  d.turnStart = now;
  const pen = penaltyFor(Math.min(t.over, t.over - p.clock));
  if (pen > (p.penalty || 0)) { p.score -= pen - (p.penalty || 0); p.penalty = pen; }
}
// Checked every second by the host. Returns true when it changed the game.
function checkTimeout(d, now) {
  const t = d.timer;
  if (!t || !d.turnStart || d.paused || d.status !== 'playing') return false;
  const p = d.players[d.turn];
  if (t.mode === 'move') {
    if (now - d.turnStart < t.move) return false;
    scorelessTurn(d, d.turn, { kind: 'timepass', p: d.turn });
    d.turnStart = now;
    return true;
  }
  if (p.clock - (now - d.turnStart) > 0) return false;
  chargeClock(d, now);
  p.clock = 0; p.out = true;
  d.lastMove = { by: p.id, cells: [] };
  d.log.push({ kind: 'timeout', p: d.turn });
  if (d.players.filter(x => !x.out).length < 2) finishGame(d, 'timeout', null);
  else { d.turn = nextTurn(d, d.turn); d.turnStart = now; }
  return true;
}

function finishGame(d, reason, outIdx) {
  let pool = 0;
  d.players.forEach((p, i) => {
    const v = rackValue(p.rack);
    p.adj = 0;
    if (i !== outIdx) { p.score -= v; p.adj = -v; pool += v; }
  });
  if (outIdx != null && outIdx >= 0) { d.players[outIdx].score += pool; d.players[outIdx].adj = pool; }
  d.status = 'done'; d.endReason = reason; d.outIdx = outIdx ?? -1;
  d.log.push({ kind: 'end', reason });
}
function scorelessTurn(d, mi, entry) {
  d.scoreless = (d.scoreless || 0) + 1;
  d.lastMove = { by: d.players[mi].id, cells: [] };
  d.log.push(entry);
  if (d.scoreless >= 6) finishGame(d, 'stalled', null);
  else d.turn = nextTurn(d, mi);
}
// Applies one action from player `pid` to state `d` (mutating it). Returns an error message, or '' on success.
function applyAction(d, pid, a, dict) {
  if (!a || typeof a !== 'object') return 'Unknown action.';
  const now = Date.now(), prevTurn = d.turn;
  if (d.status === 'playing' && ['play', 'pass', 'swap', 'skip', 'end'].includes(a.kind)) chargeClock(d, now);
  const err = applyRules(d, pid, a, dict);
  if (!err && d.status === 'playing' && d.timer && (d.turn !== prevTurn || a.kind === 'start')) d.turnStart = now;
  return err;
}
function applyRules(d, pid, a, dict) {
  useLayout(d.layout);
  const mi = d.players ? d.players.findIndex(p => p.id === pid) : -1;
  switch (a.kind) {
    case 'start': {
      if (pid !== d.hostId || d.status !== 'lobby') return 'Only the host can start the game.';
      const seats = d.seats.slice(0, 4);
      if (seats.length < 2) return 'You need at least two players.';
      d.layout = layoutKey(d.layout); useLayout(d.layout);
      let bag = freshBag();
      const order = seats.slice();
      for (let i = order.length - 1; i > 0; i--) { const j = rand(i + 1); [order[i], order[j]] = [order[j], order[i]]; }
      const tm = TIMERS[d.timerChoice] || TIMERS.off;
      d.timer = tm.mode ? { mode: tm.mode, main: tm.main || 0, over: tm.over || 0, move: tm.move || 0, label: tm.label } : null;
      d.players = order.map(s => { const rack = bag.slice(-7); bag = bag.slice(0, -7); return { id: s.id, name: s.name, score: 0, rack, clock: d.timer ? d.timer.main + d.timer.over : 0, penalty: 0 }; });
      d.waiting = [];
      Object.assign(d, { status: 'playing', board: EMPTY, bag, turn: 0, scoreless: 0, log: [], lastMove: null, startedAt: Date.now() });
      return '';
    }
    case 'timer': {
      if (pid !== d.hostId || d.status !== 'lobby') return 'Only the host can set the timer.';
      if (!TIMERS[a.choice]) return 'Unknown timer.';
      d.timerChoice = a.choice;
      return '';
    }
    case 'layout': {
      if (pid !== d.hostId || d.status !== 'lobby') return 'Only the host can choose the board.';
      if (!LAYOUTS[a.choice]) return 'Unknown board.';
      d.layout = a.choice;
      return '';
    }
    case 'leave': {
      if (d.status === 'lobby') d.seats = d.seats.filter(s => s.id !== pid);
      d.waiting = (d.waiting || []).filter(s => s.id !== pid);
      return '';
    }
    // Host approval of joiners (v9). With it on, newcomers wait in d.waiting until the host lets them in.
    // Turned-away and removed players go in d.blocked, so they can't ask again at this table.
    case 'approve': {
      if (pid !== d.hostId || d.status !== 'lobby') return 'Only the host can change this.';
      d.approve = !!a.on;
      if (!d.approve) { for (const w of d.waiting || []) if (d.seats.length < 4) d.seats.push({ id: w.id, name: w.name, joinedAt: Date.now() }); d.waiting = []; }
      return '';
    }
    case 'admit': {
      if (pid !== d.hostId || d.status !== 'lobby') return 'Only the host can let people in.';
      const w = (d.waiting || []).find(s => s.id === a.id);
      if (!w) return 'They are no longer waiting.';
      if (d.seats.length >= 4) return 'The table is full. Remove someone first.';
      d.waiting = d.waiting.filter(s => s.id !== a.id);
      d.seats.push({ id: w.id, name: w.name, joinedAt: Date.now() });
      return '';
    }
    case 'refuse':
    case 'remove': {
      if (pid !== d.hostId || d.status !== 'lobby') return 'Only the host can do that.';
      const id = String(a.id || '');
      if (!id || id === d.hostId) return "You can't remove yourself.";
      d.seats = d.seats.filter(s => s.id !== id);
      d.waiting = (d.waiting || []).filter(s => s.id !== id);
      d.blocked = [...new Set([...(d.blocked || []), id])].slice(-50);
      return '';
    }
    case 'play': {
      if (d.status !== 'playing' || d.turn !== mi) return "It isn't your turn.";
      if (!dict) return 'The word list is still loading. Try again in a moment.';
      const placed = Array.isArray(a.placed) ? a.placed : [];
      const pend = new Map();
      let rack = d.players[mi].rack;
      for (const t of placed) {
        const i = t && Number.isInteger(t.i) && t.i >= 0 && t.i < CELLS ? t.i : -1;
        const ch = String(t?.ch || '');
        if (i < 0 || pend.has(i) || !/^[A-Za-z]$/.test(ch) || (!!t.blank !== isBlankCh(ch))) return 'That move could not be read.';
        rack = removeOne(rack, t.blank ? '?' : ch);
        if (rack == null) return "Those tiles aren't on your rack.";
        pend.set(i, { ch });
      }
      const ev = evaluate(d.board, pend);
      if (!ev.ok) return ev.reason;
      const bad = ev.words.filter(w => !dict.has(w.text));
      if (bad.length) return `Not in the word list: ${bad.map(w => w.text).join(', ')}`;
      const p = d.players[mi];
      const b = [...d.board];
      for (const [i, t] of pend) b[i] = t.ch;
      d.board = b.join('');
      p.rack = rack; p.score += ev.score;
      drawInto(d, p);
      d.scoreless = 0;
      d.lastMove = { by: pid, cells: [...pend.keys()] };
      d.log.push({ kind: 'play', p: mi, words: ev.words.map(w => w.text), score: ev.score, bingo: ev.bingo });
      if (!p.rack.length && !d.bag.length) finishGame(d, 'out', mi);
      else d.turn = nextTurn(d, mi);
      return '';
    }
    case 'pass': {
      if (d.status !== 'playing' || d.turn !== mi) return "It isn't your turn.";
      scorelessTurn(d, mi, { kind: 'pass', p: mi });
      return '';
    }
    case 'swap': {
      if (d.status !== 'playing' || d.turn !== mi) return "It isn't your turn.";
      if (d.bag.length < 7) return 'Swapping needs at least 7 tiles left in the bag.';
      const chars = Array.isArray(a.chars) ? a.chars.map(String) : [];
      if (!chars.length || chars.length > 7) return 'Choose the tiles to swap.';
      const p = d.players[mi];
      let rack = p.rack;
      for (const ch of chars) { rack = removeOne(rack, ch); if (rack == null) return "Those tiles aren't on your rack."; }
      p.rack = rack;
      drawInto(d, p);
      d.bag = shuffleStr(d.bag + chars.join(''));
      scorelessTurn(d, mi, { kind: 'swap', p: mi, n: chars.length });
      return '';
    }
    case 'skip': {
      if (pid !== d.hostId || d.status !== 'playing') return 'Only the host can skip a turn.';
      scorelessTurn(d, d.turn, { kind: 'skip', p: d.turn });
      return '';
    }
    case 'end': {
      if (pid !== d.hostId || d.status !== 'playing') return 'Only the host can end the game.';
      d.lastMove = { by: pid, cells: [] };
      finishGame(d, 'ended', null);
      return '';
    }
  }
  return 'Unknown action.';
}


// ---------- online: additions for the server ----------
// In v9 these lived in the host's networking code. Here they are plain functions the table object calls.

const CODE_LETTERS = 'ABCDEFGHJKMNPQRSTUVWXYZ';
function genCode() { let s = ''; for (let k = 0; k < 4; k++) s += CODE_LETTERS[rand(CODE_LETTERS.length)]; return s; }

function newTable(code, hostId, hostName, now = Date.now()) {
  return { code, status: 'lobby', layout: DEFAULT_LAYOUT, hostId, hostName, createdAt: now, updatedAt: now,
    seats: [{ id: hostId, name: hostName, joinedAt: now }], version: 1 };
}

const cleanName = n => String(n || 'Player').trim().slice(0, 16) || 'Player';

// A player says hello. Same seating rules as v9's onGuestMessage: seated players rejoin freely, with approval on
// newcomers wait (up to 8), otherwise they take a free seat. Returns 'blocked', or whether the game changed.
function join(d, pid, rawName, now = Date.now()) {
  if ((d.blocked || []).includes(pid)) return 'blocked';
  const name = cleanName(rawName);
  if (d.status !== 'lobby') return false;
  const seat = d.seats.find(s => s.id === pid);
  const wait = (d.waiting || []).find(s => s.id === pid);
  if (seat) { if (seat.name !== name) { seat.name = name; return true; } return false; }
  if (d.approve) {
    if (wait) { if (wait.name !== name) { wait.name = name; return true; } return false; }
    if ((d.waiting || []).length < 8) { d.waiting = [...(d.waiting || []), { id: pid, name, at: now }]; return true; }
    return false;
  }
  if (d.seats.length < 4) { d.seats.push({ id: pid, name, joinedAt: now }); return true; }
  return false;
}

// Pause (v9's hostPause) and resume (v9 resumed when the host reopened the page).
function pause(d, pid, now = Date.now()) {
  if (pid !== d.hostId) return 'Only the host can pause the game.';
  if (d.status !== 'playing' || d.paused) return 'The game is not running.';
  chargeClock(d, now);
  d.paused = true; d.turnStart = null;
  d.lastMove = { by: pid, cells: [] };
  d.log.push({ kind: 'pause', p: Math.max(0, d.players.findIndex(p => p.id === pid)) });
  return '';
}
function resume(d, pid, now = Date.now()) {
  if (pid !== d.hostId) return 'Only the host can carry on a paused game.';
  if (d.status !== 'playing' || !d.paused) return 'The game is not paused.';
  d.paused = false;
  if (d.timer) d.turnStart = now;
  d.lastMove = { by: pid, cells: [] };
  d.log.push({ kind: 'resume', p: Math.max(0, d.players.findIndex(p => p.id === pid)) });
  return '';
}

// One entry point for every action a client sends. Returns '' or a message to show.
function act(d, pid, a, dict, now = Date.now()) {
  if (!a || typeof a !== 'object') return 'Unknown action.';
  if (a.kind === 'pause') return pause(d, pid, now);
  if (a.kind === 'resume') return resume(d, pid, now);
  if (d.paused && ['play', 'pass', 'swap', 'skip'].includes(a.kind)) return 'The game is paused.';
  return applyAction(d, pid, a, dict);
}

// Score preview for tiles placed but not yet played. Doesn't change the game. Word-list check included so the
// client can say "not a word" before the player taps Play.
function preview(d, pid, placed, dict) {
  useLayout(d.layout);
  const mi = d.players ? d.players.findIndex(p => p.id === pid) : -1;
  if (d.status !== 'playing' || mi < 0) return { ok: false, reason: 'No game in progress.' };
  const pend = new Map();
  let rack = d.players[mi].rack;
  for (const t of Array.isArray(placed) ? placed : []) {
    const i = t && Number.isInteger(t.i) && t.i >= 0 && t.i < CELLS ? t.i : -1;
    const ch = String(t?.ch || '');
    if (i < 0 || pend.has(i) || !/^[A-Za-z]$/.test(ch) || (!!t.blank !== isBlankCh(ch))) return { ok: false, reason: 'That move could not be read.' };
    rack = removeOne(rack, t.blank ? '?' : ch);
    if (rack == null) return { ok: false, reason: "Those tiles aren't on your rack." };
    pend.set(i, { ch });
  }
  const ev = evaluate(d.board, pend);
  if (!ev.ok) return ev;
  const bad = dict ? ev.words.filter(w => !dict.has(w.text)).map(w => w.text) : [];
  return { ok: true, score: ev.score, words: ev.words, bingo: ev.bingo, bad };
}

// The copy everyone can read: rack sizes and bag size, never the tiles. Same as v9's publicView.
function publicView(d) {
  const v = { ...d };
  if (d.bag != null) { v.bagCount = bagLeft(d); delete v.bag; }
  if (Array.isArray(d.players)) v.players = d.players.map(({ rack, ...p }) => ({ ...p, rackCount: String(rack || '').length }));
  return v;
}

// When the server next needs to wake up for this table's clock, or null. Replaces v9's 1-second tick.
function nextDeadline(d) {
  const t = d.timer;
  if (!t || !d.turnStart || d.paused || d.status !== 'playing') return null;
  if (t.mode === 'move') return d.turnStart + t.move;
  const p = d.players[d.turn];
  // Wake at the end of main time too, so the overtime penalty shows as soon as it starts, then each overtime minute.
  // The +1 puts each wake just past a boundary, so the penalty for the new minute has started.
  const left = p.clock;
  if (left > t.over) return d.turnStart + (left - t.over) + 1;
  const usedOver = t.over - left;
  const nextMin = (Math.floor(usedOver / MIN) + 1) * MIN;
  return d.turnStart + Math.min(left, nextMin - usedOver + 1);
}

// Called when an alarm fires: charges the clock and applies any timeout. Returns true if the game changed.
function tick(d, now = Date.now()) {
  if (d.status !== 'playing' || d.paused) return false;
  const before = JSON.stringify([d.turn, d.players.map(p => [p.score, p.penalty, p.out])]);
  const timedOut = checkTimeout(d, now);
  if (!timedOut) chargeClock(d, now);
  return timedOut || JSON.stringify([d.turn, d.players.map(p => [p.score, p.penalty, p.out])]) !== before;
}

export {
  LAYOUTS, DEFAULT_LAYOUT, TIMERS, MIN, useLayout, evaluate, applyAction, checkTimeout, chargeClock,
  genCode, newTable, join, act, preview, publicView, nextDeadline, tick, cleanName,
};
