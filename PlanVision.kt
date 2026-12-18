package com.archiplan

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Reconnaissance automatique d'un plan (image) : murs, portes, fenêtres, poteaux, meubles.
 * Module sans dépendance Android : il travaille sur un tableau de pixels ARGB.
 * Les murs sont supposés à angle droit (horizontaux / verticaux), comme sur la plupart des plans.
 */

/** Mur reconnu. horizontal : va de a à b (en x) à la hauteur c (en y) ; sinon va de a à b (en y) à la position c (en x). */
class ScanWall(val horizontal: Boolean, var a: Float, var b: Float, var c: Float, var t: Float) {
    /** Centre réel du trait tout au long du mur (une valeur par pixel, à partir de a) : un dessin à la main n'est jamais parfaitement droit. */
    var track: FloatArray? = null
    var trackFrom: Int = 0
}

/** Ouverture dans un mur : de from à to le long du mur (même axe que a/b du mur). */
class ScanOpening(val wall: Int, val from: Float, val to: Float, val window: Boolean)

class ScanBox(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val round: Boolean = false, val parts: Int = 0) {
    val w: Float get() = x1 - x0
    val h: Float get() = y1 - y0
}

class PlanScan(
    val width: Int, val height: Int, val thick: Float,
    val walls: List<ScanWall>, val openings: List<ScanOpening>,
    val columns: List<ScanBox>, val items: List<ScanBox>,
    /** true si le plan est un dessin à l'encre (stylo bleu ou noir sur papier) plutôt qu'un plan informatique. */
    val inkPlan: Boolean = false
) {
    /** minX, minY, maxX, maxY (faces extérieures des murs), en pixels. */
    fun extents(): FloatArray {
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (w in walls) {
            val h2 = w.t / 2
            if (w.horizontal) {
                x0 = min(x0, w.a); x1 = max(x1, w.b); y0 = min(y0, w.c - h2); y1 = max(y1, w.c + h2)
            } else {
                y0 = min(y0, w.a); y1 = max(y1, w.b); x0 = min(x0, w.c - h2); x1 = max(x1, w.c + h2)
            }
        }
        if (walls.isEmpty()) return floatArrayOf(0f, 0f, width.toFloat(), height.toFloat())
        return floatArrayOf(x0, y0, x1, y1)
    }
}

/** Image redressée : pixels, taille et angle corrigé (en degrés). */
class Straightened(val px: IntArray, val w: Int, val h: Int, val angle: Float)

object PlanVision {
    private class Comp(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val area: Int)
    private class Piece(val a: Float, val b: Float, val c: Float, val t: Float)


    // ------------------------------------------------------------------ photo penchée
    /**
     * Une photo de plan n'est presque jamais parfaitement droite : les murs inclinés se coupent en petits morceaux.
     * On cherche l'angle (±15°) pour lequel les traits sombres s'alignent le mieux en lignes et en colonnes,
     * puis on tourne l'image. Renvoie null si l'image est déjà droite.
     */
    fun straighten(px: IntArray, w: Int, h: Int): Straightened? {
        val n = w * h
        if (w < 80 || h < 80 || px.size < n) return null
        val step = max(1, max(w, h) / 420)
        var cnt = 0
        val xs = FloatArray((w / step + 1) * (h / step + 1)); val ys = FloatArray(xs.size)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c = px[y * w + x]
                val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                val l = (299 * r + 587 * g + 114 * b) / 1000
                val sat = max(r, max(g, b)) - min(r, min(g, b))
                if ((l < 145 && sat < 75) || (l < 125 && b - r >= 40 && b >= g + 15)) { xs[cnt] = x - w / 2f; ys[cnt] = y - h / 2f; cnt++ }
                x += step
            }
            y += step
        }
        if (cnt < 200) return null
        val diag = Math.sqrt((w.toDouble() * w + h.toDouble() * h)).toInt() / step + 4
        val hx = IntArray(diag * 2 + 2); val hy = IntArray(diag * 2 + 2)
        fun score(deg: Double): Double {
            java.util.Arrays.fill(hx, 0); java.util.Arrays.fill(hy, 0)
            val rad = Math.toRadians(deg); val c = Math.cos(rad).toFloat(); val s = Math.sin(rad).toFloat()
            for (i in 0 until cnt) {
                val xr = xs[i] * c - ys[i] * s; val yr = xs[i] * s + ys[i] * c
                hx[(xr / step).toInt() + diag]++; hy[(yr / step).toInt() + diag]++
            }
            var sc = 0.0
            for (i in hx.indices) { sc += hx[i].toDouble() * hx[i]; sc += hy[i].toDouble() * hy[i] }
            return sc
        }
        val s0 = score(0.0)
        var best = 0.0; var bs = s0
        var a = -15.0
        while (a <= 15.0001) { val v = score(a); if (v > bs) { bs = v; best = a }; a += 1.0 }
        var a2 = best - 1.0
        val c0 = best
        while (a2 <= c0 + 1.0001) { val v = score(a2); if (v > bs) { bs = v; best = a2 }; a2 += 0.1 }
        if (abs(best) < 0.3 || bs < s0 * 1.05) return null
        // rotation de l'image, sur une toile agrandie pour ne rien couper
        val rad = Math.toRadians(best); val c = cos(rad); val s = sin(rad)
        val nw = ceil(abs(w * c) + abs(h * s)).toInt(); val nh = ceil(abs(w * s) + abs(h * c)).toInt()
        if (nw.toLong() * nh > 3_600_000L) return null
        val out = IntArray(nw * nh)
        val cx = w / 2.0; val cy = h / 2.0; val ncx = nw / 2.0; val ncy = nh / 2.0
        for (Y in 0 until nh) {
            val v = Y - ncy
            for (X in 0 until nw) {
                val u = X - ncx
                val sx = u * c + v * s + cx; val sy = -u * s + v * c + cy
                val x0 = Math.floor(sx).toInt(); val y0 = Math.floor(sy).toInt()
                if (x0 < 0 || y0 < 0 || x0 + 1 >= w || y0 + 1 >= h) { out[Y * nw + X] = -1; continue }
                val fx = (sx - x0).toFloat(); val fy = (sy - y0).toFloat()
                val p00 = px[y0 * w + x0]; val p10 = px[y0 * w + x0 + 1]; val p01 = px[(y0 + 1) * w + x0]; val p11 = px[(y0 + 1) * w + x0 + 1]
                var res = 0xFF shl 24
                for (sh in intArrayOf(16, 8, 0)) {
                    val v00 = (p00 shr sh) and 255; val v10 = (p10 shr sh) and 255; val v01 = (p01 shr sh) and 255; val v11 = (p11 shr sh) and 255
                    val v = (v00 * (1 - fx) + v10 * fx) * (1 - fy) + (v01 * (1 - fx) + v11 * fx) * fy
                    res = res or (v.toInt().coerceIn(0, 255) shl sh)
                }
                out[Y * nw + X] = res
            }
        }
        return Straightened(out, nw, nh, best.toFloat())
    }

    // ------------------------------------------------------------------ murs propres
    /**
     * Un dessin à la main dépasse aux angles et s'arrête avant les murs : on remet de l'ordre.
     * 1) deux traits presque confondus ne font qu'une ligne ; 2) chaque bout posé sur un mur perpendiculaire
     * s'arrête exactement sur l'axe de ce mur (angle fermé, T net, pas de bout qui dépasse).
     */
    private fun regularizeWalls(ws: List<ScanWall>, thick: Float) {
        val n = ws.size
        // 1) lignes parallèles confondues
        val par = IntArray(n) { it }
        fun find(x: Int): Int { var r = x; while (par[r] != r) r = par[r]; return r }
        for (i in 0 until n) for (j in i + 1 until n) {
            val p = ws[i]; val q = ws[j]
            if (p.horizontal != q.horizontal) continue
            if (abs(p.c - q.c) > 0.7f * thick) continue
            val gap = max(p.a, q.a) - min(p.b, q.b)
            if (gap > 6f * thick) continue
            par[find(i)] = find(j)
        }
        val sum = FloatArray(n); val len = FloatArray(n)
        for (i in 0 until n) { val r = find(i); val l = max(1f, ws[i].b - ws[i].a); sum[r] += ws[i].c * l; len[r] += l }
        for (i in 0 until n) { val r = find(i); ws[i].c = sum[r] / len[r] }
        // 2) bouts posés sur un mur perpendiculaire
        val tol = 2.4f * thick
        for (i in 0 until n) {
            val w = ws[i]
            for (end in 0..1) {
                val e = if (end == 0) w.a else w.b
                var best = -1; var bd = Float.MAX_VALUE
                for (k in 0 until n) {
                    val p = ws[k]
                    if (k == i || p.horizontal == w.horizontal) continue
                    val d = abs(p.c - e)
                    if (d > tol || d >= bd) continue
                    if (w.c < p.a - tol || w.c > p.b + tol) continue
                    best = k; bd = d
                }
                if (best >= 0) {
                    val nv = ws[best].c
                    val na = if (end == 0) nv else w.a; val nb = if (end == 1) nv else w.b
                    if (nb - na >= 1.5f * thick) { w.a = na; w.b = nb }
                }
            }
        }
    }

    // ------------------------------------------------------------------ morphologie 1D (rapide, par sommes cumulées)
    /** Dilatation (dilate=true) ou érosion d'un masque sur une fenêtre de rayon r, horizontale ou verticale. */
    private fun pass(src: BooleanArray, w: Int, h: Int, r: Int, horiz: Boolean, dilate: Boolean): BooleanArray {
        val out = BooleanArray(w * h)
        val outer = if (horiz) h else w
        val inner = if (horiz) w else h
        val cs = IntArray(inner + 1)
        for (o in 0 until outer) {
            val base = if (horiz) o * w else o
            val step = if (horiz) 1 else w
            for (i in 0 until inner) cs[i + 1] = cs[i] + (if (src[base + i * step]) 1 else 0)
            for (i in 0 until inner) {
                val lo = max(0, i - r); val hi = min(inner, i + r + 1)
                val ones = cs[hi] - cs[lo]
                out[base + i * step] = if (dilate) ones > 0 else ones == hi - lo
            }
        }
        return out
    }

    private fun closing(m: BooleanArray, w: Int, h: Int, k: Int, horiz: Boolean): BooleanArray {
        val r = max(1, k / 2)
        return pass(pass(m, w, h, r, horiz, true), w, h, r, horiz, false)
    }

    private fun opening(m: BooleanArray, w: Int, h: Int, k: Int, horiz: Boolean): BooleanArray {
        val r = max(1, k / 2)
        return pass(pass(m, w, h, r, horiz, false), w, h, r, horiz, true)
    }

    private fun dilateBox(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray =
        pass(pass(m, w, h, r, true, true), w, h, r, false, true)

    // ------------------------------------------------------------------ composantes connexes
    private fun components(mask: BooleanArray, w: Int, h: Int): List<Comp> {
        val seen = BooleanArray(w * h)
        val stack = IntArray(w * h)
        val out = ArrayList<Comp>()
        for (s in 0 until w * h) {
            if (!mask[s] || seen[s]) continue
            var sp = 0
            stack[sp++] = s; seen[s] = true
            var x0 = w; var y0 = h; var x1 = -1; var y1 = -1; var area = 0
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w; val y = p / w
                area++
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
                if (x > 0 && mask[p - 1] && !seen[p - 1]) { seen[p - 1] = true; stack[sp++] = p - 1 }
                if (x < w - 1 && mask[p + 1] && !seen[p + 1]) { seen[p + 1] = true; stack[sp++] = p + 1 }
                if (y > 0 && mask[p - w] && !seen[p - w]) { seen[p - w] = true; stack[sp++] = p - w }
                if (y < h - 1 && mask[p + w] && !seen[p + w]) { seen[p + w] = true; stack[sp++] = p + w }
            }
            out.add(Comp(x0, y0, x1, y1, area))
        }
        return out
    }

    // ------------------------------------------------------------------ traits longs (contours des murs)
    private fun isDark(d: BooleanArray, base: Int, i: Int, step: Int, n: Int): Boolean {
        if (d[base + i * step]) return true
        return i > 0 && i < n - 1 && d[base + (i - 1) * step] && d[base + (i + 1) * step]
    }

    private fun longRuns(dark: BooleanArray, w: Int, h: Int, minLen: Int, horizontal: Boolean): BooleanArray {
        val out = BooleanArray(w * h)
        val outer = if (horizontal) h else w
        val inner = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        for (o in 0 until outer) {
            val base = if (horizontal) o * w else o
            var i = 0
            while (i < inner) {
                if (!isDark(dark, base, i, step, inner)) { i++; continue }
                var j = i
                while (j + 1 < inner && isDark(dark, base, j + 1, step, inner)) j++
                if (j - i + 1 >= minLen) for (k in i..j) out[base + k * step] = true
                i = j + 1
            }
        }
        return out
    }

    /** Épaisseur des murs (distance entre les deux traits d'un mur creux, ou épaisseur d'un mur plein). Retourne [épaisseur, épaisseur du trait]. */
    private fun estimateThickness(lh: BooleanArray, lv: BooleanArray, w: Int, h: Int): FloatArray {
        val maxSide = max(w, h)
        val maxD = max(10, (maxSide * 0.05f).toInt())
        val pair = IntArray(maxD + 2)
        val solid = IntArray(maxD + 2)
        for (pass in 0..1) {
            val m = if (pass == 0) lh else lv
            val outer = if (pass == 0) w else h
            val inner = if (pass == 0) h else w
            for (o in 0 until outer) {
                var i = 0
                var prevC = -1f
                while (i < inner) {
                    val idx = if (pass == 0) i * w + o else o * w + i
                    if (!m[idx]) { i++; continue }
                    var j = i
                    while (j + 1 < inner && m[if (pass == 0) (j + 1) * w + o else o * w + j + 1]) j++
                    val th = j - i + 1
                    val c = (i + j) / 2f
                    if (th <= maxD) solid[th]++
                    if (prevC >= 0f) {
                        val d = (c - prevC).roundToInt()
                        if (d in 3..maxD) pair[d]++
                    }
                    prevC = c
                    i = j + 1
                }
            }
        }
        // épaisseurs de murs pleins : on cherche les deux épaisseurs les plus fréquentes (murs porteurs / cloisons)
        val lo = max(5, (maxSide * 0.006f).toInt())
        fun sc(t: Int): Int = solid[t - 1] + 2 * solid[t] + solid[t + 1]
        var bestT = 0; var bestS = 0
        for (t in lo..maxD) { val v = sc(t); if (v > bestS) { bestS = v; bestT = t } }
        // pic de la distance entre deux traits (mur creux)
        var bestD = 0; var bestV = 0
        for (d in 4..maxD - 1) {
            val v = pair[d - 1] + 2 * pair[d] + pair[d + 1]
            if (v > bestV) { bestV = v; bestD = d }
        }
        // les traits de vitrage d'une fenêtre (3 traits rapprochés) imitent un mur creux : un mur plein bien présent l'emporte
        if (bestD > 0 && bestV >= maxSide && (bestD > bestT || bestV * 2 > bestS * 3)) {
            var lt = 2; var lv2 = 0
            for (t in 1..min(8, bestD - 1)) if (solid[t] > lv2) { lv2 = solid[t]; lt = t }
            return floatArrayOf(bestD.toFloat(), lt.toFloat(), 0f)
        }
        // mur plein : épaisseur du trait le plus fréquent (au-delà d'un simple trait fin)
        if (bestT > 0 && bestS >= maxSide / 2) {
            // seconde épaisseur (cloisons plus fines que les murs porteurs, ou l'inverse)
            var t2 = 0; var s2 = 0
            val gapT = max(3, (0.3f * bestT).roundToInt())
            for (t in lo..maxD) {
                if (abs(t - bestT) < gapT) continue
                val v = sc(t)
                if (v > s2) { s2 = v; t2 = t }
            }
            if (t2 > 0 && s2 >= bestS * 0.15f && s2 >= maxSide * 0.35f) {
                return floatArrayOf(max(bestT, t2).toFloat(), 0f, min(bestT, t2).toFloat())
            }
            return floatArrayOf(bestT.toFloat(), 0f, 0f)
        }
        return floatArrayOf(max(6f, maxSide * 0.012f), 2f, 0f)
    }

    private fun odd(v: Int): Int = if (v % 2 == 0) v + 1 else v

    /** Efface de `dark` les grands aplats pleins (bandeau noir d'une capture, ombre, logo) : ce ne sont pas des murs. */
    private fun removeBigBlobs(dark: BooleanArray, w: Int, h: Int, maxSide: Int) {
        val k = odd(max(31, (0.03f * maxSide).roundToInt()))
        val big = opening(opening(dark, w, h, k, true), w, h, k, false)
        var any = false
        for (v in big) if (v) { any = true; break }
        if (!any) return
        val grown = dilateBox(big, w, h, 3)
        for (c in components(big, w, h)) {
            val bw = c.x1 - c.x0 + 1; val bh = c.y1 - c.y0 + 1
            if (min(bw, bh) < k || c.area < 0.8f * bw * bh) continue
            for (y in max(0, c.y0 - 3)..min(h - 1, c.y1 + 3)) for (x in max(0, c.x0 - 3)..min(w - 1, c.x1 + 3)) {
                val i = y * w + x
                if (grown[i]) dark[i] = false
            }
        }
    }

    /**
     * Zone du plan dans une image (capture d'écran avec barres, feuille posée sur une table, grandes marges) : [x0, y0, x1, y1].
     * Retourne null quand le plan occupe déjà presque toute l'image.
     */
    fun contentBox(px: IntArray, w: Int, h: Int): IntArray? {
        val n = w * h
        if (w < 120 || h < 120 || px.size < n) return null
        val maxSide = max(w, h)
        val dark = BooleanArray(n)
        for (i in 0 until n) {
            val c = px[i]
            val al = (c ushr 24) and 255
            var r = (c shr 16) and 255; var g = (c shr 8) and 255; var b = c and 255
            if (al < 255) { r = (r * al + 255 * (255 - al)) / 255; g = (g * al + 255 * (255 - al)) / 255; b = (b * al + 255 * (255 - al)) / 255 }
            val l = (299 * r + 587 * g + 114 * b) / 1000
            val sat = max(r, max(g, b)) - min(r, min(g, b))
            dark[i] = (l < 145 && sat < 75) || (l < 125 && b - r >= 40 && b >= g + 15)
        }
        removeBigBlobs(dark, w, h, maxSide)
        val minRun = max(12, (maxSide * 0.016f).roundToInt())
        val lh = longRuns(dark, w, h, minRun, true)
        val lv = longRuns(dark, w, h, minRun, false)
        val lines = BooleanArray(n) { lh[it] || lv[it] }
        val grown = dilateBox(lines, w, h, max(6, (0.02f * maxSide).roundToInt()))
        val comps = components(grown, w, h)
        if (comps.isEmpty()) return null
        // masse de traits de chaque ensemble : on garde les ensembles importants (le plan et ses annexes)
        val mass = LongArray(comps.size)
        for ((ci, c) in comps.withIndex()) {
            var m = 0L
            for (y in c.y0..c.y1) for (x in c.x0..c.x1) if (lines[y * w + x]) m++
            mass[ci] = m
        }
        val best = mass.max()
        if (best < 3L * minRun) return null
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for ((ci, c) in comps.withIndex()) {
            if (mass[ci] < 0.15f * best) continue
            x0 = min(x0, c.x0); y0 = min(y0, c.y0); x1 = max(x1, c.x1); y1 = max(y1, c.y1)
        }
        if (x1 < 0) return null
        // le plan occupe déjà presque toute l'image : rien à recadrer
        if ((x1 - x0 + 1) >= 0.7f * w && (y1 - y0 + 1) >= 0.7f * h) return null
        val pad = max(12, (0.03f * max(x1 - x0, y1 - y0)).roundToInt())
        x0 = max(0, x0 - pad); y0 = max(0, y0 - pad); x1 = min(w - 1, x1 + pad); y1 = min(h - 1, y1 + pad)
        if ((x1 - x0 + 1) >= 0.92f * w && (y1 - y0 + 1) >= 0.92f * h) return null
        return intArrayOf(x0, y0, x1, y1)
    }

    // ------------------------------------------------------------------ analyse complète
    /** px : pixels ARGB, w x h. Retourne null si l'image est trop petite ou si aucun mur n'est reconnu. */
    fun analyse(px: IntArray, w: Int, h: Int): PlanScan? {
        val n = w * h
        if (w < 80 || h < 80 || px.size < n) return null
        val maxSide = max(w, h)

        // 1) caractéristiques de chaque pixel
        val lum = IntArray(n)
        val dark = BooleanArray(n)
        val colored = BooleanArray(n)
        val reddish = BooleanArray(n)
        val blueInk = BooleanArray(n)
        var nBlue = 0; var nNeutral = 0
        for (i in 0 until n) {
            val c = px[i]
            val al = (c ushr 24) and 255
            var r = (c shr 16) and 255; var g = (c shr 8) and 255; var b = c and 255
            if (al < 255) { r = (r * al + 255 * (255 - al)) / 255; g = (g * al + 255 * (255 - al)) / 255; b = (b * al + 255 * (255 - al)) / 255 }
            val l = (299 * r + 587 * g + 114 * b) / 1000
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val sat = mx - mn
            lum[i] = l
            // encre bleue (stylo, bleu de plan) : sombre et nettement bleue ; le bois brun d'une table n'en fait pas partie
            val bl = l < 125 && b - r >= 40 && b >= g + 15
            blueInk[i] = bl
            dark[i] = (l < 145 && sat < 75) || bl
            if (bl) nBlue++ else if (dark[i]) nNeutral++
            colored[i] = sat >= 16 && l < 244
            reddish[i] = (r - g >= 12) && (r - b >= 12) && abs(g - b) <= (r - g) / 2 + 4 && l < 240
        }

        // grands aplats sombres (bandeau d'une capture d'écran, ombre, logo) : ce ne sont pas des murs
        removeBigBlobs(dark, w, h, maxSide)

        // niveau du papier : le quadrillage (gris clair) n'est pas du dessin
        val samples = IntArray(n / 7 + 1)
        var ns = 0
        var q = 0
        while (q < n) { samples[ns++] = lum[q]; q += 7 }
        java.util.Arrays.sort(samples, 0, ns)
        val paper = samples[(ns * 3) / 4]
        val inkThr = min(228, paper - 38)
        val inkPlan = nBlue > 3 * nNeutral && nBlue > n * 0.002

        // 2) traits longs horizontaux / verticaux = contours des murs
        val minRun = max(12, (maxSide * 0.016f).roundToInt())
        var lh = longRuns(dark, w, h, minRun, true)
        var lv = longRuns(dark, w, h, minRun, false)

        // 3) épaisseur des murs
        val est = estimateThickness(lh, lv, w, h)
        val thickMain = est[0]                         // épaisseur des murs les plus épais
        val lineT = est[1]
        val thick = if (est[2] > 0f) est[2] else thickMain   // échelle de détection : la plus fine, pour garder aussi les cloisons
        if (lineT == 0f) {
            // murs pleins : un trait doit être nettement plus long que l'épaisseur, sinon un mur vertical serait pris pour un trait horizontal
            val longer = max(minRun, (1.6f * thickMain).roundToInt())
            lh = longRuns(dark, w, h, longer, true)
            lv = longRuns(dark, w, h, longer, false)
        }
        val bandT = thick + lineT
        val kc = odd((bandT + 2).roundToInt())
        val ko = odd(max(3, (0.55f * bandT).roundToInt()))
        val kh = odd(max(3, (1.7f * thick).roundToInt()))

        // 4) bandes de murs : on comble l'espace entre les deux traits, on retire les traits isolés, on recolle à travers les jonctions
        val bandH = closing(opening(closing(lh, w, h, kc, false), w, h, ko, false), w, h, kh, true)
        val bandV = closing(opening(closing(lv, w, h, kc, true), w, h, ko, true), w, h, kh, false)

        val hp = pieces(bandH, w, h, true, thick, lineT)
        val vp = pieces(bandV, w, h, false, thick, lineT)

        // 5) assemblage : pièces alignées -> un mur avec ses ouvertures
        val walls = ArrayList<ScanWall>()
        val rawOpenings = ArrayList<IntArray>()          // [mur, indexOuverture]
        val openFrom = ArrayList<Float>(); val openTo = ArrayList<Float>(); val openWin = ArrayList<Boolean>()
        val gapMax = 16f * thickMain
        for (horiz in listOf(true, false)) {
            val list = (if (horiz) hp else vp).sortedBy { it.c }
            var i = 0
            while (i < list.size) {
                // regroupe les pièces situées sur la même ligne
                var j = i
                var sum = list[i].c
                var cnt = 1
                while (j + 1 < list.size && abs(list[j + 1].c - sum / cnt) <= 0.6f * thick) { j++; sum += list[j].c; cnt++ }
                val line = list.subList(i, j + 1).sortedBy { it.a }
                var start = 0
                while (start < line.size) {
                    var end = start
                    while (end + 1 < line.size && line[end + 1].a - line[end].b <= gapMax) end++
                    var tot = 0f; var tl = 0f; var cc = 0f
                    for (k in start..end) { val len = line[k].b - line[k].a; tot += len; tl += line[k].t * len; cc += line[k].c * len }
                    val wl = ScanWall(horiz, line[start].a, line[end].b, cc / tot, tl / tot)
                    val wi = walls.size
                    walls.add(wl)
                    for (k in start until end) {
                        val from = line[k].b; val to = line[k + 1].a
                        if (to - from < 0.8f * thick) continue
                        val cov = inkCoverage(lum, dark, inkPlan, w, h, horiz, wl.c, thick, from, to, inkThr)
                        rawOpenings.add(intArrayOf(wi, rawOpenings.size))
                        openFrom.add(from); openTo.add(to); openWin.add(cov >= 0.55f)
                    }
                    start = end + 1
                }
                i = j + 1
            }
        }
        if (walls.isEmpty()) return null

        // 6) les petits traits isolés (lettres du texte, annotations) ne sont pas des murs
        val tol = 0.8f * thick
        val keep = BooleanArray(walls.size) { true }
        for (i in walls.indices) {
            val wi = walls[i]
            if (wi.b - wi.a >= 3.4f * thick) continue
            var linked = false
            for (end in 0..1) {
                val e = if (end == 0) wi.a else wi.b
                for (j in walls.indices) {
                    val wj = walls[j]
                    if (j == i || wj.horizontal == wi.horizontal) continue
                    if (abs(wj.c - e) <= tol && wi.c >= wj.a - tol && wi.c <= wj.b + tol) linked = true
                }
            }
            if (!linked) keep[i] = false
        }
        val newIndex = IntArray(walls.size) { -1 }
        val kept = ArrayList<ScanWall>()
        for (i in walls.indices) if (keep[i]) { newIndex[i] = kept.size; kept.add(walls[i]) }
        if (kept.isEmpty()) return null
        val openings0 = ArrayList<ScanOpening>()
        for (k in rawOpenings.indices) {
            val ni = newIndex[rawOpenings[k][0]]
            if (ni >= 0) openings0.add(ScanOpening(ni, openFrom[k], openTo[k], openWin[k]))
        }
        var allWalls: List<ScanWall> = kept
        var openings: List<ScanOpening> = openings0
        val bandT0 = thick + lineT

        // 6b) un plan est d'un seul tenant : les traits isolés (texte, cotes, bord de table) sont écartés
        run {
            val keepC = connectedKeep(allWalls, 1.5f * thick)
            if (keepC.any { !it }) { val r = compact(allWalls, openings, keepC); allWalls = r.first; openings = r.second }
        }
        // 6c) un mur ne se prolonge pas par un trait fin (ligne de cote, contour de véranda)
        refineWalls(allWalls, dark, w, h, bandT0, thick, est[2] > 0f)
        openings = openings.mapNotNull { o ->
            val wl = allWalls[o.wall]
            val f = max(o.from, wl.a); val t = min(o.to, wl.b)
            if (t - f < 0.8f * thick) null else ScanOpening(o.wall, f, t, o.window)
        }
        // 6d) le tracé d'une porte (trait court collé au bord de l'ouverture) n'est pas un mur
        run {
            val keepL = BooleanArray(allWalls.size) { true }
            for (o in openings) {
                if (o.window) continue
                val wd = allWalls[o.wall]
                for (j in allWalls.indices) {
                    val lf = allWalls[j]
                    if (lf.horizontal == wd.horizontal) continue
                    if (lf.b - lf.a > 1.3f * (o.to - o.from) + thick) continue
                    val atEdge = abs(lf.c - o.from) <= 1.05f * thick || abs(lf.c - o.to) <= 1.05f * thick
                    val touches = abs(lf.a - wd.c) <= 1.2f * thick || abs(lf.b - wd.c) <= 1.2f * thick
                    if (atEdge && touches) keepL[j] = false
                }
            }
            if (keepL.any { !it }) { val r = compact(allWalls, openings, keepL); allWalls = r.first; openings = r.second }
        }
        // 6e) fenêtres dessinées à la main : le mur est plein d'encre, la fenêtre est un rectangle où le papier reste blanc
        run {
            val extra = ArrayList<ScanOpening>()
            val halfB = max(3, (0.55f * bandT0).roundToInt())
            val minLen = max(36f, 3.5f * thick)
            val white = (0.8f * paper).toInt()
            for ((wi, wl) in allWalls.withIndex()) {
                val a0 = wl.a.toInt(); val a1 = wl.b.toInt()
                val n1 = a1 - a0 + 1
                if (n1 < minLen) continue
                val tk = wl.track
                val frac = FloatArray(n1)
                for (k in 0 until n1) {
                    val a = a0 + k
                    val ti = a - wl.trackFrom
                    val c = if (tk != null && ti in tk.indices) tk[ti].toInt() else wl.c.toInt()
                    var bright = 0; var cnt = 0
                    for (d in -halfB..halfB) {
                        val x = if (wl.horizontal) a else c + d
                        val y = if (wl.horizontal) c + d else a
                        if (x in 0 until w && y in 0 until h) { cnt++; if (lum[y * w + x] > white) bright++ }
                    }
                    frac[k] = if (cnt > 0) bright.toFloat() / cnt else 1f
                }
                val sm = FloatArray(n1)
                for (k in 0 until n1) {
                    var sum = 0f; var cnt = 0
                    for (d in -3..3) { val kk = k + d; if (kk in 0 until n1) { sum += frac[kk]; cnt++ } }
                    sm[k] = sum / cnt
                }
                val sorted = sm.sortedArray()
                if (sorted[(n1 * 35) / 100] > 0.2f) continue          // mur creux et clair (plan informatique) : fenêtres repérées autrement
                val thr = 0.3f
                var k = 0
                while (k < n1) {
                    if (sm[k] <= thr) { k++; continue }
                    var e = k; var holes = 0; var lastOn = k
                    while (e + 1 < n1) {
                        if (sm[e + 1] > thr) { lastOn = e + 1; holes = 0 } else { holes++; if (holes > 6) break }
                        e++
                    }
                    val from = (a0 + k).toFloat(); val to = (a0 + lastOn + 1).toFloat()
                    if (to - from >= minLen) {
                        var overl = 0f
                        for (o in openings) if (o.wall == wi) overl += max(0f, min(o.to, to) - max(o.from, from))
                        if (overl < 0.3f * (to - from)) extra.add(ScanOpening(wi, from, to, true))
                    }
                    k = e + 1
                }
            }
            if (extra.isNotEmpty()) openings = openings + extra
        }

        // 7) les extrémités de murs se rejoignent exactement sur l'axe du mur perpendiculaire
        val newA = FloatArray(allWalls.size) { allWalls[it].a }
        val newB = FloatArray(allWalls.size) { allWalls[it].b }
        for (i in allWalls.indices) {
            val wi = allWalls[i]
            for (end in 0..1) {
                val e = if (end == 0) wi.a else wi.b
                var best = -1; var bd = Float.MAX_VALUE
                for (j in allWalls.indices) {
                    val wj = allWalls[j]
                    if (wj.horizontal == wi.horizontal) continue
                    val d = abs(wj.c - e)
                    if (d <= tol && wi.c >= wj.a - tol && wi.c <= wj.b + tol && d < bd) { bd = d; best = j }
                }
                if (best >= 0) { if (end == 0) newA[i] = allWalls[best].c else newB[i] = allWalls[best].c }
            }
        }
        for (i in allWalls.indices) { allWalls[i].a = newA[i]; allWalls[i].b = newB[i] }

        // 8) poteaux (cercles rouges) et meubles (dessins en couleur), hors des murs et des ouvertures
        val wallMask = BooleanArray(n) { bandH[it] || bandV[it] }
        for (o in openings) {
            val wl = allWalls[o.wall]
            val half = (wl.t / 2 + 3).toInt()
            val cA = wl.c.roundToInt()
            for (cc in cA - half..cA + half) for (aa in o.from.roundToInt()..o.to.roundToInt()) {
                val x = if (wl.horizontal) aa else cc
                val y = if (wl.horizontal) cc else aa
                if (x in 0 until w && y in 0 until h) wallMask[y * w + x] = true
            }
        }
        val wallZone = dilateBox(wallMask, w, h, max(2, (0.25f * thick).roundToInt()))
        val furn = BooleanArray(n) { colored[it] && !wallZone[it] && !inkPlan }
        val dr = 3
        val columns = ArrayList<ScanBox>()
        val colZone = BooleanArray(n)
        for (c in components(dilateBox(furn, w, h, dr), w, h)) {
            val cw = (c.x1 - c.x0 + 1 - 2 * dr).toFloat(); val ch = (c.y1 - c.y0 + 1 - 2 * dr).toFloat()
            if (cw < 1.4f * thick || ch < 1.4f * thick || cw > 3.6f * thick || ch > 3.6f * thick) continue
            if (max(cw, ch) / max(1f, min(cw, ch)) > 1.5f) continue
            val bx0 = c.x0 + dr; val by0 = c.y0 + dr; val bx1 = c.x1 - dr; val by1 = c.y1 - dr
            var colored1 = 0; var red = 0
            for (y in by0..by1) for (x in bx0..bx1) { val i = y * w + x; if (furn[i]) { colored1++; if (reddish[i]) red++ } }
            if (colored1 == 0 || red < 0.35f * colored1) continue
            // cercle si les coins du cadre sont vides
            val q = max(2, (min(cw, ch) / 4).toInt())
            var corner = 0
            for (dy in 0 until q) for (dx in 0 until q) {
                if (furn[(by0 + dy) * w + bx0 + dx]) corner++
                if (furn[(by0 + dy) * w + bx1 - dx]) corner++
                if (furn[(by1 - dy) * w + bx0 + dx]) corner++
                if (furn[(by1 - dy) * w + bx1 - dx]) corner++
            }
            val round = corner < (4 * q * q) / 2
            columns.add(ScanBox(bx0.toFloat(), by0.toFloat(), (bx1 + 1).toFloat(), (by1 + 1).toFloat(), round))
            for (y in max(0, c.y0)..min(h - 1, c.y1)) for (x in max(0, c.x0)..min(w - 1, c.x1)) colZone[y * w + x] = true
        }
        if (columns.isEmpty()) {
            // poteaux pleins (carrés sombres) alignés, comme sur une véranda : on retire d'abord les traits fins
            val wallRect = BooleanArray(n)
            for (wl in allWalls) {
                val h2 = wl.t / 2 + 2
                val c0 = (wl.c - h2).roundToInt(); val c1 = (wl.c + h2).roundToInt()
                for (cc in max(0, c0)..c1) for (aa in wl.a.roundToInt()..wl.b.roundToInt()) {
                    val x = if (wl.horizontal) aa else cc; val y = if (wl.horizontal) cc else aa
                    if (x in 0 until w && y in 0 until h) wallRect[y * w + x] = true
                }
            }
            val ink = BooleanArray(n) { dark[it] && !wallRect[it] }
            val kk = odd(max(5, (0.75f * thick).roundToInt()))
            val solidInk = opening(opening(ink, w, h, kk, true), w, h, kk, false)
            val blobs = ArrayList<Comp>()
            for (c in components(solidInk, w, h)) {
                val bw = c.x1 - c.x0 + 1; val bh = c.y1 - c.y0 + 1
                if (bw < 1.2f * thick || bh < 1.2f * thick || bw > 3.4f * thick || bh > 3.4f * thick) continue
                if (max(bw, bh).toFloat() / min(bw, bh) > 1.4f) continue
                if (c.area < 0.8f * bw * bh) continue
                blobs.add(c)
            }
            val ok = BooleanArray(blobs.size)
            for (i in blobs.indices) for (j in i + 1 until blobs.size) {
                val p1 = blobs[i]; val p2 = blobs[j]
                val w1 = (p1.x1 - p1.x0 + 1).toFloat(); val w2 = (p2.x1 - p2.x0 + 1).toFloat()
                if (abs(w1 - w2) > 0.35f * max(w1, w2)) continue
                val cx1 = (p1.x0 + p1.x1) / 2f; val cx2 = (p2.x0 + p2.x1) / 2f
                val cy1 = (p1.y0 + p1.y1) / 2f; val cy2 = (p2.y0 + p2.y1) / 2f
                if (abs(cy1 - cy2) <= 0.7f * thick || abs(cx1 - cx2) <= 0.7f * thick) { ok[i] = true; ok[j] = true }
            }
            for ((i, c) in blobs.withIndex()) if (ok[i]) {
                columns.add(ScanBox(c.x0.toFloat(), c.y0.toFloat(), (c.x1 + 1).toFloat(), (c.y1 + 1).toFloat(), false))
                for (y in max(0, c.y0 - 2)..min(h - 1, c.y1 + 2)) for (x in max(0, c.x0 - 2)..min(w - 1, c.x1 + 2)) colZone[y * w + x] = true
            }
        }
        val furn2 = BooleanArray(n) { furn[it] && !colZone[it] }
        val furn1 = dilateBox(furn2, w, h, 1)
        val items = ArrayList<ScanBox>()
        val minHole = max(12, (0.6f * thick * 0.6f * thick).toInt())
        for (c in components(dilateBox(furn2, w, h, 2), w, h)) {
            val iw = (c.x1 - c.x0 + 1 - 4).toFloat(); val ih = (c.y1 - c.y0 + 1 - 4).toFloat()
            if (min(iw, ih) < 0.7f * thick || max(iw, ih) < 1.8f * thick) continue
            if (max(iw, ih) > 22f * thick) continue
            val parts = countHoles(furn1, w, c.x0 + 2, c.y0 + 2, c.x1 - 2, c.y1 - 2, minHole)
            items.add(ScanBox((c.x0 + 2).toFloat(), (c.y0 + 2).toFloat(), (c.x1 - 1).toFloat(), (c.y1 - 1).toFloat(), false, parts))
        }
        if (items.size > 40) items.clear()          // trame de papier ou photo bruitée : pas de meubles fiables
        regularizeWalls(allWalls, thick)
        // les ouvertures restent à leur place, mais dans les limites de leur mur
        val openingsFinal = openings.mapNotNull { o ->
            val wl = allWalls[o.wall]
            val f = max(o.from, wl.a); val t = min(o.to, wl.b)
            if (t - f < 0.8f * thick) null else ScanOpening(o.wall, f, t, o.window)
        }
        return PlanScan(w, h, thick, allWalls, openingsFinal, columns, items, inkPlan)
    }

    /** Nombre de zones vides entièrement entourées de traits (cases) dans un rectangle : sépare une table entourée de chaises d'un lit. */
    private fun countHoles(m: BooleanArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, minArea: Int): Int {
        val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
        if (bw < 3 || bh < 3) return 0
        val seen = BooleanArray(bw * bh)
        val stack = IntArray(bw * bh)
        var holes = 0
        for (s in 0 until bw * bh) {
            if (seen[s] || m[(y0 + s / bw) * w + x0 + s % bw]) continue
            var sp = 0
            stack[sp++] = s; seen[s] = true
            var area = 0; var border = false
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % bw; val y = p / bw
                area++
                if (x == 0 || y == 0 || x == bw - 1 || y == bh - 1) border = true
                if (x > 0 && !seen[p - 1] && !m[(y0 + y) * w + x0 + x - 1]) { seen[p - 1] = true; stack[sp++] = p - 1 }
                if (x < bw - 1 && !seen[p + 1] && !m[(y0 + y) * w + x0 + x + 1]) { seen[p + 1] = true; stack[sp++] = p + 1 }
                if (y > 0 && !seen[p - bw] && !m[(y0 + y - 1) * w + x0 + x]) { seen[p - bw] = true; stack[sp++] = p - bw }
                if (y < bh - 1 && !seen[p + bw] && !m[(y0 + y + 1) * w + x0 + x]) { seen[p + bw] = true; stack[sp++] = p + bw }
            }
            if (!border && area >= minArea) holes++
        }
        return holes
    }

    /** Retire des listes les murs dont keep[i] est faux, et les ouvertures qui s'y trouvent ; réindexe les ouvertures. */
    private fun compact(walls: List<ScanWall>, ops: List<ScanOpening>, keep: BooleanArray): Pair<List<ScanWall>, List<ScanOpening>> {
        val idx = IntArray(walls.size) { -1 }
        val nw = ArrayList<ScanWall>()
        for (i in walls.indices) if (keep[i]) { idx[i] = nw.size; nw.add(walls[i]) }
        val no = ArrayList<ScanOpening>()
        for (o in ops) { val k = idx[o.wall]; if (k >= 0) no.add(ScanOpening(k, o.from, o.to, o.window)) }
        return nw to no
    }

    /** Garde les ensembles de murs qui se touchent et qui totalisent au moins 20 % du plus grand ensemble. */
    private fun connectedKeep(walls: List<ScanWall>, tol: Float): BooleanArray {
        val n = walls.size
        if (n == 0) return BooleanArray(0)
        val par = IntArray(n) { it }
        fun find(x: Int): Int { var r = x; while (par[r] != r) r = par[r]; var c = x; while (par[c] != r) { val nx = par[c]; par[c] = r; c = nx }; return r }
        fun rect(w: ScanWall): FloatArray =
            if (w.horizontal) floatArrayOf(w.a, w.c - w.t / 2, w.b, w.c + w.t / 2) else floatArrayOf(w.c - w.t / 2, w.a, w.c + w.t / 2, w.b)
        val rs = Array(n) { rect(walls[it]) }
        for (i in 0 until n) for (j in i + 1 until n) {
            val p = rs[i]; val q = rs[j]
            if (p[0] - tol <= q[2] && q[0] - tol <= p[2] && p[1] - tol <= q[3] && q[1] - tol <= p[3]) par[find(i)] = find(j)
        }
        val tot = FloatArray(n)
        for (i in 0 until n) tot[find(i)] += walls[i].b - walls[i].a
        var mx = 0f
        for (v in tot) if (v > mx) mx = v
        return BooleanArray(n) { tot[find(it)] >= 0.2f * mx }
    }

    /**
     * Affine chaque mur : axe réel (médiane des milieux de coupe) et extrémités.
     * Un mur se termine là où il perd son épaisseur : un trait fin dans le prolongement (cote, contour de véranda) est retiré.
     */
    private fun refineWalls(walls: List<ScanWall>, dark: BooleanArray, w: Int, h: Int, bandT0: Float, thick: Float, perWall: Boolean) {
        val runL = max(32, (3.5f * thick).roundToInt())
        for (wl in walls) {
            // un mur plus épais que l'échelle de détection (murs porteurs / cloisons) est mesuré à sa propre épaisseur
            val bandT = if (perWall) max(bandT0, wl.t + (bandT0 - thick)) else bandT0
            val half = (0.9f * bandT).roundToInt() + 2
            val need = 0.6f * bandT
            val a0 = wl.a.toInt(); val a1 = wl.b.toInt()
            val n = a1 - a0 + 1
            if (n < 8) continue
            val c0 = wl.c.toInt()
            val sp = IntArray(n); val mid = FloatArray(n)
            for (k in 0 until n) {
                val a = a0 + k
                var lo = Int.MAX_VALUE; var hi = Int.MIN_VALUE
                for (d in -half..half) {
                    val x = if (wl.horizontal) a else c0 + d
                    val y = if (wl.horizontal) c0 + d else a
                    if (x < 0 || y < 0 || x >= w || y >= h) continue
                    if (dark[y * w + x]) { if (d < lo) lo = d; if (d > hi) hi = d }
                }
                if (hi != Int.MIN_VALUE) { sp[k] = hi - lo + 1; mid[k] = c0 + (lo + hi) / 2f + 0.5f }
            }
            val ms = ArrayList<Float>()
            for (k in 0 until n) if (sp[k] >= need && sp[k] <= 1.6f * bandT) ms.add(mid[k])
            if (ms.size >= 5) {
                ms.sort(); wl.c = ms[ms.size / 2]
                val ts = ArrayList<Int>()
                for (k in 0 until n) if (sp[k] >= need && sp[k] <= 1.6f * bandT) ts.add(sp[k])
                ts.sort()
                wl.t = max(0.5f * thick, ts[ts.size / 2] - (bandT0 - thick))
            }
            // suivi du centre : milieux mesurés (là où le trait a l'épaisseur d'un mur), comblés puis lissés par une médiane glissante
            run {
                val tr = FloatArray(n) { Float.NaN }
                for (k in 0 until n) if (sp[k] >= need && sp[k] <= 1.6f * bandT) tr[k] = mid[k]
                var last = Float.NaN
                for (k in 0 until n) { if (!tr[k].isNaN()) last = tr[k] else if (!last.isNaN()) tr[k] = last }
                last = Float.NaN
                for (k in n - 1 downTo 0) { if (!tr[k].isNaN()) last = tr[k] else if (!last.isNaN()) tr[k] = last }
                if (tr.any { it.isNaN() }) { for (k in 0 until n) tr[k] = wl.c }
                val out = FloatArray(n)
                val r = 12
                val buf = FloatArray(2 * r + 1)
                for (k in 0 until n) {
                    var m = 0
                    for (d in -r..r) { val kk = k + d; if (kk in 0 until n) buf[m++] = tr[kk] }
                    java.util.Arrays.sort(buf, 0, m)
                    out[k] = buf[m / 2]
                }
                wl.track = out; wl.trackFrom = a0
            }
            // première et dernière partie épaisse d'au moins runL ; ce qui précède doit être un trait fin pour être retiré
            fun firstRun(from: Int, to: Int, step: Int): Int {
                var i = from; var streak = 0; var holes = 0; var start = -1
                while (i != to) {
                    if (sp[i] >= need) { if (streak == 0) start = i; streak++; holes = 0; if (streak >= runL) return start }
                    else { holes++; if (holes > 2) { streak = 0; holes = 0 } }
                    i += step
                }
                return -1
            }
            var lo = 0; var hi = n - 1
            val p = firstRun(0, n, 1)
            if (p > 0) {
                var thin = 0
                for (k in 0 until p) if (sp[k] in 1 until max(2, need.toInt())) thin++
                if (p >= thick && thin >= 0.5f * p) lo = p
            }
            val q = firstRun(n - 1, -1, -1)
            if (q >= 0 && q < n - 1) {
                var thin = 0
                for (k in q + 1 until n) if (sp[k] in 1 until max(2, need.toInt())) thin++
                if (n - 1 - q >= thick && thin >= 0.5f * (n - 1 - q)) hi = q
            }
            if (hi - lo + 1 >= 1.7f * thick) { wl.a = (a0 + lo).toFloat(); wl.b = (a0 + hi + 1).toFloat() }
        }
    }

    /** Transforme une bande (masque) en pièces de mur : étendue le long du mur, axe, épaisseur. */
    private fun pieces(band: BooleanArray, w: Int, h: Int, horiz: Boolean, thick: Float, lineT: Float): List<Piece> {
        val out = ArrayList<Piece>()
        for (c in components(band, w, h)) {
            val along0 = if (horiz) c.x0 else c.y0
            val along1 = if (horiz) c.x1 else c.y1
            val ac0 = if (horiz) c.y0 else c.x0
            val ac1 = if (horiz) c.y1 else c.x1
            val len = (along1 - along0 + 1).toFloat()
            var thk = (ac1 - ac0 + 1).toFloat()
            var ac0b = ac0; var ac1b = ac1
            val bandT = thick + lineT
            if (thk > 2.6f * bandT && len >= 4f * bandT) {
                // un trait voisin (tracé de porte, cote) est collé au mur : on garde la bande de la largeur d'un mur la plus chargée
                val bw = (bandT + 2f).roundToInt()
                val cnt = IntArray(ac1 - ac0 + 1)
                for (aa in along0..along1) for (cc in ac0..ac1) {
                    val x = if (horiz) aa else cc; val y = if (horiz) cc else aa
                    if (band[y * w + x]) cnt[cc - ac0]++
                }
                var best = 0; var bestS = -1
                var sum = 0
                for (i in cnt.indices) { sum += cnt[i]; if (i >= bw) sum -= cnt[i - bw]; if (i >= bw - 1 && sum > bestS) { bestS = sum; best = i - bw + 1 } }
                if (bestS >= 0.55f * len * bw) { ac0b = ac0 + best; ac1b = ac0 + best + bw - 1; thk = bw.toFloat() }
            }
            if (len < 1.7f * thick) continue
            if (thk < 0.6f * (thick + lineT) || thk > 2.6f * (thick + lineT)) continue
            if (len < 2.5f * thk && c.area < 0.7f * len * thk) continue
            out.add(Piece(along0.toFloat(), (along1 + 1).toFloat(), (ac0b + ac1b + 1) / 2f, max(0.5f * thick, thk - lineT)))
        }
        return out
    }

    /** Part des positions de l'ouverture où l'on trouve du dessin dans l'épaisseur du mur (vitrage de fenêtre), contre 0 pour une porte. */
    private fun inkCoverage(lum: IntArray, dark: BooleanArray, useDark: Boolean, w: Int, h: Int, horizontal: Boolean, c: Float, t: Float, from: Float, to: Float, thr: Int): Float {
        val across = if (horizontal) h else w
        val along = if (horizontal) w else h
        val c0 = max(0, (c - t / 2 + 2).roundToInt()); val c1 = min(across - 1, (c + t / 2 - 2).roundToInt())
        val a0 = max(0, from.roundToInt() + 3); val a1 = min(along - 1, to.roundToInt() - 4)
        if (a1 <= a0 || c1 < c0) return 0f
        var cnt = 0
        for (a in a0..a1) {
            var ink = false
            for (cc in c0..c1) {
                val idx = if (horizontal) cc * w + a else a * w + cc
                if (if (useDark) (dark[idx] || lum[idx] < 185) else lum[idx] < thr) { ink = true; break }
            }
            if (ink) cnt++
        }
        return cnt.toFloat() / (a1 - a0 + 1)
    }
}
