package uk.co.sammccormick.tiletable.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.offset
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import uk.co.sammccormick.tiletable.BuildConfig
import uk.co.sammccormick.tiletable.CHAT
import uk.co.sammccormick.tiletable.Game
import uk.co.sammccormick.tiletable.LAYOUTS
import uk.co.sammccormick.tiletable.Prem
import uk.co.sammccormick.tiletable.Screen
import uk.co.sammccormick.tiletable.TIMER_CHOICES
import uk.co.sammccormick.tiletable.TableModel
import uk.co.sammccormick.tiletable.UiState
import uk.co.sammccormick.tiletable.describe

@Composable
fun App(model: TableModel) {
    val s by model.ui.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { model.toasts.collect { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() } }
    TileTableTheme {
        Surface(Modifier.fillMaxSize(), color = TT.table) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                s.update?.let { UpdateBar(it) }
                when (s.screen) {
                    Screen.HOME -> Home(model, s)
                    Screen.CONNECTING -> Connecting(s, model)
                    Screen.TABLE -> Table(model, s)
                }
            }
        }
    }
}

// ---------- Small pieces ----------
@Composable
private fun Logo(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for ((ch, v) in listOf('T' to 1, 'I' to 1, 'L' to 1, 'E' to 1)) TileFace(ch, v, 30.dp)
        Spacer(Modifier.width(8.dp))
        Text("Table", color = TT.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text("v${BuildConfig.VERSION_NAME}", color = TT.muted, fontSize = 12.sp,
            modifier = Modifier.border(1.dp, TT.line, RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 1.dp))
    }
}

@Composable
fun TileFace(ch: Char, value: Int, size: androidx.compose.ui.unit.Dp, blank: Boolean = false, selected: Boolean = false, fresh: Boolean = false) {
    Box(
        Modifier.size(size)
            .background(if (selected) TT.accent else TT.tileEdge, RoundedCornerShape(size * 0.14f))
            .padding(bottom = size * 0.06f)
            .background(if (fresh) TT.tile2 else TT.tile1, RoundedCornerShape(size * 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        if (ch != '?') Text(ch.uppercaseChar().toString(), color = if (blank) TT.blankInk else TT.tileInk,
            fontSize = (size.value * 0.56f).sp, fontWeight = FontWeight.Bold)
        if (!blank && value > 0) Text(value.toString(), color = TT.tileInk, fontSize = (size.value * 0.24f).sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = size * 0.08f))
    }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().background(TT.panel, RoundedCornerShape(16.dp)).border(1.dp, TT.line, RoundedCornerShape(16.dp)).padding(16.dp)) { content() }
}

@Composable
private fun Label(t: String) = Text(t.uppercase(), color = TT.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)

@Composable
private fun Primary(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, enabled = enabled, modifier = modifier, colors = ButtonDefaults.buttonColors(containerColor = TT.accent, contentColor = TT.accentInk)) {
        Text(text, fontWeight = FontWeight.Bold)
    }

@Composable
private fun Secondary(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) =
    OutlinedButton(onClick, enabled = enabled, modifier = modifier) { Text(text, color = if (enabled) TT.ink else TT.muted) }

@Composable
private fun UpdateBar(msg: String) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().background(TT.accent).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(msg, color = TT.accentInk, modifier = Modifier.weight(1f))
        TextButton({
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${ctx.packageName}")))
        }) { Text("Update", color = TT.accentInk, fontWeight = FontWeight.Bold) }
    }
}

private fun share(ctx: android.content.Context, text: String) {
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}

// ---------- Home ----------
@Composable
private fun Home(model: TableModel, s: UiState) {
    var code by remember(s.inviteCode) { mutableStateOf(s.inviteCode) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Logo(Modifier.padding(vertical = 8.dp))
        Panel {
            Label("Your name")
            OutlinedTextField(s.name, model::setName, singleLine = true, placeholder = { Text("Name") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Primary("Start a new table", enabled = s.name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { model.createTable() }
        }
        Panel {
            Label("Join or watch a table")
            OutlinedTextField(code, { code = it.uppercase().filter(Char::isLetter).take(4) }, singleLine = true, placeholder = { Text("Code, e.g. ABCD") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Primary("Join", enabled = code.length == 4, modifier = Modifier.weight(1f)) { model.join(code) }
                Secondary("Watch", enabled = code.length == 4, modifier = Modifier.weight(1f)) { model.join(code, watch = true) }
            }
        }
        if (s.games.isNotEmpty()) Panel {
            Label("Your games")
            for (x in s.games) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Table ${x.code}", color = TT.ink, fontWeight = FontWeight.Bold)
                    val st = when { x.status == "done" -> "Finished"; x.paused -> "Paused"; x.status == "lobby" -> "Waiting to start"; else -> "In progress" }
                    Text(st + if (x.names.isNotEmpty()) " · " + x.names.joinToString(", ") else "", color = TT.muted, fontSize = 13.sp)
                }
                TextButton({ model.open(x.code) }) { Text(if (x.status == "done") "View" else "Open", color = TT.accent) }
                TextButton({ model.forget(x.code) }) { Text("✕", color = TT.muted) }
            }
        }
        Text("Version ${BuildConfig.VERSION_NAME}. Plays with the web version at ${BuildConfig.SERVER.removePrefix("https://")}.",
            color = TT.muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Connecting(s: UiState, model: TableModel) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(color = TT.accent)
        Spacer(Modifier.height(16.dp))
        Text(s.connectMsg, color = TT.ink)
        Spacer(Modifier.height(16.dp))
        Secondary("Cancel") { model.leave() }
    }
}

// ---------- At a table ----------
@Composable
private fun Table(model: TableModel, s: UiState) {
    val g = s.game ?: return
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(s.myTurn) { if (s.myTurn) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    var confirmLeave by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Table ${g.code}", color = TT.ink, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (g.watching > 0) Text("👀 ${g.watching}  ", color = TT.muted, fontSize = 13.sp)
            if (!s.connected) Text("Reconnecting…  ", color = TT.bad, fontSize = 13.sp)
            if (s.isHost && g.status == "playing" && !g.paused) TextButton({ model.pause() }) { Text("Pause", color = TT.ink) }
            if (s.isHost && g.status == "playing" && g.paused) TextButton({ model.resume() }) { Text("Carry on", color = TT.accent, fontWeight = FontWeight.Bold) }
            TextButton({ if (s.watching || g.status != "playing") model.leave() else confirmLeave = true }) { Text(if (s.watching) "Stop" else "Leave", color = TT.ink) }
        }
        when (g.status) {
            "lobby" -> Lobby(model, s, g)
            else -> GameView(model, s, g)
        }
    }
    if (confirmLeave) AlertDialog(
        onDismissRequest = { confirmLeave = false },
        title = { Text("Leave the table?") },
        text = { Text("The game carries on. You can come back to it from Your games.") },
        confirmButton = { TextButton({ confirmLeave = false; model.leave() }) { Text("Leave") } },
        dismissButton = { TextButton({ confirmLeave = false }) { Text("Stay") } },
    )
    Chats(s, g)
}

@Composable
private fun Lobby(model: TableModel, s: UiState, g: Game) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Panel {
            Label("Table code")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                for (ch in g.code) TileFace(ch, LAYOUTS.getValue("classic").values[ch] ?: 0, 44.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Primary("Invite friends", modifier = Modifier.weight(1f)) { share(ctx, "Play Tile Table with me: ${model.inviteLink(g.code)}") }
                Secondary("Show on TV", modifier = Modifier.weight(1f)) { share(ctx, "Watch our Tile Table game: ${model.watchLink(g.code)}") }
            }
        }
        Panel {
            Label("Seats (${g.seats.size} of 4)")
            for ((k, seat) in g.seats.withIndex()) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(TT.seats[k % 4], CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(seat.name + (if (seat.id == s.me) " (you)" else "") + (if (seat.id == g.hostId) " · host" else "") + (if (seat.id in g.online) "" else " · offline"),
                    color = TT.ink, modifier = Modifier.weight(1f))
                if (s.isHost && seat.id != s.me) TextButton({ model.remove(seat.id) }) { Text("Remove", color = TT.muted) }
            }
            if (g.waiting.isNotEmpty()) {
                Spacer(Modifier.height(8.dp)); Label("Asking to join")
                for (w in g.waiting) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(w.name + if (w.id == s.me) " (you)" else "", color = TT.ink, modifier = Modifier.weight(1f))
                    if (s.isHost) {
                        TextButton({ model.admit(w.id) }, enabled = g.seats.size < 4) { Text("Let in", color = TT.accent) }
                        TextButton({ model.refuse(w.id) }) { Text("Turn away", color = TT.muted) }
                    }
                }
            }
            if (g.waiting.any { it.id == s.me }) Text("Waiting for the host to let you in…", color = TT.muted, modifier = Modifier.padding(top = 8.dp))
        }
        if (s.isHost) {
            Panel {
                Label("Board")
                for (l in LAYOUTS.values) Choice(l.label, g.layout.key == l.key) { model.setLayout(l.key) }
                Spacer(Modifier.height(8.dp)); Label("Timer")
                for ((k, label) in TIMER_CHOICES) Choice(label, g.timerChoice == k) { model.setTimer(k) }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("I approve each player", color = TT.ink, modifier = Modifier.weight(1f))
                    Switch(g.approve, { model.setApprove(it) })
                }
            }
            Primary(if (g.seats.size < 2) "Waiting for players…" else "Start the game", enabled = g.seats.size >= 2 && !s.busy,
                modifier = Modifier.fillMaxWidth().height(52.dp)) { model.start() }
        } else {
            Panel {
                Text("${g.hostName} will start the game.", color = TT.ink)
                Text("Board: ${g.layout.label} · Timer: ${TIMER_CHOICES.firstOrNull { it.first == g.timerChoice }?.second ?: "No timer"}", color = TT.muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(18.dp).border(2.dp, if (on) TT.accent else TT.muted, CircleShape).padding(4.dp).background(if (on) TT.accent else Color.Transparent, CircleShape))
        Spacer(Modifier.width(12.dp))
        Text(label, color = TT.ink)
    }
}

@Composable
private fun GameView(model: TableModel, s: UiState, g: Game) {
    var blankFor by remember { mutableIntStateOf(-1) }
    var blankTile by remember { mutableIntStateOf(-1) } // -1: the blank was placed by tapping, not dragging
    var chatOpen by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(g.timer != null) { while (g.timer != null) { now = System.currentTimeMillis(); delay(500) } }
    val drag = remember { DragState() }
    drag.boardN = g.layout.n
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Where a dragged tile ends up: a square on the board, a spot in the rack, or (anywhere else) back to the rack.
    val drop: (Int, Offset) -> Unit = { id, p ->
        val i = drag.cellAt(p)
        if (i >= 0) { if (model.dropTile(id, i)) { blankFor = i; blankTile = id } }
        else if (drag.rack.contains(p)) {
            val count = maxOf(1, model.visibleRack(model.ui.value).size)
            model.moveInRack(id, ((p.x - drag.rack.left) / drag.rack.width * count).toInt())
        }
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StatusPill(s, g)
        Board(s, g, drag, model, drop) { i -> if (model.tapCell(i)) { blankFor = i; blankTile = -1 } }
        if (s.myIndex >= 0 && g.status == "playing") {
            PreviewLine(s)
            Rack(model, s, g, drag, drop)
            Controls(model, s, onChat = { chatOpen = true })
        }
        if (g.status == "done") Final(g, s)
        Scores(s, g, now)
        Moves(g)
        if (s.isHost && g.status == "playing") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Secondary("Skip this turn", modifier = Modifier.weight(1f)) { model.skip() }
            Secondary("End the game", modifier = Modifier.weight(1f)) { model.endGame() }
        }
        Spacer(Modifier.height(24.dp))
    }
    // The tile being dragged, drawn above everything.
    drag.tileId?.let {
        val density = LocalDensity.current
        val half = with(density) { 22.dp.toPx() }
        Box(Modifier.offset { IntOffset((drag.point.x - origin.x - half).roundToInt(), (drag.point.y - origin.y - half).roundToInt()) }) {
            TileFace(drag.ch, g.layout.values[drag.ch] ?: 0, 44.dp, selected = true)
        }
    }
    }
    if (blankFor >= 0) BlankPicker({ blankFor = -1 }) { ch ->
        if (blankTile >= 0) model.dropTile(blankTile, blankFor, ch) else model.tapCell(blankFor, ch)
        blankFor = -1
    }
    if (chatOpen) ChatPicker({ chatOpen = false }) { model.chat(it); chatOpen = false }
}

@Composable
private fun StatusPill(s: UiState, g: Game) {
    val cur = g.players.getOrNull(g.turn)
    val text = when {
        g.status == "done" -> "Game over"
        g.paused -> "Paused. ${g.hostName} can carry on."
        s.myTurn -> "Your turn"
        cur != null -> "Waiting for ${cur.name}" + if (cur.id in g.online) "" else " (offline)"
        else -> ""
    }
    Text(text, color = if (s.myTurn) TT.accentInk else TT.ink, fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().background(if (s.myTurn) TT.accent else TT.panel2, RoundedCornerShape(20.dp)).padding(10.dp),
        textAlign = TextAlign.Center)
}

@Composable
private fun Board(s: UiState, g: Game, drag: DragState, model: TableModel, drop: (Int, Offset) -> Unit, onTap: (Int) -> Unit) {
    val n = g.layout.n
    Column(Modifier.fillMaxWidth().aspectRatio(1f).background(TT.frame, RoundedCornerShape(10.dp)).padding(4.dp)
        .onGloballyPositioned { drag.board = it.boundsInRoot() }) {
        for (r in 0 until n) Row(Modifier.weight(1f)) {
            for (c in 0 until n) {
                val i = r * n + c
                // Tiles you've placed but not played can be dragged to another square or back to the rack.
                // Only those squares take drags, so swiping elsewhere on the board still scrolls the page.
                val canDrag = i in s.pending || (drag.tileId != null && drag.from == i)
                Box(Modifier.weight(1f).fillMaxSize().padding(0.75.dp)
                    .then(if (canDrag) Modifier.dragTile(drag, i, start = {
                        val p = model.ui.value.pending[i]
                        if (p == null) null else { drag.from = i; model.liftPending(i)?.let { id -> id to (if (p.blank) '?' else p.ch) } }
                    }, drop = drop) else Modifier)
                    .clickable { onTap(i) }
                    .border(2.dp, if (drag.hover == i) TT.accent else Color.Transparent, RoundedCornerShape(3.dp))) { Cell(s, g, i) }
            }
        }
    }
}

@Composable
private fun Cell(s: UiState, g: Game, i: Int) {
    val b = g.board.getOrElse(i) { '.' }
    val p = s.pending[i]
    val prem = g.layout.prem[i]
    if (b != '.' || p != null) {
        val ch = p?.ch ?: b
        val blank = p?.blank ?: ch.isLowerCase()
        Box(Modifier.fillMaxSize().background(if (p != null) TT.accent else if (i in g.lastMoveCells) TT.tile2 else TT.tile1, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center) {
            Text(ch.uppercaseChar().toString(), color = if (blank) TT.blankInk else TT.tileInk, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        return
    }
    val isStart = i in g.layout.centers
    Box(Modifier.fillMaxSize().background(if (isStart) TT.start else TT.premColor(prem), RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
        val label = if (isStart) "◆" else TT.premLabel(prem)
        if (label.isNotEmpty()) Text(label, color = if (isStart) TT.startInk else TT.premInk(prem), fontSize = 7.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PreviewLine(s: UiState) {
    val p = s.preview
    val text = when {
        s.swapMode -> "Tap the tiles to swap, then tap Swap."
        s.pending.isEmpty() -> if (s.myTurn) "Drag tiles onto the board, or tap a tile then a square." else "You can arrange tiles while you wait."
        p == null -> "…"
        !p.ok -> p.reason
        p.bad.isNotEmpty() -> "Not in the word list: ${p.bad.joinToString(", ")}"
        else -> "${p.words.joinToString(", ")} · ${p.score} points"
    }
    Text(text, color = if (p != null && (!p.ok || p.bad.isNotEmpty()) && s.pending.isNotEmpty()) TT.bad else TT.muted,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Rack(model: TableModel, s: UiState, g: Game, drag: DragState, drop: (Int, Offset) -> Unit) {
    val tiles = model.visibleRack(s)
    Row(Modifier.fillMaxWidth().background(TT.ledge, RoundedCornerShape(12.dp)).padding(8.dp)
        .onGloballyPositioned { drag.rack = it.boundsInRoot() },
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
        for (t in tiles) Box(Modifier.weight(1f, fill = false)
            .alpha(if (drag.tileId == t.id) 0.25f else 1f)
            .dragTile(drag, t.id, start = { if (model.ui.value.swapMode) null else { drag.from = -1; t.id to t.ch } }, drop = drop)
            .clickable { model.selectTile(t.id) }) {
            TileFace(t.ch, g.layout.values[t.ch] ?: 0, 44.dp, selected = s.selected == t.id || t.id in s.swapSel)
        }
    }
}

@Composable
private fun Controls(model: TableModel, s: UiState, onChat: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Secondary("💬", modifier = Modifier.weight(0.7f)) { onChat() }
        Secondary("Shuffle", modifier = Modifier.weight(1f)) { model.shuffle() }
        Secondary("Recall", enabled = s.pending.isNotEmpty(), modifier = Modifier.weight(1f)) { model.recall() }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (s.swapMode) {
            Secondary("Cancel", modifier = Modifier.weight(1f)) { model.toggleSwap() }
            Primary("Swap ${s.swapSel.size}", enabled = s.myTurn && s.swapSel.isNotEmpty() && !s.busy, modifier = Modifier.weight(1f)) { model.swap() }
        } else {
            Secondary("Swap", enabled = s.myTurn, modifier = Modifier.weight(1f)) { model.toggleSwap() }
            Secondary("Pass", enabled = s.myTurn && !s.busy, modifier = Modifier.weight(1f)) { model.pass() }
            Primary("Play", enabled = s.myTurn && s.pending.isNotEmpty() && !s.busy, modifier = Modifier.weight(1.4f)) { model.play() }
        }
    }
}

private fun fmt(ms: Long): String { val t = maxOf(0L, ms + 999) / 1000; return "${t / 60}:${(t % 60).toString().padStart(2, '0')}" }

// Same as the web version's clockInfo: main time, then OT with the overtime penalty.
private fun clockText(g: Game, i: Int, now: Long, skew: Long): Pair<String, Boolean>? {
    val t = g.timer ?: return null
    val p = g.players[i]
    val live = g.status == "playing" && !g.paused && g.turn == i && g.turnStart > 0
    val elapsed = if (live) maxOf(0L, now + skew - g.turnStart) else 0L
    if (t.mode == "move") return fmt(if (live) t.move - elapsed else t.move) to (live && t.move - elapsed < t.move / 6)
    if (p.out) return "0:00" to true
    val left = maxOf(0L, p.clock - elapsed)
    return if (left > t.over) fmt(left - t.over) to false else "OT " + fmt(left) to true
}

@Composable
private fun Scores(s: UiState, g: Game, now: Long) {
    Panel {
        Label("Scores")
        for ((i, p) in g.players.withIndex()) {
            val active = g.status == "playing" && g.turn == i
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                .border(1.dp, if (active) TT.accent else Color.Transparent, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(TT.seats[i % 4], CircleShape))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name + if (p.id == s.me) " (you)" else "", color = TT.ink, fontWeight = FontWeight.Bold)
                    val clock = clockText(g, i, now, s.skew)
                    Text(listOfNotNull(
                        if (p.out) "Out of time" else if (active) "Playing now" else null,
                        "${p.rackCount} tiles",
                        if (p.id in g.online) null else "offline",
                        clock?.first,
                        if (p.penalty > 0) "−${p.penalty}" else null,
                    ).joinToString(" · "), color = if (clock?.second == true && active) TT.bad else TT.muted, fontSize = 13.sp)
                }
                Text(p.score.toString(), color = TT.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text("Tiles in the bag", color = TT.muted, modifier = Modifier.weight(1f))
            Text(g.bagCount.toString(), color = TT.ink, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Moves(g: Game) {
    Panel {
        Label("Moves")
        if (g.log.isEmpty()) Text(if (g.layout.centers.size > 1) "No moves yet. The first word must cover a ◆ start square." else "No moves yet. The first word must cover the ◆.", color = TT.muted)
        for (e in g.log.takeLast(12).reversed()) {
            val d = describe(e, g); if (d.isNotEmpty()) Text(d, color = TT.ink, fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp))
        }
    }
}

@Composable
private fun Final(g: Game, s: UiState) {
    val ranked = g.players.withIndex().sortedByDescending { if (it.value.out) Int.MIN_VALUE else it.value.score }
    Panel {
        Label("Final scores")
        val best = ranked.first().value
        Text(if (best.id == s.me) "You won!" else "${best.name} won", color = TT.accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        for ((i, p) in ranked) Text("${p.name}: ${p.score}" + (if (p.adj != 0) " (${if (p.adj > 0) "+" else ""}${p.adj} for tiles)" else ""),
            color = TT.ink, modifier = Modifier.padding(vertical = 2.dp))
    }
}

@Composable
private fun Chats(s: UiState, g: Game) {
    if (s.chats.isEmpty()) return
    Box(Modifier.fillMaxSize().padding(top = 120.dp), contentAlignment = Alignment.TopCenter) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in s.chats) {
                val p = g.players.getOrNull(c.seat) ?: continue
                val (em, txt) = CHAT.getOrNull(c.index) ?: continue
                Row(Modifier.background(TT.panel2, RoundedCornerShape(20.dp)).border(2.dp, TT.seats[c.seat % 4], RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, color = TT.muted, fontSize = 13.sp); Spacer(Modifier.width(8.dp))
                    Text(em, fontSize = 22.sp)
                    if (txt.isNotEmpty()) { Spacer(Modifier.width(6.dp)); Text(txt, color = TT.ink) }
                }
            }
        }
    }
}

@Composable
private fun ChatPicker(onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        title = { Text("Quick chat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in CHAT.withIndex().chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((i, c) in row) Column(Modifier.weight(1f).background(TT.panel2, RoundedCornerShape(10.dp)).clickable { onPick(i) }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(c.first, fontSize = 22.sp)
                        if (c.second.isNotEmpty()) Text(c.second, fontSize = 11.sp, color = TT.ink, textAlign = TextAlign.Center)
                    }
                }
            }
        })
}

@Composable
private fun BlankPicker(onDismiss: () -> Unit, onPick: (Char) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        title = { Text("Which letter is the blank?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (row in ('A'..'Z').chunked(6)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (ch in row) Box(Modifier.size(38.dp).background(TT.tile1, RoundedCornerShape(6.dp)).clickable { onPick(ch) }, contentAlignment = Alignment.Center) {
                        Text(ch.toString(), color = TT.tileInk, fontWeight = FontWeight.Bold)
                    }
                }
            }
        })
}
