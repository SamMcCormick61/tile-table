package uk.co.sammccormick.tiletable

import org.json.JSONArray
import org.json.JSONObject

// What the app needs to draw a board. The rules themselves live only on the server; this is the look:
// where the premium squares are, the start squares and the tile values printed on each tile.
// Same numbers as LAYOUTS in online/server/src/rules.js.
enum class Prem { NONE, TW, DW, TL, DL }

class Layout(
    val key: String,
    val label: String,
    val n: Int,
    val centers: Set<Int>,
    val prem: Array<Prem>,
    val values: Map<Char, Int>,
)

private fun premiums(n: Int, spec: List<Pair<Prem, List<Pair<Int, Int>>>>): Array<Prem> {
    val p = Array(n * n) { Prem.NONE }
    val m = n - 1
    for ((type, base) in spec) for ((r, c) in base) for ((a, b) in listOf(r to c, c to r))
        for (rr in listOf(a, m - a)) for (cc in listOf(b, m - b)) p[rr * n + cc] = type
    return p
}

private fun values(s: String): Map<Char, Int> =
    s.split(",").associate { it.substringBefore(":").first() to it.substringAfter(":").toInt() }

val LAYOUTS: Map<String, Layout> = mapOf(
    "tiletable" to Layout(
        "tiletable", "Tile Table 16×16", 16, setOf(119, 120, 135, 136),
        premiums(16, listOf(
            Prem.TW to listOf(0 to 5),
            Prem.DW to listOf(1 to 1, 2 to 4, 5 to 5),
            Prem.TL to listOf(0 to 0, 4 to 7),
            Prem.DL to listOf(0 to 2, 2 to 7, 6 to 6, 7 to 5),
        )),
        values("A:1,B:3,C:3,D:2,E:1,F:4,G:3,H:3,I:1,J:9,K:5,L:1,M:3,N:1,O:1,P:3,Q:10,R:1,S:1,T:1,U:2,V:5,W:4,X:8,Y:3,Z:10,?:0"),
    ),
    "classic" to Layout(
        "classic", "Classic 15×15", 15, setOf(112),
        premiums(15, listOf(
            Prem.TW to listOf(0 to 0, 0 to 7),
            Prem.DW to listOf(1 to 1, 2 to 2, 3 to 3, 4 to 4, 7 to 7),
            Prem.TL to listOf(1 to 5, 5 to 5),
            Prem.DL to listOf(0 to 3, 2 to 6, 3 to 7, 6 to 6),
        )),
        values("A:1,B:3,C:3,D:2,E:1,F:4,G:2,H:4,I:1,J:8,K:5,L:1,M:3,N:1,O:1,P:3,Q:10,R:1,S:1,T:1,U:1,V:4,W:4,X:8,Y:4,Z:10,?:0"),
    ),
)
fun layoutOf(key: String?): Layout = LAYOUTS[key] ?: LAYOUTS.getValue("classic")

// Timer choices, same keys as the server's TIMERS.
val TIMER_CHOICES = listOf(
    "off" to "No timer",
    "move" to "2 min per move",
    "quick" to "Quick 15 + 5",
    "standard" to "Standard 25 + 10",
    "long" to "Long 45 + 15",
)

// Quick chat presets, same order as the web version (the server only passes on the number).
val CHAT = listOf(
    "👏" to "Well done!", "😤" to "I was going there!", "😠" to "", "😄" to "",
    "😂" to "", "😱" to "Wow!", "🤔" to "Thinking…", "⏳" to "Hurry up!",
    "🍀" to "Good luck!", "😅" to "Oops", "🙏" to "Thanks", "👋" to "Good game",
)

data class Seat(val id: String, val name: String)

data class Player(
    val id: String, val name: String, val score: Int, val rackCount: Int,
    val clock: Long, val penalty: Int, val out: Boolean, val adj: Int,
)

data class LogEntry(
    val kind: String, val p: Int, val words: List<String>, val score: Int, val bingo: Boolean, val n: Int,
    val reason: String,
)

data class Timer(val mode: String, val main: Long, val over: Long, val move: Long, val label: String)

// The public game, as the server sends it in a "state" message. Never contains anyone's tiles.
data class Game(
    val version: Int,
    val code: String,
    val status: String, // lobby, playing, done
    val layout: Layout,
    val hostId: String,
    val hostName: String,
    val seats: List<Seat>,
    val waiting: List<Seat>,
    val approve: Boolean,
    val timerChoice: String,
    val players: List<Player>,
    val board: String,
    val turn: Int,
    val bagCount: Int,
    val log: List<LogEntry>,
    val lastMoveBy: String,
    val lastMoveCells: Set<Int>,
    val timer: Timer?,
    val turnStart: Long,
    val paused: Boolean,
    val endReason: String,
    val outIdx: Int,
    val online: Set<String>,
    val watching: Int,
    val serverTime: Long,
) {
    companion object {
        fun parse(msg: JSONObject): Game {
            val g = msg.getJSONObject("game")
            val layout = layoutOf(g.optString("layout", "classic"))
            val lm = g.optJSONObject("lastMove")
            val t = g.optJSONObject("timer")
            return Game(
                version = msg.optInt("v", g.optInt("version")),
                code = g.optString("code"),
                status = g.optString("status", "lobby"),
                layout = layout,
                hostId = g.optString("hostId"),
                hostName = g.optString("hostName"),
                seats = seats(g.optJSONArray("seats")),
                waiting = seats(g.optJSONArray("waiting")),
                approve = g.optBoolean("approve"),
                timerChoice = g.optString("timerChoice", "off"),
                players = objs(g.optJSONArray("players")).map {
                    Player(
                        it.optString("id"), it.optString("name"), it.optInt("score"), it.optInt("rackCount"),
                        it.optLong("clock"), it.optInt("penalty"), it.optBoolean("out"), it.optInt("adj"),
                    )
                },
                board = g.optString("board", "").ifEmpty { ".".repeat(layout.n * layout.n) },
                turn = g.optInt("turn"),
                bagCount = g.optInt("bagCount"),
                log = objs(g.optJSONArray("log")).map {
                    LogEntry(
                        it.optString("kind"), it.optInt("p", -1), strings(it.optJSONArray("words")), it.optInt("score"),
                        it.optBoolean("bingo"), it.optInt("n"), it.optString("reason"),
                    )
                },
                lastMoveBy = lm?.optString("by") ?: "",
                lastMoveCells = lm?.optJSONArray("cells")?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() } ?: emptySet(),
                timer = t?.let { Timer(it.optString("mode"), it.optLong("main"), it.optLong("over"), it.optLong("move"), it.optString("label")) },
                turnStart = g.optLong("turnStart"),
                paused = g.optBoolean("paused"),
                endReason = g.optString("endReason"),
                outIdx = g.optInt("outIdx", -1),
                online = strings(g.optJSONArray("online")).toSet(),
                watching = g.optInt("watching"),
                serverTime = msg.optLong("serverTime", System.currentTimeMillis()),
            )
        }

        private fun objs(a: JSONArray?): List<JSONObject> =
            if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
        private fun strings(a: JSONArray?): List<String> =
            if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }
        private fun seats(a: JSONArray?) = objs(a).map { Seat(it.optString("id"), it.optString("name")) }
    }
}

// A short line about a move, for the toast and the moves list. Same wording as the web version.
fun describe(e: LogEntry, g: Game): String {
    val who = g.players.getOrNull(e.p)?.name ?: "Someone"
    return when (e.kind) {
        "play" -> "$who played ${e.words.joinToString(", ")} for ${e.score}${if (e.bingo) " (bingo!)" else ""}"
        "swap" -> "$who swapped ${e.n} tile${if (e.n == 1) "" else "s"}"
        "pass" -> "$who passed"
        "skip" -> "$who's turn was skipped by the host"
        "end" -> "Game over"
        "timeout" -> "$who ran out of time and is out of the game"
        "timepass" -> "$who ran out of time, so their turn was passed"
        "pause" -> "$who paused the game"
        "resume" -> "$who carried on the game"
        else -> ""
    }
}
