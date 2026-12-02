package uk.co.sammccormick.tiletable

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

enum class Screen { HOME, CONNECTING, TABLE }

data class RackTile(val id: Int, val ch: Char)
data class Pending(val tileId: Int, val ch: Char, val blank: Boolean)
data class Preview(val ok: Boolean, val score: Int, val words: List<String>, val bad: List<String>, val reason: String)
data class Chat(val seat: Int, val index: Int, val at: Long)
data class SavedGame(val code: String, val at: Long, val status: String, val paused: Boolean, val names: List<String>)

data class UiState(
    val screen: Screen = Screen.HOME,
    val name: String = "",
    val code: String = "",
    val watching: Boolean = false,
    val connectMsg: String = "",
    val me: String = "",
    val game: Game? = null,
    val rack: List<RackTile> = emptyList(),
    val pending: Map<Int, Pending> = emptyMap(),
    val selected: Int? = null,
    val swapMode: Boolean = false,
    val swapSel: Set<Int> = emptySet(),
    val preview: Preview? = null,
    val busy: Boolean = false,
    val chats: List<Chat> = emptyList(),
    val update: String? = null,
    val games: List<SavedGame> = emptyList(),
    val connected: Boolean = false,
    val skew: Long = 0,
    val inviteCode: String = "",
) {
    val myIndex: Int get() = if (watching) -1 else game?.players?.indexOfFirst { it.id == me } ?: -1
    val isHost: Boolean get() = !watching && game != null && game.hostId == me
    val playing: Boolean get() = game?.status == "playing" && !game.paused
    val myTurn: Boolean get() = playing && myIndex >= 0 && game!!.turn == myIndex
}

/**
 * Talks to the game server (see online/PROTOCOL.md) and holds everything the screens show.
 * The server runs the game; this only sends what the player does and shows what comes back.
 */
class TableModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("tiletable", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(12, TimeUnit.SECONDS)
        .build()

    private val _ui = MutableStateFlow(UiState(name = prefs.getString("name", "") ?: "", me = prefs.getString("me", "") ?: "", games = loadGames()))
    val ui: StateFlow<UiState> = _ui
    private val _toasts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toasts: SharedFlow<String> = _toasts

    // The secret that identifies this phone to the server. The server turns it into our public id.
    private val key: String = prefs.getString("key", null)?.takeIf { it.length >= 24 } ?: run {
        val b = ByteArray(24).also { SecureRandom().nextBytes(it) }
        val k = b.joinToString("") { "%02x".format(it) }
        prefs.edit().putString("key", k).apply(); k
    }

    private var ws: WebSocket? = null
    private var wantCode: String? = null
    private var retry = 0
    private var retryJob: Job? = null
    private var nextTileId = 1
    private var rackMsg: Pair<Int, String>? = null

    private fun toast(s: String) { _toasts.tryEmit(s) }

    fun setName(n: String) {
        val name = n.take(16)
        _ui.update { it.copy(name = name) }
        prefs.edit().putString("name", name).apply()
    }
    private fun nick() = _ui.value.name.trim().ifEmpty { "Player" }

    // ---------- Starting, joining, leaving ----------
    fun createTable() {
        if (_ui.value.connectMsg.isNotEmpty() && _ui.value.screen == Screen.CONNECTING) return
        _ui.update { it.copy(screen = Screen.CONNECTING, connectMsg = "Setting up your table…") }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val body = JSONObject().put("key", key).put("name", nick()).put("proto", BuildConfig.PROTO).toString()
                    http.newCall(
                        Request.Builder().url(BuildConfig.SERVER + "/api/tables")
                            .post(body.toRequestBody("application/json".toMediaType())).build()
                    ).execute().use { r -> r.code to JSONObject(r.body?.string() ?: "{}") }
                }
            }
            val (status, j) = res.getOrElse {
                toast("Couldn't reach the server. Check your connection and try again.")
                _ui.update { it.copy(screen = Screen.HOME) }; return@launch
            }
            if (j.optBoolean("update")) { _ui.update { it.copy(update = j.optString("error"), screen = Screen.HOME) }; return@launch }
            val code = j.optString("code")
            if (status != 200 || code.isEmpty()) {
                toast(j.optString("error", "Couldn't start a table. Try again."))
                _ui.update { it.copy(screen = Screen.HOME) }; return@launch
            }
            connect(code, watch = false, resuming = false)
        }
    }

    fun join(raw: String, watch: Boolean = false) {
        val code = raw.trim().uppercase()
        if (!Regex("^[A-Z]{4}$").matches(code)) { toast("Table codes are four letters."); return }
        if (!watch && _ui.value.name.isBlank()) { toast("Type your name first."); return }
        connect(code, watch, resuming = false)
    }

    fun open(code: String) = connect(code, watch = false, resuming = true)

    /** An invite link was opened. Join straight away if we know the player's name, otherwise fill in the code. */
    fun pendingInvite(code: String) {
        if (_ui.value.name.isNotBlank()) connect(code, watch = false, resuming = false)
        else { _ui.update { it.copy(inviteCode = code) }; toast("Type your name, then tap Join.") }
    }

    private fun connect(code: String, watch: Boolean, resuming: Boolean) {
        closeSocket()
        wantCode = code; retry = 0; rackMsg = null
        _ui.update {
            it.copy(
                screen = Screen.CONNECTING, code = code, watching = watch, game = null, rack = emptyList(),
                pending = emptyMap(), selected = null, swapMode = false, swapSel = emptySet(), preview = null, busy = false,
                chats = emptyList(),
                connectMsg = if (resuming) "Reopening table $code…" else if (watch) "Looking for table $code…" else "Joining table $code…",
            )
        }
        openSocket(code, watch)
    }

    fun leave() {
        if (!_ui.value.watching) send(JSONObject().put("t", "act").put("action", JSONObject().put("kind", "leave")))
        val g = _ui.value.game
        if (g != null && g.status == "lobby" && g.hostId != _ui.value.me) forget(g.code)
        wantCode = null
        val old = ws; ws = null
        viewModelScope.launch { delay(300); old?.close(1000, "bye") }
        retryJob?.cancel()
        _ui.update { UiState(name = it.name, me = it.me, games = loadGames(), update = it.update) }
    }

    private fun closeSocket() {
        retryJob?.cancel()
        ws?.close(1000, "bye"); ws = null
    }

    private fun openSocket(code: String, watch: Boolean) {
        if (wantCode != code) return
        val url = BuildConfig.SERVER.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/t/$code/ws"
        val socket = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (ws !== webSocket) return
                retry = 0
                val hello = JSONObject().put("t", "hello").put("proto", BuildConfig.PROTO).put("app", BuildConfig.VERSION_NAME)
                    .put("platform", "android").put("role", if (watch) "watch" else "play")
                if (!watch) hello.put("key", key).put("name", nick())
                webSocket.send(hello.toString())
                _ui.update { it.copy(connected = true) }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (ws !== webSocket) return
                val m = runCatching { JSONObject(text) }.getOrNull() ?: return
                viewModelScope.launch { onServer(m, code, watch) }
            }
            override fun onClosed(webSocket: WebSocket, code2: Int, reason: String) { closed(webSocket, code2, code, watch) }
            override fun onClosing(webSocket: WebSocket, code2: Int, reason: String) { webSocket.close(code2, null) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { closed(webSocket, 0, code, watch) }
        })
        ws = socket
    }

    private fun closed(socket: WebSocket, closeCode: Int, code: String, watch: Boolean) {
        viewModelScope.launch {
            if (ws !== socket) return@launch
            ws = null
            _ui.update { it.copy(connected = false) }
            when (closeCode) {
                4404 -> { toast("No table with code $code. Check the code."); if (!watch) forget(code); goHome(); return@launch }
                4403 -> { turnedAway(code); return@launch }
                4409 -> { toast("This table is open on another device."); goHome(); return@launch }
                4410 -> { toast("This table has closed."); forget(code); goHome(); return@launch }
                4426 -> return@launch
            }
            if (wantCode != code) return@launch
            if (_ui.value.screen == Screen.TABLE) toast("Connection dropped. Reconnecting…")
            val wait = minOf(15000L, 1000L shl minOf(retry++, 4))
            retryJob = viewModelScope.launch { delay(wait); openSocket(code, watch) }
        }
    }

    private fun goHome() {
        wantCode = null; retryJob?.cancel(); ws?.close(1000, "bye"); ws = null
        _ui.update { UiState(name = it.name, me = it.me, games = loadGames(), update = it.update) }
    }
    private fun turnedAway(code: String) {
        forget(code); goHome()
        toast("The host didn't let you in to this table.")
    }

    private fun send(m: JSONObject): Boolean = ws?.send(m.toString()) ?: false

    // ---------- Messages from the server ----------
    private fun onServer(m: JSONObject, code: String, watch: Boolean) {
        when (m.optString("t")) {
            "welcome" -> {
                val you = m.optJSONObject("you")
                if (!watch && you != null) {
                    val id = you.optString("id"); prefs.edit().putString("me", id).apply()
                    _ui.update { it.copy(me = id) }
                }
                _ui.update { it.copy(skew = m.optLong("serverTime", System.currentTimeMillis()) - System.currentTimeMillis()) }
            }
            "state" -> {
                val g = runCatching { Game.parse(m) }.getOrNull() ?: return
                if (g.code != code) return
                setGame(g)
                if (!watch) remember(g)
            }
            "rack" -> if (!watch) {
                val v = m.optInt("v")
                if ((rackMsg?.first ?: -1) > v) return
                rackMsg = v to m.optString("rack")
                if (_ui.value.game?.version == v) syncRack(m.optString("rack"))
            }
            "preview" -> _ui.update {
                it.copy(preview = Preview(
                    m.optBoolean("ok"), m.optInt("score"),
                    m.optJSONArray("words")?.let { a -> (0 until a.length()).map { i -> a.optJSONObject(i)?.optString("text") ?: "" } } ?: emptyList(),
                    m.optJSONArray("bad")?.let { a -> (0 until a.length()).map { i -> a.optString(i) } } ?: emptyList(),
                    m.optString("reason"),
                ))
            }
            "chat" -> {
                val c = Chat(m.optInt("p"), m.optInt("m"), System.currentTimeMillis())
                _ui.update { it.copy(chats = (it.chats + c).takeLast(3)) }
                viewModelScope.launch { delay(5000); _ui.update { s -> s.copy(chats = s.chats - c) } }
            }
            "error" -> { _ui.update { it.copy(busy = false) }; toast(m.optString("msg", "That did not work.")) }
            "blocked" -> turnedAway(code)
            "update" -> _ui.update { it.copy(update = m.optString("msg", "Please update Tile Table from Google Play.")) }
        }
    }

    private fun setGame(g: Game) {
        val prev = _ui.value.game
        val me = _ui.value.me
        val ownPlay = prev != null && g.version > prev.version && g.lastMoveBy == me && g.log.lastOrNull()?.kind == "play"
        _ui.update { s ->
            if (ownPlay) {
                // Our play went through: those tiles are on the board now.
                val used = s.pending.values.map { it.tileId }.toSet()
                s.copy(screen = Screen.TABLE, game = g, busy = false, rack = s.rack.filter { it.id !in used },
                    pending = emptyMap(), preview = null, selected = null, skew = g.serverTime - System.currentTimeMillis())
            } else {
                // Tiles placed on squares that someone else has just filled go back to the rack.
                val pend = s.pending.filterKeys { g.board.getOrElse(it) { '.' } == '.' }
                s.copy(screen = Screen.TABLE, game = g, busy = false, pending = pend,
                    preview = if (pend == s.pending) s.preview else null,
                    skew = g.serverTime - System.currentTimeMillis())
            }
        }
        rackMsg?.let { (rv, r) -> if (rv == g.version) syncRack(r) }
        if (prev != null && g.version > prev.version && g.lastMoveBy != me) {
            g.log.lastOrNull()?.let { e -> describe(e, g).takeIf { it.isNotEmpty() }?.let(::toast) }
        }
        if (_ui.value.pending.isNotEmpty() && prev?.board != g.board) requestPreview()
    }

    // Keeps the player's own order of tiles when the rack changes, like the web version.
    // The rack list holds every tile, including those placed on the board but not yet played.
    private fun syncRack(letters: String) {
        _ui.update { s ->
            val want = letters.toMutableList()
            val kept = s.rack.filter { want.remove(it.ch) }.toMutableList()
            for (ch in want) kept.add(RackTile(nextTileId++, ch))
            s.copy(rack = kept, pending = s.pending.filterValues { p -> kept.any { it.id == p.tileId } })
        }
    }

    // ---------- Placing tiles ----------
    fun visibleRack(s: UiState): List<RackTile> {
        val used = s.pending.values.map { it.tileId }.toSet()
        return s.rack.filter { it.id !in used }
    }

    fun selectTile(id: Int) {
        val s = _ui.value
        if (s.swapMode) { _ui.update { it.copy(swapSel = if (id in it.swapSel) it.swapSel - id else it.swapSel + id) }; return }
        _ui.update { it.copy(selected = if (it.selected == id) null else id) }
    }

    /** Tap on a board square: put the selected tile there, or take a pending tile back. Returns true if a blank needs a letter. */
    fun tapCell(i: Int, blankLetter: Char? = null): Boolean {
        val s = _ui.value; val g = s.game ?: return false
        if (!s.playing || s.myIndex < 0 || s.swapMode) return false
        s.pending[i]?.let { p ->
            _ui.update { it.copy(pending = it.pending - i, selected = p.tileId) }; requestPreview(); return false
        }
        if (g.board.getOrElse(i) { 'x' } != '.') return false
        val tile = s.rack.firstOrNull { it.id == s.selected } ?: return false
        if (tile.ch == '?' && blankLetter == null) return true
        val p = if (tile.ch == '?') Pending(tile.id, blankLetter!!.lowercaseChar(), true) else Pending(tile.id, tile.ch, false)
        _ui.update { it.copy(pending = it.pending + (i to p), selected = null) }
        requestPreview()
        return false
    }

    /** Drag and drop: put a rack tile (or a tile lifted off the board) on square i. Returns true if a blank needs a letter. */
    fun dropTile(tileId: Int, i: Int, blankLetter: Char? = null): Boolean {
        val s = _ui.value; val g = s.game ?: return false
        if (!s.playing || s.myIndex < 0 || s.swapMode) return false
        if (g.board.getOrElse(i) { 'x' } != '.') return false
        val tile = s.rack.firstOrNull { it.id == tileId } ?: return false
        if (tile.ch == '?' && blankLetter == null) return true
        val p = if (tile.ch == '?') Pending(tile.id, blankLetter!!.lowercaseChar(), true) else Pending(tile.id, tile.ch, false)
        // A tile already on that square goes back to the rack.
        _ui.update { st -> st.copy(pending = st.pending.filterValues { it.tileId != tileId } + (i to p), selected = null) }
        requestPreview()
        return false
    }

    /** Picks up a tile placed (but not yet played) on square i, so it can be dragged somewhere else. */
    fun liftPending(i: Int): Int? {
        val p = _ui.value.pending[i] ?: return null
        _ui.update { it.copy(pending = it.pending - i, selected = null) }
        requestPreview()
        return p.tileId
    }

    /** Moves a tile to another spot in the rack (index among the tiles showing in the rack). */
    fun moveInRack(tileId: Int, toIndex: Int) {
        _ui.update { st ->
            val tile = st.rack.firstOrNull { it.id == tileId } ?: return@update st
            val shown = visibleRack(st).filter { it.id != tileId }
            val at = toIndex.coerceIn(0, shown.size)
            val newShown = shown.toMutableList().apply { add(at, tile) }
            val hidden = st.rack.filter { t -> newShown.none { it.id == t.id } }
            st.copy(rack = newShown + hidden, selected = null)
        }
    }

    fun recall() { _ui.update { it.copy(pending = emptyMap(), selected = null, preview = null) } }
    fun shuffle() { _ui.update { it.copy(rack = it.rack.shuffled()) } }

    private fun placed(s: UiState): JSONArray {
        val a = JSONArray()
        for ((i, p) in s.pending) a.put(JSONObject().put("i", i).put("ch", p.ch.toString()).put("blank", p.blank))
        return a
    }
    private fun requestPreview() {
        val s = _ui.value
        if (s.pending.isEmpty()) { _ui.update { it.copy(preview = null) }; return }
        send(JSONObject().put("t", "preview").put("placed", placed(s)))
    }

    // ---------- Actions ----------
    private fun act(action: JSONObject): Boolean {
        if (!send(JSONObject().put("t", "act").put("action", action))) { toast("Not connected right now. Reconnecting…"); return false }
        _ui.update { it.copy(busy = true) }
        viewModelScope.launch { delay(10000); if (_ui.value.busy) { _ui.update { it.copy(busy = false) }; toast("The server didn't answer. Try again.") } }
        return true
    }
    private fun kind(k: String) = JSONObject().put("kind", k)

    fun play() {
        val s = _ui.value
        if (!s.myTurn || s.busy) return
        if (s.pending.isEmpty()) { toast("Tap a tile, then tap a square on the board."); return }
        act(kind("play").put("placed", placed(s)))
    }
    fun pass() { if (_ui.value.myTurn) act(kind("pass")) }
    fun toggleSwap() { _ui.update { it.copy(swapMode = !it.swapMode, swapSel = emptySet(), pending = emptyMap(), selected = null, preview = null) } }
    fun swap() {
        val s = _ui.value
        if (!s.myTurn) return
        val chars = s.rack.filter { it.id in s.swapSel }.map { it.ch.toString() }
        if (chars.isEmpty()) { toast("Tap the tiles you want to swap."); return }
        if ((s.game?.bagCount ?: 0) < 7) { toast("Swapping needs at least 7 tiles left in the bag."); return }
        if (act(kind("swap").put("chars", JSONArray(chars)))) _ui.update { it.copy(swapMode = false, swapSel = emptySet()) }
    }
    fun start() = act(kind("start"))
    fun setLayout(k: String) = act(kind("layout").put("choice", k))
    fun setTimer(k: String) = act(kind("timer").put("choice", k))
    fun setApprove(on: Boolean) = act(kind("approve").put("on", on))
    fun admit(id: String) = act(kind("admit").put("id", id))
    fun refuse(id: String) = act(kind("refuse").put("id", id))
    fun remove(id: String) = act(kind("remove").put("id", id))
    fun skip() = act(kind("skip"))
    fun endGame() = act(kind("end"))
    fun pause() = act(kind("pause"))
    fun resume() = act(kind("resume"))
    fun chat(i: Int) { if (!send(JSONObject().put("t", "chat").put("m", i))) toast("Not connected right now. Reconnecting…") }

    // ---------- Your games (kept on this phone) ----------
    private fun loadGames(): List<SavedGame> = runCatching {
        val a = JSONArray(prefs.getString("games", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            SavedGame(o.getString("code"), o.optLong("at"), o.optString("status"), o.optBoolean("paused"),
                o.optJSONArray("names")?.let { n -> (0 until n.length()).map { n.optString(it) } } ?: emptyList())
        }
    }.getOrDefault(emptyList())

    private fun saveGames(list: List<SavedGame>) {
        val a = JSONArray()
        for (x in list.take(12)) a.put(JSONObject().put("code", x.code).put("at", x.at).put("status", x.status).put("paused", x.paused).put("names", JSONArray(x.names)))
        prefs.edit().putString("games", a.toString()).apply()
        _ui.update { it.copy(games = list.take(12)) }
    }
    private fun remember(g: Game) {
        val names = (if (g.players.isNotEmpty()) g.players.map { it.name } else g.seats.map { it.name }).take(4)
        saveGames(listOf(SavedGame(g.code, System.currentTimeMillis(), g.status, g.paused, names)) + loadGames().filter { it.code != g.code })
    }
    fun forget(code: String) = saveGames(loadGames().filter { it.code != code })

    fun inviteLink(code: String) = BuildConfig.SERVER + "/t/" + code
    fun watchLink(code: String) = BuildConfig.SERVER + "/watch/" + code

    override fun onCleared() { closeSocket() }
}
