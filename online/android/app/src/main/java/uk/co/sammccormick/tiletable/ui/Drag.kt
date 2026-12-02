package uk.co.sammccormick.tiletable.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp

/**
 * Drag and drop of tiles. Positions are in root coordinates. The tile being dragged is drawn a little above the
 * finger so you can see where it's going, and it lands on the square under the tile, not under the finger.
 */
class DragState {
    var tileId by mutableStateOf<Int?>(null)
    var ch by mutableStateOf(' ')
    var finger by mutableStateOf(Offset.Zero)
    var hover by mutableIntStateOf(-1)
    var from = -1 // the board square a dragged tile was lifted from, or -1 for the rack
    var lift = 0f
    var board = Rect.Zero
    var boardN = 15
    var rack = Rect.Zero

    /** Where the dragged tile's centre is. */
    val point: Offset get() = finger - Offset(0f, lift)

    fun cellAt(p: Offset): Int {
        if (!board.contains(p)) return -1
        val c = ((p.x - board.left) / board.width * boardN).toInt().coerceIn(0, boardN - 1)
        val r = ((p.y - board.top) / board.height * boardN).toInt().coerceIn(0, boardN - 1)
        return r * boardN + c
    }
}

/**
 * Makes something draggable as a tile. [start] picks the tile up (returning its id and letter, or null to ignore
 * the drag); [drop] gets the tile id and where its centre ended up.
 */
@Composable
fun Modifier.dragTile(drag: DragState, key: Any, start: () -> Pair<Int, Char>?, drop: (Int, Offset) -> Unit): Modifier {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val onStart by rememberUpdatedState(start)
    val onDrop by rememberUpdatedState(drop)
    return this
        .onGloballyPositioned { coords = it }
        .pointerInput(key) {
            detectDragGestures(
                onDragStart = { local ->
                    val t = onStart()
                    if (t != null) {
                        drag.lift = 34.dp.toPx()
                        drag.finger = coords?.localToRoot(local) ?: local
                        drag.ch = t.second
                        drag.tileId = t.first
                        drag.hover = drag.cellAt(drag.point)
                    }
                },
                onDrag = { change, amount ->
                    if (drag.tileId != null) {
                        change.consume()
                        drag.finger += amount
                        drag.hover = drag.cellAt(drag.point)
                    }
                },
                onDragEnd = {
                    val id = drag.tileId
                    drag.tileId = null; drag.hover = -1
                    if (id != null) onDrop(id, drag.point)
                },
                onDragCancel = {
                    // A tile lifted off the board goes back to the rack.
                    drag.tileId = null; drag.hover = -1
                },
            )
        }
}
