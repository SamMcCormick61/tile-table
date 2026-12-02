// One Durable Object per table. It holds the whole game (racks and bag included), checks every action with the
// v9 rules, saves after each change and sends each device what it may see. Connections use WebSocket
// hibernation, so between moves the object sleeps and costs nothing; clocks wake it with an alarm.
import { DurableObject } from 'cloudflare:workers';
import * as R from './rules.js';
import { PROTO, MIN_PROTO } from './version.js';
import WORDS from '../../words/words.txt';
import { wordList } from './words.js';

const DICT = wordList(WORDS);
const dict = () => DICT;

const CHAT_COUNT = 12, CHAT_GAP = 3000;
const KEEP_DONE = 7 * 86400e3, KEEP_IDLE = 30 * 86400e3;

async function playerId(key) {
  const h = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode('tile-table:' + key)));
  return 'p' + Array.from(h.slice(0, 9), b => b.toString(36).padStart(2, '0')).join('');
}
const watcherId = () => 'w' + crypto.randomUUID().replace(/-/g, '').slice(0, 16);

export class Table extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.d = null;
    // Pings are answered without waking the object.
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('{"t":"ping"}', '{"t":"pong"}'));
    ctx.blockConcurrencyWhile(async () => { this.d = (await ctx.storage.get('game')) || null; });
  }

  // ---------- Called by the Worker ----------
  async create(code, key, name) {
    if (this.d) return false;
    const pid = await playerId(key);
    this.d = R.newTable(code, pid, R.cleanName(name));
    await this.save();
    return true;
  }

  async summary() {
    const d = this.d; if (!d) return null;
    return {
      code: d.code, status: d.status, paused: !!d.paused, updatedAt: d.updatedAt, hostName: d.hostName,
      players: (d.players || d.seats || []).map(p => ({ name: p.name, score: p.score || 0 })),
      turn: d.status === 'playing' ? d.turn : null,
    };
  }

  async fetch(request) {
    const pair = new WebSocketPair();
    this.ctx.acceptWebSocket(pair[1]);
    pair[1].serializeAttachment({});
    return new Response(null, { status: 101, webSocket: pair[0] });
  }

  // ---------- Live connections ----------
  async webSocketMessage(ws, raw) {
    let m; try { m = JSON.parse(typeof raw === 'string' ? raw : new TextDecoder().decode(raw)); } catch { return; }
    if (!m || typeof m !== 'object') return;
    const me = ws.deserializeAttachment() || {};
    if (m.t === 'hello') return this.hello(ws, m);
    if (!me.id) return send(ws, { t: 'error', msg: 'Say hello first.' });
    const d = this.d; if (!d) return;

    if (me.role === 'watch') return; // watchers only listen

    if (m.t === 'act') {
      const err = R.act(d, me.id, m.action, m.action?.kind === 'play' ? dict() : null);
      if (err) return send(ws, { t: 'error', msg: err });
      const k = m.action?.kind;
      if (k === 'refuse' || k === 'remove') this.kick(String(m.action.id || ''));
      await this.changed();
      return;
    }
    if (m.t === 'rack?') return this.sendRack(ws);
    if (m.t === 'preview') return send(ws, { t: 'preview', ...R.preview(d, me.id, m.placed, dict()) });
    if (m.t === 'chat') {
      const p = (d.players || []).findIndex(x => x.id === me.id);
      const n = Number(m.m), now = Date.now();
      if (p < 0 || !Number.isInteger(n) || n < 0 || n >= CHAT_COUNT) return;
      if (now - (me.chatAt || 0) < CHAT_GAP - 300) return;
      ws.serializeAttachment({ ...me, chatAt: now });
      this.broadcast({ t: 'chat', p, m: n });
    }
  }

  async hello(ws, m) {
    const proto = Number(m.proto) || 0;
    if (proto < MIN_PROTO) {
      send(ws, { t: 'update', minProto: MIN_PROTO, msg: 'This table needs a newer version of Tile Table. Please update.' });
      return ws.close(4426, 'update');
    }
    const d = this.d;
    if (!d) { send(ws, { t: 'error', msg: 'No table with that code.' }); return ws.close(4404, 'no table'); }
    const base = { proto: Math.min(proto, PROTO), platform: String(m.platform || '').slice(0, 10) };
    if (m.role === 'watch') {
      const id = watcherId();
      ws.serializeAttachment({ ...base, id, role: 'watch' });
      send(ws, { t: 'welcome', you: { id, role: 'watch' }, proto: PROTO, serverTime: Date.now() });
      send(ws, this.stateMsg());
      this.broadcastState(); // watcher count changed
      return;
    }
    const key = String(m.key || '');
    if (key.length < 16 || key.length > 128) { send(ws, { t: 'error', msg: 'Bad hello.' }); return ws.close(4400, 'bad hello'); }
    const id = await playerId(key);
    const res = R.join(d, id, m.name);
    if (res === 'blocked') { send(ws, { t: 'blocked' }); return ws.close(4403, 'blocked'); }
    // Only one live connection per player: an older one (another tab, a dropped phone) is closed.
    for (const other of this.ctx.getWebSockets()) {
      if (other !== ws && other.deserializeAttachment()?.id === id) { try { other.close(4409, 'replaced'); } catch {} }
    }
    ws.serializeAttachment({ ...base, id, role: 'play' });
    send(ws, { t: 'welcome', you: { id, role: 'play' }, proto: PROTO, serverTime: Date.now() });
    if (res) await this.changed();
    else { send(ws, this.stateMsg()); this.sendRack(ws); this.broadcastState(); }
  }

  async webSocketClose(ws) { this.broadcastState(ws); }
  async webSocketError(ws) { this.broadcastState(ws); }

  // ---------- Clocks and clean-up ----------
  async alarm() {
    const d = this.d; if (!d) return;
    const now = Date.now();
    if (now >= this.expiresAt()) { await this.ctx.storage.deleteAll(); this.d = null; this.closeAll(); return; }
    if (R.tick(d, now)) await this.changed();
    else await this.schedule();
  }

  expiresAt() {
    const d = this.d;
    return (d.updatedAt || d.createdAt || 0) + (d.status === 'done' ? KEEP_DONE : KEEP_IDLE);
  }
  async schedule() {
    const due = this.d ? R.nextDeadline(this.d) : null;
    await this.ctx.storage.setAlarm(due != null ? Math.min(due, this.expiresAt()) : this.expiresAt());
  }

  // ---------- Sending ----------
  async changed() {
    const d = this.d;
    d.version = (d.version || 0) + 1;
    d.updatedAt = Date.now();
    if (d.log && d.log.length > 120) d.log = d.log.slice(-120);
    await this.save();
    // Racks first, so each player usually has theirs by the time the new board arrives.
    for (const ws of this.ctx.getWebSockets()) this.sendRack(ws);
    this.broadcastState();
  }
  async save() { await this.ctx.storage.put('game', this.d); await this.schedule(); }

  sockets(except) {
    return this.ctx.getWebSockets().filter(ws => ws !== except && ws.readyState === 1 && ws.deserializeAttachment()?.id);
  }
  stateMsg(except) {
    const online = [], seen = new Set(); let watching = 0;
    for (const ws of this.sockets(except)) {
      const a = ws.deserializeAttachment();
      if (a.role === 'watch') watching++;
      else if (!seen.has(a.id)) { seen.add(a.id); online.push(a.id); }
    }
    return { t: 'state', v: this.d.version || 0, serverTime: Date.now(), game: { ...R.publicView(this.d), online, watching } };
  }
  broadcastState(except) { if (this.d) this.broadcast(this.stateMsg(except), except); }
  broadcast(msg, except) { const s = JSON.stringify(msg); for (const ws of this.sockets(except)) { try { ws.send(s); } catch {} } }
  sendRack(ws) {
    const a = ws.deserializeAttachment(); const d = this.d;
    const p = a?.role === 'play' && d?.players?.find(x => x.id === a.id);
    if (p) send(ws, { t: 'rack', v: d.version || 0, rack: String(p.rack || '') });
  }
  kick(id) {
    for (const ws of this.ctx.getWebSockets()) {
      if (ws.deserializeAttachment()?.id === id) { send(ws, { t: 'blocked' }); try { ws.close(4403, 'blocked'); } catch {} }
    }
  }
  closeAll() { for (const ws of this.ctx.getWebSockets()) { try { ws.close(4410, 'table closed'); } catch {} } }
}

function send(ws, msg) { try { ws.send(JSON.stringify(msg)); } catch {} }
