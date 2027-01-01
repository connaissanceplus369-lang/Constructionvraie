package com.archiplan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
fun RoundIcon(ico: Ico, size: Dp = 42.dp, on: Boolean = false, onColor: Color = Color(0xFF2E7D32), onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (on) onColor else Color(0xE60D2A6B)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { IconGlyph(ico, size * 0.57f, Color.White) }
}

/** Outil de dessin : icône et nom court. sub : genre de dalle que l'outil Dalle prend en le choisissant (balcon, terrasse, plafond). */
class ToolDef(val tool: Tool, val ico: Ico, val cap: String, val sub: SlabSub? = null) {
    /** Vrai si cet outil est celui qui est actif (pour la dalle : le bon genre). */
    fun isActive(cur: Tool, curSub: SlabSub): Boolean = tool == cur && (sub == null || cur != Tool.SLAB || sub == curSub)
}

/** Une catégorie d'outils : un bouton de la barre qui déroule la liste de ses outils. */
class ToolCat(val label: String, val ico: Ico, val tools: List<ToolDef>)

/** Les outils de tous les jours restent toujours sous le doigt. */
val TOOL_BASIC: List<ToolDef> = listOf(
    ToolDef(Tool.SELECT, Ico.SELECT, "Choisir"), ToolDef(Tool.MOVE, Ico.MOVE, "Déplacer"),
    ToolDef(Tool.PAN, Ico.PAN, "Vue"), ToolDef(Tool.ERASE, Ico.ERASE, "Gomme")
)

/** Les autres outils sont rangés par catégories : on touche une catégorie, la liste se déroule. */
val TOOL_CATS: List<ToolCat> = listOf(
    ToolCat("Construire", Ico.WALL, listOf(
        ToolDef(Tool.WALL, Ico.WALL, "Mur"), ToolDef(Tool.COLUMN, Ico.COLUMN, "Poteau"), ToolDef(Tool.BEAM, Ico.BEAM, "Poutre"),
        ToolDef(Tool.SLAB, Ico.SLAB, "Dalle", SlabSub.DALLE), ToolDef(Tool.SLAB, Ico.BALCONY, "Balcon", SlabSub.BALCON),
        ToolDef(Tool.SLAB, Ico.TERRACE, "Terrasse", SlabSub.TERRASSE), ToolDef(Tool.SLAB, Ico.CEILING, "Plafond", SlabSub.PLAFOND),
        ToolDef(Tool.RAIL, Ico.RAIL, "Garde-corps"), ToolDef(Tool.SLAB, Ico.FOUND, "Semelle", SlabSub.FONDATION)
    )),
    ToolCat("Ouvertures", Ico.DOOR, listOf(ToolDef(Tool.DOOR, Ico.DOOR, "Porte"), ToolDef(Tool.WINDOW, Ico.WINDOW, "Fenêtre"))),
    ToolCat("Circulation", Ico.STAIR, listOf(ToolDef(Tool.STAIR, Ico.STAIR, "Escalier"), ToolDef(Tool.ENTRY, Ico.ENTRY, "Marches"))),
    ToolCat("Aménager", Ico.DECO, listOf(ToolDef(Tool.SURFACE, Ico.SURFACE, "Gazon"), ToolDef(Tool.DECO, Ico.DECO, "Objets"), ToolDef(Tool.TERRAIN, Ico.TERRAIN, "Terrain"))),
    ToolCat("Annoter", Ico.DRAW, listOf(
        ToolDef(Tool.DRAW, Ico.DRAW, "Dessin"), ToolDef(Tool.TEXT, Ico.TEXT, "Texte"), ToolDef(Tool.PEG, Ico.PEG, "Piquet"), ToolDef(Tool.SECTION, Ico.SECTION, "Coupe"), ToolDef(Tool.MEASURE, Ico.RULER, "Règle")
    )),
    ToolCat("Modifier", Ico.TRANSFORM, listOf(
        ToolDef(Tool.DUPLICATE, Ico.COPY, "Dupliquer"), ToolDef(Tool.TRANSFORM, Ico.TRANSFORM, "Transformer"), ToolDef(Tool.TRIM, Ico.TRIM, "Ajuster")
    ))
)

/** Bouton de catégorie : comme un bouton d'outil, avec une petite flèche qui montre qu'il déroule une liste. */
@Composable
fun CatBtn(cat: ToolCat, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val back = if (active) Color(0xFF0D2A6B) else Color(0xFFEEF1F6)
    val fore = if (active) Color.White else Color(0xFF263238)
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(back).clickable { onClick() }.padding(horizontal = 3.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconGlyph(cat.ico, 23.dp, fore)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(cat.label, fontSize = 10.sp, color = fore, maxLines = 1, fontWeight = FontWeight.Medium)
            IconGlyph(Ico.CHEV, 9.dp, fore)
        }
    }
}

/** Barre d'outils : les outils de base, puis les catégories (Construire, Ouvertures…) qui déroulent leurs outils. */
@Composable
fun ToolRail(tool: Tool, slabSub: SlabSub, onPick: (ToolDef) -> Unit) {
    var open by remember { mutableIntStateOf(-1) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TOOL_BASIC.forEach { d ->
            ToolBtn(d.ico, d.cap, tool == d.tool, Modifier.width(60.dp).padding(horizontal = 2.dp)) { open = -1; onPick(d) }
        }
        Box(Modifier.padding(horizontal = 5.dp).width(1.dp).height(38.dp).background(Color(0xFFCFD8DC)))
        TOOL_CATS.forEachIndexed { i, cat ->
            Box {
                CatBtn(cat, cat.tools.any { it.isActive(tool, slabSub) }, Modifier.width(82.dp).padding(horizontal = 2.dp)) { open = if (open == i) -1 else i }
                DropdownMenu(expanded = open == i, onDismissRequest = { if (open == i) open = -1 }) {
                    Column(Modifier.padding(6.dp)) {
                        cat.tools.chunked(3).forEach { row ->
                            Row {
                                row.forEach { d ->
                                    ToolBtn(d.ico, d.cap, d.isActive(tool, slabSub), Modifier.width(78.dp).padding(2.dp)) { open = -1; onPick(d) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Transformer des dessins en mur, poutre, dalle… : un bouton qui déroule la liste des éléments possibles. */
@Composable
fun ConvertMenu(p: Project, ids: List<Long>, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val items = listOf(
        ConvTo.MUR to Ico.WALL, ConvTo.POUTRE to Ico.BEAM, ConvTo.GARDE to Ico.RAIL,
        ConvTo.DALLE to Ico.SLAB, ConvTo.BALCON to Ico.BALCONY, ConvTo.TERRASSE to Ico.TERRACE,
        ConvTo.PLAFOND to Ico.CEILING, ConvTo.GAZON to Ico.SURFACE, ConvTo.POTEAUX to Ico.COLUMN
    )
    Box(modifier) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF0D2A6B)).clickable { open = true }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconGlyph(Ico.TRANSFORM, 20.dp, Color.White)
            Spacer(Modifier.width(6.dp))
            Text("Transformer en…", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            IconGlyph(Ico.CHEV, 14.dp, Color.White)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.padding(6.dp)) {
                items.chunked(3).forEach { row ->
                    Row {
                        row.forEach { (to, ico) ->
                            ToolBtn(ico, to.label, false, Modifier.width(78.dp).padding(2.dp)) {
                                open = false
                                Toast.makeText(ctx, p.convertDrawings(ids, to), Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                Chip("Garder le dessin : " + (if (p.keepDrawing) "oui" else "non"), p.keepDrawing) { p.keepDrawing = !p.keepDrawing }
            }
        }
    }
}
