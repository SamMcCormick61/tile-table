# Tile Table Online (work in progress)

The next version of Tile Table: a game server on Cloudflare, a web/PC client and a native Android app, all playing at the same tables. Nothing here changes the current game at the repo root (v9 at https://sammccormick61.github.io/tile-table/), which keeps working as it does today.

## Why a server

In v9 the host's browser runs the game and has to stay open. On an Android phone that breaks as soon as the host switches apps or the screen turns off. Here a small server runs the game instead, so anyone can close the app and come back, and web, app and TV players all join the same tables with the same codes.

## Layout

| Folder | What it holds |
|---|---|
| `PROTOCOL.md` | Every message between clients and the server, and the protocol version rule |
| `SETUP.md` | One-off Cloudflare and GitHub setup |
| `words/` | Word list for this version |
| `server/` | Cloudflare Worker plus one Durable Object per table (JavaScript). Holds all game rules |
| `web/` | Web/PC client, served by the same Worker so web and server always deploy together |
| `android/` | Native Kotlin + Jetpack Compose app. Open this folder in Android Studio |

## Rules live in one place

Only the server knows the rules, the bag and everyone's racks. The web client and the Android app show the game and send moves; they never check words or work out scores themselves (they ask the server for a score preview). So the two clients can't drift apart on rules.

## Decided

- Android app ID: `uk.co.sammccormick.tiletable`
- Server: Cloudflare Workers free plan to start
- Folder: `online/`, separate from the v9 game

## Progress

- `server/src/rules.js`: the v9 rules, copied as they are, plus the pieces the server needs (joining, pause and resume, score preview, public view, clock alarms instead of a 1-second tick). Run the tests with `cd online/server && npm test`.
- `server/src/index.js` and `server/src/table.js`: the Worker and the table object (live connections that sleep between moves, saving after each change, clock alarms, clean-up of old tables). `server/test/live.mjs` plays a short game against a running server: `npx wrangler dev`, then `node test/live.mjs`.
- Deploys automatically to https://tile-table.lefthanddrill.workers.dev when `online/server`, `online/web` or `online/words` change (`.github/workflows/deploy-online.yml`).
- `web/index.html`: the web/PC client. It is the v9 page with the networking swapped for one WebSocket to the server: no hosting in the browser, invite links `/t/CODE`, watch links `/watch/CODE`, the host gets **Pause and save** and **Carry on** buttons, and the table keeps going when the host closes the page. It still colours words red/green as you place tiles using the word list, but the server decides.
- `android/`: the Kotlin app. See `android/README.md` for how to try it on a phone. Built, and smoke-tested on an emulator against the live server, by `.github/workflows/android.yml`.
- `words/words.txt` is a copy of the v9 list for now. The switch to a public-domain list for the store is still to decide.
