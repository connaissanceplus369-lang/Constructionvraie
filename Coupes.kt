package com.archiplan

import kotlin.math.*

// ======================================================================================================
// Coupes et élévations : le calcul (sans dessin). À partir du plan et des hauteurs de la maison, on obtient
// les surfaces coupées (murs, planchers, toit, escaliers, semelles, terre…) et les éléments vus derrière,
// en coordonnées (u, z) : u = position le long du trait de coupe, z = hauteur. Le dessin est dans CoupesDessin.kt.
// ======================================================================================================

/**
 * Trait de coupe tracé sur le plan (« A–A »). Le regard se porte sur un côté du trait :
 * sens = −1 → à gauche quand on va de (x1, y1) vers (x2, y2) ; sens = +1 → à droite.
 */
data class Coupe(val id: Long, val nom: String, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val sens: Int = -1) {
    val len: Float get() = hypot(x2 - x1, y2 - y1)
}

/** Fenêtre « Nom de la coupe » ouverte. */
class CoupeDlg(val id: Long, val initial: String)

/** Un point 2D (u, z) du dessin d'une coupe ou d'une élévation. */
typealias Pt = Pair<Float, Float>

/**
 * Plan de projection : origine (ox, oy) = début du trait, direction (dx, dy), côté regardé, longueur.
 * coupe = vrai : le plan coupe le bâtiment (on voit les surfaces coupées) ; faux : élévation, le plan est à l'extérieur.
 */
class Vue(val ox: Float, val oy: Float, val dx: Float, val dy: Float, val sens: Int, val len: Float, val coupe: Boolean) {
    /** Direction du regard. */
    val vx = -dy * sens
    val vy = dx * sens
    /** Direction « vers la droite » du dessin (pour quelqu'un qui regarde dans le sens du regard). */
    val ux = -vy
    val uy = vx
    private val u0 = if (sens == 1) len else 0f
    /** Position horizontale d'un point du plan dans le dessin (0 à len). */
    fun u(x: Float, y: Float) = (x - ox) * ux + (y - oy) * uy + u0
    /** Profondeur : distance devant le plan, dans le sens du regard (négatif = derrière le plan). */
    fun prof(x: Float, y: Float) = (x - ox) * vx + (y - oy) * vy
    /** Position horizontale du point du trait à l'abscisse s (0 à len). */
    fun us(s: Float) = u0 - sens * s
    fun px(s: Float) = ox + dx * s
    fun py(s: Float) = oy + dy * s
}

const val H_AUCUN = 0
const val H_MACON = 1
const val H_BETON = 2
const val H_TOIT = 3
const val H_TERRE = 4

/** Polygone du dessin : points (u, z), couleur de remplissage, genre de hachure. */
class Poly(val pts: List<Pt>, val fill: Int, val hach: Int, val trait: Int = Coupes.TRAIT)

/** Porte ou fenêtre dessinée : position (u, z), l'ouverture d'origine et son repère. */
class OuvIt(val u0: Float, val u1: Float, val z0: Float, val z1: Float, val o: Opening, val rep: String)

/** Élément vu derrière le plan (poly ou ouverture) ; profondeur = distance au plan, les plus loin sont dessinés d'abord. */
class Item(val depth: Float, val poly: Poly?, val ouv: OuvIt?)

/** Nom d'une pièce traversée par la coupe : de u0 à u1, posée sur le plancher de cote z. */
class PieceU(val nom: String, val u0: Float, val u1: Float, val z: Float)

/** Tout ce qu'il faut pour dessiner une coupe ou une élévation. */
class Doc(
    val titre: String, val regard: String, val v: Vue,
    val sol: List<Pt>, val vides: List<Poly>, val fond: List<Item>, val coupe: List<Poly>, val ouvCoupe: List<OuvIt>,
    val niveaux: List<Pair<String, Float>>, val chaineZ: List<Float>, val chaineU: List<Float>, val pieces: List<PieceU>,
    val zmin: Float, val zmax: Float
)

object Coupes {
    const val TRAIT = 0xFF263238.toInt()
    private const val BETON_CLAIR = 0xFFE4E4E0.toInt()
    private const val TERRE = 0xFFEADFCB.toInt()
    /** Épaisseur de la plaque de plancher (m) sous chaque pièce : celle de la vue 3D. */
    const val PLANCHER = 0.18f

    // ---------------------------------------------------------------------------------------------- les plans de projection
    fun vueCoupe(k: Coupe): Vue {
        val l = k.len.coerceAtLeast(0.01f)
        return Vue(k.x1, k.y1, (k.x2 - k.x1) / l, (k.y2 - k.y1) / l, if (k.sens >= 0) 1 else -1, l, true)
    }

    /**
     * Rectangle (x0, y0, x1, y1) qui entoure le bâtiment : murs, poteaux, dalles, balcons, escaliers, poutres et débord du toit.
     * Les traits de coupe, les axes, les dessins et les semelles enterrées n'en font pas partie.
     */
    fun batiment(p: Project): FloatArray {
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        for (w in p.walls) { xs.add(w.ax); xs.add(w.bx); ys.add(w.ay); ys.add(w.by) }
        for (c in p.columns) { xs.add(c.x); ys.add(c.y) }
        for (sl in p.slabs) if (sl.sub != SlabSub.FONDATION && !(sl.sub == SlabSub.DALLE && sl.name != "Dalle")) for (q in sl.pts) { xs.add(q.first); ys.add(q.second) }
        for (b in p.barres) { xs.add(b.ax); xs.add(b.bx); ys.add(b.ay); ys.add(b.by) }
        for (st in p.stairs) {
            val g = stairGeo(st); val r = Math.toRadians(st.rot.toDouble()); val cr = cos(r).toFloat(); val sr = sin(r).toFloat()
            for (a in listOf(-1f, 1f)) for (b in listOf(-1f, 1f)) {
                val u = a * g.hu; val v = b * g.hv
                xs.add(st.x + u * cr - v * sr); ys.add(st.y + u * sr + v * cr)
            }
        }
        for (it in toitsDe(p)) { xs.add(it.x0); xs.add(it.x1); ys.add(it.y0); ys.add(it.y1) }
        if (xs.isEmpty()) return p.bounds()
        return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }

    /** Élévation d'un côté du bâtiment : 0 = Sud, 1 = Ouest, 2 = Nord, 3 = Est (comme les façades). */
    fun vueElevation(p: Project, cote: Int): Vue {
        val b = batiment(p); val m = 1.0f
        val x0 = b[0] - m; val x1 = b[2] + m; val y0 = b[1] - m; val y1 = b[3] + m
        return when (cote) {
            0 -> Vue(x0, y1, 1f, 0f, -1, x1 - x0, false)
            1 -> Vue(x0, y0, 0f, 1f, -1, y1 - y0, false)
            2 -> Vue(x0, y0, 1f, 0f, 1, x1 - x0, false)
            else -> Vue(x1, y0, 0f, 1f, 1, y1 - y0, false)
        }
    }

    /** Vers où l'on regarde, en toutes lettres. */
    fun regardVers(v: Vue): String {
        val a = Math.toDegrees(atan2(v.vx.toDouble(), -v.vy.toDouble()))      // 0 = nord (haut du plan), 90 = est
        val n = ((a + 360.0) % 360.0 + 22.5).toInt() / 45 % 8
        return listOf("le Nord", "le Nord-Est", "l'Est", "le Sud-Est", "le Sud", "le Sud-Ouest", "l'Ouest", "le Nord-Ouest")[n]
    }

    /**
     * Deux coupes proposées au départ : une dans la longueur et une dans la largeur, vers le milieu du bâtiment.
     * Le trait est décalé s'il tombe pile sur un mur ou sur un angle de mur, pour que la coupe soit lisible.
     */
    fun propositions(p: Project): List<Coupe> {
        val b = batiment(p)
        if (p.walls.isEmpty() && p.slabs.isEmpty()) return emptyList()
        val m = 1.0f
        val r1 = { v: Float -> (v * 100).roundToInt() / 100f }
        /** Note d'une position c du trait (0 = bon) : murs parallèles trop proches et extrémités de murs sur le trait. */
        fun gene(c: Float, horizontal: Boolean): Int {
            var n = 0
            for (w in p.walls) {
                val a = if (horizontal) w.ay else w.ax; val e = if (horizontal) w.by else w.bx
                val oa = if (horizontal) w.ax else w.ay; val oe = if (horizontal) w.bx else w.by
                if (abs(a - e) < 0.05f) { if (abs(a - c) < w.t / 2 + 0.15f) n++ }                 // mur parallèle au trait
                else if (abs(oa - oe) < 0.05f) { if (abs(a - c) < 0.15f || abs(e - c) < 0.15f) n++ }  // mur perpendiculaire qui s'arrête sur le trait
            }
            return n
        }
        fun milieu(lo: Float, hi: Float, horizontal: Boolean): Float {
            val c0 = (lo + hi) / 2
            var best = c0; var bn = gene(c0, horizontal)
            var i = 1
            while (bn > 0 && i <= 8) {
                for (sg in intArrayOf(1, -1)) {
                    val c = c0 + sg * 0.4f * i
                    if (c < lo + 0.3f || c > hi - 0.3f) continue
                    val n = gene(c, horizontal)
                    if (n < bn) { bn = n; best = c }
                }
                i++
            }
            return r1(best)
        }
        val cy = milieu(b[1], b[3], true); val cx = milieu(b[0], b[2], false)
        return listOf(
            Coupe(0, "A", r1(b[0] - m), cy, r1(b[2] + m), cy, -1),
            Coupe(0, "B", cx, r1(b[1] - m), cx, r1(b[3] + m), -1)
        )
    }

    // ---------------------------------------------------------------------------------------------- géométrie
    private fun clair(c: Int, t: Float): Int = melange(c, 0xFFFFFFFF.toInt(), t)
    private fun sombre(c: Int, t: Float): Int = melange(c, 0xFF000000.toInt(), t)
    private fun melange(a: Int, b: Int, t: Float): Int {
        fun ch(sh: Int) = ((((a shr sh) and 255) * (1 - t) + ((b shr sh) and 255) * t).roundToInt()).coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun couleurMur(p: Project, wl: Wall): Int {
        val base = if (wl.tint != -1) wl.tint else if (p.style == HouseStyle.MODERN && wl.mat == Mat.PARPAING) Mat.ENDUIT.base else wl.mat.base
        return clair(base, 0.45f)
    }

    private fun quadMur(p: Project, wl: Wall): List<Pt> {
        val en = p.ends(wl)
        val l = wl.len.coerceAtLeast(1e-4f)
        val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
        val nx = -dy * wl.t / 2; val ny = dx * wl.t / 2
        return listOf(
            (wl.ax + dx * en[0] + nx) to (wl.ay + dy * en[0] + ny),
            (wl.ax + dx * (l + en[2]) + nx) to (wl.ay + dy * (l + en[2]) + ny),
            (wl.ax + dx * (l + en[3]) - nx) to (wl.ay + dy * (l + en[3]) - ny),
            (wl.ax + dx * en[1] - nx) to (wl.ay + dy * en[1] - ny)
        )
    }

    /** Parties du trait de coupe (abscisses s) qui traversent le polygone du plan. */
    fun intervalles(poly: List<Pt>, v: Vue): List<Pt> {
        val n = poly.size
        if (n < 3) return emptyList()
        val xs = ArrayList<Float>()
        for (i in 0 until n) {
            val a = poly[i]; val b = poly[(i + 1) % n]
            val da = (a.first - v.ox) * (-v.dy) + (a.second - v.oy) * v.dx
            val db = (b.first - v.ox) * (-v.dy) + (b.second - v.oy) * v.dx
            if ((da >= 0f) != (db >= 0f)) {
                val t = da / (da - db)
                val x = a.first + t * (b.first - a.first); val y = a.second + t * (b.second - a.second)
                xs.add((x - v.ox) * v.dx + (y - v.oy) * v.dy)
            }
        }
        xs.sort()
        val res = ArrayList<Pt>()
        var i = 0
        while (i + 1 < xs.size) {
            val s0 = max(xs[i], 0f); val s1 = min(xs[i + 1], v.len)
            if (s1 - s0 > 0.004f) res.add(s0 to s1)
            i += 2
        }
        return res
    }

    private fun fusion(l: List<Pt>): List<Pt> {
        val s = l.sortedBy { it.first }
        val res = ArrayList<Pt>()
        for (iv in s) {
            val last = res.lastOrNull()
            if (last != null && iv.first <= last.second + 0.01f) res[res.size - 1] = last.first to max(last.second, iv.second) else res.add(iv)
        }
        return res
    }

    /** Partie d'un polygone du plan qui est devant le plan de projection (profondeur ≥ 0). */
    private fun devant(poly: List<Pt>, v: Vue): List<Pt> {
        val out = ArrayList<Pt>()
        val n = poly.size
        for (i in 0 until n) {
            val a = poly[i]; val b = poly[(i + 1) % n]
            val da = v.prof(a.first, a.second); val db = v.prof(b.first, b.second)
            if (da >= 0f) out.add(a)
            if ((da >= 0f) != (db >= 0f)) {
                val t = da / (da - db)
                out.add((a.first + t * (b.first - a.first)) to (a.second + t * (b.second - a.second)))
            }
        }
        return out
    }

    private fun devant3(poly: List<FloatArray>, v: Vue): List<FloatArray> {
        val out = ArrayList<FloatArray>()
        val n = poly.size
        for (i in 0 until n) {
            val a = poly[i]; val b = poly[(i + 1) % n]
            val da = v.prof(a[0], a[1]); val db = v.prof(b[0], b[1])
            if (da >= 0f) out.add(a)
            if ((da >= 0f) != (db >= 0f)) {
                val t = da / (da - db)
                out.add(floatArrayOf(a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1]), a[2] + t * (b[2] - a[2])))
            }
        }
        return out
    }

    private fun rect(u0: Float, u1: Float, z0: Float, z1: Float): List<Pt> = listOf(u0 to z0, u1 to z0, u1 to z1, u0 to z1)

    private fun niveauBounds(p: Project, lv: Int): FloatArray {
        val ws = p.walls.filter { it.lv == lv }
        if (ws.isEmpty()) return p.bounds()
        return floatArrayOf(ws.minOf { min(it.ax, it.bx) }, ws.minOf { min(it.ay, it.by) }, ws.maxOf { max(it.ax, it.bx) }, ws.maxOf { max(it.ay, it.by) })
    }

    // ---------------------------------------------------------------------------------------------- le toit
    private class Toit(val r: Roof, val x0: Float, val x1: Float, val y0: Float, val y1: Float, val zt: Float, val mur: Wall)

    /** Les toits du bâtiment : chacun sur sa zone (le toit principal couvre tout tant qu'aucune zone n'est choisie). */
    private fun toitsDe(p: Project): List<Toit> {
        val res = ArrayList<Toit>()
        for (r in p.allRoofs) {
            if (!r.enabled) continue
            val o = r.overhang
            if (r.zone == null) {
                val tl = p.walls.maxOfOrNull { it.lv } ?: continue
                val tw = p.walls.filter { it.lv == tl }
                if (tw.isEmpty()) continue
                val b = niveauBounds(p, tl)
                res.add(Toit(r, b[0] - o, b[2] + o, b[1] - o, b[3] + o, tl * p.floorH + tw.maxOf { it.h }, tw.first()))
            } else {
                val g = p.roofGeom(r, true) ?: continue
                res.add(Toit(r, g.b[0] - o, g.b[2] + o, g.b[1] - o, g.b[3] + o, g.zt, g.wall))
            }
        }
        return res
    }

    /** Hauteur du dessus du toit au point (x, y), ou null hors du toit. */
    private fun zToit(t: Toit, x: Float, y: Float): Float? {
        val r = t.r
        if (x < t.x0 - 1e-4f || x > t.x1 + 1e-4f || y < t.y0 - 1e-4f || y > t.y1 + 1e-4f) return null
        if (r.type == RoofType.FLAT) return t.zt + r.thick
        val tanP = tan(Math.toRadians(r.pitch.toDouble())).toFloat()
        val ax = r.ridgeX
        val a = if (ax) x else y; val bb = if (ax) y else x
        val a0 = if (ax) t.x0 else t.y0; val a1 = if (ax) t.x1 else t.y1
        val b0 = if (ax) t.y0 else t.x0; val b1 = if (ax) t.y1 else t.x1
        val bm = (b0 + b1) / 2; val hb = ((b1 - b0) / 2).coerceAtLeast(0.01f); val la = a1 - a0
        return when (r.type) {
            RoofType.SHED -> t.zt + (bb - b0) * tanP
            RoofType.GABLE -> t.zt + (hb - abs(bb - bm)) * tanP
            else -> {
                val d = min(hb, la / 2); val rise = d * tanP
                min(t.zt + rise * min(bb - b0, b1 - bb) / hb, t.zt + tanP * min(a - a0, a1 - a))
            }
        }
    }

    /** Hauteur du faîtage (point le plus haut du toit), ou null s'il n'y a pas de toit. */
    fun hauteurToit(p: Project): Float? = toitsDe(p).mapNotNull { hauteurUnToit(p, it) }.maxOrNull()

    private fun hauteurUnToit(p: Project, t: Toit): Float? {
        val r = t.r
        if (r.type == RoofType.FLAT) return t.zt + r.thick + (if (p.style == HouseStyle.MODERN) 0.5f + 0.06f else 0f)
        val bw = t.x1 - t.x0; val bd = t.y1 - t.y0
        val tanP = tan(Math.toRadians(r.pitch.toDouble())).toFloat()
        val rise = when (r.type) {
            RoofType.SHED -> (if (r.ridgeX) bd else bw) * tanP
            RoofType.GABLE -> (if (r.ridgeX) bd else bw) / 2 * tanP
            else -> min(bw, bd) / 2 * tanP
        }
        return t.zt + rise
    }

    /** Faces du toit en 3D (points x, y, z) avec leur couleur : pans, pignons et rives (même géométrie que la vue 3D). */
    private fun facesToit(p: Project, t: Toit): List<Pair<List<FloatArray>, Int>> {
        val r = t.r
        val res = ArrayList<Pair<List<FloatArray>, Int>>()
        if (r.type == RoofType.FLAT) return res
        val roofCol = clair(if (r.tint != -1) r.tint else r.mat.base, 0.10f)
        val wallCol = couleurMur(p, t.mur)
        val ax = r.ridgeX
        val a0 = if (ax) t.x0 else t.y0; val a1 = if (ax) t.x1 else t.y1
        val b0 = if (ax) t.y0 else t.x0; val b1 = if (ax) t.y1 else t.x1
        fun pt(a: Float, bb: Float, z: Float) = if (ax) floatArrayOf(a, bb, z) else floatArrayOf(bb, a, z)
        val zt = t.zt
        val bm = (b0 + b1) / 2; val hb = (b1 - b0) / 2; val la = a1 - a0
        val tanP = tan(Math.toRadians(r.pitch.toDouble())).toFloat()
        val d = if (r.type == RoofType.GABLE) 0f else min(hb, la / 2)
        val rise = (if (r.type == RoofType.GABLE) hb else d) * tanP
        when (r.type) {
            RoofType.SHED -> {
                val rs = (b1 - b0) * tanP
                res.add(listOf(pt(a0, b0, zt), pt(a1, b0, zt), pt(a1, b1, zt + rs), pt(a0, b1, zt + rs)) to roofCol)
                for (a in listOf(a0, a1)) res.add(listOf(pt(a, b0, zt), pt(a, b1, zt), pt(a, b1, zt + rs)) to wallCol)
                res.add(listOf(pt(a0, b1, zt), pt(a1, b1, zt), pt(a1, b1, zt + rs), pt(a0, b1, zt + rs)) to wallCol)
            }
            RoofType.GABLE -> {
                res.add(listOf(pt(a0, b0, zt), pt(a1, b0, zt), pt(a1, bm, zt + rise), pt(a0, bm, zt + rise)) to roofCol)
                res.add(listOf(pt(a1, b1, zt), pt(a0, b1, zt), pt(a0, bm, zt + rise), pt(a1, bm, zt + rise)) to roofCol)
                for (a in listOf(a0, a1)) res.add(listOf(pt(a, b0, zt), pt(a, b1, zt), pt(a, bm, zt + rise)) to wallCol)
            }
            else -> {
                res.add(listOf(pt(a0, b0, zt), pt(a1, b0, zt), pt(a1 - d, bm, zt + rise), pt(a0 + d, bm, zt + rise)) to roofCol)
                res.add(listOf(pt(a1, b1, zt), pt(a0, b1, zt), pt(a0 + d, bm, zt + rise), pt(a1 - d, bm, zt + rise)) to roofCol)
                res.add(listOf(pt(a0, b1, zt), pt(a0, b0, zt), pt(a0 + d, bm, zt + rise)) to clair(roofCol, 0.10f))
                res.add(listOf(pt(a1, b0, zt), pt(a1, b1, zt), pt(a1 - d, bm, zt + rise)) to clair(roofCol, 0.10f))
            }
        }
        // rives : bande verticale sous le bord du pan
        val th = r.thick
        fun rive(pa: FloatArray, pb: FloatArray) = res.add(listOf(pa, pb, floatArrayOf(pb[0], pb[1], pb[2] - th), floatArrayOf(pa[0], pa[1], pa[2] - th)) to sombre(roofCol, 0.12f))
        rive(pt(a0, b0, zt), pt(a1, b0, zt))
        if (r.type != RoofType.SHED) rive(pt(a1, b1, zt), pt(a0, b1, zt))
        if (r.type == RoofType.HIP) { rive(pt(a0, b1, zt), pt(a0, b0, zt)); rive(pt(a1, b0, zt), pt(a1, b1, zt)) }
        return res
    }

    // ---------------------------------------------------------------------------------------------- le sol
    private class Sol(p: Project) {
        private val tt: Terrain?
        private val fin: FloatArray?
        init {
            if (p.terrain.on) {
                val bsmt = p.walls.any { it.lv < 0 }
                val t = if (!p.terrain.platform && bsmt) p.terrain.copy(platform = true) else p.terrain
                tt = t; fin = t.fini(p.emprise())
            } else { tt = null; fin = null }
        }
        fun z(x: Float, y: Float): Float = if (tt != null && fin != null) tt.hauteur(fin, x, y) else 0f
    }

    // ---------------------------------------------------------------------------------------------- construction du dessin
    private class Span(val o: Opening, val a: Float, val e: Float, val sill: Float, val top: Float)

    private fun spansDe(p: Project, wl: Wall, h: Float): List<Span> {
        val l = wl.len
        val out = ArrayList<Span>(); var lastE = -1e9f
        for (o in p.openings.filter { it.wallId == wl.id }.sortedBy { it.t }) {
            val a = o.t * l - o.w / 2; val e = o.t * l + o.w / 2
            val sill = max(o.sill, 0f); val rr0 = (e - a) / 2
            val top = when (o.shape) {
                OShape.RECT -> min(o.sill + o.h, h - 0.01f)
                OShape.ARCH -> min(sill + max(o.h, rr0 + 0.1f), h - 0.01f)
                OShape.ROUND -> min(sill + 2 * min(rr0, o.w / 2), h - 0.01f)
            }
            if (e - a < 0.15f || top - sill < 0.1f || a < lastE + 0.02f) continue
            out.add(Span(o, a, e, sill, top)); lastE = e
        }
        return out
    }

    fun construire(p: Project, v: Vue, titre: String): Doc {
        val fh = p.floorH
        val sol = Sol(p)
        val reps = p.reperes()
        val vides = ArrayList<Poly>(); val fond = ArrayList<Item>(); val coupe = ArrayList<Poly>(); val ouvC = ArrayList<OuvIt>()
        val murCoupe = ArrayList<Triple<Int, Float, Float>>()
        val lvls = p.walls.map { it.lv }.distinct().sorted()
        var zmin = 0f; var zmax = 0f
        fun suivre(z0: Float, z1: Float) { zmin = min(zmin, z0); zmax = max(zmax, z1) }
        fun above(k: Int) = p.walls.any { it.lv > k }
        val platZ = if (p.terrain.on) sol.z(p.emprise().let { (it[0] + it[2]) / 2 }, p.emprise().let { (it[1] + it[3]) / 2 }) else 0f

        fun bloc(s0: Float, s1: Float, z0: Float, z1: Float, hach: Int, fill: Int) {
            if (z1 - z0 < 0.002f || s1 - s0 < 0.002f) return
            val a = v.us(s0); val b = v.us(s1)
            coupe.add(Poly(rect(min(a, b), max(a, b), z0, z1), fill, hach))
            suivre(z0, z1)
        }

        /** Boîte (polygone du plan entre z0 et z1) : coupée par le plan et/ou vue derrière. */
        fun boite(poly: List<Pt>, z0: Float, z1: Float, hach: Int, fill: Int, vue: Boolean = true) {
            if (poly.size < 3) return
            if (v.coupe) for ((s0, s1) in intervalles(poly, v)) bloc(s0, s1, z0, z1, hach, fill)
            if (!vue) return
            val fr = devant(poly, v)
            if (fr.size < 3) return
            val us = fr.map { v.u(it.first, it.second) }
            val u0 = us.min(); val u1 = us.max()
            if (u1 - u0 < 0.004f) return
            fond.add(Item(fr.maxOf { v.prof(it.first, it.second) }, Poly(rect(u0, u1, z0, z1), fill, H_AUCUN), null))
            suivre(z0, z1)
        }

        // ---- murs
        for (wl in p.walls) {
            if (wl.len < 1e-3f) continue
            // hauteur du corps du mur, comptée à partir de son pied (le pied est au sol, ou sur une dalle surélevée)
            val hEff = (if (above(wl.lv)) max(wl.h, fh) else wl.h) - wl.zb
            val zb = wl.lv * fh + wl.zb
            val q = quadMur(p, wl)
            val l = wl.len
            val wdx = (wl.bx - wl.ax) / l; val wdy = (wl.by - wl.ay) / l
            val spans = spansDe(p, wl, hEff)
            val fill = couleurMur(p, wl)
            if (v.coupe) {
                val aP1 = (v.ox - wl.ax) * wdx + (v.oy - wl.ay) * wdy
                val slope = v.dx * wdx + v.dy * wdy
                fun sRange(a0: Float, a1: Float): Pt? {
                    if (abs(slope) < 1e-4f) return if (aP1 in a0..a1) (-1e6f to 1e6f) else null
                    val sa = (a0 - aP1) / slope; val sb = (a1 - aP1) / slope
                    return min(sa, sb) to max(sa, sb)
                }
                fun mur(s0: Float, s1: Float, z0: Float, z1: Float) {
                    // chaînages haut et bas : béton ; le reste : maçonnerie
                    val topC = if (wl.chainH > 0f) zb + hEff - wl.chainH else Float.MAX_VALUE
                    val botC = if (wl.chainBotH > 0f) zb + wl.chainBotH else -Float.MAX_VALUE
                    var a = z0
                    if (botC > a + 0.001f) { val e = min(z1, botC); bloc(s0, s1, a, e, H_BETON, BETON_CLAIR); a = e }
                    val e2 = min(z1, max(a, topC))
                    if (e2 > a + 0.001f) { bloc(s0, s1, a, e2, H_MACON, fill); a = e2 }
                    if (z1 > a + 0.001f) bloc(s0, s1, a, z1, H_BETON, BETON_CLAIR)
                }
                for ((s0, s1) in intervalles(q, v)) {
                    val cuts = spans.mapNotNull { sp ->
                        sRange(sp.a, sp.e)?.let { r ->
                            val a = max(r.first, s0); val e = min(r.second, s1)
                            if (e - a > 0.004f) sp to (a to e) else null
                        }
                    }.sortedBy { it.second.first }
                    var cur = s0
                    for ((sp, r) in cuts) {
                        if (r.first - cur > 0.004f) mur(cur, r.first, zb, zb + hEff)
                        if (sp.sill > 0.004f) mur(r.first, r.second, zb, zb + sp.sill)
                        if (zb + hEff - (zb + sp.top) > 0.004f) mur(r.first, r.second, zb + sp.top, zb + hEff)
                        val ua = v.us(r.first); val ub = v.us(r.second)
                        ouvC.add(OuvIt(min(ua, ub), max(ua, ub), zb + sp.sill, zb + sp.top, sp.o, reps[sp.o.id] ?: ""))
                        cur = max(cur, r.second)
                    }
                    if (s1 - cur > 0.004f) mur(cur, s1, zb, zb + hEff)
                    val ua = v.us(s0); val ub = v.us(s1)
                    murCoupe.add(Triple(wl.lv, min(ua, ub), max(ua, ub)))
                }
            }
            // ---- le mur vu derrière le plan (ou tout le mur en élévation)
            val fr = devant(q, v)
            if (fr.size >= 3) {
                val us = fr.map { v.u(it.first, it.second) }
                val u0 = us.min(); val u1 = us.max()
                val depth = fr.maxOf { v.prof(it.first, it.second) }
                if (u1 - u0 > 0.004f) {
                    val bas = if (wl.lv == 0 && wl.zb <= 0f && platZ < -0.01f) platZ else zb
                    fond.add(Item(depth, Poly(rect(u0, u1, bas, zb + hEff), fill, H_AUCUN), null))
                    suivre(bas, zb + hEff)
                    for (sp in spans) {
                        val xa = wl.ax + wdx * sp.a; val ya = wl.ay + wdy * sp.a
                        val xe = wl.ax + wdx * sp.e; val ye = wl.ay + wdy * sp.e
                        if (v.prof((xa + xe) / 2, (ya + ye) / 2) < 0.001f) continue
                        val ua = v.u(xa, ya); val ub = v.u(xe, ye)
                        if (abs(ua - ub) < 0.12f) continue
                        fond.add(Item(depth - 0.0005f, null, OuvIt(min(ua, ub), max(ua, ub), zb + sp.sill, zb + sp.top, sp.o, reps[sp.o.id] ?: "")))
                    }
                }
            }
        }

        // ---- planchers sous chaque pièce
        if (v.coupe) for (lv in lvls) {
            val ivs = ArrayList<Pt>()
            // une pièce portée par une dalle surélevée n'a pas de plancher au sol : c'est la dalle qui la porte
            for (room in p.rooms(lv)) {
                if (room.isNotEmpty() && p.slabTopAt(room.sumOf { it.first.toDouble() }.toFloat() / room.size, room.sumOf { it.second.toDouble() }.toFloat() / room.size, lv) > 0f) continue
                ivs.addAll(intervalles(room, v))
            }
            for (wl in p.walls) if (wl.lv == lv && wl.zb <= 0f && wl.len > 1e-3f) ivs.addAll(intervalles(quadMur(p, wl), v))
            for ((s0, s1) in fusion(ivs)) bloc(s0, s1, lv * fh - PLANCHER, lv * fh, H_BETON, BETON_CLAIR)
        }

        // ---- dalles, balcons, terrasses, plafonds, semelles
        for (sl in p.slabs) {
            if (sl.pts.size < 3) continue
            if (sl.sub == SlabSub.DALLE && sl.name != "Dalle") continue            // gazon, tapis : décor du sol
            val base = sl.lv * fh
            val z0 = base + sl.z; val z1 = z0 + sl.t
            if (sl.sub == SlabSub.FONDATION) {
                boite(sl.pts, z0, z1, H_BETON, BETON_CLAIR, vue = false)
                Fond.soubassement(sl)?.let { boite(it, z1, base, H_MACON, 0xFFFFFFFF.toInt(), vue = false) }
            } else boite(sl.pts, z0, z1, H_BETON, BETON_CLAIR)
        }

        // ---- poteaux
        for (col in p.columns) {
            val hx = col.size / 2; val hy = col.depth / 2
            val pts = if (col.round) (0 until 14).map { k -> val a = 2 * PI * k / 14; (col.x + hx * cos(a).toFloat()) to (col.y + hy * sin(a).toFloat()) }
            else listOf((col.x - hx) to (col.y - hy), (col.x + hx) to (col.y - hy), (col.x + hx) to (col.y + hy), (col.x - hx) to (col.y + hy))
            boite(pts, col.lv * fh, col.lv * fh + col.h, H_BETON, BETON_CLAIR)
        }

        // ---- poutres et garde-corps
        for (b in p.barres) {
            val l = b.len; if (l < 1e-3f) continue
            val dx = (b.bx - b.ax) / l; val dy = (b.by - b.ay) / l
            val nx = -dy * b.w / 2; val ny = dx * b.w / 2
            val pts = listOf((b.ax + nx) to (b.ay + ny), (b.bx + nx) to (b.by + ny), (b.bx - nx) to (b.by - ny), (b.ax - nx) to (b.ay - ny))
            val z0 = b.lv * fh + b.z
            if (b.kind == BarKind.POUTRE) boite(pts, z0, z0 + b.h, H_BETON, BETON_CLAIR)
            else boite(pts, z0, z0 + b.h, if (b.style == RailStyle.PLEIN) H_MACON else H_AUCUN, 0xFFF1F1F1.toInt())
        }

        // ---- escaliers (chaque marche est un bloc plein, du bas de la marche à son dessus)
        for (st in p.stairs) {
            val g = stairGeo(st)
            val rr = Math.toRadians(st.rot.toDouble()); val cr = cos(rr).toFloat(); val sr = sin(rr).toFloat()
            for (t in g.treads) {
                val n = t.pts.size / 2
                val pts = (0 until n).map { (st.x + t.pts[2 * it] * cr - t.pts[2 * it + 1] * sr) to (st.y + t.pts[2 * it] * sr + t.pts[2 * it + 1] * cr) }
                boite(pts, st.lv * fh + t.z0, st.lv * fh + t.z, H_BETON, BETON_CLAIR)
            }
        }

        // ---- toit
        for (toit in toitsDe(p)) {
            val r = toit.r
            if (r.type == RoofType.FLAT) {
                val rc = clair(if (r.tint != -1) r.tint else r.mat.base, 0.2f)
                val rectPlan = { x0: Float, y0: Float, x1: Float, y1: Float -> listOf(x0 to y0, x1 to y0, x1 to y1, x0 to y1) }
                boite(rectPlan(toit.x0, toit.y0, toit.x1, toit.y1), toit.zt, toit.zt + r.thick, H_BETON, rc)
                if (p.style == HouseStyle.MODERN) {
                    val pw = 0.16f; val ph = 0.5f; val cw = 0.04f; val chh = 0.06f
                    val zb = toit.zt + r.thick
                    fun anneau(xa: Float, ya: Float, xb: Float, yb: Float, wd: Float, z0: Float, z1: Float, fill: Int, hach: Int) {
                        boite(rectPlan(xa, ya, xb, ya + wd), z0, z1, hach, fill); boite(rectPlan(xa, yb - wd, xb, yb), z0, z1, hach, fill)
                        boite(rectPlan(xa, ya + wd, xa + wd, yb - wd), z0, z1, hach, fill); boite(rectPlan(xb - wd, ya + wd, xb, yb - wd), z0, z1, hach, fill)
                    }
                    anneau(toit.x0, toit.y0, toit.x1, toit.y1, pw, zb, zb + ph, 0xFFFFFFFF.toInt(), H_MACON)
                    anneau(toit.x0 - cw, toit.y0 - cw, toit.x1 + cw, toit.y1 + cw, pw + 2 * cw, zb + ph, zb + ph + chh, 0xFFB4B8BC.toInt(), H_BETON)
                }
            } else {
                // vue derrière : les pans, les pignons et les rives, du plus loin au plus près
                for ((f3, col) in facesToit(p, toit)) {
                    val fr = devant3(f3, v)
                    if (fr.size < 3) continue
                    val pts = fr.map { v.u(it[0], it[1]) to it[2] }
                    val depth = fr.sumOf { v.prof(it[0], it[1]).toDouble() }.toFloat() / fr.size
                    fond.add(Item(depth - 0.0001f, Poly(pts, col, H_AUCUN), null))
                    suivre(0f, fr.maxOf { it[2] })
                }
                // coupe : une plaque dont le dessus suit les pans
                if (v.coupe) {
                    // partie du trait qui est au-dessus du toit (rectangle du toit)
                    var s0 = 0f; var s1 = v.len
                    var ok = true
                    fun clipAxe(o: Float, d: Float, lo: Float, hi: Float) {
                        if (abs(d) < 1e-6f) { if (o < lo || o > hi) ok = false; return }
                        var ta = (lo - o) / d; var tb = (hi - o) / d
                        if (ta > tb) { val t = ta; ta = tb; tb = t }
                        s0 = max(s0, ta); s1 = min(s1, tb)
                    }
                    clipAxe(v.ox, v.dx, toit.x0, toit.x1); clipAxe(v.oy, v.dy, toit.y0, toit.y1)
                    if (ok && s1 - s0 > 0.01f) {
                        val n = max(8, ceil((s1 - s0) / 0.02f).toInt())
                        val hauts = ArrayList<Pt>()
                        for (i in 0..n) {
                            val s = s0 + (s1 - s0) * i / n
                            val z = zToit(toit, v.px(s), v.py(s)) ?: continue
                            hauts.add(s to z)
                        }
                        // on ne garde que les sommets du profil (les points alignés sont retirés)
                        val simple = ArrayList<Pt>()
                        for (pt in hauts) {
                            while (simple.size >= 2) {
                                val a = simple[simple.size - 2]; val b = simple[simple.size - 1]
                                val cr = (b.first - a.first) * (pt.second - a.second) - (b.second - a.second) * (pt.first - a.first)
                                if (abs(cr) < 1e-5f) simple.removeAt(simple.size - 1) else break
                            }
                            simple.add(pt)
                        }
                        if (simple.size >= 2) {
                            val th = r.thick
                            val haut = simple.map { v.us(it.first) to it.second }
                            val bas = simple.reversed().map { v.us(it.first) to (it.second - th) }
                            coupe.add(Poly(haut + bas, clair(if (r.tint != -1) r.tint else r.mat.base, 0.55f), H_TOIT))
                            suivre(0f, haut.maxOf { it.second })
                        }
                    }
                }
            }
        }

        // ---- sol : profil de terre le long du trait ; en coupe, la terre est pleine sous ce profil, sauf dans les sous-sols
        val nPas = max(2, ceil(v.len / 0.1f).toInt())
        val profil = ArrayList<Pt>()
        var gMin = 0f
        for (i in 0..nPas) {
            val s = v.len * i / nPas
            val g = sol.z(v.px(s), v.py(s)).let { if (p.terrain.on) it else 0f }
            gMin = min(gMin, g)
            profil.add(v.us(s) to g)
        }
        profil.sortBy { it.first }
        zmin = min(zmin, gMin)
        // en élévation, ce qui est sous le sol ne se voit pas : le dessin s'arrête au point le plus bas du terrain
        val bas = if (v.coupe) zmin - 0.7f else gMin - 0.25f
        if (v.coupe) for (lv in lvls) if (lv < 0) {
            val ivs = ArrayList<Pt>()
            for (room in p.rooms(lv)) ivs.addAll(intervalles(room, v))
            for ((s0, s1) in fusion(ivs)) {
                val a = v.us(s0); val b = v.us(s1)
                vides.add(Poly(rect(min(a, b), max(a, b), lv * fh, (lv + 1) * fh), 0xFFFFFFFF.toInt(), H_AUCUN))
            }
        }

        // ---- niveaux et cotes
        val niveaux = ArrayList<Pair<String, Float>>()
        for (lv in lvls) if (v.coupe || lv * fh >= gMin - 0.005f) niveaux.add(cote(lv * fh) to lv * fh)
        val hFait = hauteurToit(p)
        val zs = ArrayList<Float>()
        for (lv in lvls) if (v.coupe || lv * fh >= gMin - 0.005f) zs.add(lv * fh)
        if (lvls.isNotEmpty()) {
            val tl = lvls.last()
            zs.add(tl * fh + p.walls.filter { it.lv == tl }.maxOf { it.h })
        }
        if (hFait != null) zs.add(hFait)
        val chaineZ = zs.sorted().fold(ArrayList<Float>()) { l, z -> if (l.isEmpty() || z - l.last() > 0.02f) l.add(z); l }

        val lvBase = lvls.firstOrNull { it >= 0 } ?: lvls.firstOrNull() ?: 0
        val chaineU: List<Float>
        if (v.coupe) {
            val ivs = murCoupe.filter { it.first == lvBase }.map { it.second to it.third }
            chaineU = fusion(ivs).flatMap { listOf(it.first, it.second) }
        } else {
            val pts = ArrayList<Float>()
            val facade = p.walls.filter { it.lv == lvBase && it.len > 1e-3f }
            if (facade.isNotEmpty()) {
                var pMin = Float.MAX_VALUE
                val infos = facade.map { wl -> val q = quadMur(p, wl); val dmin = q.minOf { v.prof(it.first, it.second) }; pMin = min(pMin, dmin); wl to q }
                var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
                for ((wl, q) in infos) {
                    val us = q.map { v.u(it.first, it.second) }
                    lo = min(lo, us.min()); hi = max(hi, us.max())
                    if (q.minOf { v.prof(it.first, it.second) } > pMin + wl.t + 0.1f) continue
                    val l = wl.len; val wdx = (wl.bx - wl.ax) / l; val wdy = (wl.by - wl.ay) / l
                    for (sp in spansDe(p, wl, (if (above(wl.lv)) max(wl.h, fh) else wl.h) - wl.zb)) {
                        val ua = v.u(wl.ax + wdx * sp.a, wl.ay + wdy * sp.a); val ub = v.u(wl.ax + wdx * sp.e, wl.ay + wdy * sp.e)
                        if (abs(ua - ub) >= 0.12f) { pts.add(min(ua, ub)); pts.add(max(ua, ub)) }
                    }
                }
                pts.add(lo); pts.add(hi)
            }
            chaineU = pts.sorted().fold(ArrayList<Float>()) { l, u -> if (l.isEmpty() || u - l.last() > 0.01f) l.add(u); l }
        }

        // ---- noms des pièces traversées
        val pieces = ArrayList<PieceU>()
        if (v.coupe) for (lv in lvls) for (pc in p.pieces(lv)) {
            for ((s0, s1) in intervalles(pc.pts, v)) {
                val a = v.us(s0); val b = v.us(s1)
                if (s1 - s0 > 0.5f) pieces.add(PieceU(pc.nom, min(a, b), max(a, b), lv * fh))
            }
        }

        // ---- terre : polygone sous le profil (en coupe)
        val terre = ArrayList<Pt>()
        if (v.coupe) {
            terre.addAll(profil)
            terre.add(profil.last().first to bas); terre.add(profil.first().first to bas)
        }
        val solPts: List<Pt> = if (v.coupe) terre else profil
        return Doc(titre, regardVers(v), v, solPts, vides, fond.sortedByDescending { it.depth }, coupe, ouvC, niveaux, chaineZ, chaineU, pieces, bas, max(zmax, (hFait ?: 0f)) + 0.1f)
    }

    /** Cote d'un niveau : ±0.00 au rez-de-chaussée, +3.00, −3.00… */
    fun cote(z: Float): String {
        val r = (z * 100).roundToInt() / 100f
        return when {
            abs(r) < 0.005f -> "±0.00"
            r > 0 -> "+%.2f".format(r)
            else -> "−%.2f".format(-r)
        }
    }

    /** Titre d'une coupe : « Coupe A–A ». */
    fun titreCoupe(k: Coupe) = "Coupe ${k.nom}–${k.nom}"

    fun doc(p: Project, k: Coupe): Doc = construire(p, vueCoupe(k), titreCoupe(k))
    fun docElevation(p: Project, cote: Int): Doc = construire(p, vueElevation(p, cote), "Élévation " + FACADES[cote.coerceIn(0, 3)].first)
}
