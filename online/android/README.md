# Tile Table for Android

Native Kotlin + Jetpack Compose app. App ID `uk.co.sammccormick.tiletable`. It plays on the same server as the web version (`BuildConfig.SERVER` in `app/build.gradle.kts`), so phone and web players share tables.

## Try it on your phone

**With Android Studio (recommended):**
1. In Android Studio, **File > Open** and pick this `online/android` folder. Let it finish syncing (it downloads what it needs the first time).
2. On the phone, turn on **Developer options** (Settings > About phone > tap *Build number* 7 times), then **USB debugging**, and plug it in.
3. Pick the phone at the top of Android Studio and press the green ▶ Run button.

**Without Android Studio:** every push builds a test APK. Open the latest *Android app* run under the repo's **Actions** tab, download **tile-table-debug-apk** from *Artifacts*, unzip it, copy `app-debug.apk` to the phone and open it (Android asks you to allow installing from that app once).

## What's in it

- `TableModel.kt`: the connection to the server (see `../PROTOCOL.md`), reconnecting, the rack, placing tiles, actions, "Your games".
- `Model.kt`: the board layouts (look only), timer and chat lists, and reading the game the server sends.
- `ui/`: the screens, in the web version's colours.

Rules, scoring and the word list live only on the server. The app asks the server for a score preview as you place tiles.

## Checks

GitHub builds the app on every change, then starts it on an Android emulator, types a name, starts a table on the live server and checks the lobby appears (`smoke.sh`).

## Not done yet

- Release signing and the Play Store bundle (`.aab`).
- Verified invite links: the server needs to publish `/.well-known/assetlinks.json` with the release signing key's fingerprint. Until then Android asks which app should open a `/t/CODE` link.
- In-app update prompt (Google Play's in-app updates library). For now an "Update" bar links to the Play Store listing.
- Watching (TV mode) in the app. TVs use the web watch link; the app's lobby has a *Show on TV* button that shares it.
- Dragging tiles. For now you tap a tile, then a square.
