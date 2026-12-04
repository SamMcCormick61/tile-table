package uk.co.sammccormick.tiletable.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import uk.co.sammccormick.tiletable.Prem

// The web version's colours (its CSS variables), so the app and the web look the same.
object TT {
    val table = Color(0xFF2A1A12)
    val ink = Color(0xFFF3E9D8)
    val muted = Color(0xFFBBA98F)
    val line = Color(0xFF4D3628)
    val panel = Color(0xFF33221A)
    val panel2 = Color(0xFF3F2B20)
    val frame = Color(0xFF163A35)
    val cell = Color(0xFFC9CCB0)
    val tw = Color(0xFF6B2D5C); val twInk = Color(0xFFFBEAF3)
    val dw = Color(0xFFE8836B); val dwInk = Color(0xFF4A1D12)
    val tl = Color(0xFF1F7A73); val tlInk = Color(0xFFE6FBF7)
    val dl = Color(0xFFA8DCCB); val dlInk = Color(0xFF174A40)
    val start = Color(0xFFF2B84B); val startInk = Color(0xFF3B2606)
    val tile1 = Color(0xFFF7E9C8); val tile2 = Color(0xFFE2C690)
    val tileInk = Color(0xFF2B1C10); val tileEdge = Color(0xFFA9844D); val blankInk = Color(0xFFA4581C)
    val ledge = Color(0xFF6A4429)
    val accent = Color(0xFFF2B84B); val accentInk = Color(0xFF2B1C10)
    val good = Color(0xFF7BD69A); val bad = Color(0xFFFF8F7D)
    val seats = listOf(Color(0xFFF2B84B), Color(0xFF5CC8B5), Color(0xFFF08A6C), Color(0xFFB3A5F5))

    fun premColor(p: Prem) = when (p) { Prem.TW -> tw; Prem.DW -> dw; Prem.TL -> tl; Prem.DL -> dl; Prem.NONE -> cell }
    fun premInk(p: Prem) = when (p) { Prem.TW -> twInk; Prem.DW -> dwInk; Prem.TL -> tlInk; Prem.DL -> dlInk; Prem.NONE -> tileInk }
    fun premLabel(p: Prem) = when (p) { Prem.TW -> "3W"; Prem.DW -> "2W"; Prem.TL -> "3L"; Prem.DL -> "2L"; Prem.NONE -> "" }
}

@Composable
fun TileTableTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = TT.accent, onPrimary = TT.accentInk,
            background = TT.table, onBackground = TT.ink,
            surface = TT.panel, onSurface = TT.ink, surfaceVariant = TT.panel2, onSurfaceVariant = TT.muted,
            outline = TT.line, error = TT.bad,
        ),
        content = content,
    )
}
