package com.archiplan

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
        val note = Store.note
        if (note != null) {
            Toast.makeText(ctx, note, Toast.LENGTH_LONG).show()
            Store.save(ctx, nm, pr)       // le plan restauré est réécrit tout de suite : le fichier abîmé n'est plus utilisé
        }
        Session.opened(nm, pr)
        project = pr; name = nm
    }
    val p = project; val n = name
    if (p == null || n == null) {
        HomeScreen(onOpen = { nm -> open(nm) }, onCreate = { raw -> open(Store.create(ctx, raw)) })
    } else {
        App(p, n) {
            Store.save(ctx, n, p)
            Session.closed()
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
    var toRename by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var renameErr by remember { mutableStateOf<String?>(null) }
    val fmt = remember { java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()) }
    // ouvrir un projet enregistré (copie de sauvegarde du plan, ou sauvegarde complète de plusieurs projets)
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val res = try {
                val shown = try {
                    ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)) else null
                    }
                } catch (e: Exception) { null }
                ctx.contentResolver.openInputStream(uri)?.use { Store.importer(ctx, it, shown) }
            } catch (e: Exception) { null }
            when {
                res == null -> Toast.makeText(ctx, "Ce fichier n'a pas pu être ouvert.", Toast.LENGTH_LONG).show()
                res.error != null -> Toast.makeText(ctx, res.error, Toast.LENGTH_LONG).show()
                res.names.size == 1 -> { items = Store.list(ctx); Toast.makeText(ctx, "Projet « ${res.names[0]} » ouvert depuis la sauvegarde", Toast.LENGTH_LONG).show(); onOpen(res.names[0]) }
                else -> { items = Store.list(ctx); Toast.makeText(ctx, "${res.names.size} projets ajoutés à « Mes projets »", Toast.LENGTH_LONG).show() }
            }
        }
    }
    // sauvegarder tous les projets dans un seul fichier, au choix de la personne (Téléchargements, Drive…)
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val n = try { ctx.contentResolver.openOutputStream(uri)?.use { Store.sauvegarder(ctx, null, it) } } catch (e: Exception) { null }
            Toast.makeText(ctx, if (n == null) "La sauvegarde n'a pas pu être faite" else if (n == 1) "Sauvegarde faite : 1 projet" else "Sauvegarde faite : $n projets", Toast.LENGTH_LONG).show()
        }
    }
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
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { openLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.weight(1f).height(52.dp), colors = btnColors(false), contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                IconGlyph(Ico.FOLDER, 22.dp, Color.Black)
                Spacer(Modifier.width(6.dp))
                Text("Ouvrir un projet enregistré", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            }
            Button(
                onClick = { if (items.isEmpty()) Toast.makeText(ctx, "Il n'y a encore aucun projet à sauvegarder", Toast.LENGTH_SHORT).show() else saveLauncher.launch("Mes projets - Conception de Plan.zip") },
                modifier = Modifier.weight(1f).height(52.dp), colors = btnColors(false), contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                IconGlyph(Ico.SAVE, 22.dp, Color.Black)
                Spacer(Modifier.width(6.dp))
                Text("Sauvegarder mes projets", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Mes projets", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (items.isEmpty()) {
            Text("Aucun projet pour le moment. Touchez « Nouveau projet » pour créer le premier, ou « Ouvrir un projet enregistré » si vous avez déjà une sauvegarde.", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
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
                        Text(nm, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                        Text(fmt.format(java.util.Date(ts)), fontSize = 12.sp, color = Color.Gray)
                    }
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable { renameText = nm; renameErr = null; toRename = nm }, contentAlignment = Alignment.Center) {
                        IconGlyph(Ico.EDIT, 23.dp, Color(0xFF0D2A6B))
                    }
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable {
                        val c = Store.duplicate(ctx, nm)
                        items = Store.list(ctx)
                        Toast.makeText(ctx, if (c != null) "Copie créée : « $c »" else "La copie n'a pas pu être faite", Toast.LENGTH_LONG).show()
                    }, contentAlignment = Alignment.Center) {
                        IconGlyph(Ico.COPY, 23.dp, Color(0xFF0D2A6B))
                    }
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable { toDelete = nm }, contentAlignment = Alignment.Center) {
                        IconGlyph(Ico.TRASH, 23.dp, Color(0xFFD32F2F))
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
    toRename?.let { nm ->
        AlertDialog(
            onDismissRequest = { toRename = null },
            title = { Text("Renommer le projet") },
            text = {
                Column {
                    OutlinedTextField(value = renameText, onValueChange = { renameText = it; renameErr = null }, singleLine = true, label = { Text("Nouveau nom") })
                    renameErr?.let { Text(it, fontSize = 12.sp, color = Color(0xFFD32F2F), modifier = Modifier.padding(top = 6.dp)) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val r = Store.rename(ctx, nm, renameText)
                    if (r == null) renameErr = if (Store.clean(renameText).isEmpty()) "Donnez un nom au projet." else "Ce nom est déjà utilisé par un autre projet."
                    else { items = Store.list(ctx); toRename = null }
                }, colors = btnColors(true)) { Text("Renommer") }
            },
            dismissButton = { TextButton(onClick = { toRename = null }) { Text("Annuler") } }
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
                    if (tool == Tool.BEAM || tool == Tool.RAIL) {
                        p.addBarreShape(if (tool == Tool.BEAM) BarKind.POUTRE else BarKind.GARDE_CORPS, pts, forme != Forme.LINE)?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() }
                    } else if (p.subtractOn) {
                        Toast.makeText(ctx, if (tool == Tool.WALL) p.subtractFromWalls(pts) else p.subtractFromSlabs(pts, tool == Tool.SURFACE), Toast.LENGTH_LONG).show()
                    } else if (tool == Tool.WALL) p.addWalls(p.outlineWalls(pts, p.tplWall, forme != Forme.LINE), autoBase = true) else if (tool == Tool.SURFACE) p.addSurface(pts) else p.addSlab(pts)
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
    // « Hauteur » = le corps du mur, à partir de son pied ; le pied est au sol, ou sur une dalle surélevée
    val corps = w.h - w.zb
    LabeledSlider("Hauteur", corps, 0.3f..6f, { "%.2f m".format(it) }) { onChange(w.copy(h = w.zb + it)) }
    if (p != null) {
        LabeledSlider("Pied du mur", w.zb, 0f..5f, { if (it < 0.01f) "au sol" else "%.2f m".format(it) }) { v -> onChange(w.copy(zb = v, h = v + corps)) }
        val dalle = p.wallBaseFor(w)
        if (dalle > 0.01f || w.zb > 0.01f) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (dalle > 0.01f) Chip("Poser sur la dalle (%.2f m)".format(dalle), kotlin.math.abs(w.zb - dalle) < 0.005f) { onChange(w.copy(zb = dalle, h = dalle + corps)) }
                Chip("Au sol", w.zb < 0.01f) { onChange(w.copy(zb = 0f, h = corps)) }
            }
        }
    }
    if (p != null && w.len > 0.01f) {
        LabeledSlider("Angle du mur", p.wallAngle(w), 0f..360f, { "${it.roundToInt()}°" }) { p.setWallAngle(w.id, it) }
        for (cn in p.cornerAngles(w)) {
            LabeledSlider(if (cn.atEnd) "Angle coin fin" else "Angle coin début", cn.angle, 10f..170f, { "${it.roundToInt()}°" }) { p.setCornerAngle(w.id, cn.atEnd, it) }
        }
    }
    Text("Catégorie de mur", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WallCat.values().forEach { c ->
            Chip(c.label, w.cat == c) { onChange(w.copy(cat = c, t = c.t, h = w.zb + c.h, mat = c.mat, chainH = c.chainH)) }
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
    // fonctionnement : un battant, deux battants, coulissant, fixe (fenêtre) — réservé aux ouvertures rectangulaires
    Text("Fonctionnement", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OKind.values().filter { o.type == OType.WINDOW || it != OKind.FIXE }.forEach { k ->
            val mini = when {
                k == OKind.DOUBLE -> if (o.type == OType.DOOR) 1.40f else 1.00f
                k == OKind.COULISSANT -> if (o.type == OType.DOOR) 1.50f else 1.20f
                else -> 0f
            }
            val dflt = when {
                k == OKind.DOUBLE -> if (o.type == OType.DOOR) 1.60f else 1.40f
                k == OKind.COULISSANT -> if (o.type == OType.DOOR) 2.00f else 1.80f
                else -> o.w
            }
            Chip(k.label, o.kind == k && (k == OKind.BATTANT || o.shape == OShape.RECT)) {
                onChange(o.copy(kind = k, shape = if (k == OKind.BATTANT) o.shape else OShape.RECT, w = if (o.w < mini) dflt else o.w))
            }
        }
    }
    if (o.type == OType.DOOR && o.kind == OKind.COULISSANT) Text("Matériau « Aluminium » : porte vitrée. Autre matériau : panneaux pleins.", fontSize = 11.sp, color = Color.Gray)
    Text("Dimensions courantes (normes)", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        STD_OPENINGS.filter { it.type == o.type }.forEach { s ->
            Chip(s.label, o.w == s.w && o.h == s.h && o.shape == s.shape && o.kind == s.kind) { onChange(o.copy(w = s.w, h = s.h, sill = s.sill, shape = s.shape, kind = s.kind)) }
        }
    }
    Text("Forme de l'ouverture", fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OShape.values().forEach { sh ->
            Chip(sh.label, o.shape == sh) { onChange(o.copy(shape = sh, h = if (sh == OShape.ROUND) o.w else o.h, kind = if (sh == OShape.RECT) o.kind else OKind.BATTANT)) }
        }
    }
    if ((o.type == OType.DOOR && (o.kind == OKind.BATTANT || o.kind == OKind.DOUBLE)) || (o.type == OType.WINDOW && o.kind == OKind.DOUBLE)) {
        Text(if (o.type == OType.DOOR) "Ouverture de la porte" else "Sens d'ouverture", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ToolBtn(Ico.FLIP, "Autre sens", o.flipSide, Modifier.width(86.dp)) { onChange(o.copy(flipSide = !o.flipSide)) }
            if (o.type == OType.DOOR && o.kind == OKind.BATTANT) ToolBtn(Ico.FLIP, "Autre charnière", o.flipHinge, Modifier.width(112.dp)) { onChange(o.copy(flipHinge = !o.flipHinge)) }
        }
    }
    Text("Matériau du cadre", fontSize = 12.sp); MatRow(FRAME_MATS, o.mat) { onChange(o.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(o.tint) { onChange(o.copy(tint = it)) }
}

/** Réglages de l'outil Fenêtres : où poser (mur, angle, toit) puis le style de la fenêtre. */
@Composable
fun WindowToolPanel(p: Project) {
    Text("Où poser la fenêtre ?", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Sur un mur", p.winPose == 0) { p.winPose = 0 }
        Chip("À l'angle", p.winPose == 1) { p.winPose = 1 }
        Chip("Dans le toit", p.winPose == 2) { p.winPose = 2 }
    }
    when (p.winPose) {
        1 -> Text("Touchez près d'un angle où deux murs se rejoignent : une fenêtre est posée sur chaque mur, collées à l'angle.", fontSize = 12.sp)
        2 -> {
            Text("Touchez le toit, au-dessus de la maison. Le toit doit avoir des pentes (onglet Toit).", fontSize = 12.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Petite 55×78" to (0.55f to 0.78f), "Standard 78×118" to (0.78f to 1.18f), "Grande 114×118" to (1.14f to 1.18f), "Large 134×98" to (1.34f to 0.98f)).forEach { (lb, sz) ->
                    Chip(lb, p.roofWin == sz) { p.roofWin = sz }
                }
            }
            LabeledSlider("Largeur", p.roofWin.first, 0.3f..2f, { "%.2f m".format(it) }) { p.roofWin = it to p.roofWin.second }
            LabeledSlider("Longueur", p.roofWin.second, 0.3f..2f, { "%.2f m".format(it) }) { p.roofWin = p.roofWin.first to it }
        }
    }
    if (p.winPose != 2) OpeningPanel(p.tplWin) { p.tplWin = it }
}

@Composable
fun SlabPanel(sl: Slab, p: Project? = null, onChange: (Slab) -> Unit) {
    val surf = sl.name != "Dalle"
    if (!surf) {
        Text("Genre", fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SlabSub.values().forEach { sb ->
                Chip(sb.label, sl.sub == sb) {
                    val lvl = if (sl.pts.size >= 3) sl.lv else (p?.level ?: 0)
                    onChange(slabWithSub(sl, sb, lvl, p?.walls?.filter { it.lv == lvl }?.maxOfOrNull { it.h }))
                }
            }
        }
        if (sl.sub == SlabSub.PLAFOND) Text("Le plafond se pose en haut des murs de l'étage. En 3D il cache l'intérieur : le bouton « Plafonds » des réglages 3D le masque.", fontSize = 12.sp, color = Color(0xFF455A64))
    }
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
    val fond = sl.sub == SlabSub.FONDATION && !surf
    if (fond) {
        Text(Fond.etiquette(sl), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6D4C41))
        LabeledSlider("Hauteur", sl.t, 0.15f..1.0f, { "${(it * 100).roundToInt()} cm" }) { onChange(sl.copy(t = it)) }
        LabeledSlider("Profondeur", -sl.z, 0.2f..3f, { "%.2f m".format(it) }) { onChange(sl.copy(z = -it)) }
        LabeledSlider("Soubassement", sl.soub, 0f..0.5f, { if (it < 0.04f) "aucun" else "${(it * 100).roundToInt()} cm" }) { onChange(sl.copy(soub = if (it < 0.04f) 0f else it)) }
        Text("Profondeur : du plancher fini au dessous de la semelle. Le soubassement est le muret de la largeur du mur, monté de la semelle au plancher.", fontSize = 12.sp, color = Color(0xFF455A64))
    } else {
        LabeledSlider("Épaisseur", sl.t, if (surf) 0.005f..0.10f else 0.05f..0.5f, { "${(it * 100).roundToInt()} cm" }) { onChange(sl.copy(t = it)) }
        LabeledSlider("Niveau (bas)", sl.z, (if (surf) 0f else -0.5f)..6f, { "%.2f m".format(it) }) { onChange(sl.copy(z = it)) }
    }
    if (!surf) { Text("Matériau", fontSize = 12.sp); MatRow(if (sl.sub == SlabSub.PLAFOND) listOf(Mat.ENDUIT, Mat.BOIS, Mat.PVC) else SLAB_MATS, sl.mat) { onChange(sl.copy(mat = it)) } }
    Text("Couleur", fontSize = 12.sp); TintRow(sl.tint) { onChange(sl.copy(tint = it)) }
    if (!surf && sl.sub != SlabSub.PLAFOND && sl.sub != SlabSub.FONDATION) {
        LabeledSlider("Garde-corps", sl.rail, 0f..1.5f, { if (it < 0.05f) "aucun" else "%.2f m".format(it) }) { onChange(sl.copy(rail = if (it < 0.05f) 0f else it)) }
        if (sl.rail > 0f) {
            Text("Garnissage du garde-corps (le côté contre un mur n'en a pas)", fontSize = 12.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RailStyle.values().forEach { st -> Chip(st.label, sl.railStyle == st) { onChange(sl.copy(railStyle = st)) } }
            }
        }
    }
    if (p != null && sl.pts.size >= 3) {
        CutRow(if (surf) "Couper la surface à une mesure" else "Couper la dalle à une mesure", "1", "verticale (depuis la gauche)" to "horizontale (depuis le haut)") { v, horizontal -> p.cutSlab(sl.id, v, !horizontal) }
    }
}

/** Fondations : poser les semelles sous les murs en un geste, les régler, et lire le métré. */
@Composable
fun FoundPanel(p: Project) {
    val ctx = LocalContext.current
    Text(
        "Les semelles filantes se posent sous les murs porteurs, les façades, les soutènements et les clôtures ; les semelles isolées, sous les poteaux. " +
            "Elles se placent au niveau le plus bas du bâtiment (" + levelName(Fond.niveau(p)) + ") et vivent sur le calque « Fondations ».",
        fontSize = 12.sp, color = Color(0xFF455A64)
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ToolBtn(Ico.FOUND, "Sous les murs", false, Modifier.weight(1f)) { Toast.makeText(ctx, p.genererFondations(false), Toast.LENGTH_LONG).show() }
        ToolBtn(Ico.SLAB, "Radier", false, Modifier.weight(1f)) { Toast.makeText(ctx, p.genererFondations(true), Toast.LENGTH_LONG).show() }
        ToolBtn(Ico.TRASH, "Retirer", false, Modifier.weight(1f), Color(0xFFD32F2F)) { Toast.makeText(ctx, p.retirerFondationsAuto(), Toast.LENGTH_LONG).show() }
    }
    Text("Réglages des semelles", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    LabeledSlider("Hauteur", p.fond.h, 0.20f..0.80f, { "${(it * 100).roundToInt()} cm" }) { p.reglerFondations(it, p.fond.d, p.fond.soub) }
    LabeledSlider("Profondeur", p.fond.d, 0.40f..2.0f, { "%.2f m".format(it) }) { p.reglerFondations(p.fond.h, it, p.fond.soub) }
    Chip("Soubassement sur les semelles : " + (if (p.fond.soub) "oui" else "non"), p.fond.soub) { p.reglerFondations(p.fond.h, p.fond.d, !p.fond.soub) }
    val lignes = Fond.metre(p)
    if (lignes.isEmpty()) {
        Text("Aucune semelle pour le moment : touchez « Sous les murs », ou dessinez-en une au doigt.", fontSize = 12.sp, color = Color(0xFF455A64))
    } else {
        Text("Métré des fondations", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        lignes.forEach { l ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(l.label, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(("%." + l.decimales + "f %s").format(l.qte, l.unite), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text("Le bouton « Fondations » de la vue 3D ouvre la terre autour du bâtiment pour montrer les semelles.", fontSize = 12.sp, color = Color(0xFF455A64))
    }
}

/** Terrain : créer le relief, le modeler au pinceau, poser le bâtiment sur une plateforme, lire le terrassement. */
@Composable
fun TerrainPanel(p: Project) {
    val ctx = LocalContext.current
    val t = p.terrain
    if (!t.on) {
        Text("Le sol est plat tant que le terrain n'est pas créé. Créez-le pour modeler le relief au doigt, poser le bâtiment sur une plateforme et lire les courbes de niveau.", fontSize = 12.sp, color = Color(0xFF455A64))
        Button(
            onClick = { Toast.makeText(ctx, if (p.walls.isEmpty() && p.slabs.isEmpty()) "Dessinez d'abord le bâtiment" else p.terrainCreer(), Toast.LENGTH_LONG).show() },
            modifier = Modifier.height(40.dp), colors = btnColors(true)
        ) { Text("Créer le terrain autour du bâtiment", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        return
    }
    Text("Pinceau : glissez le doigt sur le plan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Monter", "Descendre", "Aplanir", "Lisser").forEachIndexed { i, s -> Chip(s, p.terrainMode == i) { p.terrainMode = i } }
    }
    LabeledSlider("Rayon", p.terrainRayon, 0.5f..8f, { "%.1f m".format(it) }) { p.terrainRayon = it }
    LabeledSlider("Force", p.terrainForce, 0.05f..1f, { "%.2f m".format(it) }) { p.terrainForce = it }
    Text("Formes rapides", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Terrain plat", false) { p.terrainPlat() }
        Chip("Butte au centre de l'écran", false) { p.terrainButte(1f) }
        Chip("Creux au centre de l'écran", false) { p.terrainButte(-1f) }
    }
    var cap by remember { mutableStateOf(0f) }
    var pct by remember { mutableStateOf(10f) }
    Text("Pente : le sol monte vers…", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Le haut" to 0f, "La droite" to 90f, "Le bas" to 180f, "La gauche" to 270f).forEach { (l, a) -> Chip(l, cap == a) { cap = a } }
    }
    LabeledSlider("Pente", pct, 1f..40f, { "%.0f %%".format(it) }) { pct = it }
    Chip("Appliquer la pente", false) { p.terrainPente(cap, pct) }
    Text("Plateforme du bâtiment", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Chip("Plateforme sous le bâtiment : " + (if (t.platform) "oui" else "non"), t.platform) { p.terrainReglage(platform = !t.platform) }
    if (t.platform) {
        LabeledSlider("Sous le plancher", -t.platZ, 0.02f..1.5f, { "%.2f m".format(it) }) { p.terrainReglage(platZ = -it) }
        LabeledSlider("Marge", t.margin, 0f..5f, { "%.1f m".format(it) }) { p.terrainReglage(margin = it) }
        LabeledSlider("Talus", t.talus, 0.5f..4f, { "%.1f m".format(it) }) { p.terrainReglage(talus = it) }
        Text("Talus : distance à l'horizontale pour monter ou descendre de 1 m, entre la plateforme et le sol naturel.", fontSize = 12.sp, color = Color(0xFF455A64))
    }
    val e = p.emprise()
    val fin = t.fini(e)
    val (lo, hi) = t.minMax(fin)
    val (deb, rem) = p.terrainVolumes()
    Text("Cotes du terrain : de %+.2f m à %+.2f m (0,00 = plancher du rez-de-chaussée)".format(lo, hi), fontSize = 12.sp)
    if (t.platform) Text("Terrassement : déblai %.1f m³ · remblai %.1f m³".format(deb, rem), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Chip("Retirer le terrain", false) { p.terrainSupprimer() }
}

/** Réglages d'une poutre ou d'un garde-corps. p = null : réglages des prochains éléments tracés. */
@Composable
fun BarrePanel(b: Barre, p: Project? = null, onChange: (Barre) -> Unit) {
    val beam = b.kind == BarKind.POUTRE
    if (!beam) {
        Text("Garnissage", fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RailStyle.values().forEach { st ->
                Chip(st.label, b.style == st) {
                    val w = if (st == RailStyle.PLEIN) kotlin.math.max(b.w, 0.12f) else if (b.style == RailStyle.PLEIN) 0.05f else b.w
                    onChange(b.copy(style = st, w = w))
                }
            }
        }
    }
    if (p != null && b.len > 0.01f) LabeledSlider("Longueur", b.len, 0.2f..20f, { "%.2f m".format(it) }) { p.resizeBarre(b.id, it) }
    if (beam) {
        LabeledSlider("Largeur", b.w, 0.08f..0.8f, { "${(it * 100).roundToInt()} cm" }) { onChange(b.copy(w = it)) }
        LabeledSlider("Hauteur", b.h, 0.1f..1.2f, { "${(it * 100).roundToInt()} cm" }) { onChange(b.copy(h = it)) }
        LabeledSlider("Dessous à", b.z, 0f..6f, { "%.2f m".format(it) }) { onChange(b.copy(z = it)) }
        if (p == null) Text("Tant que le dessous reste à 2,20 m, la poutre se cale sous le haut des murs de l'étage.", fontSize = 12.sp, color = Color(0xFF455A64))
    } else {
        val plein = b.style == RailStyle.PLEIN
        LabeledSlider("Hauteur", b.h, 0.5f..1.5f, { "%.2f m".format(it) }) { onChange(b.copy(h = it)) }
        LabeledSlider(if (plein) "Épaisseur" else "Poteaux", b.w, (if (plein) 0.08f else 0.03f)..(if (plein) 0.4f else 0.15f), { "${(it * 100).roundToInt()} cm" }) { onChange(b.copy(w = it)) }
        LabeledSlider("Pied à", b.z, -0.5f..6f, { "%.2f m".format(it) }) { onChange(b.copy(z = it)) }
    }
    Text("Matériau", fontSize = 12.sp)
    MatRow(if (beam) STRUCT_MATS else listOf(Mat.ACIER, Mat.ALU, Mat.BOIS, Mat.BETON), b.mat) { onChange(b.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(b.tint) { onChange(b.copy(tint = it)) }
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
    DecoCat.values().filter { it != DecoCat.MINE }.forEach { cat ->
        Text(cat.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DecoType.values().filter { it.cat == cat }.forEach { t ->
                Chip(t.icon + " " + t.label, p.tplLib == null && p.tplDeco == t) { p.tplLib = null; p.tplDeco = t }
            }
        }
    }
    MyObjects(p)
}

/** « Mes objets » : la bibliothèque personnelle (commune à tous les projets) et le formulaire pour créer un objet. */
@Composable
fun MyObjects(p: Project) {
    val ctx = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    Text(DecoCat.MINE.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    if (Library.items.isEmpty() && !creating) {
        Text("Pas encore d'objet à vous. Créez-en un, ou gardez un objet du plan avec « Garder dans Mes objets ».", fontSize = 12.sp, color = Color.Gray)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Library.items.forEach { li ->
            Chip(li.type.icon + " " + li.name, p.tplLib?.name == li.name) { p.tplLib = li }
        }
        Chip(if (creating) "Fermer" else "+ Créer mon objet", creating) { creating = !creating }
    }
    p.tplLib?.let { li ->
        Text("%s · %.2f × %.2f m · H %.2f m".format(li.name, li.w, li.d, li.h), fontSize = 12.sp)
        Chip("Retirer « " + li.name + " » de ma bibliothèque", false) {
            Library.remove(li.name); Store.saveLibrary(ctx); p.tplLib = null
            Toast.makeText(ctx, "« " + li.name + " » retiré de Mes objets", Toast.LENGTH_SHORT).show()
        }
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        var shape by remember { mutableStateOf(0) }
        var w by remember { mutableStateOf(1f) }
        var d by remember { mutableStateOf(1f) }
        var h by remember { mutableStateOf(1f) }
        var tint by remember { mutableStateOf(-1) }
        Text("Nom de l'objet", fontSize = 12.sp)
        BasicTextField(
            value = name, onValueChange = { name = it.take(30) }, singleLine = true,
            textStyle = TextStyle(fontSize = 14.sp, color = Color.Black),
            modifier = Modifier.fillMaxWidth().border(1.dp, Color.Gray, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 8.dp)
        )
        Text("Forme", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CUSTOM_SHAPES.forEachIndexed { i, nm -> Chip(nm, shape == i) { shape = i } }
        }
        LabeledSlider(if (shape == 1) "Diamètre" else "Largeur", w, 0.1f..8f, { "%.2f m".format(it) }) { w = it; if (shape == 1) d = it }
        if (shape != 1) LabeledSlider("Profondeur", d, 0.1f..8f, { "%.2f m".format(it) }) { d = it }
        LabeledSlider("Hauteur", h, 0.05f..6f, { "%.2f m".format(it) }) { h = it }
        Text("Couleur", fontSize = 12.sp); TintRow(tint) { tint = it }
        ToolBtn(Ico.SAVE, "Enregistrer dans Mes objets", false, Modifier.fillMaxWidth()) {
            val nm = name.trim()
            if (nm.isEmpty()) Toast.makeText(ctx, "Donnez un nom à votre objet", Toast.LENGTH_SHORT).show()
            else {
                val li = LibItem(nm, DecoType.CUSTOM, w, if (shape == 1) w else d, h, shape, tint)
                Library.add(li); Store.saveLibrary(ctx); p.tplLib = li; creating = false
                Toast.makeText(ctx, "« " + nm + " » ajouté à Mes objets. Touchez le plan pour le poser.", Toast.LENGTH_LONG).show()
            }
        }
    }
}

@Composable
fun DecoPanel(d: Deco, p: Project, onChange: (Deco) -> Unit) {
    val ctx = LocalContext.current
    val roofWin = d.type == DecoType.ROOF_WIN
    Text(d.type.icon + " " + d.label, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    if (d.type == DecoType.CUSTOM) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CUSTOM_SHAPES.forEachIndexed { i, nm -> Chip(nm, d.shape == i) { onChange(d.copy(shape = i)) } }
        }
    }
    LabeledSlider("Largeur", d.w, 0.1f..8f, { "%.2f m".format(it) }) { onChange(d.copy(w = it)) }
    LabeledSlider(if (roofWin) "Longueur" else "Profondeur", d.d, 0.1f..8f, { "%.2f m".format(it) }) { onChange(d.copy(d = it)) }
    if (!roofWin) {
        LabeledSlider("Hauteur", d.h, 0.05f..6f, { "%.2f m".format(it) }) { onChange(d.copy(h = it)) }
        LabeledSlider("Hauteur de pose", d.z, 0f..4f, { "%.2f m".format(it) }) { onChange(d.copy(z = it)) }
        LabeledSlider("Rotation", d.rot, 0f..360f, { "${it.roundToInt()}°" }) { onChange(d.copy(rot = it)) }
        Text("Couleur", fontSize = 12.sp); TintRow(d.tint) { onChange(d.copy(tint = it)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ToolBtn(Ico.COPY, "Dupliquer", false, Modifier.width(92.dp)) { p.duplicateDeco(d.id) }
        if (!roofWin) ToolBtn(Ico.SAVE, "Garder dans Mes objets", false, Modifier.width(150.dp)) {
            val nm = if (d.type == DecoType.CUSTOM) d.label else d.type.label + " (à moi)"
            Library.add(LibItem(nm, d.type, d.w, d.d, d.h, d.shape, d.tint, d.z)); Store.saveLibrary(ctx)
            Toast.makeText(ctx, "« " + nm + " » enregistré dans Mes objets", Toast.LENGTH_SHORT).show()
        }
    }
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
fun TransformPanel(p: Project) {
    val ctx = LocalContext.current
    var angle by remember { mutableStateOf("90") }
    var dist by remember { mutableStateOf("1") }
    var parts by remember { mutableStateOf("2") }
    fun num(t: String, d: Float) = t.replace(',', '.').toFloatOrNull() ?: d
    fun say(m: String) { Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show() }
    Text(
        if (p.multi.isEmpty()) "Touchez les éléments à transformer (plusieurs possible), puis choisissez l'opération."
        else "${p.multi.size} élément(s) choisi(s). Les portes et fenêtres suivent leur mur.",
        fontSize = 13.sp
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Tout choisir", false) { p.selectAll() }
        Chip("Aucun", false) { p.toggleSel(null) }
    }
    Text("Rotation (autour du centre de ce qui est choisi)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Angle", fontSize = 12.sp); NumBox(angle) { angle = it }; Text("°", fontSize = 13.sp)
        Chip("45°", false) { angle = "45" }
        Chip("90°", false) { angle = "90" }
        Chip("180°", false) { angle = "180" }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Tourner à gauche", true) { say(p.rotateSel(-num(angle, 90f))) }
        Chip("Tourner à droite", true) { say(p.rotateSel(num(angle, 90f))) }
    }
    Text("Symétrie (comme dans un miroir)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Gauche ↔ Droite", true) { say(p.mirrorSel(true)) }
        Chip("Haut ↕ Bas", true) { say(p.mirrorSel(false)) }
    }
    Text("Décalage : copie parallèle des murs choisis", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Distance", fontSize = 12.sp); NumBox(dist) { dist = it }; Text("m", fontSize = 13.sp)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("← Gauche", true) { say(p.offsetWalls(num(dist, 1f), -1, 0)) }
        Chip("→ Droite", true) { say(p.offsetWalls(num(dist, 1f), 1, 0)) }
        Chip("↑ Haut", true) { say(p.offsetWalls(num(dist, 1f), 0, -1)) }
        Chip("↓ Bas", true) { say(p.offsetWalls(num(dist, 1f), 0, 1)) }
    }
    Text("Aligner les éléments choisis (au moins deux)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AlignMode.values().forEach { m -> Chip(m.label, true) { say(p.alignSel(m)) } }
    }
    Text("Diviser un mur en parties égales", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Nombre de parties", fontSize = 12.sp); NumBox(parts) { parts = it }
        Chip("Diviser", true) { say(p.divideWalls(num(parts, 2f).roundToInt())) }
    }
}

@Composable
fun MeasurePanel(p: Project) {
    val ctx = LocalContext.current
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Mètre automatique", p.measureMode == 0) { p.measureMode = 0; p.clearMeasures() }
        Chip("Poser une règle", p.measureMode == 1) { p.measureMode = 1; p.clearMeasures() }
        Chip("Effacer les mesures", false) { p.clearMeasures() }
        if (p.regles.any { it.lv == p.level }) Chip("Retirer les règles", false) {
            val n = p.clearRegles()
            Toast.makeText(ctx, if (n == 1) "1 règle retirée. « Retour » la remet." else "$n règles retirées. « Retour » les remet.", Toast.LENGTH_SHORT).show()
        }
    }
    Text(
        if (p.measureMode == 0) "Touchez l'intérieur d'une pièce : largeur et longueur. Touchez un mur : sa longueur, ses faces, son épaisseur. Touchez ensuite la valeur affichée pour entrer la dimension voulue : les murs suivent."
        else "Touchez le point de départ, puis le point d'arrivée : la règle reste sur le plan. Touchez sa valeur pour entrer la dimension voulue ; les murs suivent.",
        fontSize = 12.sp
    )
}

/** Dans l'outil Dessin : polyligne, arc, hachure ou étiquette. */
@Composable
fun DrawModeRow(p: Project) {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Forme", fontSize = 12.sp)
        listOf("Polyligne", "Arc", "Hachure", "Étiquette").forEachIndexed { i, n -> Chip(n, p.drawMode == i) { p.chooseDrawMode(i) } }
    }
}

/** Pastilles de couleur : la couleur choisie est cerclée de bleu. */
@Composable
private fun ColorDots(colors: List<Int>, current: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEach { col ->
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(col))
                    .border(if (col == current) 3.dp else 1.dp, if (col == current) Color(0xFF1E88E5) else Color.Gray, CircleShape)
                    .clickable { onPick(col) }
            )
        }
    }
}

private val HATCH_FILLS = listOf(0x55FFB74D, 0x5581C784, 0x5564B5F6, 0x55E57373, 0x55BA68C8, 0x55B0BEC5).map { it.toInt() }

/** Aspect d'un dessin : couleur, épaisseur, tirets (polyligne, arc) ou hachures et fond (hachure). */
@Composable
fun DessinStyleRows(d: Dessin, onChange: (Dessin) -> Unit) {
    Text("Couleur du trait", fontSize = 12.sp)
    ColorDots(TEXT_COLORS, d.color) { onChange(d.copy(color = it)) }
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Trait", fontSize = 12.sp)
        listOf("Fin" to 1.5f, "Moyen" to 2.5f, "Épais" to 4f, "Très épais" to 6f).forEach { (n, w) -> Chip(n, abs(d.width - w) < 0.01f) { onChange(d.copy(width = w)) } }
    }
    if (d.kind != DKind.HATCH) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Trait plein", !d.dash) { onChange(d.copy(dash = false)) }
            Chip("Tirets", d.dash) { onChange(d.copy(dash = true)) }
        }
    } else {
        Text("Hachures", fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HatchStyle.values().forEach { h -> Chip(h.label, d.hatch == h) { onChange(d.copy(hatch = h)) } }
        }
        LabeledSlider("Écart", d.spacing, 0.05f..1f, { "${(it * 100).roundToInt()} cm" }) { onChange(d.copy(spacing = it.coerceAtLeast(0.02f))) }
        Text("Fond", fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Aucun", d.fill == 0) { onChange(d.copy(fill = 0)) }
            HATCH_FILLS.forEach { col ->
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(Color.White).background(Color(col))
                        .border(if (col == d.fill) 3.dp else 1.dp, if (col == d.fill) Color(0xFF1E88E5) else Color.Gray, CircleShape)
                        .clickable { onChange(d.copy(fill = col)) }
                )
            }
        }
    }
}

/** Réglages des prochains dessins (rien n'est choisi sur le plan). */
@Composable
fun DrawPanel(p: Project) {
    when (p.drawMode) {
        3 -> {
            Text("Aspect des prochaines étiquettes", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            TextPanel(p.tplText, false, { n -> p.tplText = n }) {}
        }
        else -> {
            if (p.drawMode == 2) {
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Contour", fontSize = 12.sp)
                    Chip("Tracé au doigt", !p.hatchPick) { p.hatchPick = false }
                    Chip("Dalle ou gazon touché", p.hatchPick) { p.hatchPick = true }
                }
            }
            Text("Aspect des prochains dessins", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            DessinStyleRows(p.tplDraw.copy(kind = DKind.values()[p.drawMode.coerceIn(0, 2)])) { p.tplDraw = it }
        }
    }
}

/** Dessin choisi sur le plan : on change son aspect, on le déplace avec les flèches. */
@Composable
fun DessinPanel(d: Dessin, p: Project) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            when (d.kind) {
                DKind.POLY -> "Polyligne · ${d.pts.size} points · " + fmtM(dessinLength(d), p.mmOn)
                DKind.ARC -> "Arc · " + fmtM(dessinLength(d), p.mmOn)
                DKind.HATCH -> "Hachure · %.2f m²".format(polyArea(d.pts))
            },
            Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1
        )
        if (d.kind == DKind.POLY && d.pts.size >= 3) Chip(if (d.closed) "Ouverte" else "Fermer", d.closed) { p.styleDessin(d.copy(closed = !d.closed)) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ConvertMenu(p, listOf(d.id))
        Text("Le tracé sert de base.", fontSize = 12.sp, color = Color.Gray)
    }
    DessinStyleRows(d) { p.styleDessin(it) }
    MovePad(p)
}

/** Outil Ajuster : refermer un coin, prolonger ou couper un mur. */
@Composable
fun TrimPanel(p: Project) {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Coin", "Prolonger", "Couper").forEachIndexed { i, n -> Chip(n, p.trimMode == i) { p.trimMode = i; p.trimFirst = null } }
    }
    Text(
        when (p.trimMode) {
            0 -> "Touchez deux murs, chacun du côté à garder : ils sont prolongés ou raccourcis jusqu'à se rejoindre en un coin propre."
            1 -> "Touchez le bout d'un mur : il se prolonge tout droit jusqu'au premier mur qu'il rencontre."
            else -> "Touchez un mur à l'endroit où le couper en deux (au 5 cm près). Les portes et fenêtres restent en place."
        },
        fontSize = 12.sp
    )
}

private fun stepName(v: Float): String = if (v >= 1f) (if (v == v.roundToInt().toFloat()) "${v.roundToInt()} m" else "%.1f m".format(v)) else "${(v * 100).roundToInt()} cm"

/** Précision : grille du plan, pas d'accrochage, aimants et cotes au millimètre. Un seul bouton au-dessus du plan, qui déroule le menu. */
@Composable
fun PrecisionMenu(p: Project) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xF20D2A6B)).clickable { open = true }
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconGlyph(Ico.GRID, 18.dp, Color.White)
            Spacer(Modifier.width(6.dp))
            Text(if (p.gridStep > 0f) stepName(p.gridStep) else "Aucune", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            IconGlyph(Ico.CHEV, 16.dp, Color.White)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp).widthIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val grids = listOf(0f, 0.1f, 0.25f, 0.5f, 1f, 2f)
                ChipGroup("Grille du plan", grids.map { (if (it == 0f) "Sans grille" else stepName(it)) to (p.gridStep == it) }, 3) { p.gridStep = grids[it] }
                val steps = listOf(0f, 0.01f, 0.05f, 0.1f, 0.25f, 0.5f, 1f)
                ChipGroup("Les points tombent sur", steps.map { (if (it == 0f) "Libre" else stepName(it)) to (p.snapStep == it) }, 3) { p.snapStep = steps[it] }
                ChipGroup("Aimants et affichage", listOf("Bouts des murs" to p.snapEnds, "Milieux des murs" to p.snapMid), 2) {
                    when (it) { 0 -> p.snapEnds = !p.snapEnds; else -> p.snapMid = !p.snapMid }
                }
                // Les deux libellés les plus longs, chacun sur sa ligne, pour ne jamais être coupés sur un petit écran.
                ChipGroup(null, listOf("Cotes au millimètre" to p.mmOn), 1) { p.mmOn = !p.mmOn }
                ChipGroup(null, listOf("Cotes automatiques" to p.cotesAuto), 1) { p.cotesAuto = !p.cotesAuto }
            }
        }
    }
}

/** Un titre et des pastilles à choisir, rangées par lignes de perRow : la pastille foncée est celle qui est active. */
@Composable
private fun ChipGroup(title: String?, items: List<Pair<String, Boolean>>, perRow: Int, onPick: (Int) -> Unit) {
    if (title != null) Text(title, Modifier.padding(top = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B))
    items.withIndex().chunked(perRow).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { (i, it) -> Chip(it.first, it.second) { onPick(i) } } }
    }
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

/** Les calques : un bouton rond sur le plan (colonne de droite, sous le plein écran), qui déroule la liste. La case montre ou cache un calque ; le cadenas le bloque (ses éléments ne se touchent plus). */
@Composable
fun CalquesMenu(p: Project) {
    var open by remember { mutableStateOf(false) }
    // un point jaune rappelle qu'un calque est caché ou bloqué : le plan affiché n'est alors pas complet
    val alerte = p.calquesBloques.isNotEmpty() || (p.calquesCaches - CALQUES_CACHES).isNotEmpty()
    Box {
        // rond, comme les boutons de zoom : il se range dans la colonne de droite, qui ne manque jamais de place
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xE60D2A6B)).clickable { open = true }, contentAlignment = Alignment.Center) {
            IconGlyph(Ico.CALQUES, 22.dp, Color.White)
        }
        if (alerte) Box(Modifier.align(Alignment.TopEnd).size(12.dp).clip(CircleShape).background(Color(0xFFFFD54F)).border(1.5.dp, Color.White, CircleShape))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).widthIn(max = 270.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Calques", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B))
                Text("Case cochée : visible. Cadenas : bloqué.", fontSize = 11.sp, color = Color.Gray)
                Calque.values().forEach { c ->
                    val bloque = c in p.calquesBloques
                    val visible = p.calqueVisible(c)
                    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { p.montrerCalque(c, !visible) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(if (visible) Color(0xFF0D2A6B) else Color(0xFFEEF1F6))
                                    .border(1.5.dp, if (visible) Color(0xFF0D2A6B) else Color(0xFF90A4AE), RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center
                            ) { if (visible) IconGlyph(Ico.CHECK, 16.dp, Color.White) }
                            Spacer(Modifier.width(10.dp))
                            Text(c.label, fontSize = 13.sp, maxLines = 1, fontWeight = if (visible) FontWeight.Bold else FontWeight.Normal, color = if (visible) Color.Black else Color.Gray)
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(if (bloque) Color(0xFFD32F2F) else Color(0xFFEEF1F6))
                                .clickable { p.bloquerCalque(c, !bloque) },
                            contentAlignment = Alignment.Center
                        ) { IconGlyph(Ico.LOCK, 18.dp, if (bloque) Color.White else Color(0xFF90A4AE)) }
                    }
                }
                // verrouillage objet par objet (un mur précis, une porte précise…), à part des calques entiers
                val nl = p.lockedCount()
                val ctxL = LocalContext.current
                Spacer(Modifier.height(4.dp))
                Text("Objets verrouillés un par un : $nl", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B))
                Text("Choisissez un élément sur le plan puis touchez le cadenas pour le verrouiller.", fontSize = 11.sp, color = Color.Gray)
                if (nl > 0) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("Les montrer", false) { open = false; Toast.makeText(ctxL, p.selectLocked(), Toast.LENGTH_SHORT).show() }
                    Chip("Tout déverrouiller", false) { val n = p.unlockAll(); Toast.makeText(ctxL, "$n élément" + (if (n > 1) "s" else "") + " déverrouillé" + (if (n > 1) "s" else ""), Toast.LENGTH_SHORT).show() }
                }
                Text("La vue 3D montre toujours tout.", Modifier.padding(top = 4.dp), fontSize = 11.sp, color = Color.Gray)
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
private val PICKABLE = setOf(Tool.WALL, Tool.SLAB, Tool.SURFACE, Tool.COLUMN, Tool.DOOR, Tool.WINDOW, Tool.STAIR, Tool.ENTRY, Tool.DECO, Tool.TEXT, Tool.PEG, Tool.DRAW, Tool.BEAM, Tool.RAIL, Tool.SECTION)

/** Tout choisir / Aucun, et choisir d'un coup tous les murs, toutes les portes, toutes les fenêtres… du niveau. */
@Composable
fun SelectionBar(p: Project, tool: Tool) {
    val kind: Tool? = if (tool in PICKABLE) tool else null
    val n = p.countKind(kind)
    val kinds = listOf(
        Tool.WALL to "Murs", Tool.DOOR to "Portes", Tool.WINDOW to "Fenêtres", Tool.COLUMN to "Poteaux", Tool.SLAB to "Dalles",
        Tool.SURFACE to "Gazon", Tool.DECO to "Objets", Tool.STAIR to "Escaliers", Tool.ENTRY to "Marches", Tool.TEXT to "Textes", Tool.DRAW to "Dessins", Tool.BEAM to "Poutres", Tool.RAIL to "Garde-corps", Tool.PEG to (if (p.pegMode == 1) "Axes" else "Piquets"), Tool.SECTION to "Coupes"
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
        if (tool == Tool.SELECT) Chip("Zone : " + (if (p.marqueeAdd) "elle s'ajoute" else "elle remplace"), p.marqueeAdd) { p.marqueeAdd = !p.marqueeAdd }
    }
}

/** Panneau d'un élément verrouillé : on ne peut que le déverrouiller. */
@Composable
fun LockedPanel(p: Project) {
    val ctx = LocalContext.current
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconGlyph(Ico.LOCK, 24.dp, Color(0xFFEF6C00))
        Text("Cet élément est verrouillé : il ne peut plus être déplacé, modifié ni supprimé.", Modifier.weight(1f), fontSize = 12.sp)
    }
    ToolBtn(Ico.UNLOCK, "Déverrouiller", true, Modifier.fillMaxWidth(), Color(0xFFEF6C00)) { Toast.makeText(ctx, p.unlockSel(), Toast.LENGTH_SHORT).show() }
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
    // verrouillage : chaque élément choisi est verrouillé séparément
    val nLock = p.lockedInSel()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ToolBtn(Ico.LOCK, "Verrouiller", false, Modifier.width(104.dp)) { Toast.makeText(ctx, p.lockSel(), Toast.LENGTH_SHORT).show() }
        ToolBtn(Ico.UNLOCK, "Déverrouiller", false, Modifier.width(104.dp)) { Toast.makeText(ctx, p.unlockSel(), Toast.LENGTH_SHORT).show() }
        if (nLock > 0) Text("$nLock verrouillé" + (if (nLock > 1) "s" else ""), fontSize = 12.sp, color = Color(0xFFEF6C00))
    }
    val gs = p.multi.filterIsInstance<Sel.G>().map { it.id }
    if (gs.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConvertMenu(p, gs)
            Text(if (gs.size == 1) "1 dessin choisi" else "${gs.size} dessins choisis", fontSize = 12.sp, color = Color.Gray)
        }
    }
    if (ws.size == 2) {
        ToolBtn(Ico.WALL, "Joindre les 2 murs", true, Modifier.fillMaxWidth()) {
            Toast.makeText(ctx, p.joinWalls(ws[0].id, ws[1].id), Toast.LENGTH_LONG).show()
        }
    } else {
        Text("Sélectionnez exactement 2 murs pour les joindre (coin, T ou croisement).", fontSize = 12.sp)
    }
    if (ws.size >= 2) {
        ToolBtn(Ico.ROOF, "Poser un toit sur ces murs", false, Modifier.fillMaxWidth()) { Toast.makeText(ctx, p.roofOnSelection(), Toast.LENGTH_SHORT).show() }
    }
    if (ws.isNotEmpty()) {
        Text("Modifier les ${ws.size} murs sélectionnés", fontSize = 13.sp)
        WallPanel(ws.first()) { n ->
            ws.forEach { w ->
                p.editWall(w.copy(cat = n.cat, t = n.t, h = n.h, mat = n.mat, tint = n.tint, chainH = n.chainH,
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
    if (sel == null && tool !in PICKABLE && tool !in listOf(Tool.SELECT, Tool.MOVE, Tool.DUPLICATE, Tool.TRANSFORM, Tool.MEASURE, Tool.TRIM)) return
    val ctxP = LocalContext.current
    val screenH = LocalConfiguration.current.screenHeightDp
    val choosing = pickMode && tool in PICKABLE
    // fermé par défaut : le plan garde presque tout l'écran. Ouvert, le panneau reste sous un quart de l'écran (presque la moitié si on l'agrandit).
    val maxH = maxOf(110f, screenH * (if (big) 0.45f else 0.26f)).dp

    // titre court de la barre, indication sous la barre, et possibilité de copier / supprimer
    var title = ""; var hint = ""; var deletable = false
    when {
        tool == Tool.DUPLICATE -> { title = "Dupliquer"; hint = "Copier des éléments" }
        tool == Tool.TRANSFORM -> { title = "Transformer"; hint = "Tourner, retourner, décaler, aligner ou diviser" }
        tool == Tool.MEASURE -> { title = "Règle"; hint = "Mesurer, puis toucher une mesure pour entrer la dimension voulue" }
        tool == Tool.TRIM -> { title = "Ajuster"; hint = "Refermer un coin, prolonger ou couper des murs" }
        p.multi.size >= 2 -> { title = "${p.multi.size} éléments choisis" }
        sel is Sel.W -> { title = "Mur choisi"; deletable = true }
        sel is Sel.O -> { title = if (p.openings.firstOrNull { it.id == sel.id }?.type == OType.DOOR) "Porte choisie" else "Fenêtre choisie"; deletable = true }
        sel is Sel.C -> { title = "Poteau choisi"; deletable = true }
        sel is Sel.S -> { title = p.slabs.firstOrNull { it.id == sel.id }?.let { if (it.name != "Dalle") it.name + " choisie" else "Dalle choisie" } ?: "Surface choisie"; deletable = true }
        sel is Sel.D -> { title = "Objet choisi"; deletable = true }
        sel is Sel.L -> { title = "Texte choisi"; deletable = true }
        sel is Sel.P -> { title = "Piquet " + (p.pegs.firstOrNull { it.id == sel.id }?.name ?: "") + " choisi"; deletable = true }
        sel is Sel.X -> { title = "Axe " + (p.axes.firstOrNull { it.id == sel.id }?.name ?: "") + " choisi"; deletable = true }
        sel is Sel.K -> { title = "Coupe " + (p.coupes.firstOrNull { it.id == sel.id }?.nom ?: "") + " choisie"; deletable = true }
        sel is Sel.B -> { title = if (p.barres.firstOrNull { it.id == sel.id }?.kind == BarKind.GARDE_CORPS) "Garde-corps choisi" else "Poutre choisie"; deletable = true }
        sel is Sel.G -> { title = when (p.drawings.firstOrNull { it.id == sel.id }?.kind) { DKind.ARC -> "Arc choisi"; DKind.HATCH -> "Hachure choisie"; else -> "Polyligne choisie" }; deletable = true }
        sel is Sel.T -> { title = if (p.stairs.firstOrNull { it.id == sel.id }?.kind?.entry == true) "Marches d'entrée choisies" else "Escalier choisi"; deletable = true }
        tool == Tool.SELECT -> { title = "Choisir"; hint = "Touchez des éléments pour les choisir (plusieurs possible). Retouchez-en un pour le retirer." }
        tool == Tool.MOVE -> { title = "Déplacer"; hint = "Faites glisser un élément. Si plusieurs sont choisis, touchez l'un d'eux : tous bougent ensemble. À deux doigts : zoom et déplacement de la vue." }
        choosing -> { title = "Choisir · " + tool.label; hint = "Touchez pour choisir (plusieurs possible). Retouchez pour retirer." }
        tool == Tool.WALL -> { title = "Mur"; hint = "Choisissez la forme puis tracez au doigt" }
        tool == Tool.SLAB -> { title = p.tplSlab.sub.label; hint = if (p.tplSlab.sub == SlabSub.FONDATION) "Tracez une semelle au doigt, ou posez-les toutes sous les murs en un geste" else "Choisissez la forme puis tracez" }
        tool == Tool.TERRAIN -> { title = "Terrain"; hint = if (p.terrain.on) "Glissez le doigt pour modeler le relief (deux doigts : zoom et déplacement de la vue)" else "Créez le terrain pour modeler le relief" }
        tool == Tool.SURFACE -> { title = "Gazon, tapis, sols"; hint = "Choisissez la forme puis tracez" }
        tool == Tool.BEAM -> { title = "Poutre"; hint = "Choisissez la forme puis tracez au doigt : la poutre se pose sous le haut des murs de l'étage" }
        tool == Tool.RAIL -> { title = "Garde-corps"; hint = "Tracez-le le long d'un balcon, d'un palier ou d'un escalier" }
        tool == Tool.DECO -> { title = "Décoration"; hint = "Meubles, plantes, véhicules, luminaires, vos objets" }
        tool == Tool.TEXT -> { title = "Texte"; hint = "Touchez le plan pour écrire (Douche, Fenêtre, Salon…). Touchez un texte pour le choisir, retouchez-le pour le modifier." }
        tool == Tool.DRAW -> {
            title = "Dessin · " + listOf("Polyligne", "Arc", "Hachure", "Étiquette")[p.drawMode.coerceIn(0, 3)]
            hint = when (p.drawMode) {
                0 -> "Touchez chaque point du tracé, puis « Terminer ». « Reculer » enlève le dernier point ; touchez le premier point pour refermer la forme."
                1 -> "Touchez le départ, un point de passage, puis l'arrivée : l'arc se trace tout seul."
                2 -> "Touchez les points du contour, puis « Terminer » ; ou touchez une dalle ou un gazon pour le hachurer."
                else -> "Touchez ce qu'il faut désigner, puis l'endroit où écrire : le texte est relié par un trait avec une flèche."
            }
        }
        tool == Tool.PEG && p.pegMode == 1 -> { title = "Axes"; hint = "Touchez un mur pour tirer son axe (au centre du mur). Touchez deux points dans le vide pour tracer un axe libre. Touchez une bulle ou une ligne pour la choisir, retouchez-la pour la renommer. Touchez une cote pour changer l'intervalle : les murs suivent." }
        tool == Tool.SECTION -> { title = "Coupe"; hint = "Touchez deux points du plan : le trait de coupe se trace. La flèche montre le côté regardé. Touchez un trait pour le choisir, retouchez-le pour le renommer, puis « Voir la coupe »." }
        tool == Tool.PEG -> { title = "Piquet"; hint = "Touchez l'extrémité d'un mur pour y planter un piquet (A, B, C…). Touchez un piquet pour le choisir, retouchez-le pour le renommer." }
        tool == Tool.COLUMN -> { title = "Poteaux"; hint = "Style des nouveaux poteaux" }
        tool == Tool.DOOR -> { title = "Portes"; hint = "Style des nouvelles portes" }
        tool == Tool.WINDOW -> { title = "Fenêtres"; hint = "Style des nouvelles fenêtres" }
        tool == Tool.STAIR -> { title = "Escalier"; hint = "Choisissez le type, puis touchez le plan" }
        tool == Tool.ENTRY -> { title = "Marches d'entrée"; hint = "Touchez le plan près d'une porte, elles se calent contre le mur" }
        tool == Tool.SELECT -> { title = "Choisir"; hint = "Touchez un élément, ou glissez le doigt pour tendre une zone. De gauche à droite : ce qui est entièrement dans la zone. De droite à gauche : tout ce que la zone touche." }
    }

    // barre du panneau : toujours visible, très mince ; on la touche pour dérouler les réglages
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFEEF1F6)).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, Modifier.weight(1f).clickable { onOpen(!open) }.padding(vertical = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (deletable) {
            if (sel !is Sel.X && sel !is Sel.K) MiniIcon(Ico.COPY, Color(0xFF0D2A6B)) { Toast.makeText(ctxP, p.duplicateSelection(0.5f, 0.5f), Toast.LENGTH_SHORT).show() }
            if (sel != null && p.multi.size == 1) {
                val lk = p.isLocked(sel)
                MiniIcon(if (lk) Ico.UNLOCK else Ico.LOCK, if (lk) Color(0xFFEF6C00) else Color(0xFF546E7A)) { Toast.makeText(ctxP, if (lk) p.unlockSel() else p.lockSel(), Toast.LENGTH_SHORT).show() }
            }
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
        if (tool == Tool.PEG) PegModeRow(p)
        if (tool == Tool.DRAW && !choosing) DrawModeRow(p)
        if (!choosing && (tool == Tool.WALL || tool == Tool.SLAB || tool == Tool.SURFACE)) AddSubRow(p)
        if (choosing || tool == Tool.SELECT || tool == Tool.MOVE) {
            SelectionBar(p, tool)
            if (p.multi.isNotEmpty()) MovePad(p)
        }
        when {
            tool == Tool.DUPLICATE -> DuplicatePanel(p)
            tool == Tool.TRANSFORM -> TransformPanel(p)
            tool == Tool.MEASURE -> MeasurePanel(p)
            tool == Tool.TRIM -> TrimPanel(p)
            p.multi.size >= 2 -> MultiPanel(p)
            sel != null && p.isLocked(sel) -> LockedPanel(p)
            sel is Sel.W -> p.walls.firstOrNull { it.id == sel.id }?.let { wl -> WallPanel(wl, p) { n -> p.editWall(n) } }
            sel is Sel.O -> p.openings.firstOrNull { it.id == sel.id }?.let { OpeningPanel(it) { n -> p.editOpening(n) } }
            sel is Sel.C -> p.columns.firstOrNull { it.id == sel.id }?.let { ColumnPanel(it) { n -> p.editColumn(n) } }
            sel is Sel.S -> p.slabs.firstOrNull { it.id == sel.id }?.let { SlabPanel(it, p) { n -> p.editSlab(n) } }
            sel is Sel.D -> p.decos.firstOrNull { it.id == sel.id }?.let { DecoPanel(it, p) { n -> p.editDeco(n) } }
            sel is Sel.T -> p.stairs.firstOrNull { it.id == sel.id }?.let { StairPanel(it) { n -> p.editStair(n) } }
            sel is Sel.L -> p.texts.firstOrNull { it.id == sel.id }?.let { tx ->
                TextPanel(tx, true, { n -> p.styleText(n) }) { p.textDialog = TextDlg(tx.id, tx.x, tx.y, tx.text) }
                if (tool == Tool.TEXT && !choosing) MovePad(p)
            }
            sel is Sel.G -> p.drawings.firstOrNull { it.id == sel.id }?.let { DessinPanel(it, p) }
            sel is Sel.B -> p.barres.firstOrNull { it.id == sel.id }?.let { BarrePanel(it, p) { n -> p.editBarre(n) } }
            sel is Sel.P -> PegPanel(p, p.pegs.firstOrNull { it.id == sel.id }, tool == Tool.PEG && !choosing)
            sel is Sel.X -> AxePanel(p, p.axes.firstOrNull { it.id == sel.id }, tool == Tool.PEG && !choosing)
            sel is Sel.K -> CoupePanel(p, p.coupes.firstOrNull { it.id == sel.id }, tool == Tool.SECTION && !choosing)
            tool == Tool.SELECT || tool == Tool.MOVE || choosing -> {}
            tool == Tool.PEG && p.pegMode == 1 -> AxePanel(p, null, false)
            tool == Tool.SECTION -> CoupePanel(p, null, false)
            tool == Tool.PEG -> PegPanel(p, null, false)
            tool == Tool.DRAW -> DrawPanel(p)
            tool == Tool.WALL -> {
                FormeRow(forme, Forme.values().toList(), onForme)
                Chip("Équerre auto 90° : " + (if (p.squareOn) "oui" else "non"), p.squareOn) { p.squareOn = !p.squareOn }
                ShapeSizeRow(p, tool, forme)
                WallPanel(p.tplWall) { p.tplWall = it }
            }
            tool == Tool.BEAM || tool == Tool.RAIL -> {
                FormeRow(forme, Forme.values().toList(), onForme)
                Chip("Équerre auto 90° : " + (if (p.squareOn) "oui" else "non"), p.squareOn) { p.squareOn = !p.squareOn }
                ShapeSizeRow(p, tool, forme)
                if (tool == Tool.BEAM) BarrePanel(p.tplBeam, null) { p.tplBeam = it } else BarrePanel(p.tplRail, null) { p.tplRail = it }
            }
            tool == Tool.TERRAIN -> TerrainPanel(p)
            tool == Tool.SLAB -> {
                if (p.tplSlab.sub == SlabSub.FONDATION) FoundPanel(p)
                FormeRow(forme, Forme.values().filter { it != Forme.LINE }, onForme)
                ShapeSizeRow(p, tool, forme)
                SlabPanel(p.tplSlab, p) { p.tplSlab = it }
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
            tool == Tool.WINDOW -> WindowToolPanel(p)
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
        title = { Text(if (existing == null) (if (dlg.tip != null) "Écrire l'étiquette" else "Écrire sur le plan") else "Modifier le texte") },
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
                    if (d.id == 0L) { p.tplText = st.copy(id = 0L, text = "", lead = false); p.addText(d.x, d.y, txt, d.tip) }
                    else p.editText(d.id, txt, st)
                }
            }) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = { p.textDialog = null }) { Text("Annuler") } }
    )
}

/**
 * Piquetage : des piquets A, B, C… plantés à l'extrémité des murs pour aligner le bâtiment sur le terrain
 * (cordeau tendu entre les piquets, diagonales pour vérifier l'équerre).
 */
@Composable
fun PegPanel(p: Project, sel: Piquet?, showPad: Boolean) {
    val ctx = LocalContext.current
    val lst = p.pegList()
    if (sel != null) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Piquet " + sel.name + (if (sel.free) " · posé librement" else " · à l'extrémité d'un mur"),
                Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1
            )
            Chip("Renommer", false) { p.pegDialog = PegDlg(sel.id, sel.name) }
        }
        if (showPad) MovePad(p)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Piquer tous les angles", false) {
            val n = p.pegAllCorners()
            val msg = when {
                n > 0 -> if (n == 1) "1 piquet planté" else "$n piquets plantés"
                p.walls.none { it.lv == p.level } -> "Dessinez d'abord les murs du bâtiment"
                else -> "Tous les angles ont déjà leur piquet"
            }
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        }
        if (lst.isNotEmpty()) Chip("Retirer tous les piquets (${lst.size})", false) {
            val n = p.clearPegs()
            Toast.makeText(ctx, if (n == 1) "1 piquet retiré" else "$n piquets retirés", Toast.LENGTH_SHORT).show()
        }
    }
    Text("Position du piquet", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Axe du mur", !p.pegOuter) { p.choosePegOuter(false) }
        Chip("Angle extérieur", p.pegOuter) { p.choosePegOuter(true) }
    }
    Text("Affichage sur le plan", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Cordeau et distances : " + (if (p.pegLines) "oui" else "non"), p.pegLines) { p.pegLines = !p.pegLines }
        Chip("Diagonales : " + (if (p.pegDiag) "oui" else "non"), p.pegDiag) { p.pegDiag = !p.pegDiag }
    }
    if (lst.size >= 2) {
        Spacer(Modifier.height(4.dp))
        Text("Fiche de piquetage", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        p.pegSegments().forEach { sg ->
            Row(Modifier.fillMaxWidth()) {
                Text(sg.a.name + " → " + sg.b.name, Modifier.weight(1f), fontSize = 13.sp)
                Text("%.2f m".format(sg.len), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        p.pegDiagonals().forEach { sg ->
            Row(Modifier.fillMaxWidth()) {
                Text("Diagonale " + sg.a.name + " → " + sg.b.name, Modifier.weight(1f), fontSize = 13.sp, color = Color(0xFF6A1B9A))
                Text("%.2f m".format(sg.len), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6A1B9A))
            }
        }
        if (lst.size >= 3) {
            val ang = lst.indices.mapNotNull { i -> p.pegAngle(i)?.let { lst[i].name + " " + "%.1f".format(it) + "°" } }
            if (ang.isNotEmpty()) Text("Angles : " + ang.joinToString(" · "), fontSize = 12.sp, color = Color(0xFF455A64))
        }
        val rep = p.pegSquareReport()
        if (rep != null) {
            val ok = rep.startsWith("Les deux diagonales")
            Text(
                rep, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (ok) Color(0xFF2E7D32) else Color(0xFFE65100),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (ok) Color(0xFFE8F5E9) else Color(0xFFFFF3E0)).padding(8.dp)
            )
        } else if (lst.size != 4) {
            Text("Pour vérifier l'équerre, plantez 4 piquets : les deux diagonales doivent être égales.", fontSize = 12.sp, color = Color(0xFF455A64))
        }
    }
}

/** Fenêtre pour donner un nom à un piquet (une lettre, ou un mot court comme « Façade »). */
@Composable
fun PegDialog(p: Project, dlg: PegDlg) {
    var name by remember(dlg) { mutableStateOf(dlg.initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(dlg) { try { focus.requestFocus() } catch (e: Exception) { } }
    AlertDialog(
        onDismissRequest = { p.pegDialog = null },
        title = { Text("Nom du piquet") },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(6) }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    minLines = 1, maxLines = 1, label = { Text("Lettre ou nom court") }, placeholder = { Text("Ex. : A") }
                )
                Spacer(Modifier.height(6.dp))
                Text("6 caractères au maximum.", fontSize = 12.sp, color = Color(0xFF455A64))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = p.pegDialog
                p.pegDialog = null
                if (d != null) p.renamePeg(d.id, name)
            }) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = { p.pegDialog = null }) { Text("Annuler") } }
    )
}

/** Épaisseur ou demi-épaisseur en centimètres, sans décimale inutile (20, 7,5). */
private fun cmTxt(m: Float): String {
    val v = (m * 1000f).roundToInt() / 10f
    return if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else "%.1f".format(v)
}

/** Mesure en mètres pour une zone de saisie : deux décimales, sans zéros inutiles (4,5 ; 3,85). */
private fun mTxt(m: Float): String = "%.2f".format(m).trimEnd('0').trimEnd('.', ',')

/** Dans l'outil Piquet : choisir entre les piquets (aux extrémités des murs) et les axes (lignes A–A au centre des murs). */
@Composable
fun PegModeRow(p: Project) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Repères", fontSize = 12.sp)
        Chip("Piquets", p.pegMode == 0) { p.choosePegMode(0) }
        Chip("Axes", p.pegMode == 1) { p.choosePegMode(1) }
    }
}

/**
 * Axes de construction, comme dans ArchiCAD : une ligne passe au centre du mur (épaisseur ÷ 2), avec la même lettre aux deux bouts.
 * L'intervalle entre deux axes se calcule tout seul ; on le change et les murs suivent.
 */
@Composable
fun AxePanel(p: Project, sel: Axe?, showPad: Boolean) {
    val ctx = LocalContext.current
    if (sel != null) {
        val t = p.axeThickness(sel)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Axe " + sel.name + " · %.2f m".format(hypot(sel.x2 - sel.x1, sel.y2 - sel.y1)),
                Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1
            )
            Chip("Renommer", false) { p.axeDialog = AxeDlg(sel.id, sel.name) }
        }
        Text(
            if (t > 0f) "Mur de " + cmTxt(t) + " cm : l'axe passe au milieu, à " + cmTxt(t / 2) + " cm de chaque face."
            else "Aucun mur sur cet axe : c'est un axe libre.",
            fontSize = 12.sp, color = Color(0xFF455A64)
        )
        if (showPad) {
            MovePad(p)
            Text("Les flèches glissent l'axe et les murs suivent.", fontSize = 12.sp, color = Color(0xFF455A64))
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Axer tous les murs", false) {
            val n = p.axeAllWalls()
            val msg = when {
                n > 0 -> if (n == 1) "1 axe tiré" else "$n axes tirés"
                p.walls.none { it.lv == p.level } -> "Dessinez d'abord les murs du bâtiment"
                else -> "Tous les murs ont déjà leur axe"
            }
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        }
        if (p.axes.isNotEmpty()) Chip("Retirer tous les axes (${p.axes.size})", false) {
            val n = p.clearAxes()
            Toast.makeText(ctx, if (n == 1) "1 axe retiré" else "$n axes retirés", Toast.LENGTH_SHORT).show()
        }
    }
    Text("Noms des axes", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Lettres (A, B…)", p.axeNames == 0) { p.chooseAxeNames(0) }
        Chip("Chiffres (1, 2…)", p.axeNames == 1) { p.chooseAxeNames(1) }
        Chip("Lettres et chiffres", p.axeNames == 2) { p.chooseAxeNames(2) }
    }
    Text("Affichage et modification", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Cotes entre axes : " + (if (p.axeDims) "oui" else "non"), p.axeDims) { p.axeDims = !p.axeDims }
        Chip("Tout ce qui est après suit : " + (if (p.axeFollow) "oui" else "non"), p.axeFollow) { p.axeFollow = !p.axeFollow }
    }
    Text(
        if (p.axeFollow) "Quand vous changez un intervalle, l'axe, ses murs et tout ce qui se trouve après glissent ensemble, sur tous les niveaux."
        else "Quand vous changez un intervalle, seuls les murs posés sur l'axe glissent ; les murs qui le croisent s'allongent ou se raccourcissent.",
        fontSize = 12.sp, color = Color(0xFF455A64)
    )
    val gaps = p.axeGaps()
    if (gaps.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("Intervalles entre axes", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        gaps.forEach { g ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(g.a.name + " → " + g.b.name, Modifier.weight(1f), fontSize = 13.sp)
                Text("%.2f m".format(g.d), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00695C))
                Chip("Modifier", false) { p.gapDialog = GapDlg(g.a.id, g.b.id) }
            }
            if (g.ta > 0f || g.tb > 0f) {
                Text(
                    "Entre faces intérieures %.2f m · Hors tout %.2f m".format(g.inner, g.outer) +
                        " (murs de " + cmTxt(g.ta) + " et " + cmTxt(g.tb) + " cm)",
                    fontSize = 11.sp, color = Color(0xFF607D8B)
                )
            }
        }
        Text(
            "L'intervalle se mesure d'axe en axe, au centre des murs : un mur de 15 cm compte 7,5 cm de chaque côté de l'axe, un mur de 20 cm compte 10 cm. Touchez une cote sur le plan pour la changer.",
            fontSize = 12.sp, color = Color(0xFF455A64)
        )
    } else if (p.axes.isNotEmpty()) {
        Text("Tirez au moins deux axes parallèles pour voir l'intervalle qui les sépare.", fontSize = 12.sp, color = Color(0xFF455A64))
    }
}

/**
 * Outil Coupe : un trait tracé sur le plan (deux points) et une flèche qui montre le côté regardé. « Voir la coupe » ouvre le dessin technique
 * (surfaces coupées hachurées, niveaux, cotes) dans l'onglet Façades.
 */
@Composable
fun CoupePanel(p: Project, sel: Coupe?, showPad: Boolean) {
    val ctx = LocalContext.current
    if (sel != null) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Coupe " + sel.nom + "–" + sel.nom + " · %.2f m".format(sel.len), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Chip("Renommer", false) { p.coupeDialog = CoupeDlg(sel.id, sel.nom) }
        }
        Text("On regarde vers " + Coupes.regardVers(Coupes.vueCoupe(sel)) + " : c'est le côté où pointent les flèches.", fontSize = 12.sp, color = Color(0xFF455A64))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Voir la coupe", true) { p.coupeVoir = sel.id }
            Chip("Changer de côté", false) { p.coupeFlip(sel.id) }
            Chip("Allonger", false) { p.coupeAllonger(sel.id, 0.5f) }
            Chip("Raccourcir", false) { p.coupeAllonger(sel.id, -0.5f) }
        }
        if (showPad) {
            MovePad(p)
            Text("Les flèches glissent le trait de coupe.", fontSize = 12.sp, color = Color(0xFF455A64))
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Proposer deux coupes", false) {
            val n = p.coupesAuto()
            Toast.makeText(ctx, if (n > 0) "$n coupes tracées au milieu du bâtiment" else "Dessinez d'abord le bâtiment", Toast.LENGTH_SHORT).show()
        }
        if (p.coupes.isNotEmpty()) Chip("Retirer toutes les coupes (${p.coupes.size})", false) {
            val n = p.clearCoupes()
            Toast.makeText(ctx, if (n == 1) "1 coupe retirée" else "$n coupes retirées", Toast.LENGTH_SHORT).show()
        }
    }
    if (p.coupes.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("Coupes du projet", fontSize = 13.sp, fontWeight = FontWeight.Bold)
        p.coupes.forEach { k ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Coupe " + k.nom + "–" + k.nom + " · regard vers " + Coupes.regardVers(Coupes.vueCoupe(k)), Modifier.weight(1f), fontSize = 13.sp)
                Chip("Voir", false) { p.coupeVoir = k.id }
            }
        }
    } else {
        Text("Aucune coupe pour le moment. Touchez deux points du plan, ou proposez-en deux au milieu du bâtiment.", fontSize = 12.sp, color = Color(0xFF455A64))
    }
}

/** Fenêtre pour donner un nom à une coupe (une lettre ou un chiffre, 3 caractères au maximum). */
@Composable
fun CoupeDialog(p: Project, dlg: CoupeDlg) {
    var name by remember(dlg) { mutableStateOf(dlg.initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(dlg) { try { focus.requestFocus() } catch (e: Exception) { } }
    AlertDialog(
        onDismissRequest = { p.coupeDialog = null },
        title = { Text("Nom de la coupe") },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(3) }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    minLines = 1, maxLines = 1, label = { Text("Lettre ou chiffre") }, placeholder = { Text("Ex. : A") }
                )
                Spacer(Modifier.height(6.dp))
                Text("3 caractères au maximum. Le même nom s'affiche aux deux bouts du trait et sur la feuille de coupe.", fontSize = 12.sp, color = Color(0xFF455A64))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = p.coupeDialog
                p.coupeDialog = null
                if (d != null) p.renameCoupe(d.id, name)
            }) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = { p.coupeDialog = null }) { Text("Annuler") } }
    )
}

/** Fenêtre pour donner un nom à un axe (une lettre, un chiffre ou un nom court, 4 caractères au maximum). */
@Composable
fun AxeDialog(p: Project, dlg: AxeDlg) {
    var name by remember(dlg) { mutableStateOf(dlg.initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(dlg) { try { focus.requestFocus() } catch (e: Exception) { } }
    AlertDialog(
        onDismissRequest = { p.axeDialog = null },
        title = { Text("Nom de l'axe") },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(4) }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    minLines = 1, maxLines = 1, label = { Text("Lettre ou chiffre") }, placeholder = { Text("Ex. : A") }
                )
                Spacer(Modifier.height(6.dp))
                Text("4 caractères au maximum. La même lettre s'affiche aux deux bouts de l'axe.", fontSize = 12.sp, color = Color(0xFF455A64))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = p.axeDialog
                p.axeDialog = null
                if (d != null) p.renameAxe(d.id, name)
            }) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = { p.axeDialog = null }) { Text("Annuler") } }
    )
}

/**
 * Fenêtre « Intervalle entre deux axes » : la mesure détectée est proposée, on la change et les murs suivent.
 * Trois façons de mesurer : d'axe en axe, entre les faces intérieures des murs, ou hors tout.
 */
/** Mesure en mètres pour une zone de saisie, selon la précision choisie (4,5 ; 3,85 ; avec « au millimètre » : 3,854). */
private fun rTxt(m: Float, mm: Boolean): String = (if (mm) "%.3f" else "%.2f").format(m).trimEnd('0').trimEnd('.', ',')

/** « Régler la dimension » : on tape la mesure voulue, on choisit ce qui reste en place, et les murs suivent. */
@Composable
fun RegleDialog(p: Project, dlg: RegleDlg) {
    val ctx = LocalContext.current
    val g = p.regleDe(dlg)
    if (g == null) {
        LaunchedEffect(dlg) { p.regleDialog = null }
        return
    }
    val len = hypot(g[2] - g[0], g[3] - g[1])
    val horiz = abs(g[2] - g[0]) >= abs(g[3] - g[1])
    val startFirst = if (horiz) g[0] <= g[2] else g[1] <= g[3]
    val n1 = if (horiz) "Gauche" else "Haut"; val n2 = if (horiz) "Droite" else "Bas"
    val startName = if (startFirst) n1 else n2; val endName = if (startFirst) n2 else n1
    var keepStart by remember(dlg) { mutableStateOf(true) }
    var follow by remember(dlg) { mutableStateOf(p.regleFollow) }
    var txt by remember(dlg) { mutableStateOf(rTxt(len, p.mmOn)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(dlg) { try { focus.requestFocus() } catch (e: Exception) { } }
    val off = g[4]
    AlertDialog(
        onDismissRequest = { if (System.currentTimeMillis() - dlg.openedAt > 700L) p.regleDialog = null },
        title = { Text(when (dlg.kind) { 0 -> "Règle"; 1 -> "Longueur du mur"; else -> "Mesure" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Mesure actuelle : " + fmtM(len, p.mmOn), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("Dimension voulue", fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicTextField(
                        value = txt, onValueChange = { txt = it }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = TextStyle(fontSize = 18.sp, color = Color.Black, fontWeight = FontWeight.Bold),
                        modifier = Modifier.width(110.dp).border(1.dp, Color.Gray, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 10.dp).focusRequester(focus)
                    )
                    Text("m", fontSize = 16.sp)
                }
                Text("Ce qui reste en place", fontSize = 12.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(startName, keepStart) { keepStart = true }
                    Chip(endName, !keepStart) { keepStart = false }
                }
                Chip("Tout ce qui est après suit : " + (if (follow) "oui" else "non"), follow) { follow = !follow }
                Text(
                    if (follow) "L'autre côté glisse, avec les murs et tout ce qui se trouve au-delà, pour respecter la nouvelle dimension."
                    else "Seuls les murs posés sur ce bout suivent ; les autres s'étirent.",
                    fontSize = 12.sp, color = Color(0xFF455A64)
                )
                if (dlg.kind == 0) {
                    Text("Place de la règle", fontSize = 12.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("Sur la mesure", abs(off) < 0.001f) { p.regleOff(dlg.id, 0f) }
                        Chip("D'un côté", off > 0.001f) { p.regleOff(dlg.id, 0.6f) }
                        Chip("De l'autre côté", off < -0.001f) { p.regleOff(dlg.id, -0.6f) }
                    }
                    Chip("Supprimer cette règle", false) { p.deleteRegle(dlg.id); p.regleDialog = null }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = txt.replace(',', '.').toFloatOrNull()
                if (v == null || v <= 0f) {
                    Toast.makeText(ctx, "Entrez une mesure en mètres, par exemple 4,50", Toast.LENGTH_SHORT).show()
                } else {
                    val msg = p.applyRegle(dlg, v, keepStart, follow)
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    if (!msg.contains("impossible") && !msg.contains("trop courte") && !msg.contains("n'existe plus")) p.regleDialog = null
                }
            }) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = { p.regleDialog = null }) { Text("Annuler") } }
    )
}

@Composable
fun GapDialog(p: Project, dlg: GapDlg) {
    val ctx = LocalContext.current
    val g = p.axeGaps().firstOrNull { it.a.id == dlg.aId && it.b.id == dlg.bId }
    if (g == null) {
        LaunchedEffect(dlg) { p.gapDialog = null }
        return
    }
    var basis by remember(dlg) { mutableIntStateOf(0) }
    var txt by remember(dlg) { mutableStateOf(mTxt(g.d)) }
    val shown = when (basis) { 1 -> g.inner; 2 -> g.outer; else -> g.d }
    fun pick(b: Int) { basis = b; txt = mTxt(when (b) { 1 -> g.inner; 2 -> g.outer; else -> g.d }) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(dlg) { try { focus.requestFocus() } catch (e: Exception) { } }
    AlertDialog(
        onDismissRequest = { p.gapDialog = null },
        title = { Text("Intervalle " + g.a.name + " – " + g.b.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Mesure détectée : %.2f m d'axe en axe.".format(g.d), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (g.ta > 0f || g.tb > 0f) {
                    Text(
                        "Murs de " + cmTxt(g.ta) + " cm et " + cmTxt(g.tb) + " cm : l'axe est à " + cmTxt(g.ta / 2) + " et " + cmTxt(g.tb / 2) +
                            " cm de la face. Entre faces intérieures %.2f m · hors tout %.2f m.".format(g.inner, g.outer),
                        fontSize = 12.sp, color = Color(0xFF455A64)
                    )
                }
                Text("Mesurer", fontSize = 12.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("Axe à axe", basis == 0) { pick(0) }
                    Chip("Entre faces", basis == 1) { pick(1) }
                    Chip("Hors tout", basis == 2) { pick(2) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicTextField(
                        value = txt, onValueChange = { txt = it }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = TextStyle(fontSize = 18.sp, color = Color.Black, fontWeight = FontWeight.Bold),
                        modifier = Modifier.width(110.dp).border(1.dp, Color.Gray, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 10.dp).focusRequester(focus)
                    )
                    Text("m", fontSize = 16.sp)
                    Text("(actuel : %.2f)".format(shown), fontSize = 12.sp, color = Color(0xFF607D8B))
                }
                Chip("Tout ce qui est après suit : " + (if (p.axeFollow) "oui" else "non"), p.axeFollow) { p.axeFollow = !p.axeFollow }
                Text("Les murs sur l'axe " + g.b.name + " et tout ce qui est au-delà glissent pour respecter la nouvelle mesure.", fontSize = 12.sp, color = Color(0xFF455A64))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = txt.replace(',', '.').toFloatOrNull()
                if (v == null || v <= 0f) {
                    Toast.makeText(ctx, "Entrez une mesure en mètres, par exemple 4,50", Toast.LENGTH_SHORT).show()
                } else {
                    val msg = p.setAxeGap(dlg.aId, dlg.bId, v, basis)
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    if (!msg.contains("impossible")) p.gapDialog = null
                }
            }) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = { p.gapDialog = null }) { Text("Annuler") } }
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
fun RoofPanel(p: Project, onPickOnPlan: () -> Unit) {
    val ctx = LocalContext.current
    val n = p.allRoofs.size
    val idx = p.roofSel.coerceIn(0, n - 1)
    val r = p.roofAt(idx)
    fun upd(nr: Roof) { p.setRoofAt(idx, nr.copy(enabled = true)) }
    Column(Modifier.fillMaxWidth().heightIn(max = maxOf(140f, LocalConfiguration.current.screenHeightDp * 0.30f).dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
        // un bâtiment peut porter plusieurs toits : chacun a sa zone
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            p.allRoofs.forEachIndexed { i, _ -> Chip("Toit " + (i + 1), i == idx) { p.roofSel = i } }
            Chip("+ Ajouter un toit", false) { p.addRoof(); p.roofPickNew = true; onPickOnPlan() }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Afficher ce toit", Modifier.weight(1f)); Switch(checked = r.enabled, onCheckedChange = { p.setRoofAt(idx, r.copy(enabled = it)) })
        }
        Text("Où se pose ce toit ?", fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Tout le bâtiment", r.zone == null) { upd(r.copy(zone = null)) }
            Chip("Zone choisie", r.zone != null) { if (r.zone == null) onPickOnPlan() }
            Chip("Choisir sur le plan", false) { onPickOnPlan() }
        }
        r.zone?.let { z ->
            Text("Zone du toit : %.2f × %.2f m (les murs choisis sur le plan)".format(z[2] - z[0], z[3] - z[1]), fontSize = 11.sp, color = Color.Gray)
            if (p.roofGeom(r, true) == null) Text("Aucun mur dans cette zone : choisissez-la de nouveau sur le plan.", fontSize = 11.sp, color = Color(0xFFD32F2F))
        }
        if (n > 1 || r.zone != null) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(if (n > 1) "Retirer ce toit" else "Éteindre ce toit", false) { p.removeRoof(idx) }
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
            if (r.type != RoofType.FLAT) Text("Un toit est un rectangle : pour une maison en L, posez deux toits (un par aile).", fontSize = 11.sp, color = Color.Gray)
        }
        LabeledSlider("Débord", r.overhang, 0f..1.2f, { "${(it * 100).roundToInt()} cm" }) { upd(r.copy(overhang = it)) }
        LabeledSlider("Épaisseur", r.thick, 0.05f..0.4f, { "${(it * 100).roundToInt()} cm" }) { upd(r.copy(thick = it)) }
        Text("Matériau", fontSize = 12.sp); MatRow(ROOF_MATS, r.mat) { upd(r.copy(mat = it)) }
        Text("Couleur", fontSize = 12.sp); TintRow(r.tint) { upd(r.copy(tint = it)) }
    }
}

/** Barre posée sur le plan pendant le choix de la zone d'un toit. */
@Composable
fun RoofPickBar(p: Project, modifier: Modifier, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val nW = p.multi.count { it is Sel.W }
    Column(modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InfoPill("Toit " + (p.roofSel + 1) + " : choisissez les murs qu'il couvre (touchez-les, ou glissez le doigt pour tendre une zone)", 0xDD0D2A6B, 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Poser le toit ici" + (if (nW > 0) " ($nW mur" + (if (nW > 1) "s" else "") + ")" else ""), true) {
                Toast.makeText(ctx, p.roofPickApply(), Toast.LENGTH_SHORT).show()
                if (!p.roofPick) onDone()
            }
            Chip("Annuler", false) { p.roofPickCancel(); onDone() }
        }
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
    var cam by remember { mutableStateOf(Cam3D()) }          // caméra de la vue 3D (perspective, axonométrique ou intérieur)
    var roofCam by remember { mutableStateOf(Cam3D()) }      // caméra de l'onglet Toit
    var moving by remember { mutableStateOf(false) }         // un geste est en cours : la 3D se simplifie pour rester fluide
    var moveTick by remember { mutableIntStateOf(0) }
    var lum3d by remember { mutableStateOf(false) }          // panneau de lumière ouvert
    var facade by remember { mutableIntStateOf(0) }
    var facMode by remember { mutableIntStateOf(0) }         // onglet Façades : 0 = rendu 3D, 1 = élévations (dessin technique), 2 = coupes
    var coupeSel by remember { mutableLongStateOf(0L) }       // coupe montrée (0 = la première)
    LaunchedEffect(project.coupeVoir) {
        if (project.coupeVoir != 0L) { facMode = 2; coupeSel = project.coupeVoir; tab = 2; project.coupeVoir = 0L }
    }
    // messages posés par le modèle (élément verrouillé…) : montrés une fois
    LaunchedEffect(project.notice) {
        project.notice?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); project.notice = null }
    }
    var menu by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }          // plein écran : le plan seul, sans aucune barre
    var pickMode by remember { mutableStateOf(false) }      // dans un outil : choisir des éléments au lieu d'en ajouter
    var panelOpen by remember { mutableStateOf(false) }     // panneau de réglages du plan : fermé au départ
    var panelBig by remember { mutableStateOf(false) }
    /** Choisir sur le plan où se pose le toit : on passe au plan avec l'outil Choisir, une barre propose de valider. */
    fun startRoofPick() {
        project.roofPick = true; project.sel = null
        tool = Tool.SELECT; pickMode = false; tab = 0; panelOpen = false
    }
    LaunchedEffect(tab) { if (tab != 0 && project.roofPick) project.roofPickCancel() }
    var texts3d by remember { mutableStateOf(true) }        // textes écrits sur le plan, visibles en 3D
    var ceil3d by remember { mutableStateOf(Render.ceilings) }     // plafonds visibles en 3D
    var fond3d by remember { mutableStateOf(Render.fondations) }   // vue fouille : la terre ouverte pour montrer les semelles
    var real3d by remember { mutableStateOf(Render.realistic) }   // rendu réaliste (soleil, ombres, herbe) ou rendu simple
    var pegs3d by remember { mutableStateOf(true) }         // piquets de piquetage, visibles en 3D
    var dims3d by remember { mutableIntStateOf(0) }         // mesures en 3D : 0 aucune, 1 principales, 2 avec le détail des murs
    var set3d by remember { mutableStateOf(false) }
    var roofOpen by remember { mutableStateOf(true) }
    // un doigt : tourner autour de la maison (ou regarder autour de soi) ; deux doigts : zoomer et déplacer la caméra (ou marcher)
    val gesture3d: (Int, Offset, Float, IntSize) -> Unit = { n, pan, z, sz ->
        moving = true; moveTick++
        cam = if (n >= 2) {
            val zc = Camera3D.orbite(cam, 0f, 0f, z)
            if (cam.mode == ViewMode.INSIDE) Camera3D.marcher(project, zc, -pan.y * 0.012f, pan.x * 0.012f)
            else Camera3D.deplacer(project, zc, pan.x, pan.y, sz.width.toFloat(), sz.height.toFloat())
        } else Camera3D.orbite(cam, pan.x, pan.y, 1f)
    }
    val gestureRoof: (Int, Offset, Float, IntSize) -> Unit = { _, pan, z, _ ->
        moving = true; moveTick++
        roofCam = Camera3D.orbite(roofCam, pan.x, pan.y, z)
    }
    LaunchedEffect(moveTick) { if (moveTick > 0) { delay(250L); moving = false } }
    fun toast(ok: Boolean, dest: String) =
        Toast.makeText(ctx, if (ok) "Enregistré : $dest" else "Échec de l'enregistrement", Toast.LENGTH_LONG).show()

    BackHandler(enabled = true) { if (full) full = false else if (tab != 0) tab = 0 else onHome() }
    // enregistrement régulier : toutes les 45 secondes, si le plan a changé (le travail n'est jamais perdu, même si le téléphone s'éteint)
    LaunchedEffect(projName) {
        while (true) { kotlinx.coroutines.delay(45_000L); Session.autosave(ctx) }
    }
    LaunchedEffect(Unit) { Store.loadLibrary(ctx) }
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
                            menu = false; toast(Export.savePdf(ctx, project, cam, projName, true), docDir)
                        })
                        DropdownMenuItem(text = { Text("Dossier du plan (PDF)") }, onClick = {
                            menu = false
                            val ct = project.cartouche
                            val ok = try { Export.saveDossier(ctx, project, projName, DossierOpt(papier = ct.papier, echelle = ct.echelle, date = Export.dateDuJour()), projName) } catch (e: Exception) { false }
                            toast(ok, docDir)
                        })
                        DropdownMenuItem(text = { Text("Vue 3D (image)") }, onClick = {
                            menu = false; toast(Export.savePng(ctx, Export.view3dBitmap(project, cam, dims3d, texts3d, pegs3d), "vue3d", projName), imgDir)
                        })
                        DropdownMenuItem(text = { Text("4 façades (images)") }, onClick = {
                            menu = false
                            toast(FACADES.all { (n, a) -> Export.savePng(ctx, Export.facadeBitmap(project, n, a), "facade_$n", projName) }, imgDir)
                        })
                        DropdownMenuItem(text = { Text("Élévations et coupes (images)") }, onClick = {
                            menu = false
                            val ok1 = FACADES.indices.all { i -> Export.savePng(ctx, Export.elevationBitmap(project, i), "elevation_" + FACADES[i].first, projName) }
                            val ok2 = project.coupes.toList().all { k -> Export.savePng(ctx, Export.coupeBitmap(project, k), "coupe_" + k.nom.filter { it.isLetterOrDigit() }.ifEmpty { "x" }, projName) }
                            toast(ok1 && ok2, imgDir)
                        })
                        DropdownMenuItem(text = { Text("Projet complet (PDF)") }, onClick = {
                            menu = false; toast(Export.savePdf(ctx, project, cam, projName), docDir)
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
                listOf(Ico.PLAN2D to "Plan 2D", Ico.CUBE to "Vue 3D", Ico.FACADE to "Façades", Ico.ROOF to "Toit", Ico.IMAGE to "Image", Ico.DOC to "Documents").forEachIndexed { i, t ->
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
                0 -> PlanEditor(project, tool, forme, pickMode, full, { t -> tool = t; pickMode = true; if (t != Tool.MEASURE) project.clearMeasures() }) { full = !full }
                1 -> Box(Modifier.fillMaxSize()) {
                    Scene(project, cam, Modifier.fillMaxSize(), gesture3d, dims3d, texts3d, pegs3d, real3d, moving)
                    val inside = cam.mode == ViewMode.INSIDE
                    Column(Modifier.align(Alignment.TopStart).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ModeBar(cam.mode) { m ->
                            when (m) {
                                ViewMode.INSIDE -> {
                                    val vis = Camera3D.etagesVisitables(project)
                                    if (vis.isEmpty()) Toast.makeText(ctx, "Dessinez d'abord des murs pour visiter la maison", Toast.LENGTH_LONG).show()
                                    else {
                                        val lv = if (project.level in vis) project.level else (vis.firstOrNull { it >= 0 } ?: vis.first())
                                        if (project.viewTo < lv) project.viewTo = 99
                                        cam = Camera3D.entrer(project, lv, cam)
                                    }
                                }
                                ViewMode.AXO -> cam = cam.copy(mode = ViewMode.AXO, pitch = maxOf(cam.pitch, 0.2f))
                                else -> cam = cam.copy(mode = ViewMode.PERSP)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!inside) FloatChip(Ico.RULER, "Mesures", dims3d > 0) { dims3d = if (dims3d == 0) 1 else 0 }
                            if (!inside && dims3d > 0) FloatChip(null, "Détail des murs", dims3d == 2) { dims3d = if (dims3d == 2) 1 else 2 }
                            FloatChip(Ico.CUBE, "Réglages", set3d) { set3d = !set3d; if (set3d) lum3d = false }
                            FloatChip(Ico.SUN, "Lumière", lum3d) { lum3d = !lum3d; if (lum3d) set3d = false }
                        }
                        if (!inside && project.texts.any { it.show != 1 }) FloatChip(Ico.TEXT, "Textes", texts3d) { texts3d = !texts3d }
                        if (project.slabs.any { it.sub == SlabSub.PLAFOND }) FloatChip(Ico.CEILING, "Plafonds", ceil3d) { ceil3d = !ceil3d; Render.ceilings = ceil3d }
                        val fondOk = !inside && project.slabs.any { it.sub == SlabSub.FONDATION } && project.walls.none { it.lv < 0 }
                        LaunchedEffect(fondOk) { if (!fondOk && fond3d) { fond3d = false; Render.fondations = false } }
                        if (fondOk) FloatChip(Ico.FOUND, "Fondations", fond3d) { fond3d = !fond3d; Render.fondations = fond3d }
                        if (!inside && (project.pegs.isNotEmpty() || project.axes.isNotEmpty())) {
                            val lab = if (project.axes.isEmpty()) "Piquets" else if (project.pegs.isEmpty()) "Axes" else "Piquets et axes"
                            FloatChip(Ico.PEG, lab, pegs3d) { pegs3d = !pegs3d }
                        }
                        if (inside) InfoPill("Un doigt : regarder · deux doigts : marcher", 0xCC0D2A6B)
                        if (lum3d) LumierePanel(real3d) { real3d = it; Render.realistic = it }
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
                                    Switch(checked = project.roofsOn, onCheckedChange = { project.setRoofsEnabled(it) })
                                }
                            }
                        }
                    }
                    // revenir à la vue de départ
                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) {
                        RoundIcon(Ico.FULL, 38.dp) {
                            cam = if (inside) Camera3D.entrer(project, cam.eyeLv, cam) else Camera3D.coin(cam)
                        }
                    }
                    if (inside) {
                        val lvs = Camera3D.etagesVisitables(project)
                        // les niveaux défilent sur le côté : ils ne passent jamais sous les commandes de marche
                        if (lvs.size > 1) Row(
                            Modifier.align(Alignment.BottomStart).padding(8.dp).widthIn(max = 184.dp).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            lvs.forEach { k -> FloatChip(null, levelName(k), cam.eyeLv == k) { if (project.viewTo < k) project.viewTo = 99; cam = Camera3D.etage(project, cam, k) } }
                        }
                        Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                            WalkPad(
                                { cam = Camera3D.marcher(project, cam, 0.5f, 0f) }, { cam = Camera3D.marcher(project, cam, -0.5f, 0f) },
                                { cam = cam.copy(heading = cam.heading - 0.26f) }, { cam = cam.copy(heading = cam.heading + 0.26f) }
                            )
                        }
                    } else {
                        PresetBar(Modifier.align(Alignment.BottomStart).padding(8.dp)) { i ->
                            cam = when (i) { 0 -> Camera3D.coin(cam); 1 -> Camera3D.dessus(cam); else -> Camera3D.face(cam, i - 2) }
                        }
                    }
                }
                2 -> Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("Façades", facMode == 0) { facMode = 0 }
                        Chip("Élévations", facMode == 1) { facMode = 1 }
                        Chip("Coupes", facMode == 2) { facMode = 2 }
                    }
                    when (facMode) {
                        0 -> {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FACADES.forEachIndexed { i, f -> Chip("Façade " + f.first, facade == i) { facade = i } }
                            }
                            Scene(project, Cam3D(ViewMode.FACADE, FACADES[facade].second, 0f, 1f), Modifier.weight(1f).fillMaxWidth())
                        }
                        1 -> {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FACADES.forEachIndexed { i, f -> Chip(f.first, facade == i) { facade = i } }
                            }
                            val doc = remember(facade) { Coupes.docElevation(project, facade) }
                            CoupeView(doc, Modifier.weight(1f).fillMaxWidth())
                        }
                        else -> {
                            val liste = project.coupes.toList()
                            val k = liste.firstOrNull { it.id == coupeSel } ?: liste.firstOrNull()
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                liste.forEach { c -> Chip("Coupe " + c.nom + "–" + c.nom, k?.id == c.id) { coupeSel = c.id } }
                                Chip(if (liste.isEmpty()) "Proposer deux coupes" else "+ Deux coupes", false) {
                                    val n = project.coupesAuto()
                                    if (n == 0) Toast.makeText(ctx, "Dessinez d'abord le bâtiment", Toast.LENGTH_SHORT).show() else coupeSel = project.coupes.lastOrNull()?.id ?: 0L
                                }
                            }
                            if (k == null) {
                                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    Text("Aucune coupe pour le moment. Proposez-en deux au milieu du bâtiment, ou tracez un trait de coupe avec l'outil « Coupe » (menu Annoter) sur le plan.", fontSize = 14.sp, color = Color(0xFF455A64))
                                }
                            } else {
                                val doc = remember(k) { Coupes.doc(project, k) }
                                CoupeView(doc, Modifier.weight(1f).fillMaxWidth())
                            }
                        }
                    }
                }
                3 -> Column(Modifier.fillMaxSize()) {
                    Scene(project, roofCam, Modifier.weight(1f).fillMaxWidth(), gestureRoof, 0, true, true, Render.realistic, moving)
                    Row(
                        Modifier.fillMaxWidth().background(Color(0xFFEEF1F6)).padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Réglages du toit", Modifier.weight(1f).clickable { roofOpen = !roofOpen }.padding(vertical = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Chip(if (roofOpen) "Réduire" else "Afficher", roofOpen) { roofOpen = !roofOpen }
                    }
                    if (roofOpen) RoofPanel(project) { startRoofPick() }
                }
                4 -> ImageTab(project, projName) { tab = 0 }
                else -> DocumentsScreen(project, projName)
            }
            if (tab == 0 && project.roofPick) RoofPickBar(project, Modifier.align(Alignment.BottomCenter)) { tab = 3 }
        }
        if (tab == 0 && !hide) {
            PropsPanel(project, tool, forme, onForme, pickMode, { pickMode = it }, panelOpen, { panelOpen = it }, panelBig, { panelBig = it })
            ToolRail(tool, project.tplSlab.sub) { d ->
                val t = d.tool
                tool = t
                pickMode = false
                if (d.sub != null) project.setSlabSub(d.sub)
                if (d.sub == SlabSub.FONDATION) project.selectLevel(Fond.niveau(project))
                if (t != Tool.SELECT && t != Tool.MOVE && t != Tool.DUPLICATE && t != Tool.TRANSFORM) project.sel = null
                if (t != Tool.MEASURE) project.clearMeasures()
            }
        }
    }
    project.textDialog?.let { TextDialog(project, it) }
    project.pegDialog?.let { PegDialog(project, it) }
    project.axeDialog?.let { AxeDialog(project, it) }
    project.coupeDialog?.let { CoupeDialog(project, it) }
    project.gapDialog?.let { GapDialog(project, it) }
    project.regleDialog?.let { RegleDialog(project, it) }
}

/**
 * La vue 3D. Un doigt : onGesture(1, déplacement, 1) ; deux doigts : onGesture(2, déplacement du centre, rapport de zoom). draft : image simplifiée pendant un geste.
 */
/** Dessin technique d'une coupe ou d'une élévation : deux doigts pour agrandir et déplacer. */
@Composable
fun CoupeView(doc: Doc, modifier: Modifier) {
    var zoom by remember(doc) { mutableFloatStateOf(1f) }
    var off by remember(doc) { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    Box(modifier) {
        Canvas(
            Modifier.fillMaxSize().clipToBounds().onSizeChanged { box = it }.pointerInput(doc) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val pan = ev.calculatePan(); val z = ev.calculateZoom()
                        if (z != 1f || pan != Offset.Zero) {
                            val ns = (zoom * z).coerceIn(1f, 8f)
                            val ctr = Offset(box.width / 2f, box.height / 2f)
                            off = ctr - (ctr - off) * (ns / zoom) + pan; zoom = ns
                        }
                        ev.changes.forEach { if (it.positionChanged()) it.consume() }
                    } while (ev.changes.any { it.pressed })
                }
            }
        ) {
            drawIntoCanvas {
                val c = it.nativeCanvas
                c.save(); c.translate(off.x, off.y); c.scale(zoom, zoom)
                CoupesDessin.tracer(c, doc, size.width, size.height)
                c.restore()
            }
        }
        if (zoom > 1.01f) Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { FloatChip(null, "Recadrer", false) { zoom = 1f; off = Offset.Zero } }
    }
}

@Composable
fun Scene(
    p: Project, cam: Cam3D, modifier: Modifier, onGesture: (Int, Offset, Float, IntSize) -> Unit = { _, _, _, _ -> },
    dims: Int = 0, texts: Boolean = true, pegs: Boolean = true, real: Boolean = Render.realistic, draft: Boolean = false
) {
    var box by remember { mutableStateOf(IntSize.Zero) }
    val gestureNow by rememberUpdatedState(onGesture)
    Canvas(
        modifier.clipToBounds().onSizeChanged { box = it }.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val n = ev.changes.count { it.pressed }
                    if (n >= 1) {
                        val pan = ev.calculatePan(); val z = ev.calculateZoom()
                        if (z != 1f || pan != Offset.Zero) gestureNow(n, pan, z, box)
                        ev.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (ev.changes.any { it.pressed })
            }
        }
    ) {
        Render.realistic = real
        Render.draft = draft
        drawIntoCanvas { Render.view3d(it.nativeCanvas, p, size.width, size.height, cam, dims, texts, pegs) }
        Render.draft = false
    }
}

@Composable
fun PlanEditor(p: Project, tool: Tool, forme: Forme, pickMode: Boolean, full: Boolean, onPickTool: (Tool) -> Unit, onFull: () -> Unit) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(70f) }
    var off by remember { mutableStateOf(Offset(60f, 60f)) }
    var draft by remember { mutableStateOf<List<Wall>>(emptyList()) }
    var draftPts by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var anchor by remember { mutableStateOf(Offset.Zero) }
    var moving by remember { mutableStateOf(false) }
    var square by remember { mutableStateOf(false) }
    var vs by remember { mutableStateOf(IntSize.Zero) }
    var brush by remember { mutableStateOf<Offset?>(null) }       // outil Terrain : où se trouve le pinceau (m)
    // outil Terrain : le plan montre tout le terrain avec son maillage ; à la sortie, l'affichage normal revient
    LaunchedEffect(tool.name + p.terrain.on) {
        p.terrainEdit = tool == Tool.TERRAIN && p.terrain.on
        if (p.terrainEdit && vs.width > 0) {
            val (s, ox, oy) = Render.fitPlan(p, vs.width.toFloat(), vs.height.toFloat())
            scale = s.coerceIn(15f, 300f); off = Offset(ox, oy)
        }
    }
    DisposableEffect(Unit) { onDispose { p.terrainEdit = false } }
    // un axe commencé (premier point posé) s'abandonne quand on change d'outil
    LaunchedEffect(tool) {
        if (tool != Tool.PEG) p.axePending = null
        if (tool != Tool.SECTION) p.coupePending = null
        if (tool != Tool.DRAW) p.drawCancel()
        if (tool != Tool.TRIM) p.trimFirst = null
        if (tool != Tool.MEASURE) p.reglePending = null
        p.endPreview(); p.marquee = null
    }
    // les traits du cordeau laissés après une pose disparaissent d'eux-mêmes
    LaunchedEffect(p.guides) {
        if (p.guides.isNotEmpty()) { delay(2500L); if (draftPts.isEmpty() && p.ghost == null) p.guides = emptyList() }
    }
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

    // ----- gestes : toucher, double toucher
    val dens = LocalDensity.current.density
    /** Le cordeau accroche à la même distance au doigt quel que soit le zoom. */
    fun tune() { p.cordTol = (14f * dens / scale).coerceIn(0.05f, 0.4f) }
    val toolNow by rememberUpdatedState(tool)
    val pickNow by rememberUpdatedState(pickMode)
    val pickToolNow by rememberUpdatedState(onPickTool)
    fun pxU() = minOf(vs.width, vs.height).coerceAtLeast(1) / 900f

    /** La pastille d'une règle ou d'une mesure qui se trouve sous le doigt : on la touche pour régler la dimension. */
    fun regleHit(o: Offset): RegleDlg? {
        val u = pxU()
        for (c in p.regleCibles(toolNow == Tool.MEASURE)) {
            val cx = c.cx * scale + off.x; val cy = c.cy * scale + off.y
            if (abs(cx - o.x) <= 66f * u && abs(cy - o.y) <= 26f * u) return c.dlg
        }
        return null
    }

    /** Un toucher fait-il quelque chose avec l'outil actif ? (les outils qui tracent au glisser, la vue et le déplacement : non) */
    fun tapActive(): Boolean { val t = toolNow; return (pickNow && t in PICKABLE) || !(t == Tool.PAN || t == Tool.MOVE || t in OUTILS_AU_GLISSE) }

    /** Un toucher sur un élément existant attend un instant : si un second suit, c'est un double toucher (choisir l'élément et son outil). */
    fun wantsDelay(o: Offset): Boolean {
        val t = toolNow
        if (pickNow && t in PICKABLE) return false
        if (t == Tool.SELECT || t == Tool.DUPLICATE || t == Tool.TRANSFORM || t == Tool.ERASE || t == Tool.MEASURE) return false
        val w = toW(o)
        return p.pick(w.x, w.y) != null
    }

    /** Un toucher simple : ce que fait l'outil actif. */
    fun singleTap(o: Offset) {
        val tool = toolNow
        val w = toW(o)
        tune(); p.endPreview()
        if (pickNow && tool in PICKABLE) {
            if (tool == Tool.PEG && p.pegMode == 1) p.toggleTouch(p.axeSelAt(w.x, w.y, scale / pxU()))
            else if (tool == Tool.SECTION) p.toggleTouch(p.coupeSelAt(w.x, w.y, scale / pxU()))
            else p.toggleTouch(p.pick(w.x, w.y, only = tool))
            return
        }
        when (tool) {
            Tool.SELECT, Tool.DUPLICATE, Tool.TRANSFORM -> p.toggleTouch(p.pick(w.x, w.y))
            Tool.MEASURE -> if (p.measureMode == 1) p.reglePose(w.x, w.y, (14f * dens / scale).coerceIn(0.1f, 0.3f))?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() }
                else p.measureTap(w.x, w.y)
            Tool.COLUMN -> p.addColumn(w.x, w.y)
            Tool.DECO -> p.addDeco(w.x, w.y)?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
            Tool.TEXT -> p.textTap(w.x, w.y)
            Tool.DRAW -> p.drawTap(w.x, w.y)?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() }
            Tool.TRIM -> Toast.makeText(ctx, p.trimTap(w.x, w.y), Toast.LENGTH_SHORT).show()
            Tool.SECTION -> p.coupeTap(w.x, w.y, scale / pxU())?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() }
            Tool.PEG -> if (p.pegMode == 1) {
                p.axeTap(w.x, w.y, maxOf(0.3f, (26f * dens) / scale), scale / (minOf(vs.width, vs.height).coerceAtLeast(1) / 900f))
                    ?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() }
            } else p.pegTap(w.x, w.y, maxOf(0.3f, (26f * dens) / scale))
            Tool.DOOR -> if (!p.addOpening(w.x, w.y, OType.DOOR)) Toast.makeText(ctx, "Touchez un mur", Toast.LENGTH_SHORT).show()
            Tool.WINDOW -> when (p.winPose) {
                1 -> Toast.makeText(ctx, p.addCornerWindow(w.x, w.y), Toast.LENGTH_SHORT).show()
                2 -> p.addDeco(w.x, w.y, DecoType.ROOF_WIN)?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
                else -> if (!p.addOpening(w.x, w.y, OType.WINDOW)) Toast.makeText(ctx, "Touchez un mur", Toast.LENGTH_SHORT).show()
            }
            Tool.STAIR -> p.addStair(w.x, w.y, false)
            Tool.ENTRY -> p.addStair(w.x, w.y, true)
            else -> p.erase(w.x, w.y)
        }
    }

    /** Double toucher sur un élément : son outil devient l'outil actif et l'élément est choisi, sans repasser par la barre d'outils. */
    fun doubleTap(o: Offset) {
        val w = toW(o)
        val hit = p.pick(w.x, w.y) ?: p.axeSelAt(w.x, w.y, scale / pxU()) ?: p.coupeSelAt(w.x, w.y, scale / pxU()) ?: return
        val t = p.toolFor(hit) ?: return
        p.selectForTool(hit)
        pickToolNow(t)
    }
    val singleNow by rememberUpdatedState<(Offset) -> Unit>({ o -> singleTap(o) })
    val doubleNow by rememberUpdatedState<(Offset) -> Unit>({ o -> doubleTap(o) })
    val pillNow by rememberUpdatedState<(Offset) -> RegleDlg?>({ o -> regleHit(o) })
    val activeNow by rememberUpdatedState<() -> Boolean>({ tapActive() })
    val delayNow by rememberUpdatedState<(Offset) -> Boolean>({ o -> wantsDelay(o) })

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
            // touchers : l'observateur voit tout sans rien prendre aux autres gestes ; il reconnaît le double toucher
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                val near = 44.dp.toPx()
                coroutineScope {
                    var pending: Job? = null
                    val dt = DoubleTouch()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var clean = true
                        var upAt = down.uptimeMillis
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            if (ev.changes.size >= 2) clean = false
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch == null) clean = false
                            else {
                                if ((ch.position - down.position).getDistance() > slop) clean = false
                                if (!ch.pressed) upAt = ch.uptimeMillis
                            }
                        } while (ev.changes.any { it.pressed })
                        if (!clean || upAt - down.uptimeMillis > 450L) { dt.reset(); return@awaitEachGesture }
                        val pos = down.position
                        if (dt.tap(upAt, pos.x, pos.y, near) && !p.gestureBusy()) {
                            pending?.cancel(); pending = null
                            doubleNow(pos)
                            return@awaitEachGesture
                        }
                        val pill = pillNow(pos)
                        if (pill != null) { p.regleDialog = pill; dt.reset(); return@awaitEachGesture }
                        if (!activeNow()) return@awaitEachGesture
                        if (delayNow(pos)) pending = launch { delay(300L); singleNow(pos) }
                        else singleNow(pos)
                    }
                }
            }
            .pointerInput(tool, forme, pickMode to p.winPose) {
                val selecting = pickMode && tool in PICKABLE
                when {
                    tool == Tool.PAN -> detectTransformGestures { centroid, pan, z, _ ->
                        val ns = (scale * z).coerceIn(15f, 300f)
                        off = centroid - (centroid - off) * (ns / scale) + pan
                        scale = ns
                    }
                    selecting -> { }       // les touchers sont traités par l'observateur ci-dessus (double toucher compris)
                    tool == Tool.TERRAIN -> awaitEachGesture {
                        // un doigt : le pinceau modèle le terrain (un seul « Retour » pour tout le geste) ; un second doigt : zoom, rien ne change
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var started = false
                        val slopT = viewConfiguration.touchSlop
                        do {
                            val ev = awaitPointerEvent()
                            if (ev.changes.count { it.pressed } >= 2) break
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!started && ((ch.position - down.position).getDistance() > slopT || !ch.pressed)) {
                                started = true
                                p.terrainDebut()
                                val w0 = toW(down.position); p.terrainPinceau(w0.x, w0.y)
                            }
                            if (started && ch.pressed) {
                                val w = toW(ch.position); p.terrainPinceau(w.x, w.y); brush = w
                                ch.consume()
                            }
                        } while (ev.changes.any { it.pressed })
                        brush = null
                    }
                    // porte, fenêtre, poteau : un toucher les pose ; en glissant, un aperçu montre où ils se poseront et le cordeau trace l'alignement
                    tool == Tool.DOOR || (tool == Tool.WINDOW && p.winPose == 0) || tool == Tool.COLUMN -> {
                        fun preview(o: Offset) {
                            tune(); val w = toW(o)
                            if (tool == Tool.COLUMN) p.previewColumn(w.x, w.y) else p.previewOpening(w.x, w.y, if (tool == Tool.DOOR) OType.DOOR else OType.WINDOW)
                        }
                        detectDragGestures(
                            onDragStart = { o -> preview(o) },
                            onDrag = { ch, _ -> ch.consume(); preview(ch.position) },
                            onDragEnd = {
                                val gh = p.ghost
                                if (gh != null) {
                                    // le point posé est le centre de l'aperçu : la pose retrouve la même place
                                    val cx = if (gh.kind == 0) (gh.x1 + gh.x2) / 2f else gh.x1
                                    val cy = if (gh.kind == 0) (gh.y1 + gh.y2) / 2f else gh.y1
                                    p.endPreview()
                                    tune()
                                    if (tool == Tool.COLUMN) p.addColumn(cx, cy)
                                    else p.addOpening(cx, cy, if (tool == Tool.DOOR) OType.DOOR else OType.WINDOW)
                                } else p.endPreview()
                            },
                            onDragCancel = { p.endPreview() }
                        )
                    }
                    // outil Choisir : un doigt qui glisse tend un rectangle ; tout ce qu'il couvre est choisi
                    tool == Tool.SELECT -> detectDragGestures(
                        onDragStart = { o -> val w = toW(o); p.marquee = floatArrayOf(w.x, w.y, w.x, w.y) },
                        onDrag = { ch, _ ->
                            ch.consume()
                            val w = toW(ch.position)
                            p.marquee?.let { m -> p.marquee = floatArrayOf(m[0], m[1], w.x, w.y) }
                        },
                        onDragEnd = {
                            val m = p.marquee
                            p.marquee = null
                            if (m != null && abs(m[2] - m[0]) * scale > 8f && abs(m[3] - m[1]) * scale > 8f) {
                                val msg = p.selectInRect(m[0], m[1], m[2], m[3], p.marqueeAdd)
                                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDragCancel = { p.marquee = null }
                    )
                    tool == Tool.WALL || tool == Tool.SLAB || tool == Tool.SURFACE || tool == Tool.BEAM || tool == Tool.RAIL -> detectDragGestures(
                        onDragStart = { o ->
                            tune(); val w = toW(o); val (x, y) = p.snapG(w.x, w.y)
                            anchor = Offset(x, y); draftPts = emptyList(); draft = emptyList()
                        },
                        onDrag = { ch, _ ->
                            ch.consume()
                            val w = toW(ch.position)
                            tune()
                            var (x, y) = p.snapG(w.x, w.y)
                            val gx = x; val gy = y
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
                            if (x != gx || y != gy) p.guides = emptyList()      // l'équerre a déplacé le point : le trait du cordeau ne dirait plus vrai
                            val pts = formePoints(forme, anchor.x, anchor.y, x, y)
                            draftPts = pts
                            draft = if (tool == Tool.WALL) outline(pts, p.tplWall, forme != Forme.LINE)
                                    else if (tool == Tool.BEAM) outline(pts, p.tplWall.copy(t = p.tplBeam.w), forme != Forme.LINE)
                                    else if (tool == Tool.RAIL) outline(pts, p.tplWall.copy(t = kotlin.math.max(p.tplRail.w, 0.08f)), forme != Forme.LINE)
                                    else outline(pts, p.tplWall.copy(t = 0.06f), true)
                        },
                        onDragEnd = {
                            val pts = draftPts
                            val bw = if (pts.isEmpty()) 0f else pts.maxOf { it.first } - pts.minOf { it.first }
                            val bh = if (pts.isEmpty()) 0f else pts.maxOf { it.second } - pts.minOf { it.second }
                            if (p.subtractOn && tool != Tool.BEAM && tool != Tool.RAIL) {
                                if (pts.size >= 3 && bw >= 0.1f && bh >= 0.1f) {
                                    val msg = if (tool == Tool.WALL) p.subtractFromWalls(pts) else p.subtractFromSlabs(pts, tool == Tool.SURFACE)
                                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(ctx, "Pour soustraire, choisissez une forme (rectangle, cercle…)", Toast.LENGTH_SHORT).show()
                                }
                            } else if (tool == Tool.WALL) {
                                if (forme == Forme.LINE) { if (hypot(bw, bh) > 0.1f) p.addWalls(outline(pts, p.tplWall, false), autoBase = true) }
                                else if (bw >= 0.3f && bh >= 0.3f) p.addWalls(outline(pts, p.tplWall, true), autoBase = true)
                            } else if (tool == Tool.BEAM || tool == Tool.RAIL) {
                                val kd = if (tool == Tool.BEAM) BarKind.POUTRE else BarKind.GARDE_CORPS
                                if (forme == Forme.LINE) { if (hypot(bw, bh) > 0.1f) p.addBarreShape(kd, pts, false) }
                                else if (bw >= 0.3f && bh >= 0.3f) p.addBarreShape(kd, pts, true)
                            } else if (pts.size >= 3 && bw >= 0.3f && bh >= 0.3f) {
                                if (tool == Tool.SURFACE) p.addSurface(pts) else p.addSlab(pts)
                            }
                            draft = emptyList(); draftPts = emptyList(); square = false; p.guides = emptyList()
                        },
                        onDragCancel = { draft = emptyList(); draftPts = emptyList(); square = false; p.guides = emptyList() }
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
                    else -> { }
                }
            }
        ) {
            val vc = toW(Offset(size.width / 2f, size.height / 2f))
            p.viewCenter = vc.x to vc.y
            drawIntoCanvas {
                Render.plan(it.nativeCanvas, p, size.width, size.height, scale, off.x, off.y, draft, p.multi, if (p.subtractOn) 0x88D32F2F.toInt() else 0x881E88E5.toInt(), true)
                brush?.let { b -> Render.pinceau(it.nativeCanvas, b.x * scale + off.x, b.y * scale + off.y, p.terrainRayon * scale) }
            }
        }
        // en haut à gauche : le niveau (menu déroulant) puis, en dessous, de petits bandeaux d'une ligne
        Column(Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 8.dp, end = 56.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { LevelMenu(p); PrecisionMenu(p) }
            if (tool == Tool.DRAW && p.drawPts.isNotEmpty()) {
                val dp = p.drawPts
                var dl = 0f
                for (i in 0 until dp.size - 1) dl += hypot(dp[i + 1].first - dp[i].first, dp[i + 1].second - dp[i].second)
                InfoPill("${dp.size} point${if (dp.size > 1) "s" else ""}" + (if (dp.size > 1) " · " + fmtM(dl, p.mmOn) else ""), 0xDD0D2A6B)
            }
            if (draftPts.isEmpty() && p.multi.size == 1) {
                val ss = p.multi[0]
                val info: String? = when (ss) {
                    is Sel.W -> p.walls.firstOrNull { it.id == ss.id }?.let { "Long. " + fmtM(it.len, p.mmOn) + " · Ép. %d cm · H %.2f m".format((it.t * 100).roundToInt(), it.h) }
                    is Sel.G -> p.drawings.firstOrNull { it.id == ss.id }?.let { d ->
                        when (d.kind) {
                            DKind.POLY -> "Polyligne · ${d.pts.size} points · " + fmtM(dessinLength(d), p.mmOn)
                            DKind.ARC -> "Arc · " + fmtM(dessinLength(d), p.mmOn)
                            DKind.HATCH -> "Hachure · %.2f m²".format(polyArea(d.pts))
                        }
                    }
                    is Sel.O -> p.openings.firstOrNull { it.id == ss.id }?.let { (if (it.kind != OKind.BATTANT) it.kind.label + " · " else "") + "Larg. %.2f m · H %.2f m · Allège %.2f m".format(it.w, it.h, it.sill) }
                    is Sel.C -> p.columns.firstOrNull { it.id == ss.id }?.let { "%d × %d cm · H %.2f m".format((it.size * 100).roundToInt(), (it.depth * 100).roundToInt(), it.h) }
                    is Sel.S -> p.slabs.firstOrNull { it.id == ss.id }?.let { sl ->
                        val bw = sl.pts.maxOf { q -> q.first } - sl.pts.minOf { q -> q.first }
                        val bd = sl.pts.maxOf { q -> q.second } - sl.pts.minOf { q -> q.second }
                        "%.2f × %.2f m · Ép. %d cm · %.1f m²".format(bw, bd, (sl.t * 100).roundToInt(), polyArea(sl.pts))
                    }
                    is Sel.D -> p.decos.firstOrNull { it.id == ss.id }?.let { (if (it.type == DecoType.CUSTOM) it.name + " · " else "") + "%.2f × %.2f m · H %.2f m".format(it.w, it.d, it.h) }
                    is Sel.L -> p.texts.firstOrNull { it.id == ss.id }?.let { tx ->
                        val one = tx.text.replace('\n', ' ')
                        (if (one.length > 18) one.take(17) + "…" else one) + " · " + (tx.size * 100).roundToInt() + " cm"
                    }
                    is Sel.P -> {
                        val l = p.pegList(); val i = l.indexOfFirst { it.id == ss.id }
                        if (i < 0) null else {
                            val g = l[i]; val parts = ArrayList<String>()
                            if (l.size >= 2) { val n2 = l[(i + 1) % l.size]; parts.add("vers " + n2.name + " %.2f m".format(hypot(n2.x - g.x, n2.y - g.y))) }
                            if (l.size >= 3) { val pv = l[(i + l.size - 1) % l.size]; parts.add("vers " + pv.name + " %.2f m".format(hypot(pv.x - g.x, pv.y - g.y))) }
                            "Piquet " + g.name + (if (parts.isEmpty()) "" else " · " + parts.joinToString(" · "))
                        }
                    }
                    is Sel.X -> p.axes.firstOrNull { it.id == ss.id }?.let { a ->
                        val t = p.axeThickness(a)
                        "Axe " + a.name + " · %.2f m".format(hypot(a.x2 - a.x1, a.y2 - a.y1)) + (if (t > 0f) " · mur de " + cmTxt(t) + " cm" else " · axe libre")
                    }
                    is Sel.K -> p.coupes.firstOrNull { it.id == ss.id }?.let { k ->
                        "Coupe " + k.nom + "–" + k.nom + " · %.2f m".format(k.len) + " · regard vers " + Coupes.regardVers(Coupes.vueCoupe(k))
                    }
                    is Sel.B -> p.barres.firstOrNull { it.id == ss.id }?.let { b ->
                        if (b.kind == BarKind.POUTRE) "Poutre %d × %d cm · Long. %s · dessous à %.2f m".format((b.w * 100).roundToInt(), (b.h * 100).roundToInt(), fmtM(b.len, p.mmOn), b.z)
                        else "Garde-corps %s · H %.2f m · Long. %s".format(b.style.label.lowercase(), b.h, fmtM(b.len, p.mmOn))
                    }
                    is Sel.T -> p.stairs.firstOrNull { it.id == ss.id }?.let { st ->
                        if (st.kind.entry) "%s · %d marches · Palier %.2f m".format(st.kind.label, st.steps, st.landing)
                        else "%s · %d marches · Montée %.2f m".format(st.kind.label, st.steps, st.rise)
                    }
                }
                if (info != null) InfoPill(info, 0xD92E7D32)
            }
            if (tool == Tool.MEASURE && p.measureInfo.isNotEmpty()) InfoPill(p.measureInfo, 0xDDD81B60, 3)
            if (draftPts.size >= 2 && (tool == Tool.WALL || tool == Tool.SLAB || tool == Tool.SURFACE || tool == Tool.BEAM || tool == Tool.RAIL)) {
                val bw = draftPts.maxOf { it.first } - draftPts.minOf { it.first }
                val bh = draftPts.maxOf { it.second } - draftPts.minOf { it.second }
                val th = (p.tplWall.t * 100).roundToInt()
                val live = if (forme == Forme.LINE && tool == Tool.WALL) {
                    val a = draftPts[0]; val b = draftPts[1]
                    val ang = ((Math.toDegrees(atan2((b.second - a.second).toDouble(), (b.first - a.first).toDouble())) + 360.0) % 360.0).roundToInt()
                    if (p.cotesAuto) "Long. " + fmtM(hypot(bw, bh), p.mmOn) + " · Angle %d° · Ép. %d cm".format(ang, th) + (if (square) " · 90° ✔" else "")
                    else "Long. " + fmtM(hypot(bw, bh), p.mmOn)
                } else if (tool == Tool.BEAM || tool == Tool.RAIL) {
                    if (forme == Forme.LINE) "Long. " + fmtM(hypot(bw, bh), p.mmOn) else "%.2f × %.2f m".format(bw, bh)
                } else if (tool == Tool.SLAB || tool == Tool.SURFACE) {
                    "%.2f × %.2f m · %.1f m²".format(bw, bh, polyArea(draftPts))
                } else {
                    "%.2f × %.2f m · Ép. %d cm".format(bw, bh, th)
                }
                InfoPill(live, 0xDD0D2A6B)
            }
        }
        if (tool == Tool.DRAW && (p.drawPts.isNotEmpty() || p.drawTip != null)) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp, start = 8.dp, end = 8.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Chip("Reculer", false) { p.drawBack() }
                if (p.drawMode == 0 && p.drawPts.size >= 3) Chip("Fermer", false) { Toast.makeText(ctx, p.drawFinish(true), Toast.LENGTH_SHORT).show() }
                if (p.drawMode == 0 || p.drawMode == 2) Chip("Terminer", true) { Toast.makeText(ctx, p.drawFinish(false), Toast.LENGTH_SHORT).show() }
                Chip("Abandonner", false) { p.drawCancel() }
            }
        }
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            // la règle : on appuie, on est directement dans l'outil (on rappuie pour revenir au choix)
            RoundIcon(Ico.RULER, 36.dp, tool == Tool.MEASURE, Color(0xFFD81B60)) {
                if (tool == Tool.MEASURE) pickToolNow(Tool.SELECT) else { p.sel = null; pickToolNow(Tool.MEASURE) }
            }
            // le cordeau : tendu, ce qu'on pose s'aligne sur l'existant
            RoundIcon(Ico.CORDEAU, 36.dp, p.cordeau) {
                p.cordeau = !p.cordeau
                if (!p.cordeau) p.guides = emptyList()
                Toast.makeText(ctx, if (p.cordeau) "Cordeau tendu : murs, portes, fenêtres et poteaux s'alignent sur ce qui est déjà posé" else "Cordeau détendu : pose libre", Toast.LENGTH_SHORT).show()
            }
            RoundIcon(Ico.ZOOM_IN, 36.dp) { zoomBy(1.25f) }
            RoundIcon(Ico.ZOOM_OUT, 36.dp) { zoomBy(0.8f) }
            RoundIcon(Ico.FIT, 36.dp) {
                val (s, ox, oy) = Render.fitPlan(p, vs.width.toFloat(), vs.height.toFloat())
                scale = s.coerceIn(15f, 300f); off = Offset(ox, oy)
            }
            RoundIcon(Ico.FULL, 36.dp) { onFull() }
            CalquesMenu(p)
        }
    }
}

// ====================================================================================================
// Documents : cartouche, surfaces des pièces, portes et fenêtres, et export du dossier du plan
// ====================================================================================================

@Composable
private fun DocCard(titre: String, aide: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp, Color(0xFFDDE3EC), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(titre, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B))
        if (aide != null) Text(aide, fontSize = 11.sp, color = Color.Gray)
        content()
    }
}

/** Une ligne de tableau : à gauche le libellé (et une précision en gris), à droite la valeur. */
@Composable
private fun DocLine(gauche: String, droite: String, gras: Boolean = false, precision: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        (if (onClick != null) Modifier.fillMaxWidth().clickable { onClick() } else Modifier.fillMaxWidth()).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(gauche, fontSize = 13.sp, fontWeight = if (gras) FontWeight.Bold else FontWeight.Normal, maxLines = 2)
            if (precision != null) Text(precision, fontSize = 11.sp, color = Color.Gray, maxLines = 2)
        }
        Spacer(Modifier.width(8.dp))
        Text(droite, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun DocumentsScreen(p: Project, projName: String) {
    val ctx = LocalContext.current
    var rev by remember { mutableIntStateOf(0) }                 // augmente quand une pièce est nommée : les tableaux se recalculent
    var cotes by remember { mutableStateOf(false) }
    var surfaces by remember { mutableStateOf(true) }
    var reperes by remember { mutableStateOf(true) }
    var tableaux by remember { mutableStateOf(true) }
    var facades by remember { mutableStateOf(false) }
    var elevations by remember { mutableStateOf(false) }
    var coupesOn by remember { mutableStateOf(true) }
    var apercu by remember { mutableStateOf(false) }
    var feuille by remember { mutableIntStateOf(0) }
    var apercuBmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var naming by remember { mutableStateOf<Piece?>(null) }
    var nameText by remember { mutableStateOf("") }

    val ct = p.cartouche
    val utilisee = Dossier.echelleUtilisee(p, ct.papier, ct.echelle)
    val opt = DossierOpt(
        papier = ct.papier, echelle = ct.echelle, cotes = cotes, surfaces = surfaces, reperes = reperes,
        tableaux = tableaux, facades = facades, date = Export.dateDuJour(), coupes = coupesOn, elevations = elevations
    )
    val cleFeuilles = listOf<Any>(ct.papier, ct.echelle, cotes, surfaces, reperes, tableaux, facades, elevations, coupesOn, rev)
    val titres = remember(cleFeuilles) { Dossier.feuilles(p, projName, opt).map { it.titre } }
    val niveaux = remember(rev) { p.niveauxUtiles() }
    val pieces = remember(rev) { niveaux.map { it to p.pieces(it) } }
    val portes = remember(rev) { p.typesOuv(OType.DOOR) }
    val fenetres = remember(rev) { p.typesOuv(OType.WINDOW) }
    val feuilleVue = feuille.coerceIn(0, (titres.size - 1).coerceAtLeast(0))

    // L'aperçu se dessine hors de la composition : le dessin d'une feuille change brièvement des réglages du plan, puis les remet.
    LaunchedEffect(listOf<Any>(apercu, feuilleVue, ct, cotes, surfaces, reperes, tableaux, facades, elevations, coupesOn, rev)) {
        apercuBmp = if (apercu) try { Export.dossierBitmap(p, projName, opt, feuilleVue) } catch (e: Throwable) { null } else null
    }

    fun exporter() {
        val ok = try { Export.saveDossier(ctx, p, projName, opt, projName) } catch (e: Exception) { false }
        Toast.makeText(ctx, if (ok) "Enregistré : Téléchargements/ConceptionDePlan/$projName" else "Échec de l'enregistrement", Toast.LENGTH_LONG).show()
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFFF4F6FA)).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Documents du plan", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Feuilles à l'échelle avec cartouche, surfaces des pièces et liste des portes et fenêtres, prêtes à imprimer.", fontSize = 12.sp, color = Color.Gray)

        DocCard("Cartouche", "Le bandeau écrit en bas de chaque feuille.") {
            OutlinedTextField(value = ct.client, onValueChange = { p.cartouche = p.cartouche.copy(client = it.take(60)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Maître d'ouvrage") })
            OutlinedTextField(value = ct.lieu, onValueChange = { p.cartouche = p.cartouche.copy(lieu = it.take(60)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Lieu du chantier") })
            OutlinedTextField(value = ct.auteur, onValueChange = { p.cartouche = p.cartouche.copy(auteur = it.take(60)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Dessiné par") })
            Text("Phase", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PHASES.forEach { ph -> Chip(ph, ct.phase == ph) { p.cartouche = p.cartouche.copy(phase = ph) } }
            }
            Text("Indice de révision", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("A", "B", "C", "D", "E", "F").forEach { ix -> Chip(ix, ct.indice == ix) { p.cartouche = p.cartouche.copy(indice = ix) } }
            }
        }

        DocCard("Feuille") {
            Text("Format du papier", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("A4", ct.papier == 0) { p.cartouche = p.cartouche.copy(papier = 0) }
                Chip("A3", ct.papier == 1) { p.cartouche = p.cartouche.copy(papier = 1) }
            }
            Text("Échelle du plan", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Automatique", ct.echelle == 0) { p.cartouche = p.cartouche.copy(echelle = 0) }
                ECHELLES.forEach { e -> Chip("1:$e", ct.echelle == e) { p.cartouche = p.cartouche.copy(echelle = e) } }
            }
            Text("Échelle utilisée : 1:$utilisee" + (if (ct.echelle == 0) " (choisie pour que tout le plan tienne)" else ""), fontSize = 12.sp)
            if (!Dossier.tient(p, ct.papier, utilisee)) {
                Text("À cette échelle, le plan dépasse de la feuille. Choisissez une échelle plus petite, ou le format A3.", fontSize = 12.sp, color = Color(0xFFD32F2F), fontWeight = FontWeight.Bold)
            }
        }

        DocCard("Contenu du dossier", "Un plan par niveau, puis les tableaux.") {
            ChipGroup(null, listOf("Surfaces des pièces" to surfaces), 1) { surfaces = !surfaces }
            ChipGroup(null, listOf("Repères des portes et fenêtres" to reperes), 1) { reperes = !reperes }
            ChipGroup(null, listOf("Cotes automatiques" to cotes), 1) { cotes = !cotes }
            ChipGroup(null, listOf("Tableaux (surfaces, portes et fenêtres)" to tableaux), 1) { tableaux = !tableaux }
            ChipGroup(null, listOf("Quatre façades" to facades), 1) { facades = !facades }
            ChipGroup(null, listOf("Quatre élévations (dessin technique)" to elevations), 1) { elevations = !elevations }
            if (p.coupes.isNotEmpty()) ChipGroup(null, listOf("Coupes (${p.coupes.size})" to coupesOn), 1) { coupesOn = !coupesOn }
        }

        DocCard("Dossier en PDF", "${titres.size} feuille" + (if (titres.size > 1) "s" else "") + " · " + (if (ct.papier == 1) "A3" else "A4") + " · échelle 1:$utilisee") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { apercu = !apercu }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp), colors = btnColors(apercu)) {
                    Text(if (apercu) "Masquer l'aperçu" else "Voir l'aperçu", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Button(onClick = { exporter() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp), colors = btnColors(true)) {
                    Text("Enregistrer le PDF", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            if (apercu) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    titres.indices.forEach { i -> Chip("${i + 1}", feuilleVue == i) { feuille = i } }
                }
                Text(titres.getOrElse(feuilleVue) { "" }, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                val b = apercuBmp
                if (b != null) Image(b.asImageBitmap(), "Aperçu de la feuille", Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height).border(1.dp, Color(0xFFB0BEC5), RoundedCornerShape(2.dp)))
            }
        }

        if (p.walls.isEmpty() && p.slabs.isEmpty()) {
            DocCard("Surfaces et quantités") { Text("Le plan est vide. Dessinez des murs : les surfaces des pièces, les quantités et la liste des portes et fenêtres apparaîtront ici.", fontSize = 13.sp) }
        }

        for ((k, liste) in pieces) {
            val autres = p.autresSurfaces(k)
            val qtes = p.metres(k)
            if (liste.isEmpty() && autres.isEmpty() && qtes.isEmpty()) continue
            DocCard("Surfaces – " + levelName(k), "Surface nette : à l'intérieur des murs. Touchez une pièce pour la nommer.") {
                if (liste.isEmpty()) Text("Aucune pièce fermée à ce niveau. Fermez les murs d'une pièce pour obtenir sa surface.", fontSize = 12.sp, color = Color.Gray)
                for (pc in liste) {
                    DocLine(
                        pc.nom, "%.2f m²".format(pc.nette), gras = pc.nomDonne,
                        precision = "Périmètre %.2f m · ".format(pc.perim) + (if (pc.nomDonne) "touchez pour renommer" else "touchez pour nommer")
                    ) { naming = pc; nameText = if (pc.nomDonne) pc.nom else "" }
                }
                if (liste.size > 1) DocLine("Total des pièces", "%.2f m²".format(liste.let { totalPieces(it) }), gras = true)
                if (autres.isNotEmpty()) {
                    Text("Autres surfaces", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B), modifier = Modifier.padding(top = 4.dp))
                    for ((lab, n, s) in autres) DocLine(if (n > 1) "$lab ($n)" else lab, "%.2f m²".format(s))
                }
                if (qtes.isNotEmpty()) {
                    Text("Quantités", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B), modifier = Modifier.padding(top = 4.dp))
                    for (m in qtes) DocLine(m.label, m.valeur)
                }
            }
        }

        if (portes.isNotEmpty() || fenetres.isNotEmpty()) {
            DocCard("Portes et fenêtres", "Les repères P1, P2… et F1, F2… se lisent sur le plan quand le calque « Repères des ouvertures » est allumé.") {
                for ((titre, types) in listOf("Portes" to portes, "Fenêtres" to fenetres)) {
                    if (types.isEmpty()) continue
                    Text("$titre (${types.sumOf { it.qte }})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D2A6B), modifier = Modifier.padding(top = 2.dp))
                    for (t in types) {
                        val allege = if (t.type == OType.WINDOW) " · allège ${(t.sill * 100).roundToInt()} cm" else ""
                        DocLine(designation(t.type, t.kind, t.shape) + " · " + dimOuv(t.w, t.h), "× ${t.qte}", precision = t.reps.joinToString(", ") + allege)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    naming?.let { pc ->
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text("Nom de la pièce") },
            text = {
                Column {
                    OutlinedTextField(value = nameText, onValueChange = { nameText = it.take(40) }, singleLine = true, placeholder = { Text("Ex : Salon, Chambre 1, Cuisine") })
                    Text("Le nom s'écrit sur le plan, au centre de la pièce.", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                Button(onClick = { p.nameRoom(pc.lv, pc.cx, pc.cy, pc.texteId, nameText); naming = null; rev++ }, colors = btnColors(true)) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("Annuler") } }
        )
    }
}
