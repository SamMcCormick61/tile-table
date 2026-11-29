# Tile Table

A crossword tile game for 2 to 4 players, each on their own device. Two boards to pick from, official-style scoring, and the TWL06 tournament word list.

**Play:** https://sammccormick61.github.io/tile-table/

## How it works

- The host taps **Start a new table** and shares the four-letter code (or the invite link).
- **Board:** in the lobby the host picks the board. **Tile Table 16×16** (the default) has its own premium-square positions, 112 tiles, some different tile values (G 3, H 3, J 9, U 2, V 5, Y 3) and four ◆ start squares in the middle with no bonus; the first word must cover one of them. **Classic 15×15** has the standard positions, 100 tiles and the standard values. Both use the same labels and colours: 3W plum, 2W coral, 3L teal, 2L mint. Games saved before v8 resume on Classic.
- Friends open the page, type their name and the code, and join. No accounts needed.
- **Who can join:** in the lobby the host picks **Anyone with the code** (the default) or **I approve each player**. With approval on, newcomers appear under *Asking to join* and wait until the host taps **Let in** or **Turn away**. The host can also **Remove** a seated player before the game starts. Turned-away and removed players can't ask again at that table. Players who already have a seat rejoin without approval after a reload, a dropped connection or a paused game. Watchers don't need approval, since the board is visible to anyone with the code.
- Anyone can **watch** with the code (or a watch link): they see the board, scores, timers and moves, but never anyone's tiles, and they don't take a seat. On a wide screen such as a TV, the board and scores fill the screen and each move is announced in a big banner.
- **Quick chat:** tap 💬 next to your tiles to send a preset message or emoji (Well done!, I was going there!, 😠, 😄 and more). It pops up over the board for everyone, watchers included, for 5 seconds. Each player can send one every 3 seconds.
- The host's browser runs the game. Every player connects out to a public relay ([HiveMQ's public MQTT broker](https://www.hivemq.com/mqtt/public-mqtt-broker/)) over a secure WebSocket, which works on mobile data and strict Wi-Fi. The host keeps the page open until the game ends; if anyone reloads, they rejoin where they left off. The game state the host shares leaves out everyone's tiles and the bag; each player is sent their own tiles privately.

## Files

- `index.html` - the whole game (rules, scoring, board, networking)
- `words.txt` - word list (TWL06 plus QI, ZA, OK, EW, ZEN)
- `mqtt.min.js` - MQTT.js 5.10.1 (MIT license), bundled so the page has no build step
