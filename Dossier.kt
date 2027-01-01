package com.archiplan

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ======================================================================================================
// Documentation du plan : surfaces des pièces, nomenclature des portes et fenêtres, quantités,
// calques à l'écran et feuilles du dossier (plan à l'échelle, tableaux, façades) avec cartouche.
// ======================================================================================================

/** Une pièce fermée d'un niveau : nom, surface nette (à l'intérieur des murs) et périmètre. */
class Piece(
    val lv: Int, val nom: String, val nomDonne: Boolean, val texteId: Long,
    val pts: List<Pair<Float, Float>>, val brute: Float, val nette: Float, val perim: Float, val cx: Float, val cy: Float
)

/** Une porte ou une fenêtre posée, avec son repère (P1, P2… pour les portes ; F1, F2… pour les fenêtres). */
class LigneOuv(val rep: String, val lv: Int, val o: Opening, val cx: Float, val cy: Float)

/** Un type de porte ou de fenêtre (mêmes dimensions, même fonctionnement, même matériau) avec les repères qui l'utilisent. */
class TypeOuv(
    val type: OType, val kind: OKind, val shape: OShape, val w: Float, val h: Float, val sill: Float, val mat: Mat, val reps: List<String>
) { val qte: Int get() = reps.size }

/** Une quantité du métré : « Longueur des murs » → « 42.50 m ». */
class Metre(val label: String, val valeur: String)

/** Une feuille du dossier : titre, et dessin de la feuille (canvas, numéro de la feuille, nombre de feuilles). */
class Feuille(val titre: String, val trace: (Canvas, Int, Int) -> Unit)

/** Réglages de l'export du dossier. */
class DossierOpt(
    val papier: Int = 0, val echelle: Int = 0, val cotes: Boolean = false, val surfaces: Boolean = true, val reperes: Boolean = true,
    val tableaux: Boolean = true, val facades: Boolean = false, val date: String = "",
    /** Une feuille par trait de coupe tracé sur le plan. */
    val coupes: Boolean = true,
    /** Une feuille d'élévation (dessin technique) pour chacun des quatre côtés. */
    val elevations: Boolean = false
)

/** Une ligne d'un tableau imprimé. st : 0 ligne, 1 en-tête, 2 total, 3 titre de section, 4 espace. */
class Ligne(val cells: List<String>, val widths: List<Float>, val st: Int = 0, val droite: Set<Int> = emptySet())

// ---------------------------------------------------------------------------------------------- calculs sur le projet
private fun near(x: Float, y: Float, bx: Float, by: Float) = hypot(x - bx, y - by) < 0.03f

private fun signedArea(pts: List<Pair<Float, Float>>): Float {
    var a = 0f
    for (i in pts.indices) { val j = (i + 1) % pts.size; a += pts[i].first * pts[j].second - pts[j].first * pts[i].second }
    return a / 2f
}

private fun inPoly(pts: List<Pair<Float, Float>>, x: Float, y: Float): Boolean {
    var c = false; var j = pts.size - 1
    for (i in pts.indices) {
        val a = pts[i]; val b = pts[j]
        if ((a.second > y) != (b.second > y) && x < (b.first - a.first) * (y - a.second) / (b.second - a.second) + a.first) c = !c
        j = i
    }
    return c
}

private fun centroid(pts: List<Pair<Float, Float>>): Pair<Float, Float> {
    var a = 0f; var cx = 0f; var cy = 0f
    for (i in pts.indices) {
        val j = (i + 1) % pts.size
        val cr = pts[i].first * pts[j].second - pts[j].first * pts[i].second
        a += cr; cx += (pts[i].first + pts[j].first) * cr; cy += (pts[i].second + pts[j].second) * cr
    }
    if (abs(a) < 1e-6f) return pts.map { it.first }.average().toFloat() to pts.map { it.second }.average().toFloat()
    return cx / (3f * a) to cy / (3f * a)
}

/** Point où écrire dans la pièce : le centre, ou, pour une pièce en L ou en U, le milieu de sa plus longue corde horizontale. */
private fun labelPoint(pts: List<Pair<Float, Float>>): Pair<Float, Float> {
    val (cx, cy) = centroid(pts)
    if (inPoly(pts, cx, cy)) return cx to cy
    val y0 = pts.minOf { it.second }; val y1 = pts.maxOf { it.second }
    var best: Triple<Float, Float, Float>? = null           // longueur, milieu x, y
    for (k in 1 until 40) {
        val y = y0 + (y1 - y0) * k / 40f
        val xs = ArrayList<Float>()
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            if ((a.second <= y) != (b.second <= y)) xs.add(a.first + (y - a.second) * (b.first - a.first) / (b.second - a.second))
        }
        xs.sort()
        var q = 0
        while (q + 1 < xs.size) {
            val len = xs[q + 1] - xs[q]
            val bb = best
            if (bb == null || len > bb.first + 0.05f || (abs(len - bb.first) <= 0.05f && abs(y - cy) < abs(bb.third - cy))) best = Triple(len, (xs[q] + xs[q + 1]) / 2f, y)
            q += 2
        }
    }
    return best?.let { it.second to it.third } ?: (cx to cy)
}

/** Surface et périmètre à l'intérieur des murs : chaque côté du polygone (tracé sur l'axe des murs) recule de la moitié de l'épaisseur de son mur. */
private fun interieur(p: Project, lv: Int, pts0: List<Pair<Float, Float>>): Pair<Float, Float>? {
    var pts = pts0
    var n = pts.size
    if (n < 3) return null
    fun demi(a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val w = p.walls.firstOrNull { it.lv == lv && ((near(a.first, a.second, it.ax, it.ay) && near(b.first, b.second, it.bx, it.by)) || (near(a.first, a.second, it.bx, it.by) && near(b.first, b.second, it.ax, it.ay))) }
        return (w?.t ?: 0.2f) / 2f
    }
    var d = FloatArray(n) { i -> demi(pts[i], pts[(i + 1) % n]) }
    if (signedArea(pts) < 0f) {                              // sens horaire : on inverse pour que l'intérieur soit toujours à gauche
        pts = pts.reversed(); n = pts.size
        d = FloatArray(n) { i -> demi(pts[i], pts[(i + 1) % n]) }
    }
    val ux = FloatArray(n); val uy = FloatArray(n)
    for (i in 0 until n) {
        val a = pts[i]; val b = pts[(i + 1) % n]
        val l = hypot(b.first - a.first, b.second - a.second)
        if (l < 1e-4f) return null
        ux[i] = (b.first - a.first) / l; uy[i] = (b.second - a.second) / l
    }
    val qx = FloatArray(n) { i -> pts[i].first - uy[i] * d[i] }
    val qy = FloatArray(n) { i -> pts[i].second + ux[i] * d[i] }
    val res = ArrayList<Pair<Float, Float>>()
    for (k in 0 until n) {
        val i0 = (k - 1 + n) % n
        val px = pts[k].first; val py = pts[k].second
        val cr = ux[i0] * uy[k] - uy[i0] * ux[k]
        var ok = false
        if (abs(cr) >= 0.02f) {
            val s = ((qx[k] - qx[i0]) * uy[k] - (qy[k] - qy[i0]) * ux[k]) / cr
            val ix = qx[i0] + ux[i0] * s; val iy = qy[i0] + uy[i0] * s
            if (hypot(ix - px, iy - py) <= 4f * max(d[i0], d[k]) + 0.05f) { res.add(ix to iy); ok = true }
        }
        if (!ok) {                                           // côtés parallèles (ou bout d'un mur qui s'arrête dans la pièce) : deux points
            res.add((px - uy[i0] * d[i0]) to (py + ux[i0] * d[i0]))
            res.add((px - uy[k] * d[k]) to (py + ux[k] * d[k]))
        }
    }
    val area = abs(signedArea(res))
    var per = 0f
    for (i in res.indices) { val j = (i + 1) % res.size; per += hypot(res[j].first - res[i].first, res[j].second - res[i].second) }
    return area to per
}

/** Les pièces fermées d'un niveau, du haut vers le bas du plan : nom (le texte écrit dans la pièce, sinon « Pièce N »), surface nette, périmètre. */
fun Project.pieces(lv: Int): List<Piece> {
    val raw = rooms(lv).map { pts ->
        val brute = polyArea(pts)
        val net = interieur(this, lv, pts)
        val nette = net?.first?.takeIf { it > 0.01f && it <= brute * 1.001f } ?: brute
        val perim = net?.second?.takeIf { it > 0f } ?: pts.indices.sumOf { i -> val j = (i + 1) % pts.size; hypot(pts[j].first - pts[i].first, pts[j].second - pts[i].second).toDouble() }.toFloat()
        val (lx, ly) = labelPoint(pts)
        val cand = texts.filter { it.lv == lv && it.show != 2 && it.text.isNotBlank() && inPoly(pts, it.x, it.y) }
        val tx = cand.minByOrNull { hypot(it.x - lx, it.y - ly) }
        Piece(lv, tx?.text?.lineSequence()?.firstOrNull()?.trim()?.take(40) ?: "", tx != null, tx?.id ?: 0L, pts, brute, nette, perim, lx, ly)
    }
    val ordre = raw.sortedWith(compareBy({ (it.cy * 2f).roundToInt() }, { it.cx }))
    var k = 0
    return ordre.map { pc -> if (pc.nomDonne) pc else Piece(pc.lv, "Pièce ${++k}", false, 0L, pc.pts, pc.brute, pc.nette, pc.perim, pc.cx, pc.cy) }
}

/** Toutes les portes et fenêtres posées, numérotées par type (P1, P2… et F1, F2…), niveau par niveau, du haut vers le bas du plan. */
fun Project.ouvertures(): List<LigneOuv> {
    class Tmp(val o: Opening, val lv: Int, val cx: Float, val cy: Float)
    val l = ArrayList<Tmp>()
    for (o in openings) {
        val w = walls.firstOrNull { it.id == o.wallId } ?: continue
        l.add(Tmp(o, w.lv, w.ax + (w.bx - w.ax) * o.t, w.ay + (w.by - w.ay) * o.t))
    }
    val ordre = l.sortedWith(compareBy({ it.lv }, { (it.cy * 2f).roundToInt() }, { it.cx }))
    var np = 0; var nf = 0
    return ordre.map { t -> LigneOuv(if (t.o.type == OType.DOOR) "P${++np}" else "F${++nf}", t.lv, t.o, t.cx, t.cy) }
}

/** Repère de chaque ouverture (par identifiant). */
fun Project.reperes(): Map<Long, String> = ouvertures().associate { it.o.id to it.rep }

/** Les types de portes (ou de fenêtres) avec leur quantité, dans l'ordre de leur premier repère. */
fun Project.typesOuv(type: OType): List<TypeOuv> {
    val g = LinkedHashMap<String, MutableList<LigneOuv>>()
    for (lo in ouvertures().filter { it.o.type == type }) {
        val o = lo.o
        val key = "${o.kind}|${o.shape}|${(o.w * 100).roundToInt()}|${(o.h * 100).roundToInt()}|${(o.sill * 100).roundToInt()}|${o.mat}"
        g.getOrPut(key) { ArrayList() }.add(lo)
    }
    return g.values.map { v -> val o = v[0].o; TypeOuv(type, o.kind, o.shape, o.w, o.h, o.sill, o.mat, v.map { it.rep }) }
}

/** Désignation d'une ouverture : « Porte battant », « Fenêtre coulissante »… */
fun designation(type: OType, kind: OKind, shape: OShape): String {
    val nom = if (type == OType.DOOR) "Porte" else "Fenêtre"
    return when {
        shape == OShape.ARCH -> "$nom cintrée"
        shape == OShape.ROUND -> "$nom ronde"
        kind == OKind.BATTANT -> "$nom battante"
        kind == OKind.DOUBLE -> "$nom à 2 battants"
        kind == OKind.COULISSANT -> "$nom coulissante"
        else -> "$nom fixe"
    }
}

/** Dimensions d'une ouverture en centimètres : « 90 × 210 ». */
fun dimOuv(w: Float, h: Float) = "${(w * 100).roundToInt()} × ${(h * 100).roundToInt()} cm"

/** Autres surfaces d'un niveau : dalles, balcons, terrasses, plafonds, gazon (libellé, nombre, surface totale). */
fun Project.autresSurfaces(lv: Int): List<Triple<String, Int, Float>> {
    val g = LinkedHashMap<String, Pair<Int, Float>>()
    for (sl in slabs) {
        if (sl.lv != lv || sl.pts.size < 3) continue
        val lab = if (sl.name == "Dalle") sl.sub.label else sl.name
        val cur = g[lab] ?: (0 to 0f)
        g[lab] = (cur.first + 1) to (cur.second + polyArea(sl.pts))
    }
    return g.map { Triple(it.key, it.value.first, it.value.second) }
}

private fun surfOuv(o: Opening): Float = when (o.shape) {
    OShape.RECT -> o.w * o.h
    OShape.ARCH -> o.w * max(o.h - o.w / 2f, 0f) + (PI.toFloat() * o.w * o.w / 8f)
    OShape.ROUND -> PI.toFloat() * o.w * o.h / 4f
}

/** Quantités d'un niveau : longueur, surface et volume de maçonnerie (ouvertures déduites), poteaux, poutres, garde-corps. */
fun Project.metres(lv: Int): List<Metre> {
    val ws = walls.filter { it.lv == lv }
    val out = ArrayList<Metre>()
    if (ws.isNotEmpty()) {
        var longueur = 0f; var surface = 0f; var volume = 0f
        for (w in ws) {
            val ouv = openings.filter { it.wallId == w.id }.sumOf { surfOuv(it).toDouble() }.toFloat()
            longueur += w.len
            val s = max(w.len * (w.h - w.zb) - ouv, 0f)
            surface += s; volume += s * w.t
        }
        out.add(Metre("Longueur des murs (à l'axe)", "%.2f m".format(longueur)))
        out.add(Metre("Surface de maçonnerie, une face (ouvertures déduites)", "%.2f m²".format(surface)))
        out.add(Metre("Volume de maçonnerie (ouvertures déduites)", "%.2f m³".format(volume)))
    }
    val nPotx = columns.count { it.lv == lv }
    if (nPotx > 0) out.add(Metre("Poteaux", "$nPotx"))
    val poutres = barres.filter { it.lv == lv && it.kind == BarKind.POUTRE }
    if (poutres.isNotEmpty()) out.add(Metre("Poutres (${poutres.size})", "%.2f m".format(poutres.sumOf { it.len.toDouble() }.toFloat())))
    val gardes = barres.filter { it.lv == lv && it.kind == BarKind.GARDE_CORPS }
    if (gardes.isNotEmpty()) out.add(Metre("Garde-corps (${gardes.size})", "%.2f m".format(gardes.sumOf { it.len.toDouble() }.toFloat())))
    val nPortes = openings.count { o -> o.type == OType.DOOR && walls.any { it.id == o.wallId && it.lv == lv } }
    val nFen = openings.count { o -> o.type == OType.WINDOW && walls.any { it.id == o.wallId && it.lv == lv } }
    if (nPortes > 0) out.add(Metre("Portes", "$nPortes"))
    if (nFen > 0) out.add(Metre("Fenêtres", "$nFen"))
    return out
}

/** Total des surfaces des pièces : somme des surfaces telles qu'elles sont écrites (2 décimales), pour que le total se vérifie à la main. */
fun totalPieces(ps: List<Piece>): Float = ps.sumOf { (it.nette * 100f).roundToInt() } / 100f

/** Niveaux qui contiennent quelque chose (au moins le niveau affiché). */
fun Project.niveauxUtiles(): List<Int> {
    val l = (lvMin..lvMax).filter { levelCount(it) > 0 }
    return if (l.isEmpty()) listOf(level) else l
}

// ---------------------------------------------------------------------------------------------- dessin et feuilles
object Dossier {
    private const val PT_PAR_M_1_1 = 2834.646f      // 1 mètre à l'échelle 1:1, en points d'impression (1 pt = 1/72 pouce)
    private val NAVY = 0xFF0D2A6B.toInt()
    private val GRIS = 0xFF5F6B76.toInt()
    private val LIGNE = 0xFFC9D1DA.toInt()

    private fun paint(color: Int, style: Paint.Style = Paint.Style.FILL, sw: Float = 1f) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; this.style = style; strokeWidth = sw }

    private fun txt(color: Int, size: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = size; isFakeBoldText = bold; textAlign = align }

    /** Texte raccourci par « … » s'il dépasse la largeur donnée. */
    private fun tenir(s: String, pt: Paint, w: Float): String {
        if (pt.measureText(s) <= w) return s
        var t = s
        while (t.length > 1 && pt.measureText("$t…") > w) t = t.dropLast(1)
        return "$t…"
    }

    // ---- calques de documentation sur le plan : surfaces des pièces, repères des ouvertures
    fun planLayers(c: Canvas, p: Project, lvl: Int, u: Float, s: Float, surfaces: Boolean, reperes: Boolean, sx: (Float) -> Float, sy: (Float) -> Float) {
        if (surfaces) {
            val halo = txt(0xE6FFFFFF.toInt(), 20f * u, true, Paint.Align.CENTER).apply { style = Paint.Style.STROKE; strokeWidth = max(3.2f * u, 2f); strokeJoin = Paint.Join.ROUND }
            val t1 = txt(0xFF00695C.toInt(), 20f * u, true, Paint.Align.CENTER)
            val nm = txt(GRIS, 16f * u, false, Paint.Align.CENTER)
            val nmHalo = txt(0xE6FFFFFF.toInt(), 16f * u, false, Paint.Align.CENTER).apply { style = Paint.Style.STROKE; strokeWidth = max(3f * u, 2f); strokeJoin = Paint.Join.ROUND }
            for (pc in p.pieces(lvl)) {
                val tx = p.texts.firstOrNull { it.id == pc.texteId }
                val x = sx(tx?.x ?: pc.cx)
                var y = sy(if (tx != null) tx.y + tx.size * 1.05f else pc.cy)
                if (tx == null) {                              // pièce sans nom écrit : « Pièce N » au-dessus de la surface
                    c.drawText(pc.nom, x, y - 22f * u, nmHalo); c.drawText(pc.nom, x, y - 22f * u, nm)
                }
                val l = "%.2f m²".format(pc.nette)
                c.drawText(l, x, y + 7f * u, halo); c.drawText(l, x, y + 7f * u, t1)
            }
        }
        if (reperes) {
            val rp = p.reperes()
            val tp = txt(Color.WHITE, 15f * u, true, Paint.Align.CENTER)
            for (lo in p.ouvertures()) {
                if (lo.lv != lvl) continue
                val wl = p.walls.firstOrNull { it.id == lo.o.wallId } ?: continue
                val l = wl.len.coerceAtLeast(1e-4f)
                val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
                val off = p.wallRegleOff(wl)
                val side = if (off >= 0f) 1f else -1f
                val d = wl.t / 2 + 0.3f
                val x = sx(lo.cx - dy * side * d); val y = sy(lo.cy + dx * side * d)
                val t = rp[lo.o.id] ?: lo.rep
                val w = tp.measureText(t) / 2f + 7f * u; val h = 10.5f * u
                val col = if (lo.o.type == OType.DOOR) 0xFF6D4C41.toInt() else 0xFF1E88E5.toInt()
                c.drawRoundRect(RectF(x - w, y - h, x + w, y + h), h, h, paint(col))
                c.drawText(t, x, y + 5.2f * u, tp)
            }
        }
    }

    // ---- échelle
    /** Largeur et hauteur de la feuille en points : A4 ou A3 en paysage. */
    fun taille(papier: Int): Pair<Int, Int> = if (papier == 1) 1191 to 842 else 842 to 595

    /** Zone libre de la feuille pour le dessin (au-dessus du cartouche). */
    private fun zone(pw: Int, ph: Int): RectF = RectF(20f, 44f, pw - 20f, ph - 18f - 64f - 10f)

    private fun echellesPossibles() = ECHELLES + listOf(1000, 2000)

    /** Échelle (le N de 1:N) la plus grande pour laquelle tout le plan tient sur la feuille. */
    fun echelleAuto(p: Project, papier: Int): Int {
        val (pw, ph) = taille(papier); val z = zone(pw, ph)
        val b = p.bounds(); val pad = 0.6f
        val bw = (b[2] - b[0] + 2 * pad).coerceAtLeast(1f); val bh = (b[3] - b[1] + 2 * pad).coerceAtLeast(1f)
        val sFit = min(z.width() / bw, z.height() / bh)
        return echellesPossibles().firstOrNull { PT_PAR_M_1_1 / it <= sFit } ?: 2000
    }

    /** Le plan tient-il sur la feuille à cette échelle ? */
    fun tient(p: Project, papier: Int, echelle: Int): Boolean {
        val (pw, ph) = taille(papier); val z = zone(pw, ph)
        val b = p.bounds(); val s = PT_PAR_M_1_1 / echelle
        return (b[2] - b[0]) * s <= z.width() && (b[3] - b[1]) * s <= z.height()
    }

    // ---- cartouche
    private fun cartoucheEtCadre(c: Canvas, p: Project, nom: String, o: DossierOpt, pw: Int, ph: Int, titre: String, n: Int, total: Int, echelleTxt: String): RectF {
        c.drawRect(0f, 0f, pw.toFloat(), ph.toFloat(), paint(Color.WHITE))
        val m = 18f
        c.drawRect(m, m, pw - m, ph - m, paint(0xFF263238.toInt(), Paint.Style.STROKE, 1.4f))
        c.drawText(tenir(titre, txt(NAVY, 15f, true), pw - 2 * m - 20f), m + 10f, m + 21f, txt(NAVY, 15f, true))
        val top = ph - m - 64f
        c.drawLine(m, top, pw - m, top, paint(0xFF263238.toInt(), Paint.Style.STROKE, 1.4f))
        val cart = p.cartouche
        // libellé, valeur, seconde ligne (facultative), largeur relative
        class Cell(val label: String, val v1: String, val v2: String, val frac: Float)
        val cells = listOf(
            Cell("PROJET", nom, "", 0.22f),
            Cell("MAÎTRE D'OUVRAGE", cart.client.ifBlank { "—" }, "", 0.16f),
            Cell("LIEU", cart.lieu.ifBlank { "—" }, "", 0.14f),
            Cell("DESSINÉ PAR", cart.auteur.ifBlank { "—" }, o.date, 0.14f),
            Cell("PHASE", cart.phase, "Indice " + cart.indice, 0.17f),
            Cell("ÉCHELLE", echelleTxt, "", 0.08f),
            Cell("FEUILLE", "$n / $total", "", 0.09f)
        )
        val iw = pw - 2 * m
        var x = m
        val lab = txt(GRIS, 6.8f); val big = txt(0xFF1B2A41.toInt(), 10.5f, true); val small = txt(GRIS, 8.5f)
        for ((k, cell) in cells.withIndex()) {
            val w = iw * cell.frac
            if (k > 0) c.drawLine(x, top, x, ph - m, paint(0xFF263238.toInt(), Paint.Style.STROKE, 0.8f))
            c.drawText(cell.label, x + 5f, top + 12f, lab)
            val v = if (k == 0) txt(NAVY, 13f, true) else big
            c.drawText(tenir(cell.v1, v, w - 10f), x + 5f, top + 34f, v)
            if (cell.v2.isNotBlank()) c.drawText(tenir(cell.v2, small, w - 10f), x + 5f, top + 53f, small)
            x += w
        }
        return zone(pw, ph)
    }

    /** Barre d'échelle : 0 – L/2 – L mètres, en bas à gauche de la zone de dessin. */
    private fun barreEchelle(c: Canvas, z: RectF, s: Float) {
        val choix = listOf(0.5f, 1f, 2f, 5f, 10f, 20f, 50f)
        val L = choix.lastOrNull { it * s <= 150f } ?: choix.first()
        val x0 = z.left + 14f; val y0 = z.bottom - 22f; val h = 6f; val w = L * s
        val noir = paint(0xFF263238.toInt()); val trait = paint(0xFF263238.toInt(), Paint.Style.STROKE, 0.9f)
        c.drawRect(x0, y0, x0 + w / 2, y0 + h, noir)
        c.drawRect(x0 + w / 2, y0, x0 + w, y0 + h, paint(Color.WHITE)); c.drawRect(x0, y0, x0 + w, y0 + h, trait)
        val t = txt(0xFF263238.toInt(), 8f, false, Paint.Align.CENTER)
        c.drawText("0", x0, y0 + h + 10f, t)
        c.drawText(fmtL(L / 2), x0 + w / 2, y0 + h + 10f, t)
        c.drawText(fmtL(L) + " m", x0 + w, y0 + h + 10f, t)
    }

    private fun fmtL(v: Float) = if (v == v.roundToInt().toFloat()) "${v.roundToInt()}" else "%.1f".format(v)

    // ---- les feuilles
    /** Dessin du plan d'un niveau à l'échelle donnée, sur la zone libre de la feuille. */
    private fun dessinerPlan(c: Canvas, p: Project, k: Int, z: RectF, echelle: Int, o: DossierOpt, fond: Boolean = false) {
        val oldLv = p.level; val oldGrid = p.gridStep; val oldCotes = p.cotesAuto; val oldCaches = p.calquesCaches; val oldPending = p.reglePending
        p.level = k; p.gridStep = 0f; p.cotesAuto = o.cotes; p.reglePending = null
        var caches = oldCaches
        caches = if (o.surfaces && !fond) caches - Calque.SURFACES else caches + Calque.SURFACES
        caches = if (o.reperes && !fond) caches - Calque.REPERES else caches + Calque.REPERES
        if (fond) caches = caches - Calque.FONDATIONS             // plan des fondations : les semelles sont montrées
        p.calquesCaches = caches
        try {
            val b = p.bounds(); val s = PT_PAR_M_1_1 / echelle
            val ox = (z.width() - (b[2] - b[0]) * s) / 2f - b[0] * s
            val oy = (z.height() - (b[3] - b[1]) * s) / 2f - b[1] * s
            c.save(); c.clipRect(z.left, z.top, z.right, z.bottom); c.translate(z.left, z.top)
            Render.plan(c, p, z.width(), z.height(), s, ox, oy)
            c.restore()
            c.save(); c.clipRect(z.left, z.top, z.right, z.bottom); barreEchelle(c, z, s); c.restore()
        } finally {
            p.level = oldLv; p.gridStep = oldGrid; p.cotesAuto = oldCotes; p.calquesCaches = oldCaches; p.reglePending = oldPending
        }
    }

    // ---- tableaux
    private fun w4(v: List<Float>) = v

    /** Lignes du tableau des surfaces : pièces de chaque niveau, autres surfaces, quantités. */
    fun lignesSurfaces(p: Project, niveaux: List<Int>): List<Ligne> {
        val col = listOf(0.08f, 0.52f, 0.20f, 0.20f)
        val out = ArrayList<Ligne>()
        var totalGeneral = 0f
        for (k in niveaux) {
            val ps = p.pieces(k)
            val autres = p.autresSurfaces(k)
            val mt = p.metres(k)
            if (ps.isEmpty() && autres.isEmpty() && mt.isEmpty()) continue
            if (out.isNotEmpty()) out.add(Ligne(listOf(""), listOf(1f), 4))
            out.add(Ligne(listOf(levelName(k)), listOf(1f), 3))
            if (ps.isNotEmpty()) {
                out.add(Ligne(listOf("N°", "Pièce", "Surface (m²)", "Périmètre (m)"), col, 1, setOf(2, 3)))
                ps.forEachIndexed { i, pc -> out.add(Ligne(listOf("${i + 1}", pc.nom, "%.2f".format(pc.nette), "%.2f".format(pc.perim)), col, 0, setOf(2, 3))) }
                val tot = totalPieces(ps); totalGeneral += tot
                out.add(Ligne(listOf("", "Total des pièces", "%.2f".format(tot), ""), col, 2, setOf(2, 3)))
            } else out.add(Ligne(listOf("", "Aucune pièce fermée par des murs sur ce niveau", "", ""), col, 0))
            if (autres.isNotEmpty()) {
                out.add(Ligne(listOf("", "Autres surfaces", "Surface (m²)", "Nombre"), col, 1, setOf(2, 3)))
                for (a in autres) out.add(Ligne(listOf("", a.first, "%.2f".format(a.third), "${a.second}"), col, 0, setOf(2, 3)))
            }
            if (mt.isNotEmpty()) {
                out.add(Ligne(listOf("", "Quantités", "Valeur", ""), col, 1, setOf(2, 3)))
                for (m in mt) out.add(Ligne(listOf("", m.label, m.valeur, ""), col, 0, setOf(2, 3)))
            }
        }
        if (niveaux.size > 1 && totalGeneral > 0f) {
            out.add(Ligne(listOf(""), listOf(1f), 4))
            out.add(Ligne(listOf("", "Total de tous les niveaux (pièces)", "%.2f".format(totalGeneral), ""), col, 2, setOf(2, 3)))
        }
        if (out.isEmpty()) out.add(Ligne(listOf("Rien à compter : le plan est vide."), listOf(1f), 0))
        return out
    }

    /** Lignes du tableau des fondations et du terrassement (vide s'il n'y a ni semelle ni terrain). */
    fun lignesFondations(p: Project): List<Ligne> {
        val col = listOf(0.64f, 0.20f, 0.16f)
        val out = ArrayList<Ligne>()
        val m = Fond.metre(p)
        if (m.isNotEmpty()) {
            out.add(Ligne(listOf("Fondations – " + levelName(Fond.niveau(p))), listOf(1f), 3))
            out.add(Ligne(listOf("Désignation", "Quantité", "Unité"), col, 1, setOf(1)))
            for (l in m) out.add(Ligne(listOf(l.label, ("%." + l.decimales + "f").format(l.qte), l.unite), col, 0, setOf(1)))
            out.add(Ligne(listOf("Semelles : hauteur ${(p.fond.h * 100).roundToInt()} cm, dessous à %.2f m sous le plancher fini (réglage courant)".format(p.fond.d)), listOf(1f), 0))
        }
        if (p.terrain.on) {
            if (out.isNotEmpty()) out.add(Ligne(listOf(""), listOf(1f), 4))
            out.add(Ligne(listOf("Terrain et terrassement"), listOf(1f), 3))
            out.add(Ligne(listOf("Désignation", "Quantité", "Unité"), col, 1, setOf(1)))
            val (lo, hi) = p.terrain.minMax(p.terrain.fini(p.emprise()))
            out.add(Ligne(listOf("Cote la plus basse du terrain fini", "%+.2f".format(lo), "m"), col, 0, setOf(1)))
            out.add(Ligne(listOf("Cote la plus haute du terrain fini", "%+.2f".format(hi), "m"), col, 0, setOf(1)))
            if (p.terrain.platform) {
                val (deb, rem) = p.terrainVolumes()
                out.add(Ligne(listOf("Plateforme sous le bâtiment (0,00 = plancher du rez-de-chaussée)", "%+.2f".format(p.terrain.platZ), "m"), col, 0, setOf(1)))
                out.add(Ligne(listOf("Déblai (terre à enlever)", "%.1f".format(deb), "m³"), col, 0, setOf(1)))
                out.add(Ligne(listOf("Remblai (terre à apporter)", "%.1f".format(rem), "m³"), col, 0, setOf(1)))
                out.add(Ligne(listOf("La fouille des semelles est comptée à part du terrassement de la plateforme."), listOf(1f), 0))
            }
        }
        return out
    }

    /** Lignes de la nomenclature : types de portes, types de fenêtres, puis la liste de chaque ouverture posée. */
    fun lignesOuvertures(p: Project): List<Ligne> {
        val out = ArrayList<Ligne>()
        val ct = listOf(0.28f, 0.17f, 0.09f, 0.14f, 0.07f, 0.25f)
        for ((titre, type) in listOf("Nomenclature des portes" to OType.DOOR, "Nomenclature des fenêtres" to OType.WINDOW)) {
            val ts = p.typesOuv(type)
            if (out.isNotEmpty()) out.add(Ligne(listOf(""), listOf(1f), 4))
            out.add(Ligne(listOf(titre), listOf(1f), 3))
            if (ts.isEmpty()) { out.add(Ligne(listOf(if (type == OType.DOOR) "Aucune porte posée" else "Aucune fenêtre posée"), listOf(1f), 0)); continue }
            out.add(Ligne(listOf("Type", "Dimensions", "Allège", "Matériau", "Qté", "Repères"), ct, 1, setOf(2, 4)))
            for (t in ts) out.add(Ligne(listOf(designation(t.type, t.kind, t.shape), dimOuv(t.w, t.h), if (type == OType.DOOR) "—" else "${(t.sill * 100).roundToInt()} cm", t.mat.label, "${t.qte}", t.reps.joinToString(", ")), ct, 0, setOf(2, 4)))
            out.add(Ligne(listOf("Total", "", "", "", "${ts.sumOf { it.qte }}", ""), ct, 2, setOf(2, 4)))
        }
        val lo = p.ouvertures()
        if (lo.isNotEmpty()) {
            val cl = listOf(0.09f, 0.21f, 0.27f, 0.17f, 0.10f, 0.16f)
            out.add(Ligne(listOf(""), listOf(1f), 4))
            out.add(Ligne(listOf("Liste des ouvertures posées"), listOf(1f), 3))
            out.add(Ligne(listOf("Repère", "Niveau", "Désignation", "Dimensions", "Allège", "Matériau"), cl, 1, setOf(4)))
            for (l in lo) {
                val o = l.o
                out.add(Ligne(listOf(l.rep, levelName(l.lv), designation(o.type, o.kind, o.shape), dimOuv(o.w, o.h), if (o.type == OType.DOOR) "—" else "${(o.sill * 100).roundToInt()} cm", o.mat.label), cl, 0, setOf(4)))
            }
        }
        return out
    }

    private const val HAUTEUR_LIGNE = 19f

    /** Découpe des lignes en pages ; l'en-tête de tableau est répété quand un tableau continue sur la page suivante. */
    fun paginer(lignes: List<Ligne>, hauteurLibre: Float): List<List<Ligne>> {
        val pages = ArrayList<List<Ligne>>()
        var cur = ArrayList<Ligne>(); var h = 0f
        var entete: Ligne? = null
        for (l in lignes) {
            val lh = if (l.st == 4) HAUTEUR_LIGNE / 2 else HAUTEUR_LIGNE
            // un titre de section ne reste pas seul en bas de page
            val reserve = if (l.st == 3) 3 * HAUTEUR_LIGNE else 0f
            if (h + lh + reserve > hauteurLibre && cur.isNotEmpty()) {
                pages.add(cur); cur = ArrayList(); h = 0f
                if (l.st == 0 || l.st == 2) entete?.let { cur.add(it); h += HAUTEUR_LIGNE }
            }
            if (l.st == 4 && cur.isEmpty()) continue
            if (l.st == 1) entete = l else if (l.st == 3) entete = null
            cur.add(l); h += lh
        }
        if (cur.isNotEmpty()) pages.add(cur)
        return pages
    }

    private fun dessinerLignes(c: Canvas, lignes: List<Ligne>, x: Float, y0: Float, w: Float) {
        var y = y0
        val corps = txt(0xFF1B2A41.toInt(), 9.5f); val gras = txt(0xFF1B2A41.toInt(), 9.5f, true)
        val sect = txt(NAVY, 13f, true)
        val fine = paint(LIGNE, Paint.Style.STROKE, 0.6f)
        for (l in lignes) {
            if (l.st == 4) { y += HAUTEUR_LIGNE / 2; continue }
            if (l.st == 3) {
                c.drawText(tenir(l.cells[0], sect, w), x, y + 13f, sect)
                c.drawLine(x, y + HAUTEUR_LIGNE - 3f, x + w, y + HAUTEUR_LIGNE - 3f, paint(NAVY, Paint.Style.STROKE, 1.1f))
                y += HAUTEUR_LIGNE; continue
            }
            if (l.st == 1) c.drawRect(x, y, x + w, y + HAUTEUR_LIGNE, paint(0xFFE3E9F2.toInt()))
            if (l.st == 2) { c.drawRect(x, y, x + w, y + HAUTEUR_LIGNE, paint(0xFFF3F6FA.toInt())); c.drawLine(x, y, x + w, y, paint(0xFF263238.toInt(), Paint.Style.STROKE, 0.9f)) }
            var cx = x
            for ((i, cell) in l.cells.withIndex()) {
                val cw = w * l.widths[i]
                val pt = if (l.st == 1 || l.st == 2) gras else corps
                val t = tenir(cell, pt, cw - 8f)
                if (i in l.droite) c.drawText(t, cx + cw - 5f, y + 13f, pt.also { it.textAlign = Paint.Align.RIGHT })
                else c.drawText(t, cx + 5f, y + 13f, pt.also { it.textAlign = Paint.Align.LEFT })
                cx += cw
            }
            c.drawLine(x, y + HAUTEUR_LIGNE, x + w, y + HAUTEUR_LIGNE, fine)
            y += HAUTEUR_LIGNE
        }
    }

    /** Toutes les feuilles du dossier, dans l'ordre : un plan par niveau, les tableaux, puis (si demandé) les quatre façades. */
    fun feuilles(p: Project, nom: String, o: DossierOpt): List<Feuille> {
        val (pw, ph) = taille(o.papier)
        val z = zone(pw, ph)
        val lvs = p.niveauxUtiles()
        val echelle = if (o.echelle in ECHELLES) o.echelle else echelleAuto(p, o.papier)
        val liste = ArrayList<Feuille>()
        for (k in lvs) {
            val titre = "Plan – " + levelName(k)
            liste.add(Feuille(titre) { c, n, total ->
                cartoucheEtCadre(c, p, nom, o, pw, ph, titre, n, total, "1:$echelle")
                dessinerPlan(c, p, k, z, echelle, o)
            })
        }
        // plan des fondations : le plan du plus bas niveau, avec les semelles
        if (p.slabs.any { it.sub == SlabSub.FONDATION && it.pts.size >= 3 }) {
            val k = Fond.niveau(p)
            val titre = "Plan des fondations"
            liste.add(Feuille(titre) { c, n, total ->
                cartoucheEtCadre(c, p, nom, o, pw, ph, titre, n, total, "1:$echelle")
                dessinerPlan(c, p, k, z, echelle, o, true)
            })
        }
        if (o.tableaux) {
            val libre = z.height() - 14f
            val pagesS = paginer(lignesSurfaces(p, lvs), libre)
            pagesS.forEachIndexed { i, pg ->
                val titre = "Tableau des surfaces" + (if (pagesS.size > 1) " (${i + 1}/${pagesS.size})" else "")
                liste.add(Feuille(titre) { c, n, total ->
                    cartoucheEtCadre(c, p, nom, o, pw, ph, titre, n, total, "—")
                    dessinerLignes(c, pg, z.left + 6f, z.top + 6f, z.width() - 12f)
                })
            }
            val pagesO = paginer(lignesOuvertures(p), libre)
            pagesO.forEachIndexed { i, pg ->
                val titre = "Nomenclature des portes et fenêtres" + (if (pagesO.size > 1) " (${i + 1}/${pagesO.size})" else "")
                liste.add(Feuille(titre) { c, n, total ->
                    cartoucheEtCadre(c, p, nom, o, pw, ph, titre, n, total, "—")
                    dessinerLignes(c, pg, z.left + 6f, z.top + 6f, z.width() - 12f)
                })
            }
            val lf = lignesFondations(p)
            if (lf.isNotEmpty()) {
                val pagesF = paginer(lf, libre)
                pagesF.forEachIndexed { i, pg ->
                    val titre = "Fondations et terrassement" + (if (pagesF.size > 1) " (${i + 1}/${pagesF.size})" else "")
                    liste.add(Feuille(titre) { c, n, total ->
                        cartoucheEtCadre(c, p, nom, o, pw, ph, titre, n, total, "—")
                        dessinerLignes(c, pg, z.left + 6f, z.top + 6f, z.width() - 12f)
                    })
                }
            }
        }
        if (o.facades) {
            for ((fn, a) in FACADES) {
                val titre = "Façade $fn"
                liste.add(Feuille(titre) { c, n, total ->
                    cartoucheEtCadre(c, p, nom, o, pw, ph, titre, n, total, "—")
                    c.save(); c.clipRect(z.left, z.top, z.right, z.bottom); c.translate(z.left, z.top)
                    Lumiere.enJournee { Render.view3d(c, p, z.width(), z.height(), a, 0f, 1f, true) }
                    c.restore()
                })
            }
        }
        // coupes et élévations : dessin technique (hachures, niveaux, cotes), à l'échelle du plan quand il y tient
        if (o.elevations && p.walls.isNotEmpty()) for (i in 0..3) liste.add(feuilleTechnique(p, nom, o, pw, ph, z, Coupes.docElevation(p, i)))
        if (o.coupes) for (k in p.coupes.toList()) liste.add(feuilleTechnique(p, nom, o, pw, ph, z, Coupes.doc(p, k)))
        return liste
    }

    /** Une feuille de coupe ou d'élévation : à l'échelle demandée si le dessin y tient, sinon à la plus grande échelle qui convient. */
    private fun feuilleTechnique(p: Project, nom: String, o: DossierOpt, pw: Int, ph: Int, z: RectF, d: Doc): Feuille {
        val (ech, ppm) = CoupesDessin.ajuste(d, z.width(), z.height(), 1f, if (o.echelle in ECHELLES) o.echelle else 0)
        return Feuille(d.titre) { c, n, total ->
            cartoucheEtCadre(c, p, nom, o, pw, ph, d.titre, n, total, "1:$ech")
            c.save(); c.clipRect(z.left, z.top, z.right, z.bottom); c.translate(z.left, z.top)
            CoupesDessin.tracer(c, d, z.width(), z.height(), ppm, "1:$ech", Opt(true, true, o.reperes, false), null, 1f)
            c.restore()
        }
    }

    /** Échelle réellement utilisée pour ces réglages (pour l'afficher avant l'export). */
    fun echelleUtilisee(p: Project, papier: Int, echelle: Int): Int = if (echelle in ECHELLES) echelle else echelleAuto(p, papier)
}
