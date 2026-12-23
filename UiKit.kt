package com.archiplan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Une icône dessinée en code (voir Icons.kt). */
@Composable
fun IconGlyph(ico: Ico, boxSize: Dp, color: Color) {
    val argb = color.toArgb()
    Canvas(Modifier.size(boxSize)) {
        drawIntoCanvas { cv -> Icons.draw(cv.nativeCanvas, ico, 0f, 0f, size.width, argb) }
    }
}

/** Bouton « icône + petit libellé » : tous les outils de l'application sont faits ainsi. */
@Composable
fun ToolBtn(
    ico: Ico, label: String, selected: Boolean, modifier: Modifier = Modifier,
    fill: Color? = null, onClick: () -> Unit
) {
    val back = fill ?: (if (selected) Color(0xFF0D2A6B) else Color(0xFFEEF1F6))
    val fore = if (selected || fill != null) Color.White else Color(0xFF263238)
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(back).clickable { onClick() }
            .padding(horizontal = 3.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconGlyph(ico, 23.dp, fore)
        Text(label, fontSize = 10.sp, color = fore, maxLines = 1, fontWeight = FontWeight.Medium)
    }
}

/** Petit bouton rond avec une icône seule (zoom, recentrer…). */
@Composable
fun RoundIcon(ico: Ico, size: Dp = 42.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(0xE60D2A6B)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { IconGlyph(ico, size * 0.57f, Color.White) }
}

/** Outil de dessin : icône et nom court. */
class ToolDef(val tool: Tool, val ico: Ico, val cap: String)

val TOOL_GROUPS: List<List<ToolDef>> = listOf(
    listOf(ToolDef(Tool.SELECT, Ico.SELECT, "Choisir"), ToolDef(Tool.MOVE, Ico.MOVE, "Déplacer"),
        ToolDef(Tool.PAN, Ico.PAN, "Vue"), ToolDef(Tool.ERASE, Ico.ERASE, "Gomme")),
    listOf(ToolDef(Tool.DUPLICATE, Ico.COPY, "Dupliquer"), ToolDef(Tool.TRANSFORM, Ico.TRANSFORM, "Transformer"), ToolDef(Tool.MEASURE, Ico.RULER, "Mètre"), ToolDef(Tool.TEXT, Ico.TEXT, "Texte"), ToolDef(Tool.PEG, Ico.PEG, "Piquet"),
        ToolDef(Tool.DRAW, Ico.DRAW, "Dessin"), ToolDef(Tool.TRIM, Ico.TRIM, "Ajuster")),
    listOf(ToolDef(Tool.WALL, Ico.WALL, "Mur"), ToolDef(Tool.COLUMN, Ico.COLUMN, "Poteau"), ToolDef(Tool.SLAB, Ico.SLAB, "Dalle")),
    listOf(ToolDef(Tool.DOOR, Ico.DOOR, "Porte"), ToolDef(Tool.WINDOW, Ico.WINDOW, "Fenêtre")),
    listOf(ToolDef(Tool.STAIR, Ico.STAIR, "Escalier"), ToolDef(Tool.ENTRY, Ico.ENTRY, "Marches")),
    listOf(ToolDef(Tool.SURFACE, Ico.SURFACE, "Gazon"), ToolDef(Tool.DECO, Ico.DECO, "Déco"))
)

/** Barre d'outils : une seule rangée d'icônes, qui défile sur le côté. */
@Composable
fun ToolRail(tool: Tool, onPick: (Tool) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TOOL_GROUPS.forEachIndexed { gi, g ->
            if (gi > 0) Box(Modifier.padding(horizontal = 5.dp).width(1.dp).height(38.dp).background(Color(0xFFCFD8DC)))
            g.forEach { d ->
                ToolBtn(d.ico, d.cap, tool == d.tool, Modifier.width(if (d.cap.length > 9) 72.dp else 60.dp).padding(horizontal = 2.dp)) { onPick(d.tool) }
            }
        }
    }
}
