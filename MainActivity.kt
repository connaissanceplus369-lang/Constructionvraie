package com.archiplan

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // la grande taille de texte du téléphone ne doit pas faire déborder les barres d'outils : on la limite à la taille normale
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1f))) {
                MaterialTheme(colorScheme = lightColorScheme()) { Root() }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        Session.saveNow(this)
    }
}

@Composable
fun Root() {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf<String?>(null) }
    var project by remember { mutableStateOf<Project?>(null) }
    fun open(nm: String) {
        val pr = Store.load(ctx, nm)
        Session.name = nm; Session.project = pr
        project = pr; name = nm
    }
    val p = project; val n = name
    if (p == null || n == null) {
        HomeScreen(onOpen = { nm -> open(nm) }, onCreate = { raw -> open(Store.create(ctx, raw)) })
    } else {
        App(p, n) {
            Store.save(ctx, n, p)
            Session.name = null; Session.project = null
            project = null; name = null
        }
    }
}

@Composable
fun HomeScreen(onOpen: (String) -> Unit, onCreate: (String) -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf(Store.list(ctx)) }
    var showNew by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<String?>(null) }
    val fmt = remember { java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()) }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(52.dp))
            Spacer(Modifier.width(10.dp))
            Text("Conception de Plan", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = { newName = ""; showNew = true },
            modifier = Modifier.fillMaxWidth().height(58.dp), colors = btnColors(true)
        ) {
            IconGlyph(Ico.PLUS, 26.dp, Color.White)
            Spacer(Modifier.width(8.dp))
            Text("Nouveau projet", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        Text("Mes projets", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (items.isEmpty()) {
            Text("Aucun projet pour le moment. Touchez « Nouveau projet » pour créer le premier : donnez-lui un nom, il aura son propre dossier.", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            items.forEach { (nm, ts) ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Color(0xFFF1F3F6), RoundedCornerShape(12.dp))
                        .clickable { onOpen(nm) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val th = remember(nm, ts) { Store.thumb(ctx, nm) }
                    if (th != null) Image(th.asImageBitmap(), null, Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).background(Color.White))
                    else Box(Modifier.size(72.dp).background(Color.White, RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(nm, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(fmt.format(java.util.Date(ts)), fontSize = 12.sp, color = Color.Gray)
                    }
                    Box(Modifier.size(46.dp).clip(CircleShape).clickable { toDelete = nm }, contentAlignment = Alignment.Center) {
                        IconGlyph(Ico.TRASH, 26.dp, Color(0xFFD32F2F))
                    }
                }
            }
        }
    }
    if (showNew) {
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("Nom du projet") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true, placeholder = { Text("Ex : Maison Dupont") }) },
            confirmButton = { Button(onClick = { showNew = false; onCreate(newName) }, colors = btnColors(true)) { Text("Créer") } },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Annuler") } }
        )
    }
    toDelete?.let { nm ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Supprimer « $nm » ?") },
            text = { Text("Le plan et son dossier seront effacés de l'application.") },
            confirmButton = {
                Button(
                    onClick = { Store.delete(ctx, nm); items = Store.list(ctx); toDelete = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White)
                ) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annuler") } }
        )
    }
}

// ---------------------------------------------------------------- composants de réglage
private val NUM_RE = Regex("""^(-?\d+(?:[.,]\d+)?)\s*(cm|m|°)$""")

/** Curseur fin (30 dp de haut) : prend peu de place, se manipule d'un doigt, n'importe où sur la barre. */
@Composable
fun CompactSlider(value: Float, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    val rng by rememberUpdatedState(range)
    val cb by rememberUpdatedState(onChange)
    var wPx by remember { mutableFloatStateOf(1f) }
    var hPx by remember { mutableFloatStateOf(1f) }
    fun setAt(x: Float) {
        val pad = hPx * 0.4f
        val f = ((x - pad) / maxOf(1f, wPx - 2f * pad)).coerceIn(0f, 1f)
        cb(rng.start + f * (rng.endInclusive - rng.start))
    }
    val span = range.endInclusive - range.start
    val frac = if (span > 0f) ((value - range.start) / span).coerceIn(0f, 1f) else 0f
    Canvas(
        modifier.height(30.dp)
            .onSizeChanged { wPx = it.width.toFloat(); hPx = it.height.toFloat() }
            .pointerInput(Unit) { detectTapGestures { setAt(it.x) } }
            .pointerInput(Unit) { detectHorizontalDragGestures(onDragStart = { setAt(it.x) }) { ch, _ -> ch.consume(); setAt(ch.position.x) } }
    ) {
        drawIntoCanvas { cv ->
            val c = cv.nativeCanvas
            val h = size.height; val w = size.width
            val pad = h * 0.4f
            val cy = h / 2f
            val x = pad + frac * (w - 2f * pad)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.style = android.graphics.Paint.Style.FILL
            p.color = 0xFFCFD8DC.toInt()
            c.drawRoundRect(android.graphics.RectF(pad, cy - h * 0.07f, w - pad, cy + h * 0.07f), h * 0.07f, h * 0.07f, p)
            p.color = 0xFF0D2A6B.toInt()
            c.drawRoundRect(android.graphics.RectF(pad, cy - h * 0.07f, x, cy + h * 0.07f), h * 0.07f, h * 0.07f, p)
            p.color = 0xFFFFFFFF.toInt()
            c.drawCircle(x, cy, h * 0.36f, p)
            p.color = 0xFF0D2A6B.toInt()
            c.drawCircle(x, cy, h * 0.30f, p)
        }
    }
}

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, fmt: (Float) -> String, onChange: (Float) -> Unit) {
    val shown = fmt(value)
    val m = NUM_RE.find(shown)
    val unit = m?.groupValues?.get(2) ?: ""
    val scale = if (unit == "cm") 100f else 1f
    var editing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(88.dp), fontSize = 12.sp, maxLines = 1)
        CompactSlider(value.coerceIn(range.start, range.endInclusive), range, Modifier.weight(1f)) { onChange((it * 100).roundToInt() / 100f) }
        if (m != null) {
            BasicTextField(
                value = if (editing) text else m.groupValues[1],
                onValueChange = { t ->
                    text = t
                    val v = t.replace(',', '.').toFloatOrNull()
                    if (v != null && v >= 0f) onChange(v / scale)
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = TextStyle(fontSize = 12.sp, color = Color.Black),
                modifier = Modifier.width(54.dp).border(1.dp, Color.Gray, RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .onFocusChanged { st -> editing = st.isFocused; if (st.isFocused) text = m.groupValues[1] }
            )
            Text(unit, Modifier.width(22.dp).padding(start = 2.dp), fontSize = 11.sp)
        } else {
            Text(shown, Modifier.width(76.dp), fontSize = 12.sp)
        }
    }
}

@Composable
fun NumBox(text: String, onText: (String) -> Unit) {
    BasicTextField(
        value = text, onValueChange = onText, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = TextStyle(fontSize = 14.sp, color = Color.Black),
        modifier = Modifier.width(58.dp).border(1.dp, Color.Gray, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 8.dp)
    )
}

@Composable
fun CutRow(title: String, defaultTxt: String, labels: Pair<String, String>, onCut: (Float, Boolean) -> String) {
    val ctx = LocalContext.current
    var txt by remember { mutableStateOf(defaultTxt) }
    fun act(second: Boolean) {
        val v = txt.replace(',', '.').toFloatOrNull()
        val msg = if (v == null || v <= 0f) "Entrez une mesure en mètres" else onCut(v, second)
        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
    }
    Text(title, fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumBox(txt) { txt = it }
        Text("m", fontSize = 13.sp)
        Button(onClick = { act(false) }, colors = btnColors(true), contentPadding = PaddingValues(horizontal = 10.dp)) { Text(labels.first, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        Button(onClick = { act(true) }, colors = btnColors(true), contentPadding = PaddingValues(horizontal = 10.dp)) { Text(labels.second, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun ShapeSizeRow(p: Project, tool: Tool, forme: Forme) {
    val ctx = LocalContext.current
    var wTxt by remember { mutableStateOf("4") }
    var dTxt by remember { mutableStateOf("3") }
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (forme == Forme.LINE) "Longueur" else "Largeur", fontSize = 13.sp)
        NumBox(wTxt) { wTxt = it }
        if (forme != Forme.LINE) { Text("× Profondeur", fontSize = 13.sp); NumBox(dTxt) { dTxt = it } }
        Text("m", fontSize = 13.sp)
        ToolBtn(Ico.PLUS, "Créer au centre", true, Modifier.width(104.dp)) {
                val w = wTxt.replace(',', '.').toFloatOrNull() ?: 0f
                val d = if (forme == Forme.LINE) 0f else (dTxt.replace(',', '.').toFloatOrNull() ?: 0f)
                if (w < 0.2f || (forme != Forme.LINE && d < 0.2f)) {
                    Toast.makeText(ctx, "Entrez des dimensions valides", Toast.LENGTH_SHORT).show()
                } else {
                    val x0 = ((p.viewCenter.first - w / 2) * 10).roundToInt() / 10f
                    val y0 = ((p.viewCenter.second - d / 2) * 10).roundToInt() / 10f
                    val pts = formePoints(forme, x0, y0, x0 + w, y0 + d)
                    if (p.subtractOn) {
                        Toast.makeText(ctx, if (tool == Tool.WALL) p.subtractFromWalls(pts) else p.subtractFromSlabs(pts, tool == Tool.SURFACE), Toast.LENGTH_LONG).show()
                    } else if (tool == Tool.WALL) p.addWalls(p.outlineWalls(pts, p.tplWall, forme != Forme.LINE)) else if (tool == Tool.SURFACE) p.addSurface(pts) else p.addSlab(pts)
                }
        }
    }
}

@Composable
fun btnColors(sel: Boolean) =
    if (sel) ButtonDefaults.buttonColors(containerColor = Color(0xFF0D2A6B), contentColor = Color.White)
    else ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD54F), contentColor = Color.Black)

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = Modifier.height(34.dp), contentPadding = PaddingValues(horizontal = 10.dp),
        colors = btnColors(selected)
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
fun MatRow(opts: List<Mat>, sel: Mat, onPick: (Mat) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        opts.forEach { m ->
            Button(
                onClick = { onPick(m) }, modifier = Modifier.height(34.dp), contentPadding = PaddingValues(horizontal = 10.dp),
                colors = btnColors(m == sel)
            ) {
                Image(Textures.get(m).asImageBitmap(), null, Modifier.size(20.dp).clip(CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(m.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun TintRow(sel: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TINTS.forEach { t ->
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(t))
                    .border(if (t == sel) 3.dp else 1.dp, if (t == sel) Color(0xFF1E88E5) else Color.Gray, CircleShape)
                    .clickable { onPick(t) }
            )
        }
    }
}

@Composable
fun WallPanel(w: Wall, p: Project? = null, onChange: (Wall) -> Unit) {
    var side by remember(w.id) { mutableStateOf(2) }
    // les mesures d'abord (longueur, épaisseur, hauteur) : elles restent visibles même quand le panneau est petit
    if (p != null && w.len > 0.01f) {
        val (n1, n2, aFirst) = p.sideNames(w)
        val s1 = if (aFirst) 1 else 0; val s2 = if (aFirst) 0 else 1
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Allonger du côté", fontSize = 12.sp)
            Chip(n1, side == s1) { side = s1 }
            Chip(n2, side == s2) { side = s2 }
            Chip("Des deux côtés", side == 2) { side = 2 }
        }
        LabeledSlider("Longueur", w.len, 0.3f..30f, { "%.2f m".format(it) }) { p.setWallLength(w.id, it, side) }
    }
    LabeledSlider("Épaisseur", w.t, 0.05f..0.50f, { "${(it * 100).roundToInt()} cm" }) { onChange(w.copy(t = it)) }
    LabeledSlider("Hauteur", w.h, 0.3f..6f, { "%.2f m".format(it) }) { onChange(w.copy(h = it)) }
    if (p != null && w.len > 0.01f) {
        LabeledSlider("Angle du mur", p.wallAngle(w), 0f..360f, { "${it.roundToInt()}°" }) { p.setWallAngle(w.id, it) }
        for (cn in p.cornerAngles(w)) {
            LabeledSlider(if (cn.atEnd) "Angle coin fin" else "Angle coin début", cn.angle, 10f..170f, { "${it.roundToInt()}°" }) { p.setCornerAngle(w.id, cn.atEnd, it) }
        }
    }
    Text("Catégorie de mur", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WallCat.values().forEach { c ->
            Chip(c.label, w.cat == c) { onChange(w.copy(cat = c, t = c.t, h = c.h, mat = c.mat, chainH = c.chainH)) }
        }
    }
    if (p != null && w.len > 0.5f) {
        CutRow("Couper le mur à une mesure", "%.1f".format(w.len / 2), "depuis le début" to "depuis la fin") { v, fromEnd -> p.cutWall(w.id, v, fromEnd) }
    }
    Text("Matériau", fontSize = 12.sp); MatRow(WALL_MATS, w.mat) { onChange(w.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(w.tint) { onChange(w.copy(tint = it)) }
    LabeledSlider("Chaînage haut", w.chainH, 0f..0.5f, { "${(it * 100).roundToInt()} cm" }) { onChange(w.copy(chainH = it)) }
    LabeledSlider("Chaînage bas", w.chainBotH, 0f..0.5f, { "${(it * 100).roundToInt()} cm" }) { onChange(w.copy(chainBotH = it)) }
    if (w.chainH > 0.01f || w.chainBotH > 0.01f) {
        LabeledSlider("Saillie chaînage", w.chainExtra, 0f..0.10f, { "${(it * 100).roundToInt()} cm" }) { onChange(w.copy(chainExtra = it)) }
        Chip("Chaînage rond : " + (if (w.chainRound) "oui" else "non"), w.chainRound) { onChange(w.copy(chainRound = !w.chainRound)) }
        MatRow(STRUCT_MATS, w.chainMat) { onChange(w.copy(chainMat = it)) }
    }
}

private class ColP(val label: String, val w: Float, val d: Float, val round: Boolean, val mat: Mat)
private val COL_PS = listOf(
    ColP("Béton 15×15", 0.15f, 0.15f, false, Mat.BETON), ColP("Béton 20×20", 0.20f, 0.20f, false, Mat.BETON),
    ColP("Béton 30×30", 0.30f, 0.30f, false, Mat.BETON), ColP("Poutre 15×30", 0.15f, 0.30f, false, Mat.BETON),
    ColP("Rond béton 30", 0.30f, 0.30f, true, Mat.BETON), ColP("Bois 15×15", 0.15f, 0.15f, false, Mat.BOIS),
    ColP("Rond bois 20", 0.20f, 0.20f, true, Mat.BOIS), ColP("Acier 10×10", 0.10f, 0.10f, false, Mat.ACIER)
)

@Composable
fun ColumnPanel(c: Poteau, onChange: (Poteau) -> Unit) {
    if (c.round) {
        LabeledSlider("Diamètre", c.size, 0.10f..0.80f, { "${(it * 100).roundToInt()} cm" }) { onChange(c.copy(size = it, depth = it)) }
    } else {
        LabeledSlider("Largeur", c.size, 0.10f..0.80f, { "${(it * 100).roundToInt()} cm" }) { onChange(c.copy(size = it)) }
        LabeledSlider("Profondeur", c.depth, 0.10f..0.80f, { "${(it * 100).roundToInt()} cm" }) { onChange(c.copy(depth = it)) }
    }
    LabeledSlider("Hauteur", c.h, 0.5f..6f, { "%.2f m".format(it) }) { onChange(c.copy(h = it)) }
    Text("Catégorie de poteau", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        COL_PS.forEach { pr ->
            Chip(pr.label, c.size == pr.w && c.depth == pr.d && c.round == pr.round && c.mat == pr.mat) {
                onChange(c.copy(size = pr.w, depth = pr.d, round = pr.round, mat = pr.mat))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Carré / rectangle", !c.round) { onChange(c.copy(round = false)) }
        Chip("Rond", c.round) { onChange(c.copy(round = true, depth = c.size)) }
    }
    Text("Matériau", fontSize = 12.sp); MatRow(STRUCT_MATS, c.mat) { onChange(c.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(c.tint) { onChange(c.copy(tint = it)) }
}

@Composable
fun OpeningPanel(o: Opening, onChange: (Opening) -> Unit) {
    if (o.shape == OShape.ROUND) {
        LabeledSlider("Diamètre", o.w, 0.3f..3f, { "%.2f m".format(it) }) { onChange(o.copy(w = it, h = it)) }
    } else {
        LabeledSlider("Largeur", o.w, 0.3f..4f, { "%.2f m".format(it) }) { onChange(o.copy(w = it)) }
        LabeledSlider("Hauteur", o.h, 0.3f..3f, { "%.2f m".format(it) }) { onChange(o.copy(h = it)) }
    }
    if (o.type == OType.WINDOW || o.shape == OShape.ROUND) LabeledSlider("Allège", o.sill, 0f..2f, { "%.2f m".format(it) }) { onChange(o.copy(sill = it)) }
    Text("Dimensions courantes (normes)", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        STD_OPENINGS.filter { it.type == o.type }.forEach { s ->
            Chip(s.label, o.w == s.w && o.h == s.h && o.shape == s.shape) { onChange(o.copy(w = s.w, h = s.h, sill = s.sill, shape = s.shape)) }
        }
    }
    Text("Forme de l'ouverture", fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OShape.values().forEach { sh ->
            Chip(sh.label, o.shape == sh) { onChange(o.copy(shape = sh, h = if (sh == OShape.ROUND) o.w else o.h)) }
        }
    }
    if (o.type == OType.DOOR) {
        Text("Ouverture de la porte", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ToolBtn(Ico.FLIP, "Autre sens", o.flipSide, Modifier.width(86.dp)) { onChange(o.copy(flipSide = !o.flipSide)) }
            ToolBtn(Ico.FLIP, "Autre charnière", o.flipHinge, Modifier.width(112.dp)) { onChange(o.copy(flipHinge = !o.flipHinge)) }
        }
    }
    Text("Matériau du cadre", fontSize = 12.sp); MatRow(FRAME_MATS, o.mat) { onChange(o.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(o.tint) { onChange(o.copy(tint = it)) }
}

@Composable
fun SlabPanel(sl: Slab, p: Project? = null, onChange: (Slab) -> Unit) {
    val surf = sl.name != "Dalle"
    if (surf) {
        Text("Type de surface", fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SURF_PRESETS.forEach { pr ->
                Chip(pr.label, sl.name == pr.label) { onChange(sl.copy(name = pr.label, mat = pr.mat, t = pr.t)) }
            }
        }
    }
    if (p != null && sl.pts.size >= 3) {
        val bw = sl.pts.maxOf { it.first } - sl.pts.minOf { it.first }
        val bd = sl.pts.maxOf { it.second } - sl.pts.minOf { it.second }
        LabeledSlider("Longueur (X)", bw, 0.3f..30f, { "%.2f m".format(it) }) { p.resizeSlab(sl.id, it, null) }
        LabeledSlider("Largeur (Y)", bd, 0.3f..30f, { "%.2f m".format(it) }) { p.resizeSlab(sl.id, null, it) }
    }
    LabeledSlider("Épaisseur", sl.t, if (surf) 0.005f..0.10f else 0.05f..0.5f, { "${(it * 100).roundToInt()} cm" }) { onChange(sl.copy(t = it)) }
    LabeledSlider("Niveau (bas)", sl.z, 0f..6f, { "%.2f m".format(it) }) { onChange(sl.copy(z = it)) }
    if (!surf) { Text("Matériau", fontSize = 12.sp); MatRow(SLAB_MATS, sl.mat) { onChange(sl.copy(mat = it)) } }
    Text("Couleur", fontSize = 12.sp); TintRow(sl.tint) { onChange(sl.copy(tint = it)) }
    if (p != null && sl.pts.size >= 3) {
        CutRow(if (surf) "Couper la surface à une mesure" else "Couper la dalle à une mesure", "1", "verticale (depuis la gauche)" to "horizontale (depuis le haut)") { v, horizontal -> p.cutSlab(sl.id, v, !horizontal) }
    }
}

@Composable
fun AddSubRow(p: Project) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ToolBtn(Ico.PLUS, "Ajouter", !p.subtractOn, Modifier.weight(1f)) { p.subtractOn = false }
        ToolBtn(Ico.MINUS, "Soustraire", p.subtractOn, Modifier.weight(1f), if (p.subtractOn) Color(0xFFD32F2F) else null) { p.subtractOn = true }
    }
    if (p.subtractOn) {
        Text("Soustraire : tracez une forme (rectangle, cercle…). La partie des murs / dalles / surfaces qu'elle recouvre est retirée.", fontSize = 12.sp, color = Color(0xFFD32F2F))
    }
}

@Composable
fun DecoCatalog(p: Project) {
    Text("Touchez un objet, puis touchez le plan pour le poser.", fontSize = 13.sp)
    DecoCat.values().forEach { cat ->
        Text(cat.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DecoType.values().filter { it.cat == cat }.forEach { t ->
                Chip(t.icon + " " + t.label, p.tplDeco == t) { p.tplDeco = t }
            }
        }
    }
}

@Composable
fun DecoPanel(d: Deco, p: Project, onChange: (Deco) -> Unit) {
    Text(d.type.icon + " " + d.type.label, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    LabeledSlider("Largeur", d.w, 0.1f..8f, { "%.2f m".format(it) }) { onChange(d.copy(w = it)) }
    LabeledSlider("Profondeur", d.d, 0.1f..8f, { "%.2f m".format(it) }) { onChange(d.copy(d = it)) }
    LabeledSlider("Hauteur", d.h, 0.05f..6f, { "%.2f m".format(it) }) { onChange(d.copy(h = it)) }
    LabeledSlider("Rotation", d.rot, 0f..360f, { "${it.roundToInt()}°" }) { onChange(d.copy(rot = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(d.tint) { onChange(d.copy(tint = it)) }
    ToolBtn(Ico.COPY, "Dupliquer", false, Modifier.width(92.dp)) { p.duplicateDeco(d.id) }
}

@Composable
fun DuplicatePanel(p: Project) {
    val ctx = LocalContext.current
    var dist by remember { mutableStateOf("1") }
    var nb by remember { mutableStateOf("1") }
    fun num(t: String, d: Float) = t.replace(',', '.').toFloatOrNull() ?: d
    fun go(dx: Float, dy: Float) {
        val d = num(dist, 1f).coerceAtLeast(0f)
        Toast.makeText(ctx, p.duplicateSelection(dx * d, dy * d, num(nb, 1f).roundToInt()), Toast.LENGTH_SHORT).show()
    }
    Text(
        if (p.multi.isEmpty()) "Touchez les éléments à copier (plusieurs possible), puis choisissez la direction de la copie."
        else "${p.multi.size} élément(s) à copier. Les portes et fenêtres sont copiées avec leur mur.",
        fontSize = 13.sp
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Distance", fontSize = 12.sp); NumBox(dist) { dist = it }; Text("m", fontSize = 13.sp)
        Spacer(Modifier.width(8.dp))
        Text("Nombre de copies", fontSize = 12.sp); NumBox(nb) { nb = it }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("← Gauche", true) { go(-1f, 0f) }
        Chip("→ Droite", true) { go(1f, 0f) }
        Chip("↑ Haut", true) { go(0f, -1f) }
        Chip("↓ Bas", true) { go(0f, 1f) }
        Chip("Tout choisir", false) { p.selectAll() }
        Chip("Aucun", false) { p.toggleSel(null) }
    }
    Text("Copier vers un autre niveau (sans sélection : tout ce niveau)", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (k in p.lvMin..p.lvMax) if (k != p.level) Chip(levelName(k), false) {
            Toast.makeText(ctx, p.copyToLevel(k), Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
fun MeasurePanel(p: Project) {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Mètre automatique", p.measureMode == 0) { p.measureMode = 0; p.clearMeasures() }
        Chip("Entre 2 points", p.measureMode == 1) { p.measureMode = 1; p.clearMeasures() }
        Chip("Effacer les mesures", false) { p.clearMeasures() }
    }
    Text(
        if (p.measureMode == 0) "Touchez l'intérieur d'une pièce : largeur et longueur. Touchez un mur : sa longueur, ses faces intérieure et extérieure, son épaisseur."
        else "Touchez le point de départ, puis le point d'arrivée : distance, mesure horizontale et mesure verticale.",
        fontSize = 12.sp
    )
}

/** Les niveaux du bâtiment : un seul bouton au-dessus du plan, qui déroule la liste. */
@Composable
fun LevelMenu(p: Project) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xF20D2A6B)).clickable { open = true }
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconGlyph(Ico.LEVELS, 18.dp, Color.White)
            Spacer(Modifier.width(6.dp))
            Text(levelName(p.level), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            IconGlyph(Ico.CHEV, 16.dp, Color.White)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (k in p.lvMax downTo p.lvMin) {
                val n = p.levelCount(k)
                DropdownMenuItem(
                    text = { Text(levelName(k) + (if (n > 0) " ($n)" else "") + (if (k == p.level) "  ✔" else ""), fontWeight = if (k == p.level) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { p.selectLevel(k); open = false }
                )
            }
            DropdownMenuItem(text = { Text("+ Ajouter un étage") }, onClick = { open = false; Toast.makeText(ctx, p.addLevelUp(), Toast.LENGTH_SHORT).show() })
            DropdownMenuItem(text = { Text("+ Ajouter un sous-sol") }, onClick = { open = false; Toast.makeText(ctx, p.addLevelDown(), Toast.LENGTH_SHORT).show() })
            if (p.canRemoveLevel(p.level)) {
                DropdownMenuItem(text = { Text("Retirer ce niveau") }, onClick = { open = false; Toast.makeText(ctx, p.removeLevel(p.level), Toast.LENGTH_SHORT).show() })
            }
        }
    }
}

/** Petit bouton à icône seule pour la barre du haut. */
@Composable
fun BarIcon(ico: Ico, fill: Color? = null, onClick: () -> Unit) {
    val back = fill ?: Color(0xFFEEF1F6)
    val fore = if (fill != null) Color.White else Color(0xFF263238)
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(back).clickable { onClick() }, contentAlignment = Alignment.Center) {
        IconGlyph(ico, 22.dp, fore)
    }
}

/** Petit bouton posé sur la vue 3D. */
@Composable
fun FloatChip(ico: Ico?, text: String, on: Boolean, onClick: () -> Unit) {
    val fore = if (on) Color.White else Color(0xFF263238)
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) Color(0xF20D2A6B) else Color(0xEBFFFFFF)).clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (ico != null) { IconGlyph(ico, 16.dp, fore); Spacer(Modifier.width(5.dp)) }
        Text(text, color = fore, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Bandeau d'information d'une ligne posé sur le plan (petit : il ne cache pas le dessin). */
@Composable
fun InfoPill(text: String, color: Long, maxLines: Int = 1) {
    Text(
        text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = maxLines,
        modifier = Modifier.background(Color(color), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
fun FormeRow(sel: Forme, options: List<Forme>, onPick: (Forme) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { f -> Chip(f.label, sel == f) { onPick(f) } }
    }
}

/** Outils dont on peut choisir plusieurs éléments d'un coup (avec « Choisir » dans le panneau de l'outil). */
private val PICKABLE = setOf(Tool.WALL, Tool.SLAB, Tool.SURFACE, Tool.COLUMN, Tool.DOOR, Tool.WINDOW, Tool.STAIR, Tool.ENTRY, Tool.DECO, Tool.TEXT)

/** Tout choisir / Aucun, et choisir d'un coup tous les murs, toutes les portes, toutes les fenêtres… du niveau. */
@Composable
fun SelectionBar(p: Project, tool: Tool) {
    val kind: Tool? = if (tool in PICKABLE) tool else null
    val n = p.countKind(kind)
    val kinds = listOf(
        Tool.WALL to "Murs", Tool.DOOR to "Portes", Tool.WINDOW to "Fenêtres", Tool.COLUMN to "Poteaux", Tool.SLAB to "Dalles",
        Tool.SURFACE to "Gazon", Tool.DECO to "Objets", Tool.STAIR to "Escaliers", Tool.ENTRY to "Marches", Tool.TEXT to "Textes"
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Tout choisir ($n)", false) { p.selectKind(kind) }
        if (kind == null) {
            kinds.forEach { (t, label) ->
                val c = p.countKind(t)
                if (c > 0) Chip("$label ($c)", false) { p.selectKind(t) }
            }
        }
        Chip("Aucun", false) { p.toggleSel(null) }
    }
}

@Composable
fun ArrowBtn(rot: Float, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF0D2A6B)).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Box(Modifier.rotate(rot)) { IconGlyph(Ico.ARROW, 22.dp, Color.White) }
    }
}

/** Déplace ce qui est choisi, avec précision, par les flèches. */
@Composable
fun MovePad(p: Project) {
    var step by remember { mutableFloatStateOf(0.1f) }
    Text("Déplacer avec les flèches", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.01f to "1 cm", 0.05f to "5 cm", 0.1f to "10 cm", 0.5f to "50 cm").forEach { (v, t) -> Chip(t, step == v) { step = v } }
        Spacer(Modifier.width(4.dp))
        ArrowBtn(270f) { p.nudge(-step, 0f) }
        ArrowBtn(0f) { p.nudge(0f, -step) }
        ArrowBtn(180f) { p.nudge(0f, step) }
        ArrowBtn(90f) { p.nudge(step, 0f) }
    }
    if (p.multi.any { it is Sel.W }) {
        Chip("Murs reliés : " + (if (p.followLinked) "ils suivent" else "ils restent en place"), p.followLinked) { p.followLinked = !p.followLinked }
    }
}

@Composable
fun MultiPanel(p: Project) {
    val ctx = LocalContext.current
    val ws = p.multi.filterIsInstance<Sel.W>().mapNotNull { s -> p.walls.firstOrNull { it.id == s.id } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${p.multi.size} éléments sélectionnés", Modifier.weight(1f), fontSize = 14.sp)
        ToolBtn(Ico.CLOSE, "Aucun", false, Modifier.width(72.dp)) { p.toggleSel(null) }
        Spacer(Modifier.width(6.dp))
        ToolBtn(Ico.COPY, "Copier", false, Modifier.width(72.dp)) { Toast.makeText(ctx, p.duplicateSelection(0.5f, 0.5f), Toast.LENGTH_SHORT).show() }
        Spacer(Modifier.width(6.dp))
        ToolBtn(Ico.TRASH, "Tout supprimer", false, Modifier.width(104.dp), Color(0xFFD32F2F)) { p.deleteSel() }
    }
    if (ws.size == 2) {
        ToolBtn(Ico.WALL, "Joindre les 2 murs", true, Modifier.fillMaxWidth()) {
            Toast.makeText(ctx, p.joinWalls(ws[0].id, ws[1].id), Toast.LENGTH_LONG).show()
        }
    } else {
        Text("Sélectionnez exactement 2 murs pour les joindre (coin, T ou croisement).", fontSize = 12.sp)
    }
    if (ws.isNotEmpty()) {
        Text("Modifier les ${ws.size} murs sélectionnés", fontSize = 13.sp)
        WallPanel(ws.first()) { n ->
            ws.forEach { w ->
                p.updateWall(w.copy(cat = n.cat, t = n.t, h = n.h, mat = n.mat, tint = n.tint, chainH = n.chainH,
                    chainBotH = n.chainBotH, chainExtra = n.chainExtra, chainMat = n.chainMat))
            }
        }
    }
}

/** Petit bouton rond-carré avec une icône seule (barre du panneau de réglages). */
@Composable
private fun MiniIcon(ico: Ico, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(color).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { IconGlyph(ico, 20.dp, Color.White) }
}

@Composable
fun PropsPanel(
    p: Project, tool: Tool, forme: Forme, onForme: (Forme) -> Unit,
    pickMode: Boolean, onPickMode: (Boolean) -> Unit,
    open: Boolean, onOpen: (Boolean) -> Unit, big: Boolean, onBig: (Boolean) -> Unit
) {
    val sel = p.sel
    if (sel == null && tool !in PICKABLE && tool !in listOf(Tool.SELECT, Tool.MOVE, Tool.DUPLICATE, Tool.MEASURE)) return
    val ctxP = LocalContext.current
    val screenH = LocalConfiguration.current.screenHeightDp
    val choosing = pickMode && tool in PICKABLE
    // fermé par défaut : le plan garde presque tout l'écran. Ouvert, le panneau reste sous un quart de l'écran (presque la moitié si on l'agrandit).
    val maxH = maxOf(110f, screenH * (if (big) 0.45f else 0.26f)).dp

    // titre court de la barre, indication sous la barre, et possibilité de copier / supprimer
    var title = ""; var hint = ""; var deletable = false
    when {
        tool == Tool.DUPLICATE -> { title = "Dupliquer"; hint = "Copier des éléments" }
        tool == Tool.MEASURE -> { title = "Mètre"; hint = "Mesurer sur le plan" }
        p.multi.size >= 2 -> { title = "${p.multi.size} éléments choisis" }
        sel is Sel.W -> { title = "Mur choisi"; deletable = true }
        sel is Sel.O -> { title = if (p.openings.firstOrNull { it.id == sel.id }?.type == OType.DOOR) "Porte choisie" else "Fenêtre choisie"; deletable = true }
        sel is Sel.C -> { title = "Poteau choisi"; deletable = true }
        sel is Sel.S -> { title = p.slabs.firstOrNull { it.id == sel.id }?.let { if (it.name != "Dalle") it.name + " choisie" else "Dalle choisie" } ?: "Surface choisie"; deletable = true }
        sel is Sel.D -> { title = "Objet choisi"; deletable = true }
        sel is Sel.L -> { title = "Texte choisi"; deletable = true }
        sel is Sel.T -> { title = if (p.stairs.firstOrNull { it.id == sel.id }?.kind?.entry == true) "Marches d'entrée choisies" else "Escalier choisi"; deletable = true }
        tool == Tool.SELECT -> { title = "Choisir"; hint = "Touchez des éléments pour les choisir (plusieurs possible). Retouchez-en un pour le retirer." }
        tool == Tool.MOVE -> { title = "Déplacer"; hint = "Faites glisser un élément. Si plusieurs sont choisis, touchez l'un d'eux : tous bougent ensemble. À deux doigts : zoom et déplacement de la vue." }
        choosing -> { title = "Choisir · " + tool.label; hint = "Touchez pour choisir (plusieurs possible). Retouchez pour retirer." }
        tool == Tool.WALL -> { title = "Mur"; hint = "Choisissez la forme puis tracez au doigt" }
        tool == Tool.SLAB -> { title = "Dalle"; hint = "Choisissez la forme puis tracez" }
        tool == Tool.SURFACE -> { title = "Gazon, tapis, sols"; hint = "Choisissez la forme puis tracez" }
        tool == Tool.DECO -> { title = "Décoration"; hint = "Meubles, plantes, extérieur" }
        tool == Tool.TEXT -> { title = "Texte"; hint = "Touchez le plan pour écrire (Douche, Fenêtre, Salon…). Touchez un texte pour le choisir, retouchez-le pour le modifier." }
        tool == Tool.COLUMN -> { title = "Poteaux"; hint = "Style des nouveaux poteaux" }
        tool == Tool.DOOR -> { title = "Portes"; hint = "Style des nouvelles portes" }
        tool == Tool.WINDOW -> { title = "Fenêtres"; hint = "Style des nouvelles fenêtres" }
        tool == Tool.STAIR -> { title = "Escalier"; hint = "Choisissez le type, puis touchez le plan" }
        tool == Tool.ENTRY -> { title = "Marches d'entrée"; hint = "Touchez le plan près d'une porte, elles se calent contre le mur" }
    }

    // barre du panneau : toujours visible, très mince ; on la touche pour dérouler les réglages
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFEEF1F6)).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, Modifier.weight(1f).clickable { onOpen(!open) }.padding(vertical = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (deletable) {
            MiniIcon(Ico.COPY, Color(0xFF0D2A6B)) { Toast.makeText(ctxP, p.duplicateSelection(0.5f, 0.5f), Toast.LENGTH_SHORT).show() }
            MiniIcon(Ico.TRASH, Color(0xFFD32F2F)) { p.deleteSel() }
        }
        if (open) {
            Chip(if (big) "Plus petit" else "Agrandir", false) { onBig(!big) }
        }
        Chip(if (open) "Réduire" else "Réglages", open) { onOpen(!open) }
    }
    if (!open) return
    Column(Modifier.fillMaxWidth().heightIn(max = maxH).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp)) {
        if (hint.isNotEmpty()) Text(hint, fontSize = 12.sp, color = Color(0xFF455A64))
        // dans chaque outil : ajouter de nouveaux éléments, ou choisir ceux qui existent (un seul, plusieurs, tous)
        if (tool in PICKABLE) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Mode", fontSize = 12.sp)
                Chip("Ajouter", !pickMode) { onPickMode(false) }
                Chip("Choisir", pickMode) { onPickMode(true) }
            }
        }
        if (!choosing && (tool == Tool.WALL || tool == Tool.SLAB || tool == Tool.SURFACE)) AddSubRow(p)
        if (choosing || tool == Tool.SELECT || tool == Tool.MOVE) {
            SelectionBar(p, tool)
            if (p.multi.isNotEmpty()) MovePad(p)
        }
        when {
            tool == Tool.DUPLICATE -> DuplicatePanel(p)
            tool == Tool.MEASURE -> MeasurePanel(p)
            p.multi.size >= 2 -> MultiPanel(p)
            sel is Sel.W -> p.walls.firstOrNull { it.id == sel.id }?.let { wl -> WallPanel(wl, p) { n -> p.updateWall(n) } }
            sel is Sel.O -> p.openings.firstOrNull { it.id == sel.id }?.let { OpeningPanel(it) { n -> p.updateOpening(n) } }
            sel is Sel.C -> p.columns.firstOrNull { it.id == sel.id }?.let { ColumnPanel(it) { n -> p.updateColumn(n) } }
            sel is Sel.S -> p.slabs.firstOrNull { it.id == sel.id }?.let { SlabPanel(it, p) { n -> p.updateSlab(n) } }
            sel is Sel.D -> p.decos.firstOrNull { it.id == sel.id }?.let { DecoPanel(it, p) { n -> p.updateDeco(n) } }
            sel is Sel.T -> p.stairs.firstOrNull { it.id == sel.id }?.let { StairPanel(it) { n -> p.updateStair(n) } }
            sel is Sel.L -> p.texts.firstOrNull { it.id == sel.id }?.let { tx ->
                TextPanel(tx, true, { n -> p.styleText(n) }) { p.textDialog = TextDlg(tx.id, tx.x, tx.y, tx.text) }
                if (tool == Tool.TEXT && !choosing) MovePad(p)
            }
            tool == Tool.SELECT || tool == Tool.MOVE || choosing -> {}
            tool == Tool.WALL -> {
                FormeRow(forme, Forme.values().toList(), onForme)
                Chip("Équerre auto 90° : " + (if (p.squareOn) "oui" else "non"), p.squareOn) { p.squareOn = !p.squareOn }
                ShapeSizeRow(p, tool, forme)
                WallPanel(p.tplWall) { p.tplWall = it }
            }
            tool == Tool.SLAB -> {
                FormeRow(forme, Forme.values().filter { it != Forme.LINE }, onForme)
                ShapeSizeRow(p, tool, forme)
                SlabPanel(p.tplSlab) { p.tplSlab = it }
            }
            tool == Tool.SURFACE -> {
                FormeRow(forme, Forme.values().filter { it != Forme.LINE }, onForme)
                ShapeSizeRow(p, tool, forme)
                SlabPanel(p.tplSurf) { p.tplSurf = it }
            }
            tool == Tool.DECO -> DecoCatalog(p)
            tool == Tool.TEXT -> TextPanel(p.tplText, false, { n -> p.tplText = n }) {}
            tool == Tool.COLUMN -> ColumnPanel(p.tplCol) { p.tplCol = it }
            tool == Tool.DOOR -> OpeningPanel(p.tplDoor) { p.tplDoor = it }
            tool == Tool.WINDOW -> OpeningPanel(p.tplWin) { p.tplWin = it }
            tool == Tool.STAIR -> StairPanel(p.tplStair) { p.tplStair = it }
            tool == Tool.ENTRY -> StairPanel(p.tplEntry) { p.tplEntry = it }
        }
    }
}

/** Petit bouton Gras / Italique / Souligné : le mot s'écrit lui-même dans son style. */
@Composable
private fun StyleBtn(label: String, on: Boolean, bold: Boolean, italic: Boolean, underline: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.height(36.dp), contentPadding = PaddingValues(horizontal = 12.dp), colors = btnColors(on)) {
        Text(
            label, fontSize = 14.sp, maxLines = 1,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = if (underline) TextDecoration.Underline else TextDecoration.None
        )
    }
}

/** Police d'écriture, gras / italique / souligné et couleur : les mêmes réglages dans la fenêtre de saisie et dans le panneau. */
@Composable
fun TextStyleRows(t: Texte, onChange: (Texte) -> Unit) {
    Text("Police d'écriture", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Police.values().forEach { pol ->
            Button(
                onClick = { onChange(t.copy(police = pol)) }, modifier = Modifier.height(36.dp),
                contentPadding = PaddingValues(horizontal = 12.dp), colors = btnColors(t.police == pol)
            ) { Text(pol.label, fontSize = 15.sp, maxLines = 1, fontFamily = FontFamily(Render.typefaceOf(pol, false, false))) }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StyleBtn("Gras", t.bold, true, false, false) { onChange(t.copy(bold = !t.bold)) }
        StyleBtn("Italique", t.italic, false, true, false) { onChange(t.copy(italic = !t.italic)) }
        StyleBtn("Souligné", t.underline, false, false, true) { onChange(t.copy(underline = !t.underline)) }
    }
    Text("Couleur", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TEXT_COLORS.forEach { col ->
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(col))
                    .border(if (col == t.color) 3.dp else 1.dp, if (col == t.color) Color(0xFF1E88E5) else Color.Gray, CircleShape)
                    .clickable { onChange(t.copy(color = col)) }
            )
        }
    }
}

/**
 * Réglages d'un texte : celui qui est choisi sur le plan (placed = true), ou celui des prochains textes qu'on écrira.
 */
@Composable
fun TextPanel(t: Texte, placed: Boolean, onChange: (Texte) -> Unit, onEditText: () -> Unit) {
    if (placed) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("« " + t.text.replace('\n', ' ') + " »", Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Chip("Modifier le texte", false, onEditText)
        }
    } else {
        Text("Aspect des prochains textes", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    TextStyleRows(t, onChange)
    LabeledSlider("Taille", t.size, 0.1f..2f, { "${(it * 100).roundToInt()} cm" }) { onChange(t.copy(size = it)) }
    LabeledSlider("Rotation", t.rot, 0f..360f, { "${it.roundToInt()}°" }) { onChange(t.copy(rot = it)) }
    Text("Afficher sur", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Plan et vue 3D", t.show == 0) { onChange(t.copy(show = 0)) }
        Chip("Plan seulement", t.show == 1) { onChange(t.copy(show = 1)) }
        Chip("Vue 3D seulement", t.show == 2) { onChange(t.copy(show = 2)) }
    }
    if (t.show != 1) {
        Text("Dans la vue 3D", fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Debout, face à vous", !t.flat) { onChange(t.copy(flat = false, h3 = if (t.flat) 1.0f else t.h3)) }
            Chip("Posé à plat", t.flat) { onChange(t.copy(flat = true, h3 = if (!t.flat) 0.2f else t.h3)) }
        }
        LabeledSlider("Hauteur", t.h3, 0f..6f, { "%.2f m".format(it) }) { onChange(t.copy(h3 = it)) }
    }
}

/** Fenêtre pour écrire (ou modifier) un texte : saisie libre, modèles prêts (Douche, Fenêtre, Salon…), police et aspect, aperçu. */
@Composable
fun TextDialog(p: Project, dlg: TextDlg) {
    val existing = if (dlg.id != 0L) p.texts.firstOrNull { it.id == dlg.id } else null
    var txt by remember(dlg) { mutableStateOf(dlg.initial) }
    var st by remember(dlg) { mutableStateOf(existing ?: p.tplText) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(dlg) { try { focus.requestFocus() } catch (e: Exception) { } }
    val lum = (0.299f * ((st.color shr 16) and 255) + 0.587f * ((st.color shr 8) and 255) + 0.114f * (st.color and 255)) / 255f
    AlertDialog(
        onDismissRequest = { p.textDialog = null },
        title = { Text(if (existing == null) "Écrire sur le plan" else "Modifier le texte") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = txt, onValueChange = { txt = it }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    minLines = 1, maxLines = 4, label = { Text("Texte à écrire") }, placeholder = { Text("Ex. : Douche") }
                )
                Spacer(Modifier.height(4.dp))
                Text("Modèles", fontSize = 12.sp)
                TEXT_PRESETS.chunked(8).forEach { rowItems ->
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowItems.forEach { name -> Chip(name, txt == name) { txt = name } }
                    }
                }
                TextStyleRows(st) { st = it }
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (lum > 0.72f) Color(0xFF455A64) else Color(0xFFF5F7FA)).padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        txt.ifBlank { "Aperçu" }, color = Color(st.color), fontSize = 24.sp,
                        fontFamily = FontFamily(Render.typefaceOf(st.police, st.bold, st.italic)),
                        textDecoration = if (st.underline) TextDecoration.Underline else TextDecoration.None
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = p.textDialog
                p.textDialog = null
                if (d != null) {
                    if (d.id == 0L) { p.tplText = st.copy(id = 0L, text = ""); p.addText(d.x, d.y, txt) }
                    else p.editText(d.id, txt, st)
                }
            }) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = { p.textDialog = null }) { Text("Annuler") } }
    )
}

@Composable
fun StairPanel(st: Stair, onChange: (Stair) -> Unit) {
    val spiral = st.kind == StairKind.SPIRAL
    val entry = st.kind.entry
    Text("Type", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StairKind.values().filter { it.entry == entry }.forEach { k ->
            Chip(k.label, st.kind == k) {
                onChange(stairDefaults(k).copy(id = st.id, x = st.x, y = st.y, rot = st.rot, mat = st.mat, tint = st.tint))
            }
        }
    }
    if (spiral) LabeledSlider("Diamètre", st.w, 0.8f..2.5f, { "%.2f m".format(it) }) { onChange(st.copy(w = it)) }
    else LabeledSlider("Largeur", st.w, 0.6f..3.5f, { "%.2f m".format(it) }) { onChange(st.copy(w = it)) }
    if (entry) {
        LabeledSlider("Hauteur du seuil", st.rise, 0.1f..1.2f, { "${(it * 100).roundToInt()} cm" }) { onChange(st.copy(rise = it)) }
        LabeledSlider("Marches", st.steps.toFloat(), 1f..8f, { "${it.roundToInt()} marches" }) { onChange(st.copy(steps = it.roundToInt().coerceIn(1, 8))) }
        LabeledSlider("Palier", st.landing, 0.4f..3f, { "%.2f m".format(it) }) { onChange(st.copy(landing = it)) }
    } else {
        LabeledSlider("Hauteur à monter", st.rise, 1f..6f, { "%.2f m".format(it) }) { onChange(st.copy(rise = it)) }
        LabeledSlider("Marches", st.steps.toFloat(), 3f..30f, { "${it.roundToInt()} marches" }) { onChange(st.copy(steps = it.roundToInt().coerceIn(3, 30))) }
    }
    if (!spiral) LabeledSlider("Giron", st.tread, 0.15f..0.45f, { "${(it * 100).roundToInt()} cm" }) { onChange(st.copy(tread = it)) }
    LabeledSlider("Rotation", st.rot, 0f..360f, { "${it.roundToInt()}°" }) { onChange(st.copy(rot = it)) }
    if (!entry) {
        if (st.kind != StairKind.STRAIGHT) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Virage à gauche", !st.mirror) { onChange(st.copy(mirror = false)) }
                Chip("Virage à droite", st.mirror) { onChange(st.copy(mirror = true)) }
            }
        }
        Chip("Garde-corps : " + (if (st.rail) "oui" else "non"), st.rail) { onChange(st.copy(rail = !st.rail)) }
    }
    Text("Matériau", fontSize = 12.sp); MatRow(STRUCT_MATS, st.mat) { onChange(st.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(st.tint) { onChange(st.copy(tint = it)) }
    val riser = (stairRiser(st) * 100).roundToInt()
    Text(
        "Hauteur de marche " + riser + " cm  ·  Giron " + (st.tread * 100).roundToInt() + " cm  ·  " + stairComfort(st),
        fontSize = 12.sp, color = Color(0xFF455A64)
    )
}

@Composable
fun RoofPanel(p: Project) {
    val r = p.roof
    fun upd(n: Roof) { p.roof = n.copy(enabled = true) }
    Column(Modifier.fillMaxWidth().heightIn(max = maxOf(140f, LocalConfiguration.current.screenHeightDp * 0.30f).dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Afficher le toit", Modifier.weight(1f)); Switch(checked = r.enabled, onCheckedChange = { p.roof = r.copy(enabled = it) })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RoofType.values().forEach { t -> Chip(t.label, r.type == t) { upd(r.copy(type = t)) } }
        }
        if (r.type != RoofType.FLAT) {
            LabeledSlider("Pente", r.pitch, 5f..60f, { "${it.roundToInt()}°" }) { upd(r.copy(pitch = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Faîtage sens X", r.ridgeX) { upd(r.copy(ridgeX = true)) }
                Chip("Faîtage sens Y", !r.ridgeX) { upd(r.copy(ridgeX = false)) }
            }
        }
        LabeledSlider("Débord", r.overhang, 0f..1.2f, { "${(it * 100).roundToInt()} cm" }) { upd(r.copy(overhang = it)) }
        LabeledSlider("Épaisseur", r.thick, 0.05f..0.4f, { "${(it * 100).roundToInt()} cm" }) { upd(r.copy(thick = it)) }
        Text("Matériau", fontSize = 12.sp); MatRow(ROOF_MATS, r.mat) { upd(r.copy(mat = it)) }
        Text("Couleur", fontSize = 12.sp); TintRow(r.tint) { upd(r.copy(tint = it)) }
    }
}

// ---------------------------------------------------------------- application
@Composable
fun App(project: Project, projName: String, onHome: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(Tool.WALL) }
    var formeWall by remember { mutableStateOf(Forme.LINE) }
    var formeSlab by remember { mutableStateOf(Forme.RECT) }
    val forme = if (tool == Tool.SLAB || tool == Tool.SURFACE) formeSlab else formeWall
    val onForme: (Forme) -> Unit = { f -> if (tool == Tool.SLAB || tool == Tool.SURFACE) { formeSlab = f } else { formeWall = f } }
    var yaw by remember { mutableFloatStateOf(0.6f) }
    var pitch by remember { mutableFloatStateOf(0.5f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var facade by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }          // plein écran : le plan seul, sans aucune barre
    var pickMode by remember { mutableStateOf(false) }      // dans un outil : choisir des éléments au lieu d'en ajouter
    var panelOpen by remember { mutableStateOf(false) }     // panneau de réglages du plan : fermé au départ
    var panelBig by remember { mutableStateOf(false) }
    var texts3d by remember { mutableStateOf(true) }        // textes écrits sur le plan, visibles en 3D
    var dims3d by remember { mutableIntStateOf(0) }         // mesures en 3D : 0 aucune, 1 principales, 2 avec le détail des murs
    var set3d by remember { mutableStateOf(false) }
    var roofOpen by remember { mutableStateOf(true) }
    val orbit: (Offset, Float) -> Unit = { pan, z ->
        yaw += pan.x * 0.01f
        pitch = (pitch + pan.y * 0.01f).coerceIn(0.05f, 1.5f)
        zoom = (zoom * z).coerceIn(0.3f, 5f)
    }
    fun toast(ok: Boolean, dest: String) =
        Toast.makeText(ctx, if (ok) "Enregistré : $dest" else "Échec de l'enregistrement", Toast.LENGTH_LONG).show()

    BackHandler(enabled = true) { if (full) full = false else if (tab != 0) tab = 0 else onHome() }
    val hide = full && tab == 0

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        if (!hide) {
            // barre du haut : une seule ligne
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(30.dp))
                Column(Modifier.weight(1f)) {
                    Text("Conception de Plan", fontSize = 9.sp, color = Color.Gray, maxLines = 1)
                    Text(projName, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                BarIcon(Ico.UNDO) { project.undo() }
                BarIcon(Ico.REDO) {
                    if (project.canRedo) project.redo()
                    else Toast.makeText(ctx, "Rien à rétablir : « Retour » n'a rien annulé", Toast.LENGTH_SHORT).show()
                }
                BarIcon(Ico.SAVE, Color(0xFF2E7D32)) {
                    Store.save(ctx, projName, project)
                    Toast.makeText(ctx, "Projet « $projName » enregistré", Toast.LENGTH_LONG).show()
                }
                Box {
                    BarIcon(Ico.EXPORT) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        val imgDir = "Images/ConceptionDePlan/$projName"
                        val docDir = "Téléchargements/ConceptionDePlan/$projName"
                        DropdownMenuItem(text = { Text("Plan 2D (image)") }, onClick = {
                            menu = false
                            val lvs = Export.usedLevels(project)
                            toast(lvs.all { k -> Export.savePng(ctx, Export.planBitmap(project, k, lvs.size > 1), if (lvs.size > 1) "plan2d_niveau$k" else "plan2d", projName) }, imgDir)
                        })
                        DropdownMenuItem(text = { Text("Plan 2D (PDF)") }, onClick = {
                            menu = false; toast(Export.savePdf(ctx, project, yaw, pitch, zoom, projName, true), docDir)
                        })
                        DropdownMenuItem(text = { Text("Vue 3D (image)") }, onClick = {
                            menu = false; toast(Export.savePng(ctx, Export.view3dBitmap(project, yaw, pitch, zoom, dims3d, texts3d), "vue3d", projName), imgDir)
                        })
                        DropdownMenuItem(text = { Text("4 façades (images)") }, onClick = {
                            menu = false
                            toast(FACADES.all { (n, a) -> Export.savePng(ctx, Export.facadeBitmap(project, n, a), "facade_$n", projName) }, imgDir)
                        })
                        DropdownMenuItem(text = { Text("Projet complet (PDF)") }, onClick = {
                            menu = false; toast(Export.savePdf(ctx, project, yaw, pitch, zoom, projName), docDir)
                        })
                        DropdownMenuItem(text = { Text("Copie de sauvegarde du plan") }, onClick = {
                            menu = false; toast(Export.saveJson(ctx, project, projName), docDir)
                        })
                    }
                }
                Box {
                    BarIcon(Ico.MORE) { more = true }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        DropdownMenuItem(text = { Text("Mes projets") }, onClick = { more = false; onHome() })
                        DropdownMenuItem(text = { Text("Plan en plein écran") }, onClick = { more = false; tab = 0; full = true })
                        DropdownMenuItem(text = { Text("Supprimer la sélection", color = Color(0xFFD32F2F)) }, onClick = {
                            more = false
                            if (project.sel != null) project.deleteSel()
                            else Toast.makeText(ctx, "Avec l'outil Choisir, touchez un élément du plan, puis supprimez-le", Toast.LENGTH_LONG).show()
                        })
                    }
                }
            }
            // onglets : le onglet actif montre son nom, les autres seulement leur icône
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(Ico.PLAN2D to "Plan 2D", Ico.CUBE to "Vue 3D", Ico.FACADE to "Façades", Ico.ROOF to "Toit", Ico.IMAGE to "Image").forEachIndexed { i, t ->
                    val on = tab == i
                    Row(
                        Modifier.weight(if (on) 2.3f else 1f).height(32.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (on) Color(0xFF0D2A6B) else Color(0xFFEEF1F6))
                            .clickable { tab = i; project.sel = null; project.healJunctions() },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
                    ) {
                        IconGlyph(t.first, 18.dp, if (on) Color.White else Color(0xFF263238))
                        if (on) {
                            Spacer(Modifier.width(5.dp))
                            Text(t.second, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> PlanEditor(project, tool, forme, pickMode, full) { full = !full }
                1 -> Box(Modifier.fillMaxSize()) {
                    Scene(project, yaw, pitch, zoom, false, Modifier.fillMaxSize(), orbit, dims3d, texts3d)
                    Column(Modifier.align(Alignment.TopStart).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FloatChip(Ico.RULER, "Mesures", dims3d > 0) { dims3d = if (dims3d == 0) 1 else 0 }
                            if (dims3d > 0) FloatChip(null, "Détail des murs", dims3d == 2) { dims3d = if (dims3d == 2) 1 else 2 }
                            FloatChip(Ico.CUBE, "Réglages", set3d) { set3d = !set3d }
                        }
                        if (project.texts.any { it.show != 1 }) FloatChip(Ico.TEXT, "Textes", texts3d) { texts3d = !texts3d }
                        if (set3d) {
                            Column(Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xF5FFFFFF)).padding(10.dp)) {
                                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Style", fontSize = 12.sp)
                                    HouseStyle.values().forEach { st ->
                                        Chip(st.label, project.style == st) { project.style = st; Store.save(ctx, projName, project) }
                                    }
                                }
                                val usedLv = (project.lvMin..project.lvMax).filter { project.levelCount(it) > 0 }
                                if (usedLv.size > 1) {
                                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Jusqu'à", fontSize = 12.sp)
                                        Chip("Tous", project.viewTo >= 99) { project.viewTo = 99 }
                                        usedLv.forEach { k -> Chip(levelName(k), project.viewTo == k) { project.viewTo = k } }
                                    }
                                    LabeledSlider("Hauteur d'étage", project.floorH, 2.4f..4.5f, { "%.2f m".format(it) }) { project.floorH = it }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Toit", Modifier.weight(1f), fontSize = 13.sp)
                                    Switch(checked = project.roof.enabled, onCheckedChange = { project.roof = project.roof.copy(enabled = it) })
                                }
                            }
                        }
                    }
                }
                2 -> Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FACADES.forEachIndexed { i, f -> Chip("Façade " + f.first, facade == i) { facade = i } }
                    }
                    Scene(project, FACADES[facade].second, 0f, 1f, true, Modifier.weight(1f).fillMaxWidth())
                }
                3 -> Column(Modifier.fillMaxSize()) {
                    Scene(project, yaw, pitch, zoom, false, Modifier.weight(1f).fillMaxWidth(), orbit)
                    Row(
                        Modifier.fillMaxWidth().background(Color(0xFFEEF1F6)).padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Réglages du toit", Modifier.weight(1f).clickable { roofOpen = !roofOpen }.padding(vertical = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Chip(if (roofOpen) "Réduire" else "Afficher", roofOpen) { roofOpen = !roofOpen }
                    }
                    if (roofOpen) RoofPanel(project)
                }
                else -> ImageTab(project, projName) { tab = 0 }
            }
        }
        if (tab == 0 && !hide) {
            PropsPanel(project, tool, forme, onForme, pickMode, { pickMode = it }, panelOpen, { panelOpen = it }, panelBig, { panelBig = it })
            ToolRail(tool) { t ->
                tool = t
                pickMode = false
                if (t != Tool.SELECT && t != Tool.MOVE && t != Tool.DUPLICATE) project.sel = null
                if (t != Tool.MEASURE) project.clearMeasures()
            }
        }
    }
    project.textDialog?.let { TextDialog(project, it) }
}

@Composable
fun Scene(p: Project, yaw: Float, pitch: Float, zoom: Float, ortho: Boolean, modifier: Modifier, onGesture: (Offset, Float) -> Unit = { _, _ -> }, dims: Int = 0, texts: Boolean = true) {
    Canvas(modifier.clipToBounds().pointerInput(Unit) { detectTransformGestures { _, pan, z, _ -> onGesture(pan, z) } }) {
        drawIntoCanvas { Render.view3d(it.nativeCanvas, p, size.width, size.height, yaw, pitch, zoom, ortho, dims, texts) }
    }
}

@Composable
fun PlanEditor(p: Project, tool: Tool, forme: Forme, pickMode: Boolean, full: Boolean, onFull: () -> Unit) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(70f) }
    var off by remember { mutableStateOf(Offset(60f, 60f)) }
    var draft by remember { mutableStateOf<List<Wall>>(emptyList()) }
    var draftPts by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var anchor by remember { mutableStateOf(Offset.Zero) }
    var moving by remember { mutableStateOf(false) }
    var square by remember { mutableStateOf(false) }
    var vs by remember { mutableStateOf(IntSize.Zero) }
    fun toW(o: Offset) = Offset((o.x - off.x) / scale, (o.y - off.y) / scale)
    fun zoomBy(f: Float) {
        val c = Offset(vs.width / 2f, vs.height / 2f)
        val ns = (scale * f).coerceIn(15f, 300f)
        off = c - (c - off) * (ns / scale); scale = ns
    }
    fun outline(pts: List<Pair<Float, Float>>, base: Wall, closed: Boolean = true): List<Wall> {
        val res = ArrayList<Wall>()
        for (i in 0 until (if (closed) pts.size else pts.size - 1)) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            res.add(base.copy(id = 0, ax = a.first, ay = a.second, bx = b.first, by = b.second))
        }
        return res
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize().clipToBounds().onSizeChanged { vs = it }
            // à deux doigts : zoom et déplacement de la vue, dans tous les outils
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.changes.count { it.pressed } >= 2) {
                            val z = ev.calculateZoom(); val pan = ev.calculatePan(); val ctr = ev.calculateCentroid(true)
                            if (z != 1f || pan != Offset.Zero) {
                                val ns = (scale * z).coerceIn(15f, 300f)
                                off = ctr - (ctr - off) * (ns / scale) + pan
                                scale = ns
                            }
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
            .pointerInput(tool, forme, pickMode) {
                val selecting = pickMode && tool in PICKABLE
                when {
                    tool == Tool.PAN -> detectTransformGestures { centroid, pan, z, _ ->
                        val ns = (scale * z).coerceIn(15f, 300f)
                        off = centroid - (centroid - off) * (ns / scale) + pan
                        scale = ns
                    }
                    selecting -> detectTapGestures { o ->
                        val w = toW(o)
                        p.toggleSel(p.pick(w.x, w.y, only = tool))
                    }
                    tool == Tool.WALL || tool == Tool.SLAB || tool == Tool.SURFACE -> detectDragGestures(
                        onDragStart = { o ->
                            val w = toW(o); val (x, y) = p.snap(w.x, w.y)
                            anchor = Offset(x, y); draftPts = emptyList(); draft = emptyList()
                        },
                        onDrag = { ch, _ ->
                            ch.consume()
                            val w = toW(ch.position)
                            var (x, y) = p.snap(w.x, w.y)
                            var sq = false
                            if (forme == Forme.LINE) {
                                val ss = if (p.squareOn) p.squareSnap(anchor.x, anchor.y, x, y) else null
                                if (ss != null) { x = ss.first; y = ss.second; sq = ss.third }
                                if (ss == null) {
                                    if (abs(x - anchor.x) < 0.15f) x = anchor.x
                                    if (abs(y - anchor.y) < 0.15f) y = anchor.y
                                }
                            }
                            square = sq
                            val pts = formePoints(forme, anchor.x, anchor.y, x, y)
                            draftPts = pts
                            draft = if (tool == Tool.WALL) outline(pts, p.tplWall, forme != Forme.LINE)
                                    else outline(pts, p.tplWall.copy(t = 0.06f), true)
                        },
                        onDragEnd = {
                            val pts = draftPts
                            val bw = if (pts.isEmpty()) 0f else pts.maxOf { it.first } - pts.minOf { it.first }
                            val bh = if (pts.isEmpty()) 0f else pts.maxOf { it.second } - pts.minOf { it.second }
                            if (p.subtractOn) {
                                if (pts.size >= 3 && bw >= 0.1f && bh >= 0.1f) {
                                    val msg = if (tool == Tool.WALL) p.subtractFromWalls(pts) else p.subtractFromSlabs(pts, tool == Tool.SURFACE)
                                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(ctx, "Pour soustraire, choisissez une forme (rectangle, cercle…)", Toast.LENGTH_SHORT).show()
                                }
                            } else if (tool == Tool.WALL) {
                                if (forme == Forme.LINE) { if (hypot(bw, bh) > 0.1f) p.addWalls(outline(pts, p.tplWall, false)) }
                                else if (bw >= 0.3f && bh >= 0.3f) p.addWalls(outline(pts, p.tplWall, true))
                            } else if (pts.size >= 3 && bw >= 0.3f && bh >= 0.3f) {
                                if (tool == Tool.SURFACE) p.addSurface(pts) else p.addSlab(pts)
                            }
                            draft = emptyList(); draftPts = emptyList(); square = false
                        },
                        onDragCancel = { draft = emptyList(); draftPts = emptyList(); square = false }
                    )
                    tool == Tool.MOVE -> detectDragGestures(
                        onDragStart = { o -> val w = toW(o); moving = p.moveBegin(w.x, w.y, maxOf(0.3f, 26.dp.toPx() / scale)) },
                        onDrag = { ch, _ ->
                            // seul ce qui est choisi bouge : un doigt posé dans le vide ne déplace plus la vue (deux doigts pour la vue)
                            ch.consume()
                            if (moving) { val w = toW(ch.position); p.moveTo(w.x, w.y) }
                        },
                        onDragEnd = { if (moving) p.moveFinish(); moving = false },
                        onDragCancel = { if (moving) p.moveFinish(); moving = false }
                    )
                    else -> detectTapGestures { o ->
                        val w = toW(o)
                        when (tool) {
                            Tool.SELECT, Tool.DUPLICATE -> p.toggleSel(p.pick(w.x, w.y))
                            Tool.MEASURE -> p.measureTap(w.x, w.y)
                            Tool.COLUMN -> p.addColumn(w.x, w.y)
                            Tool.DECO -> p.addDeco(w.x, w.y)
                            Tool.TEXT -> p.textTap(w.x, w.y)
                            Tool.DOOR -> if (!p.addOpening(w.x, w.y, OType.DOOR)) Toast.makeText(ctx, "Touchez un mur", Toast.LENGTH_SHORT).show()
                            Tool.WINDOW -> if (!p.addOpening(w.x, w.y, OType.WINDOW)) Toast.makeText(ctx, "Touchez un mur", Toast.LENGTH_SHORT).show()
                            Tool.STAIR -> p.addStair(w.x, w.y, false)
                            Tool.ENTRY -> p.addStair(w.x, w.y, true)
                            else -> p.erase(w.x, w.y)
                        }
                    }
                }
            }
        ) {
            val vc = toW(Offset(size.width / 2f, size.height / 2f))
            p.viewCenter = vc.x to vc.y
            drawIntoCanvas { Render.plan(it.nativeCanvas, p, size.width, size.height, scale, off.x, off.y, draft, p.multi, if (p.subtractOn) 0x88D32F2F.toInt() else 0x881E88E5.toInt(), true) }
        }
        // en haut à gauche : le niveau (menu déroulant) puis, en dessous, de petits bandeaux d'une ligne
        Column(Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 8.dp, end = 56.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LevelMenu(p)
            if (draftPts.isEmpty() && p.multi.size == 1) {
                val ss = p.multi[0]
                val info: String? = when (ss) {
                    is Sel.W -> p.walls.firstOrNull { it.id == ss.id }?.let { "Long. %.2f m · Ép. %d cm · H %.2f m".format(it.len, (it.t * 100).roundToInt(), it.h) }
                    is Sel.O -> p.openings.firstOrNull { it.id == ss.id }?.let { "Larg. %.2f m · H %.2f m · Allège %.2f m".format(it.w, it.h, it.sill) }
                    is Sel.C -> p.columns.firstOrNull { it.id == ss.id }?.let { "%d × %d cm · H %.2f m".format((it.size * 100).roundToInt(), (it.depth * 100).roundToInt(), it.h) }
                    is Sel.S -> p.slabs.firstOrNull { it.id == ss.id }?.let { sl ->
                        val bw = sl.pts.maxOf { q -> q.first } - sl.pts.minOf { q -> q.first }
                        val bd = sl.pts.maxOf { q -> q.second } - sl.pts.minOf { q -> q.second }
                        "%.2f × %.2f m · Ép. %d cm · %.1f m²".format(bw, bd, (sl.t * 100).roundToInt(), polyArea(sl.pts))
                    }
                    is Sel.D -> p.decos.firstOrNull { it.id == ss.id }?.let { "%.2f × %.2f m · H %.2f m".format(it.w, it.d, it.h) }
                    is Sel.L -> p.texts.firstOrNull { it.id == ss.id }?.let { tx ->
                        val one = tx.text.replace('\n', ' ')
                        (if (one.length > 18) one.take(17) + "…" else one) + " · " + (tx.size * 100).roundToInt() + " cm"
                    }
                    is Sel.T -> p.stairs.firstOrNull { it.id == ss.id }?.let { st ->
                        if (st.kind.entry) "%s · %d marches · Palier %.2f m".format(st.kind.label, st.steps, st.landing)
                        else "%s · %d marches · Montée %.2f m".format(st.kind.label, st.steps, st.rise)
                    }
                }
                if (info != null) InfoPill(info, 0xD92E7D32)
            }
            if (tool == Tool.MEASURE && p.measureInfo.isNotEmpty()) InfoPill(p.measureInfo, 0xDDD81B60, 3)
            if (draftPts.size >= 2 && (tool == Tool.WALL || tool == Tool.SLAB || tool == Tool.SURFACE)) {
                val bw = draftPts.maxOf { it.first } - draftPts.minOf { it.first }
                val bh = draftPts.maxOf { it.second } - draftPts.minOf { it.second }
                val th = (p.tplWall.t * 100).roundToInt()
                val live = if (forme == Forme.LINE && tool == Tool.WALL) {
                    val a = draftPts[0]; val b = draftPts[1]
                    val ang = ((Math.toDegrees(atan2((b.second - a.second).toDouble(), (b.first - a.first).toDouble())) + 360.0) % 360.0).roundToInt()
                    "Long. %.2f m · Angle %d° · Ép. %d cm".format(hypot(bw, bh), ang, th) + (if (square) " · 90° ✔" else "")
                } else if (tool == Tool.SLAB || tool == Tool.SURFACE) {
                    "%.2f × %.2f m · %.1f m²".format(bw, bh, polyArea(draftPts))
                } else {
                    "%.2f × %.2f m · Ép. %d cm".format(bw, bh, th)
                }
                InfoPill(live, 0xDD0D2A6B)
            }
        }
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RoundIcon(Ico.ZOOM_IN, 38.dp) { zoomBy(1.25f) }
            RoundIcon(Ico.ZOOM_OUT, 38.dp) { zoomBy(0.8f) }
            RoundIcon(Ico.FIT, 38.dp) {
                val (s, ox, oy) = Render.fitPlan(p, vs.width.toFloat(), vs.height.toFloat())
                scale = s.coerceIn(15f, 300f); off = Offset(ox, oy)
            }
            RoundIcon(Ico.FULL, 38.dp) { onFull() }
        }
    }
}
