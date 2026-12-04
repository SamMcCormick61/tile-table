# Tile Table Online protocol (draft for review)

How the web client and the Android app talk to the game server. Both clients follow exactly this file, which is what keeps them in step.

**Protocol version: 1**

## Addresses

The server and the web client share one address, for now `https://tile-table.<subdomain>.workers.dev` (a custom domain can come later).

| Path | What it is |
|---|---|
| `/` | Web client home screen |
| `/t/CODE` | Invite link to a table. Opens the Android app if installed, otherwise the web client |
| `/watch/CODE` | Watch link (TV layout, read-only) |
| `POST /api/tables` | Create a table. Body `{ key, name, proto }`. Reply `{ code }` |
| `GET /api/tables/CODE` | Short summary for the "Your games" list: status, players, scores, whose turn, last activity |
| `GET /api/version` | `{ proto, minProto, app }`, so a client can check before connecting |
| `wss://…/t/CODE/ws` | The live connection for one table |
| `/words.txt` | The word list, so the web client can colour words as you place tiles. The server still checks every move |
| `/.well-known/assetlinks.json` | Lets Android open invite links straight in the app |

Invite links change from v9's `#join=CODE` to `/t/CODE` because Android can only open links in an app by their path, not by the part after `#`. Table codes keep the v9 style (four letters).

## Who is who

- Each device makes a random secret **key** once and keeps it (browser storage, or app storage on Android). It is sent only to the server.
- The server works out a public **player id** from the key (a hash). Only the public id ever appears in the game state.
- In v9, ids were public, so anyone could pretend to be another player on the relay. With a secret key that is no longer possible.
- Watchers don't need a key or a name.

## Messages

All messages are JSON with a `t` field. One WebSocket per device per table.

### Client to server

| `t` | Fields | Meaning |
|---|---|---|
| `hello` | `proto`, `app`, `platform` (`web`/`android`), `role` (`play`/`watch`), `key`, `name` | First message after connecting. For `watch`, `key` and `name` are left out |
| `act` | `action` | A game action, same kinds as v9 (below) |
| `preview` | `placed` | Tiles placed but not yet played. Server answers with the score, or why it isn't a valid move. Doesn't change the game |
| `chat` | `m` | Quick chat preset number (0 to 11, same list as v9) |
| `rack?` | | Ask for your rack again (if it went missing). Server answers with `rack` |
| `ping` | | Keep-alive. The server answers `pong` without waking the game up, which costs nothing |

Action kinds (unchanged from v9): `start`, `timer`, `layout`, `approve`, `admit`, `refuse`, `remove`, `leave`, `play`, `pass`, `swap`, `skip`, `end`, `pause`. New: `resume` (reopen a paused game).

### Server to client

| `t` | Fields | Meaning |
|---|---|---|
| `welcome` | `you` (public id, role), `proto`, `serverTime` | Connection accepted. `serverTime` lets clocks count down correctly on each device |
| `state` | `v`, `game` | The public game: board, scores, rack sizes, bag size, log, seats, timers, who is online, watcher count. Never anyone's tiles. Sent after every change |
| `rack` | `v`, `rack` | Your own tiles, only to you, tagged with the state version it belongs to |
| `preview` | `ok`, `score`, `words`, `reason` | Answer to a `preview` |
| `chat` | `p`, `m` | Someone at seat `p` sent preset `m`. Players and watchers get it |
| `error` | `msg` | An action was refused, with a message to show (for example "Not in the word list: QX") |
| `blocked` | | The host turned you away or removed you |
| `update` | `minProto`, `msg` | Your client is too old to play. The web client reloads; the app opens the Google Play update prompt |
| `pong` | | Answer to `ping` |

## Versions

- **App version** (v10, v11, …) is what players see next to the logo. Web and app can differ.
- **Protocol version** (the number at the top of this file) changes only when a message here changes.
- The server accepts any client from `minProto` up to `proto`. Web and app players on different app versions can share a table as long as both are in that range.
- Releases go server first. The server keeps accepting the previous protocol for a few weeks so app players have time to update from Google Play, then `minProto` moves up.

## What the server takes over from the v9 host

- **Checking every move** and the word list, dealing tiles, scoring and the end of the game.
- **Clocks.** The server notes when each turn started and sets an alarm for when time runs out. Devices count down on their own screen, so there is no 1-second tick on the server.
- **Who is online.** The server sees who is connected, so the v9 heartbeat and the "host is away" warning go away.
- **Saving and pausing.** Each table is saved on the server after every turn. Paused games can be reopened from any device. Finished games are deleted after 7 days, and untouched games after 30 days.
- **Host controls** (board, timer, who can join, let in, turn away, remove, skip, end, pause) still belong to whoever created the table. The host no longer needs to be online for the game to continue.

## Open questions for Sam

1. Who can **resume** a paused game: only the host (as in v9), or any seated player?
2. If the host leaves for good mid-game, should host controls pass to the next player?
