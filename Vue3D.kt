package com.archiplan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Choix de la façon de regarder la maison : tourner autour (perspective), vue sans fuite (axonométrique) ou marcher dedans (intérieur). */
@Composable
fun ModeBar(mode: ViewMode, onPick: (ViewMode) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xEBFFFFFF)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        listOf(ViewMode.PERSP, ViewMode.AXO, ViewMode.INSIDE).forEach { m ->
            val on = mode == m
            Box(
                Modifier.clip(RoundedCornerShape(9.dp)).background(if (on) Color(0xFF0D2A6B) else Color(0x00FFFFFF))
                    .clickable { onPick(m) }.padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(m.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else Color(0xFF263238), maxLines = 1)
            }
        }
    }
}

/** Points de vue prêts à l'emploi autour de la maison. */
@Composable
fun PresetBar(modifier: Modifier, onPick: (Int) -> Unit) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Coin", "Dessus", "Sud", "Ouest", "Nord", "Est").forEachIndexed { i, t -> FloatChip(null, t, false) { onPick(i) } }
    }
}

/** Commandes de marche en vue intérieure : avancer, reculer, tourner à gauche, tourner à droite. */
@Composable
fun WalkPad(onUp: () -> Unit, onDown: () -> Unit, onLeft: () -> Unit, onRight: () -> Unit) {
    @Composable
    fun touche(glyph: String, onClick: () -> Unit) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0xE60D2A6B)).clickable { onClick() }, contentAlignment = Alignment.Center) {
            Text(glyph, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        touche("▲", onUp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            touche("◀", onLeft)
            touche("▼", onDown)
            touche("▶", onRight)
        }
    }
}

/** Petit bouton de choix (même couleurs que les autres boutons de l'application, plus compact pour tenir en une ligne). */
@Composable
fun MiniChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (selected) Color(0xFF0D2A6B) else Color(0xFFFFD54F))
            .clickable { onClick() }.padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = if (selected) Color.White else Color.Black) }
}

/** Réglage de la lumière : heure du soleil, nuit avec lampes, rendu réaliste. */
@Composable
fun LumierePanel(real: Boolean, onReal: (Boolean) -> Unit) {
    Column(
        Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xF5FFFFFF)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Lumière", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Lumiere.MOMENTS.forEach { (nom, h) ->
                MiniChip(nom, !Lumiere.nuit && abs(Lumiere.heure - h) < 0.01f) { Lumiere.heure = h; Lumiere.nuit = false }
            }
            MiniChip("Nuit", Lumiere.nuit) { Lumiere.nuit = true }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Heure", Modifier.width(52.dp), fontSize = 12.sp, maxLines = 1)
            CompactSlider(Lumiere.heure, 6f..18f, Modifier.weight(1f)) { Lumiere.heure = (it * 2f).roundToInt() / 2f; Lumiere.nuit = false }
            Text(if (Lumiere.nuit) "Nuit" else Lumiere.libelle(), Modifier.width(58.dp), fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.Bold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lampes et fenêtres allumées la nuit", Modifier.weight(1f), fontSize = 12.sp)
            Switch(checked = Lumiere.lampes, onCheckedChange = { Lumiere.lampes = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Rendu réaliste (ombres, herbe, ciel)", Modifier.weight(1f), fontSize = 12.sp)
            Switch(checked = real, onCheckedChange = { onReal(it) })
        }
        Row { MiniChip("Lumière d'origine", false) { Lumiere.reinit() } }
    }
}
