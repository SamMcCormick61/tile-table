// A second player for the emulator smoke test: joins table CODE on the live server and stays for a while.
const [code, secs = '90'] = process.argv.slice(2);
const ws = new WebSocket(`wss://tile-table.lefthanddrill.workers.dev/t/${code}/ws`);
ws.onopen = () => ws.send(JSON.stringify({ t: 'hello', proto: 1, platform: 'test', role: 'play', key: 'smoke-guest-' + Date.now() + '-xxxxxxxx', name: 'Guest' }));
ws.onmessage = e => { const m = JSON.parse(e.data); if (m.t !== 'state') console.log('guest got', m.t); };
setTimeout(() => process.exit(0), Number(secs) * 1000);
