// Tile Table Online: the Worker in front of everything. It answers the small HTTP API, hands each table's live
// connection to that table's Durable Object, and serves the web client. See ../../PROTOCOL.md.
import { genCode } from './rules.js';
import { PROTO, MIN_PROTO, APP_VERSION } from './version.js';
import WORDS from '../../words/words.txt';
export { Table } from './table.js';

const CODE = /^[A-Z]{4}$/;
const json = (body, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { 'content-type': 'application/json', 'cache-control': 'no-store' },
});

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;

    // The word list, for the web client's red/green word hints. The server still checks every move itself.
    if (path === '/words.txt') return new Response(WORDS, { headers: { 'content-type': 'text/plain; charset=utf-8', 'cache-control': 'public, max-age=86400' } });

    if (path === '/api/version') return json({ proto: PROTO, minProto: MIN_PROTO, app: APP_VERSION });

    if (path === '/api/tables' && request.method === 'POST') {
      let body; try { body = await request.json(); } catch { return json({ error: 'Bad request.' }, 400); }
      const key = String(body?.key || '');
      if (key.length < 16 || key.length > 128) return json({ error: 'Bad request.' }, 400);
      if (!(Number(body?.proto) >= MIN_PROTO)) return json({ error: 'Please update Tile Table to start a table.', update: true }, 426);
      // Try a few codes in case one is already in use.
      for (let k = 0; k < 6; k++) {
        const code = genCode();
        if (await table(env, code).create(code, key, body?.name)) return json({ code });
      }
      return json({ error: 'Could not find a free table code. Try again.' }, 503);
    }

    let m = path.match(/^\/api\/tables\/([A-Z]{4})$/);
    if (m && request.method === 'GET') {
      const s = await table(env, m[1]).summary();
      return s ? json(s) : json({ error: 'No table with that code.' }, 404);
    }

    m = path.match(/^\/t\/([A-Za-z]{4})\/ws$/);
    if (m) {
      if (request.headers.get('Upgrade') !== 'websocket') return json({ error: 'Expected a WebSocket.' }, 426);
      return table(env, m[1].toUpperCase()).fetch(request);
    }

    // Invite and watch links show the web client, which reads the code from the address.
    if (/^\/(t|watch)\/[A-Za-z]{4}\/?$/.test(path)) {
      return env.ASSETS.fetch(new Request(new URL('/', url), request));
    }
    return env.ASSETS.fetch(request);
  },
};

function table(env, code) {
  if (!CODE.test(code)) throw new Error('bad code');
  return env.TABLE.get(env.TABLE.idFromName(code));
}
