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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = lightColorScheme()) { App() } }
    }
}

// ---------------------------------------------------------------- composants de réglage
@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, fmt: (Float) -> String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(100.dp), fontSize = 13.sp)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { onChange((it * 100).roundToInt() / 100f) },
            valueRange = range, modifier = Modifier.weight(1f)
        )
        Text(fmt(value), Modifier.width(60.dp), fontSize = 13.sp)
    }
}

@Composable
fun btnColors(sel: Boolean) =
    if (sel) ButtonDefaults.buttonColors(containerColor = Color(0xFF0D2A6B), contentColor = Color.White)
    else ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD54F), contentColor = Color.Black)

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp),
        colors = btnColors(selected)
    ) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun MatRow(opts: List<Mat>, sel: Mat, onPick: (Mat) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        opts.forEach { m ->
            Button(
                onClick = { onPick(m) }, contentPadding = PaddingValues(horizontal = 10.dp),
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
fun WallPanel(w: Wall, onLength: ((Float) -> Unit)? = null, onChange: (Wall) -> Unit) {
    Text("Catégorie de mur", fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WallCat.values().forEach { c ->
            Chip(c.label, w.cat == c) { onChange(w.copy(cat = c, t = c.t, h = c.h, mat = c.mat, chainH = c.chainH)) }
        }
    }
    if (onLength != null && w.len > 0.01f) {
        LabeledSlider("Longueur", w.len, 0.3f..30f, { "%.2f m".format(it) }) { onLength(it) }
    }
    LabeledSlider("Épaisseur", w.t, 0.05f..0.50f, { "${(it * 100).roundToInt()} cm" }) { onChange(w.copy(t = it)) }
    LabeledSlider("Hauteur", w.h, 0.3f..6f, { "%.2f m".format(it) }) { onChange(w.copy(h = it)) }
    Text("Matériau", fontSize = 12.sp); MatRow(WALL_MATS, w.mat) { onChange(w.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(w.tint) { onChange(w.copy(tint = it)) }
    LabeledSlider("Chaînage haut", w.chainH, 0f..0.5f, { if (it < 0.01f) "aucun" else "${(it * 100).roundToInt()} cm" }) { onChange(w.copy(chainH = it)) }
    LabeledSlider("Chaînage bas", w.chainBotH, 0f..0.5f, { if (it < 0.01f) "aucun" else "${(it * 100).roundToInt()} cm" }) { onChange(w.copy(chainBotH = it)) }
    if (w.chainH > 0.01f || w.chainBotH > 0.01f) {
        LabeledSlider("Saillie chaînage", w.chainExtra, 0f..0.10f, { "${(it * 100).roundToInt()} cm" }) { onChange(w.copy(chainExtra = it)) }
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
    if (c.round) {
        LabeledSlider("Diamètre", c.size, 0.10f..0.80f, { "${(it * 100).roundToInt()} cm" }) { onChange(c.copy(size = it, depth = it)) }
    } else {
        LabeledSlider("Largeur", c.size, 0.10f..0.80f, { "${(it * 100).roundToInt()} cm" }) { onChange(c.copy(size = it)) }
        LabeledSlider("Profondeur", c.depth, 0.10f..0.80f, { "${(it * 100).roundToInt()} cm" }) { onChange(c.copy(depth = it)) }
    }
    LabeledSlider("Hauteur", c.h, 0.5f..6f, { "%.2f m".format(it) }) { onChange(c.copy(h = it)) }
    Text("Matériau", fontSize = 12.sp); MatRow(STRUCT_MATS, c.mat) { onChange(c.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(c.tint) { onChange(c.copy(tint = it)) }
}

@Composable
fun OpeningPanel(o: Opening, onChange: (Opening) -> Unit) {
    LabeledSlider("Largeur", o.w, 0.4f..3f, { "%.2f m".format(it) }) { onChange(o.copy(w = it)) }
    LabeledSlider("Hauteur", o.h, 0.4f..2.6f, { "%.2f m".format(it) }) { onChange(o.copy(h = it)) }
    if (o.type == OType.WINDOW) LabeledSlider("Allège", o.sill, 0f..1.5f, { "%.2f m".format(it) }) { onChange(o.copy(sill = it)) }
    Text("Matériau du cadre", fontSize = 12.sp); MatRow(FRAME_MATS, o.mat) { onChange(o.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(o.tint) { onChange(o.copy(tint = it)) }
}

@Composable
fun SlabPanel(sl: Slab, onChange: (Slab) -> Unit) {
    LabeledSlider("Épaisseur", sl.t, 0.05f..0.5f, { "${(it * 100).roundToInt()} cm" }) { onChange(sl.copy(t = it)) }
    LabeledSlider("Niveau (bas)", sl.z, 0f..6f, { "%.2f m".format(it) }) { onChange(sl.copy(z = it)) }
    Text("Matériau", fontSize = 12.sp); MatRow(SLAB_MATS, sl.mat) { onChange(sl.copy(mat = it)) }
    Text("Couleur", fontSize = 12.sp); TintRow(sl.tint) { onChange(sl.copy(tint = it)) }
}

@Composable
fun FormeRow(sel: Forme, options: List<Forme>, onPick: (Forme) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { f -> Chip(f.label, sel == f) { onPick(f) } }
    }
}

@Composable
fun PropsPanel(p: Project, tool: Tool, forme: Forme, onForme: (Forme) -> Unit) {
    val sel = p.sel
    if (sel == null && tool !in listOf(Tool.WALL, Tool.SLAB, Tool.COLUMN, Tool.DOOR, Tool.WINDOW)) return
    @Composable fun header(title: String, deletable: Boolean) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 14.sp)
            if (deletable) TextButton(onClick = { p.deleteSel() }) { Text("Supprimer") }
        }
    }
    Column(Modifier.fillMaxWidth().heightIn(max = 230.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
        when {
            sel is Sel.W -> p.walls.firstOrNull { it.id == sel.id }?.let { wl ->
                header("Mur sélectionné", true); WallPanel(wl, { v -> p.setWallLength(wl.id, v) }) { n -> p.updateWall(n) }
            }
            sel is Sel.O -> p.openings.firstOrNull { it.id == sel.id }?.let { header(if (it.type == OType.DOOR) "Porte sélectionnée" else "Fenêtre sélectionnée", true); OpeningPanel(it) { n -> p.updateOpening(n) } }
            sel is Sel.C -> p.columns.firstOrNull { it.id == sel.id }?.let { header("Poteau sélectionné", true); ColumnPanel(it) { n -> p.updateColumn(n) } }
            sel is Sel.S -> p.slabs.firstOrNull { it.id == sel.id }?.let { header("Dalle sélectionnée", true); SlabPanel(it) { n -> p.updateSlab(n) } }
            tool == Tool.WALL -> {
                header("Mur : choisissez la forme puis tracez au doigt", false)
                FormeRow(forme, Forme.values().toList(), onForme)
                WallPanel(p.tplWall) { p.tplWall = it }
            }
            tool == Tool.SLAB -> {
                header("Dalle : choisissez la forme puis tracez", false)
                FormeRow(forme, Forme.values().filter { it != Forme.LINE }, onForme)
                SlabPanel(p.tplSlab) { p.tplSlab = it }
            }
            tool == Tool.COLUMN -> { header("Style des nouveaux poteaux", false); ColumnPanel(p.tplCol) { p.tplCol = it } }
            tool == Tool.DOOR -> { header("Style des nouvelles portes", false); OpeningPanel(p.tplDoor) { p.tplDoor = it } }
            tool == Tool.WINDOW -> { header("Style des nouvelles fenêtres", false); OpeningPanel(p.tplWin) { p.tplWin = it } }
        }
    }
}

@Composable
fun RoofPanel(p: Project) {
    val r = p.roof
    fun upd(n: Roof) { p.roof = n.copy(enabled = true) }
    Column(Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(12.dp)) {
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
fun App() {
    val ctx = LocalContext.current
    val project = remember { Project() }
    var tab by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(Tool.WALL) }
    var formeWall by remember { mutableStateOf(Forme.LINE) }
    var formeSlab by remember { mutableStateOf(Forme.RECT) }
    val forme = if (tool == Tool.SLAB) formeSlab else formeWall
    val onForme: (Forme) -> Unit = { f -> if (tool == Tool.SLAB) { formeSlab = f } else { formeWall = f } }
    var yaw by remember { mutableFloatStateOf(0.6f) }
    var pitch by remember { mutableFloatStateOf(0.5f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var facade by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val orbit: (Offset, Float) -> Unit = { pan, z ->
        yaw += pan.x * 0.01f
        pitch = (pitch + pan.y * 0.01f).coerceIn(0.05f, 1.5f)
        zoom = (zoom * z).coerceIn(0.3f, 5f)
    }
    fun toast(ok: Boolean, dest: String) =
        Toast.makeText(ctx, if (ok) "Enregistré : $dest" else "Échec de l'enregistrement", Toast.LENGTH_LONG).show()

    BackHandler(enabled = tab != 0) { tab = 0 }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(34.dp))
            Spacer(Modifier.width(8.dp))
            Text("Conception de Plan", style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { project.undo() }, modifier = Modifier.weight(1f).height(48.dp), contentPadding = PaddingValues(4.dp), colors = btnColors(true)) { Text("↶ Retour", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            Button(
                onClick = {
                    if (project.sel != null) project.deleteSel()
                    else Toast.makeText(ctx, "Outil Sélection : touchez un mur, poteau, porte ou fenêtre, puis Supprimer", Toast.LENGTH_LONG).show()
                },
                modifier = Modifier.weight(1f).height(48.dp), contentPadding = PaddingValues(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White)
            ) { Text("Supprimer", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            Box(Modifier.weight(1f)) {
                Button(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().height(48.dp), contentPadding = PaddingValues(4.dp), colors = btnColors(true)) { Text("Exporter", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Plan 2D (PNG)") }, onClick = {
                        menu = false; toast(Export.savePng(ctx, Export.planBitmap(project), "plan2d"), "Images/ConstructionVraie")
                    })
                    DropdownMenuItem(text = { Text("Vue 3D (PNG)") }, onClick = {
                        menu = false; toast(Export.savePng(ctx, Export.view3dBitmap(project, yaw, pitch, zoom), "vue3d"), "Images/ConstructionVraie")
                    })
                    DropdownMenuItem(text = { Text("4 façades (PNG)") }, onClick = {
                        menu = false
                        toast(FACADES.all { (n, a) -> Export.savePng(ctx, Export.facadeBitmap(project, n, a), "facade_$n") }, "Images/ConstructionVraie")
                    })
                    DropdownMenuItem(text = { Text("Projet complet (PDF)") }, onClick = {
                        menu = false; toast(Export.savePdf(ctx, project, yaw, pitch, zoom), "Téléchargements/ConstructionVraie")
                    })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("2D", "3D", "Façades", "Toit").forEachIndexed { i, t ->
                Button(
                    onClick = { tab = i; project.sel = null },
                    modifier = Modifier.weight(1f).height(54.dp), contentPadding = PaddingValues(4.dp),
                    colors = btnColors(tab == i)
                ) { Text(t, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> PlanEditor(project, tool, forme)
                1 -> Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Toit", Modifier.weight(1f))
                        Switch(checked = project.roof.enabled, onCheckedChange = { project.roof = project.roof.copy(enabled = it) })
                    }
                    Scene(project, yaw, pitch, zoom, false, Modifier.weight(1f).fillMaxWidth(), orbit)
                }
                2 -> Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FACADES.forEachIndexed { i, _ ->
                            Button(
                                onClick = { facade = i }, modifier = Modifier.weight(1f).height(50.dp), contentPadding = PaddingValues(2.dp),
                                colors = btnColors(facade == i)
                            ) { Text("Façade ${i + 1}", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                    Text("Façade ${facade + 1} : côté ${FACADES[facade].first}", Modifier.padding(horizontal = 12.dp), fontSize = 13.sp)
                    Scene(project, FACADES[facade].second, 0f, 1f, true, Modifier.weight(1f).fillMaxWidth())
                }
                else -> Column(Modifier.fillMaxSize()) {
                    Scene(project, yaw, pitch, zoom, false, Modifier.weight(1f).fillMaxWidth(), orbit)
                    RoofPanel(project)
                }
            }
        }
        if (tab == 0) {
            PropsPanel(project, tool, forme, onForme)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tool.values().forEach { t ->
                    Chip(t.label, tool == t) { tool = t; if (t != Tool.SELECT && t != Tool.MOVE) project.sel = null }
                }
            }
        }
    }
}

@Composable
fun Scene(p: Project, yaw: Float, pitch: Float, zoom: Float, ortho: Boolean, modifier: Modifier, onGesture: (Offset, Float) -> Unit = { _, _ -> }) {
    Canvas(modifier.clipToBounds().pointerInput(Unit) { detectTransformGestures { _, pan, z, _ -> onGesture(pan, z) } }) {
        drawIntoCanvas { Render.view3d(it.nativeCanvas, p, size.width, size.height, yaw, pitch, zoom, ortho) }
    }
}

@Composable
fun PlanEditor(p: Project, tool: Tool, forme: Forme) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(70f) }
    var off by remember { mutableStateOf(Offset(60f, 60f)) }
    var draft by remember { mutableStateOf<List<Wall>>(emptyList()) }
    var draftPts by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var anchor by remember { mutableStateOf(Offset.Zero) }
    var moving by remember { mutableStateOf(false) }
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
            Modifier.fillMaxSize().clipToBounds().onSizeChanged { vs = it }.pointerInput(tool, forme) {
                when (tool) {
                    Tool.PAN -> detectTransformGestures { centroid, pan, z, _ ->
                        val ns = (scale * z).coerceIn(15f, 300f)
                        off = centroid - (centroid - off) * (ns / scale) + pan
                        scale = ns
                    }
                    Tool.WALL, Tool.SLAB -> detectDragGestures(
                        onDragStart = { o ->
                            val w = toW(o); val (x, y) = p.snap(w.x, w.y)
                            anchor = Offset(x, y); draftPts = emptyList(); draft = emptyList()
                        },
                        onDrag = { ch, _ ->
                            ch.consume()
                            val w = toW(ch.position)
                            var (x, y) = p.snap(w.x, w.y)
                            if (forme == Forme.LINE) {
                                if (abs(x - anchor.x) < 0.15f) x = anchor.x
                                if (abs(y - anchor.y) < 0.15f) y = anchor.y
                            }
                            val pts = formePoints(forme, anchor.x, anchor.y, x, y)
                            draftPts = pts
                            draft = if (tool == Tool.WALL) outline(pts, p.tplWall, forme != Forme.LINE)
                                    else outline(pts, p.tplWall.copy(t = 0.06f), true)
                        },
                        onDragEnd = {
                            val pts = draftPts
                            val bw = if (pts.isEmpty()) 0f else pts.maxOf { it.first } - pts.minOf { it.first }
                            val bh = if (pts.isEmpty()) 0f else pts.maxOf { it.second } - pts.minOf { it.second }
                            if (tool == Tool.WALL) {
                                if (forme == Forme.LINE) { if (hypot(bw, bh) > 0.1f) p.addWalls(outline(pts, p.tplWall, false)) }
                                else if (bw >= 0.3f && bh >= 0.3f) p.addWalls(outline(pts, p.tplWall, true))
                            } else if (pts.size >= 3 && bw >= 0.3f && bh >= 0.3f) {
                                p.addSlab(pts)
                            }
                            draft = emptyList(); draftPts = emptyList()
                        },
                        onDragCancel = { draft = emptyList(); draftPts = emptyList() }
                    )
                    Tool.MOVE -> detectDragGestures(
                        onDragStart = { o -> val w = toW(o); moving = p.moveBegin(w.x, w.y) },
                        onDrag = { ch, drag ->
                            ch.consume()
                            if (moving) { val w = toW(ch.position); p.moveTo(w.x, w.y) } else off = off + drag
                        },
                        onDragEnd = { moving = false },
                        onDragCancel = { moving = false }
                    )
                    else -> detectTapGestures { o ->
                        val w = toW(o)
                        when (tool) {
                            Tool.SELECT -> p.sel = p.pick(w.x, w.y)
                            Tool.COLUMN -> p.addColumn(w.x, w.y)
                            Tool.DOOR -> if (!p.addOpening(w.x, w.y, OType.DOOR)) Toast.makeText(ctx, "Touchez un mur", Toast.LENGTH_SHORT).show()
                            Tool.WINDOW -> if (!p.addOpening(w.x, w.y, OType.WINDOW)) Toast.makeText(ctx, "Touchez un mur", Toast.LENGTH_SHORT).show()
                            else -> p.erase(w.x, w.y)
                        }
                    }
                }
            }
        ) {
            drawIntoCanvas { Render.plan(it.nativeCanvas, p, size.width, size.height, scale, off.x, off.y, draft, p.sel) }
        }
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { zoomBy(1.25f) }) { Text("+") }
            OutlinedButton(onClick = { zoomBy(0.8f) }) { Text("−") }
            OutlinedButton(onClick = {
                val (s, ox, oy) = Render.fitPlan(p, vs.width.toFloat(), vs.height.toFloat())
                scale = s.coerceIn(15f, 300f); off = Offset(ox, oy)
            }) { Text("⌖") }
        }
    }
}
