package com.archiplan

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun plur(n: Int, one: String, many: String) = if (n > 1) "$n $many" else "$n $one"

/** Mur le plus proche d'un point de l'image (ou -1 si le point est loin de tout mur). */
private fun nearestScanWall(sc: PlanScan, x: Float, y: Float): Int {
    var best = -1; var bd = Float.MAX_VALUE
    for ((i, w) in sc.walls.withIndex()) {
        val d = if (w.horizontal) {
            val dx = if (x < w.a) w.a - x else if (x > w.b) x - w.b else 0f
            hypot(dx, abs(y - w.c))
        } else {
            val dy = if (y < w.a) w.a - y else if (y > w.b) y - w.b else 0f
            hypot(abs(x - w.c), dy)
        }
        if (d < bd) { bd = d; best = i }
    }
    return if (bd <= max(30f, sc.thick * 3f)) best else -1
}

/** Image affichée dans une zone : échelle et décalage pour la centrer. */
private fun fitInto(boxW: Float, boxH: Float, bw: Float, bh: Float): FloatArray {
    val s = min(boxW / bw, boxH / bh)
    return floatArrayOf(s, (boxW - bw * s) / 2f, (boxH - bh * s) / 2f)
}

/**
 * Onglet « Image » : on ajoute des images (plan dessiné, capture d'écran) au projet ;
 * l'application repère murs, portes, fenêtres, poteaux et meubles, puis construit le plan à l'échelle donnée.
 */
@Composable
fun ImageTab(project: Project, projName: String, onBuilt: () -> Unit) {
    val ctx = LocalContext.current
    var files by remember { mutableStateOf(Store.images(ctx, projName)) }
    var current by remember { mutableStateOf(files.lastOrNull()) }
    val orig = remember(current) { current?.let { Store.loadImage(ctx, projName, it) } }
    var scanned by remember(current) { mutableStateOf<Pair<Bitmap, PlanScan>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember(current) { mutableStateOf(false) }
    var mode by remember { mutableIntStateOf(0) }
    var widthTxt by remember(current) { mutableStateOf("") }
    var wallIdx by remember(current) { mutableIntStateOf(-1) }
    var wallTxt by remember(current) { mutableStateOf("") }
    var withItems by remember(current) { mutableStateOf(true) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var tilt by remember(current) { mutableFloatStateOf(0f) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val f = Store.addImage(ctx, projName, uri)
            if (f == null) {
                Toast.makeText(ctx, "Cette image n'a pas pu être ajoutée", Toast.LENGTH_LONG).show()
            } else {
                files = Store.images(ctx, projName); current = f
            }
        }
    }

    fun runScan() {
        val src = orig ?: return
        busy = true; failed = false
        Thread {
            var out: Pair<Bitmap, PlanScan>? = null
            var angle = 0f
            try {
                val longest = max(src.width, src.height).toFloat()
                val k = min(1200f / longest, 2.5f)
                val w = max(1, (src.width * k).roundToInt()); val h = max(1, (src.height * k).roundToInt())
                var sb = Bitmap.createScaledBitmap(src, w, h, true)
                var pw = w; var ph = h
                var px = IntArray(w * h)
                sb.getPixels(px, 0, w, 0, 0, w, h)
                // capture d'écran avec des barres, grandes marges : on ne garde que la zone du plan, reprise sur l'image d'origine pour rester nette
                val box = PlanVision.contentBox(px, pw, ph)
                if (box != null) {
                    val sx = src.width / w.toFloat(); val sy = src.height / h.toFloat()
                    val cx0 = (box[0] * sx).toInt().coerceIn(0, src.width - 2)
                    val cy0 = (box[1] * sy).toInt().coerceIn(0, src.height - 2)
                    val cx1 = ((box[2] + 1) * sx).toInt().coerceIn(cx0 + 1, src.width)
                    val cy1 = ((box[3] + 1) * sy).toInt().coerceIn(cy0 + 1, src.height)
                    val cw = cx1 - cx0; val ch = cy1 - cy0
                    val sub = Bitmap.createBitmap(src, cx0, cy0, cw, ch)
                    val k2 = min(1200f / max(cw, ch).toFloat(), 2.5f)
                    pw = max(1, (cw * k2).roundToInt()); ph = max(1, (ch * k2).roundToInt())
                    sb = Bitmap.createScaledBitmap(sub, pw, ph, true)
                    px = IntArray(pw * ph)
                    sb.getPixels(px, 0, pw, 0, 0, pw, ph)
                }
                // un plan photographié un peu de travers est d'abord remis d'aplomb
                val st = PlanVision.straighten(px, pw, ph)
                if (st != null) {
                    px = st.px; pw = st.w; ph = st.h
                    sb = Bitmap.createBitmap(px, pw, ph, Bitmap.Config.ARGB_8888)
                    angle = st.angle
                }
                val sc = PlanVision.analyse(px, pw, ph)
                if (sc != null) out = sb to sc
            } catch (e: Throwable) { }
            Handler(Looper.getMainLooper()).post {
                busy = false
                val r = out
                scanned = r
                tilt = angle
                failed = r == null
                if (r != null) {
                    val sc = r.second
                    val sz = PlanBuilder.sizePx(sc)
                    widthTxt = "%.1f".format(sz[0] * PlanBuilder.defaultScale(sc))
                    wallIdx = -1; wallTxt = ""
                    mode = 0
                    withItems = sc.items.isNotEmpty()
                }
            }
        }.start()
    }

    /** Échelle à utiliser : jamais bloquante. Sans mesure exploitable, la mesure automatique prend le relais. */
    fun currentScale(sc: PlanScan): Float {
        if (mode == 1) {
            val v = widthTxt.replace(',', '.').toFloatOrNull()
            if (v != null && v >= 1f && v <= 80f) return PlanBuilder.scaleForWidth(sc, v)
        } else if (mode == 2) {
            val v = wallTxt.replace(',', '.').toFloatOrNull()
            if (wallIdx >= 0 && v != null && v >= 0.5f && v <= 80f) return PlanBuilder.scaleForWall(sc, wallIdx, v)
        }
        return PlanBuilder.defaultScale(sc)
    }

    /** Vrai quand la mesure vient de l'application et non de la personne. */
    fun isAutoScale(): Boolean {
        if (mode == 1) { val v = widthTxt.replace(',', '.').toFloatOrNull(); return !(v != null && v >= 1f && v <= 80f) }
        if (mode == 2) { val v = wallTxt.replace(',', '.').toFloatOrNull(); return !(wallIdx >= 0 && v != null && v >= 0.5f && v <= 80f) }
        return true
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Ajoutez une image de votre plan (dessin à la main, photo ou capture d'écran). L'application repère les murs, les portes, les fenêtres, les poteaux et les meubles, puis dessine la maison pour vous. Si les mesures ne se lisent pas, elle choisit elle-même une mesure par défaut : vous pourrez la modifier ensuite.",
            fontSize = 13.sp, color = Color(0xFF455A64)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolBtn(Ico.IMAGE, "Ajouter", false, Modifier.width(84.dp)) { picker.launch("image/*") }
            if (orig != null) {
                ToolBtn(Ico.SCAN, "Reconnaître", scanned == null, Modifier.width(96.dp)) { if (!busy) runScan() }
                ToolBtn(Ico.TRASH, "Retirer", false, Modifier.width(84.dp), Color(0xFFD32F2F)) {
                    val cur = current
                    if (cur != null) {
                        Store.deleteImage(ctx, projName, cur)
                        files = Store.images(ctx, projName); current = files.lastOrNull()
                    }
                }
            }
        }
        if (files.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                files.forEach { f ->
                    val th = remember(f) { Store.thumbImage(ctx, projName, f) }
                    val on = f == current
                    Column(
                        Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                            .border(if (on) 3.dp else 1.dp, if (on) Color(0xFF0D2A6B) else Color.LightGray, RoundedCornerShape(10.dp))
                            .clickable { current = f }
                    ) {
                        if (th != null) Image(th.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        val shown: Bitmap? = scanned?.first ?: orig
        if (shown != null) {
            val sc = scanned?.second
            Canvas(
                Modifier.fillMaxWidth().height(300.dp).clipToBounds().background(Color(0xFFF1F3F6))
                    .onSizeChanged { box = it }
                    .pointerInput(sc, mode) {
                        detectTapGestures { o ->
                            if (sc != null && mode == 2 && box.width > 0) {
                                val ft = fitInto(box.width.toFloat(), box.height.toFloat(), shown.width.toFloat(), shown.height.toFloat())
                                val i = nearestScanWall(sc, (o.x - ft[1]) / ft[0], (o.y - ft[2]) / ft[0])
                                if (i >= 0) {
                                    wallIdx = i
                                    wallTxt = "%.2f".format(PlanBuilder.wallLengthPx(sc, i) * PlanBuilder.defaultScale(sc))
                                }
                            }
                        }
                    }
            ) {
                drawIntoCanvas { cv ->
                    val c = cv.nativeCanvas
                    val ft = fitInto(size.width, size.height, shown.width.toFloat(), shown.height.toFloat())
                    val s = ft[0]; val ox = ft[1]; val oy = ft[2]
                    c.drawBitmap(shown, null, RectF(ox, oy, ox + shown.width * s, oy + shown.height * s), null)
                    if (sc != null) {
                        val p = Paint(Paint.ANTI_ALIAS_FLAG)
                        p.style = Paint.Style.FILL; p.color = android.graphics.Color.argb(120, 30, 90, 220)
                        for ((i, w) in sc.walls.withIndex()) {
                            val r = if (w.horizontal) RectF(ox + w.a * s, oy + (w.c - w.t / 2) * s, ox + w.b * s, oy + (w.c + w.t / 2) * s)
                                    else RectF(ox + (w.c - w.t / 2) * s, oy + w.a * s, ox + (w.c + w.t / 2) * s, oy + w.b * s)
                            p.color = if (i == wallIdx) android.graphics.Color.argb(190, 255, 143, 0) else android.graphics.Color.argb(120, 30, 90, 220)
                            c.drawRect(r, p)
                        }
                        for (o in sc.openings) {
                            val w = sc.walls[o.wall]
                            p.color = if (o.window) android.graphics.Color.argb(220, 0, 200, 230) else android.graphics.Color.argb(220, 255, 140, 0)
                            val r = if (w.horizontal) RectF(ox + o.from * s, oy + (w.c - w.t / 2 - 3) * s, ox + o.to * s, oy + (w.c + w.t / 2 + 3) * s)
                                    else RectF(ox + (w.c - w.t / 2 - 3) * s, oy + o.from * s, ox + (w.c + w.t / 2 + 3) * s, oy + o.to * s)
                            c.drawRect(r, p)
                        }
                        p.style = Paint.Style.STROKE; p.strokeWidth = 3f
                        p.color = android.graphics.Color.argb(230, 220, 0, 0)
                        for (b in sc.columns) {
                            val r = RectF(ox + b.x0 * s, oy + b.y0 * s, ox + b.x1 * s, oy + b.y1 * s)
                            if (b.round) c.drawOval(r, p) else c.drawRect(r, p)
                        }
                        p.color = android.graphics.Color.argb(230, 0, 150, 60); p.strokeWidth = 2f
                        for (b in sc.items) c.drawRect(RectF(ox + b.x0 * s, oy + b.y0 * s, ox + b.x1 * s, oy + b.y1 * s), p)
                    }
                }
            }
        }
        if (files.isEmpty()) {
            Text("Aucune image dans ce projet pour le moment. Touchez « Ajouter » pour choisir une image de votre téléphone.", fontSize = 14.sp)
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(26.dp))
                Text("Analyse du plan en cours…", fontSize = 14.sp)
            }
        }
        if (failed) {
            Text("Aucun plan n'a été reconnu. Essayez avec une image plus nette, où les murs sont bien visibles.", fontSize = 14.sp, color = Color(0xFFD32F2F))
        }
        val res = scanned
        if (res != null) {
            val sc = res.second
            val nWin = sc.openings.count { it.window }
            val nDoor = sc.openings.size - nWin
            Text(
                "Plan reconnu : " + plur(sc.walls.size, "mur", "murs") + ", " + plur(nDoor, "porte", "portes") + ", " +
                    plur(nWin, "fenêtre", "fenêtres") + ", " + plur(sc.columns.size, "poteau", "poteaux") + ", " + plur(sc.items.size, "meuble", "meubles") + ".",
                fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
            if (abs(tilt) >= 0.3f) {
                Text("L'image était un peu penchée : elle a été remise d'aplomb avant la reconnaissance.", fontSize = 12.sp, color = Color(0xFF2E7D32))
            }
            Text(
                "Bleu : murs  ·  Orange : portes  ·  Turquoise : fenêtres  ·  Rouge : poteaux  ·  Vert : meubles",
                fontSize = 11.sp, color = Color(0xFF455A64)
            )
            Text("Mesure du plan", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Automatique", mode == 0) { mode = 0 }
                Chip("Largeur", mode == 1) { mode = 1 }
                Chip("Un mur", mode == 2) { mode = 2 }
            }
            if (mode == 1) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Largeur de la maison", fontSize = 13.sp)
                    NumBox(widthTxt) { widthTxt = it }
                    Text("m", fontSize = 13.sp)
                }
            } else if (mode == 2) {
                if (wallIdx < 0) {
                    Text("Touchez un mur sur l'image, puis indiquez sa longueur réelle.", fontSize = 13.sp, color = Color(0xFFE65100))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Longueur du mur choisi", fontSize = 13.sp)
                        NumBox(wallTxt) { wallTxt = it }
                        Text("m", fontSize = 13.sp)
                    }
                }
            }
            val scale = currentScale(sc)
            val szp = PlanBuilder.sizePx(sc)
            val auto = isAutoScale()
            Text(
                (if (auto) "Mesure choisie automatiquement : la maison fera environ %.1f m sur %.1f m. Vous pourrez modifier les mesures après la construction."
                 else "La maison fera environ %.1f m sur %.1f m.").format(szp[0] * scale, szp[1] * scale),
                fontSize = 13.sp, color = if (auto) Color(0xFF1565C0) else Color(0xFF2E7D32)
            )
            if (sc.items.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Placer aussi les meubles", Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = withItems, onCheckedChange = { withItems = it })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolBtn(Ico.CHECK, "Construire le plan", true, Modifier.width(130.dp), Color(0xFF2E7D32)) {
                    val k = currentScale(sc)
                    val base = project.freeOrigin()
                    val built = PlanBuilder.build(sc, k, base.first, base.second, withItems && sc.items.isNotEmpty())
                    val msg = project.addBuilt(built)
                    Store.save(ctx, projName, project)
                    Toast.makeText(ctx, if (isAutoScale()) msg + ". Touchez un mur pour modifier ses mesures." else msg, Toast.LENGTH_LONG).show()
                    onBuilt()
                }
                ToolBtn(Ico.CLOSE, "Recommencer", false, Modifier.width(100.dp)) { scanned = null; failed = false; wallIdx = -1 }
            }
            Text("Le plan construit s'ajoute au projet. Le bouton « Retour » l'annule en une seule fois.", fontSize = 12.sp, color = Color(0xFF455A64))
        }
        Spacer(Modifier.height(24.dp))
    }
}
