package com.archiplan

import android.graphics.*
import kotlin.math.*

/** Rendu partagé écran / export (PNG, PDF) sur un android.graphics.Canvas. */
object Render {
    private fun paint(col: Int, st: Paint.Style = Paint.Style.FILL, sw: Float = 1f) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; style = st; strokeWidth = sw }

    private fun dark(c: Int, f: Float) = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    fun fitPlan(p: Project, w: Float, h: Float): Triple<Float, Float, Float> {
        val b = p.bounds()
        val bw = (b[2] - b[0]).coerceAtLeast(1f); val bh = (b[3] - b[1]).coerceAtLeast(1f)
        val m = min(w, h) * 0.12f
        val s = min((w - 2 * m) / bw, (h - 2 * m) / bh)
        return Triple(s, (w - bw * s) / 2 - b[0] * s, (h - bh * s) / 2 - b[1] * s)
    }

    /** Polygone du mur (A+n, B+n, B-n, A-n) avec coupes d'onglet aux coins. */
    private fun corners(p: Project, wl: Wall): FloatArray {
        val en = p.ends(wl)
        val l = wl.len.coerceAtLeast(1e-4f)
        val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
        val nx = -dy * wl.t / 2; val ny = dx * wl.t / 2
        return floatArrayOf(
            wl.ax + dx * en[0] + nx, wl.ay + dy * en[0] + ny,
            wl.ax + dx * (l + en[2]) + nx, wl.ay + dy * (l + en[2]) + ny,
            wl.ax + dx * (l + en[3]) - nx, wl.ay + dy * (l + en[3]) - ny,
            wl.ax + dx * en[1] - nx, wl.ay + dy * en[1] - ny)
    }

    // ------------------------------------------------------------------ PLAN 2D
    fun plan(c: Canvas, p: Project, w: Float, h: Float, s: Float, ox: Float, oy: Float, draft: List<Wall> = emptyList(), sels: List<Sel> = emptyList(), draftColor: Int = 0x881E88E5.toInt()) {
        val u = min(w, h) / 900f
        fun sx(x: Float) = x * s + ox
        fun sy(y: Float) = y * s + oy
        c.drawRect(0f, 0f, w, h, paint(Color.WHITE))
        if (s >= 14f) {
            val gp = paint(0xFFE3E8EC.toInt(), Paint.Style.STROKE, 1f)
            var x = floor(-ox / s); while (x * s + ox <= w) { c.drawLine(x * s + ox, 0f, x * s + ox, h, gp); x += 1f }
            var y = floor(-oy / s); while (y * s + oy <= h) { c.drawLine(0f, y * s + oy, w, y * s + oy, gp); y += 1f }
        }
        fun quad(f: FloatArray) = Path().apply {
            moveTo(sx(f[0]), sy(f[1])); lineTo(sx(f[2]), sy(f[3])); lineTo(sx(f[4]), sy(f[5])); lineTo(sx(f[6]), sy(f[7])); close()
        }
        val hi = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 3.5f * u)
        val ap = paint(0xFF37474F.toInt()).apply { textSize = 22f * u; textAlign = Paint.Align.CENTER }
        for (sl in p.slabs) {
            if (sl.pts.size < 3) continue
            val path = Path().apply {
                sl.pts.forEachIndexed { i, pt -> if (i == 0) moveTo(sx(pt.first), sy(pt.second)) else lineTo(sx(pt.first), sy(pt.second)) }
                close()
            }
            val bc = sl.mat.base
            c.drawPath(path, paint(Color.argb(if (sl.name != "Dalle") 200 else 110, Color.red(bc), Color.green(bc), Color.blue(bc))))
            c.drawPath(path, paint(0xFF607D8B.toInt(), Paint.Style.STROKE, 2f * u))
            if (Sel.S(sl.id) in sels) c.drawPath(path, hi)
            val mx = sl.pts.map { it.first }.average().toFloat(); val my = sl.pts.map { it.second }.average().toFloat()
            c.drawText("${sl.name} %.1f m²".format(polyArea(sl.pts)), sx(mx), sy(my), ap)
        }
        for (wl in p.walls) {
            c.drawPath(quad(corners(p, wl)), paint(dark(wl.mat.base, 0.45f)))
            if (Sel.W(wl.id) in sels) c.drawPath(quad(corners(p, wl)), hi)
        }
        val white = paint(Color.WHITE)
        val line = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 2.5f * u)
        val darkP = paint(0xFF37474F.toInt(), Paint.Style.STROKE, 2f * u)
        for (o in p.openings) {
            val wl = p.walls.firstOrNull { it.id == o.wallId } ?: continue
            val l = wl.len.coerceAtLeast(1e-4f)
            val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
            val cx = wl.ax + (wl.bx - wl.ax) * o.t; val cy = wl.ay + (wl.by - wl.ay) * o.t
            val x1 = cx - dx * o.w / 2; val y1 = cy - dy * o.w / 2
            val x2 = cx + dx * o.w / 2; val y2 = cy + dy * o.w / 2
            val hn = wl.t / 2 + 0.01f
            val gap = floatArrayOf(x1 - dy * hn, y1 + dx * hn, x2 - dy * hn, y2 + dx * hn, x2 + dy * hn, y2 - dx * hn, x1 + dy * hn, y1 - dx * hn)
            c.drawPath(quad(gap), white)
            // repère local de l'ouverture : s le long du mur (0..largeur), t en travers (+ = côté gauche du mur)
            fun lp(s: Float, t: Float) = floatArrayOf(x1 + dx * s - dy * t, y1 + dy * s + dx * t)
            fun box(s0: Float, s1: Float, t0: Float, t1: Float): FloatArray {
                val a = lp(s0, t0); val b = lp(s1, t0); val cc = lp(s1, t1); val d = lp(s0, t1)
                return floatArrayOf(a[0], a[1], b[0], b[1], cc[0], cc[1], d[0], d[1])
            }
            val fw = 0.05f
            val jambFill = paint(0xFFB0BEC5.toInt())
            if (o.type == OType.DOOR) {
                // dormant : deux montants
                for (s0 in listOf(0f, o.w - fw)) { c.drawPath(quad(box(s0, s0 + fw, -hn, hn)), jambFill); c.drawPath(quad(box(s0, s0 + fw, -hn, hn)), darkP) }
                val side = if (o.flipSide) -1f else 1f
                val pivotS = if (o.flipHinge) o.w - fw else fw
                val len = (o.w - 2 * fw).coerceAtLeast(0.2f)
                // vantail ouvert à 90°
                val leaf = box(pivotS - 0.02f, pivotS + 0.02f, 0f, side * len)
                c.drawPath(quad(leaf), paint(0xFFE0C9A0.toInt())); c.drawPath(quad(leaf), darkP)
                // arc de débattement : du vantail fermé vers le vantail ouvert
                val pv = lp(pivotS, 0f)
                val closed = floatArrayOf(if (o.flipHinge) -dx else dx, if (o.flipHinge) -dy else dy)
                val open = floatArrayOf(-dy * side, dx * side)
                val sweep = if (closed[0] * open[1] - closed[1] * open[0] > 0f) 90f else -90f
                val r = len * s
                c.drawArc(RectF(sx(pv[0]) - r, sy(pv[1]) - r, sx(pv[0]) + r, sy(pv[1]) + r),
                    Math.toDegrees(atan2(closed[1].toDouble(), closed[0].toDouble())).toFloat(), sweep, false, line)
            } else {
                // fenêtre : cadre, deux traits de vitrage, ouvrants
                c.drawPath(quad(box(0f, o.w, -hn, hn)), darkP)
                for (s0 in listOf(0f, o.w - fw)) { c.drawPath(quad(box(s0, s0 + fw, -hn, hn)), jambFill); c.drawPath(quad(box(s0, s0 + fw, -hn, hn)), darkP) }
                for (tt in listOf(-hn / 3, hn / 3)) {
                    val a = lp(fw, tt); val b = lp(o.w - fw, tt)
                    c.drawLine(sx(a[0]), sy(a[1]), sx(b[0]), sy(b[1]), line)
                }
                val iw = o.w - 2 * fw
                val nS = when { iw < 0.7f -> 1; iw < 1.9f -> 2; iw < 3.0f -> 3; else -> 4 }
                for (k in 1 until nS) {
                    val a = lp(fw + iw * k / nS, -hn / 2); val b = lp(fw + iw * k / nS, hn / 2)
                    c.drawLine(sx(a[0]), sy(a[1]), sx(b[0]), sy(b[1]), darkP)
                }
            }
            if (Sel.O(o.id) in sels) c.drawPath(quad(gap), hi)
        }
        for (st in p.stairs) {
            val g = stairGeo(st)
            val rr = Math.toRadians(st.rot.toDouble()); val cr = cos(rr).toFloat(); val sr = sin(rr).toFloat()
            fun wx(uu: Float, vv: Float) = st.x + uu * cr - vv * sr
            fun wy(uu: Float, vv: Float) = st.y + uu * sr + vv * cr
            val topZ = g.treads.maxOf { it.z }.coerceAtLeast(0.01f)
            val outline = paint(0xFF455A64.toInt(), Paint.Style.STROKE, 1.6f * u)
            for (t in g.treads) {
                val path = Path()
                var k = 0
                while (k < t.pts.size) {
                    val qx = sx(wx(t.pts[k], t.pts[k + 1])); val qy = sy(wy(t.pts[k], t.pts[k + 1]))
                    if (k == 0) path.moveTo(qx, qy) else path.lineTo(qx, qy)
                    k += 2
                }
                path.close()
                val sh = 214 + (40 * t.z / topZ).toInt()
                c.drawPath(path, paint(Color.rgb(sh - 6, sh - 3, sh)))
                c.drawPath(path, outline)
                if (Sel.T(st.id) in sels) c.drawPath(path, hi)
            }
            if (st.rail && !st.kind.entry) {
                val rp = paint(0xFF78909C.toInt(), Paint.Style.STROKE, 3.2f * u)
                for (rl in g.rails) {
                    val path = Path(); var k = 0
                    while (k + 2 < rl.size) {
                        val qx = sx(wx(rl[k], rl[k + 1])); val qy = sy(wy(rl[k], rl[k + 1]))
                        if (k == 0) path.moveTo(qx, qy) else path.lineTo(qx, qy)
                        k += 3
                    }
                    c.drawPath(path, rp)
                }
            }
            val wk = g.walk
            if (wk.size >= 4) {
                val ap2 = paint(0xFF263238.toInt(), Paint.Style.STROKE, 2.2f * u)
                val path = Path(); var k = 0
                while (k + 1 < wk.size) {
                    val qx = sx(wx(wk[k], wk[k + 1])); val qy = sy(wy(wk[k], wk[k + 1]))
                    if (k == 0) path.moveTo(qx, qy) else path.lineTo(qx, qy)
                    k += 2
                }
                c.drawPath(path, ap2)
                val n2 = wk.size
                val x0 = sx(wx(wk[n2 - 4], wk[n2 - 3])); val y0 = sy(wy(wk[n2 - 4], wk[n2 - 3]))
                val x1 = sx(wx(wk[n2 - 2], wk[n2 - 1])); val y1 = sy(wy(wk[n2 - 2], wk[n2 - 1]))
                val ang = atan2(y1 - y0, x1 - x0); val hl = 13f * u
                val head = Path()
                head.moveTo(x1, y1)
                head.lineTo(x1 - hl * cos(ang - 0.45f), y1 - hl * sin(ang - 0.45f))
                head.lineTo(x1 - hl * cos(ang + 0.45f), y1 - hl * sin(ang + 0.45f))
                head.close()
                c.drawPath(head, paint(0xFF263238.toInt()))
                c.drawCircle(sx(wx(wk[0], wk[1])), sy(wy(wk[0], wk[1])), 4f * u, paint(0xFF263238.toInt()))
                if (!st.kind.entry) {
                    val lab = paint(0xFF263238.toInt()).apply { textSize = 15f * u; textAlign = Paint.Align.CENTER }
                    c.drawText("Monte", sx(wx(wk[0], wk[1])), sy(wy(wk[0], wk[1])) + 22f * u, lab)
                }
            }
        }
        for (col in p.columns) {
            val hx = col.size / 2; val hy = col.depth / 2
            val r = RectF(sx(col.x - hx), sy(col.y - hy), sx(col.x + hx), sy(col.y + hy))
            val fill = paint(dark(col.mat.base, 0.45f))
            if (col.round) c.drawOval(r, fill) else c.drawRect(r, fill)
            val xp = paint(Color.WHITE, Paint.Style.STROKE, 1.5f * u)
            c.drawLine(r.left, r.top, r.right, r.bottom, xp); c.drawLine(r.right, r.top, r.left, r.bottom, xp)
            if (Sel.C(col.id) in sels) { if (col.round) c.drawOval(r, hi) else c.drawRect(r, hi) }
        }
        for (dc in p.decos) {
            c.save()
            c.translate(sx(dc.x), sy(dc.y)); c.rotate(dc.rot)
            val rw = dc.w * s / 2; val rd = dc.d * s / 2
            val rect = RectF(-rw, -rd, rw, rd)
            val fill = paint(decoPlanColor(dc.type))
            val outline = paint(0xFF8D6E63.toInt(), Paint.Style.STROKE, 2f * u)
            if (dc.type.round) { c.drawOval(rect, fill); c.drawOval(rect, outline) }
            else { c.drawRoundRect(rect, 6f * u, 6f * u, fill); c.drawRoundRect(rect, 6f * u, 6f * u, outline) }
            val ip = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = (min(rw, rd) * 1.2f).coerceIn(14f * u, 70f * u); textAlign = Paint.Align.CENTER }
            c.drawText(dc.type.icon, 0f, ip.textSize * 0.35f, ip)
            if (Sel.D(dc.id) in sels) c.drawRect(rect, hi)
            c.restore()
        }
        val eqP = paint(0xFF2E7D32.toInt(), Paint.Style.STROKE, 2.5f * u)
        val angP = paint(0xFF2E7D32.toInt()).apply { textSize = 20f * u; textAlign = Paint.Align.CENTER }
        for (j in p.joints()) {
            val px = sx(j.x); val py = sy(j.y)
            val k = max(0.3f * s, 16f * u)
            if (abs(j.angle - 90f) < 1f) {
                val path = Path()
                path.moveTo(px + j.ux * k, py + j.uy * k)
                path.lineTo(px + (j.ux + j.vx) * k, py + (j.uy + j.vy) * k)
                path.lineTo(px + j.vx * k, py + j.vy * k)
                c.drawPath(path, eqP)
            } else if (Sel.W(j.idA) in sels || Sel.W(j.idB) in sels) {
                c.drawText("%d°".format(j.angle.roundToInt()), px + (j.ux + j.vx) * k * 1.3f, py + (j.uy + j.vy) * k * 1.3f + 7f * u, angP)
            }
        }
        if (p.roof.enabled && (p.walls.isNotEmpty())) {
            val b = p.bounds(); val o = p.roof.overhang
            val dp = paint(0xFF78909C.toInt(), Paint.Style.STROKE, 2f * u).apply { pathEffect = DashPathEffect(floatArrayOf(14f * u, 9f * u), 0f) }
            c.drawRect(sx(b[0] - o), sy(b[1] - o), sx(b[2] + o), sy(b[3] + o), dp)
        }
        val tp = paint(0xFF455A64.toInt()).apply { textSize = 22f * u; textAlign = Paint.Align.CENTER }
        fun label(wl: Wall) {
            val l = wl.len.coerceAtLeast(1e-4f)
            val mx = (wl.ax + wl.bx) / 2 - (wl.by - wl.ay) / l * (0.25f + wl.t)
            val my = (wl.ay + wl.by) / 2 + (wl.bx - wl.ax) / l * (0.25f + wl.t)
            c.drawText("%.2f m".format(wl.len), sx(mx), sy(my) + 8f * u, tp)
        }
        p.walls.forEach { label(it) }
        for (d in draft) { c.drawPath(quad(corners(p, d)), paint(draftColor)); label(d) }
    }

    // ------------------------------------------------------------------ 3D
    private class Face(
        val v: List<FloatArray>, val color: Int = 0, val bias: Float = 0f,
        val mat: Mat? = null, val uv: FloatArray? = null, val tint: Int = -1,
        /** points de référence (3D) pour la texture, la normale et le tri quand v a plus de 4 sommets */
        val map: List<FloatArray>? = null,
        /** trous découpés dans la face (remplissage pair-impair) */
        val holes: List<List<FloatArray>> = emptyList(),
        /** contours de l'ouverture (face avant / arrière) : la face est rognée sur le plus proche */
        val clipA: List<FloatArray>? = null, val clipB: List<FloatArray>? = null,
        /** indices des faces qui doivent être dessinées avant celle-ci */
        val after: IntArray? = null,
        val solid: Boolean = false, val noEdge: Boolean = false
    )

    private fun W(x: Float, y: Float, z: Float) = floatArrayOf(x, -y, z)

    /** Prisme vertical. c = 4 coins (plan), ua/ut = coordonnées de texture (m) le long / en travers. */
    private fun prism(f: MutableList<Face>, c: FloatArray, ua: FloatArray, ut: FloatArray, z0: Float, z1: Float, mat: Mat, tint: Int, bias: Float = 0f) {
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val ui = if (i % 2 == 0) ua[i] else ut[i]
            val uj = if (i % 2 == 0) ua[j] else ut[j]
            f += Face(listOf(W(c[2 * i], c[2 * i + 1], z0), W(c[2 * j], c[2 * j + 1], z0), W(c[2 * j], c[2 * j + 1], z1), W(c[2 * i], c[2 * i + 1], z1)),
                bias = bias, mat = mat, uv = floatArrayOf(ui, z0, uj, z0, uj, z1, ui, z1), tint = tint)
        }
        f += Face((0 until 4).map { W(c[2 * it], c[2 * it + 1], z1) }, bias = bias, mat = mat,
            uv = floatArrayOf(ua[0], ut[0], ua[1], ut[1], ua[2], ut[2], ua[3], ut[3]), tint = tint)
    }

    private fun shadow(f: MutableList<Face>, k: FloatArray, h: Float) {
        val sx = -0.45f * h; val sy = -0.62f * h; val col = 0xFFA9BBA2.toInt()
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            f += Face(listOf(W(k[2 * i], k[2 * i + 1], 0f), W(k[2 * j], k[2 * j + 1], 0f), W(k[2 * j] + sx, k[2 * j + 1] + sy, 0f), W(k[2 * i] + sx, k[2 * i + 1] + sy, 0f)), col, 900f)
        }
        f += Face((0 until 4).map { W(k[2 * it] + sx, k[2 * it + 1] + sy, 0f) }, col, 900f)
    }

    private fun roofRise(p: Project, b: FloatArray): Float {
        val r = p.roof
        if (!r.enabled) return 0f
        if (r.type == RoofType.FLAT) return r.thick
        val bw = b[2] - b[0] + 2 * r.overhang; val bd = b[3] - b[1] + 2 * r.overhang
        if (r.type == RoofType.SHED) return (if (r.ridgeX) bd else bw) * tan(Math.toRadians(r.pitch.toDouble())).toFloat()
        val hb = (if (r.ridgeX) bd else bw) / 2
        val d = if (r.type == RoofType.GABLE) hb else min(hb, (if (r.ridgeX) bw else bd) / 2)
        return d * tan(Math.toRadians(r.pitch.toDouble())).toFloat()
    }

    private fun roofFaces(f: MutableList<Face>, p: Project, b: FloatArray, zt: Float) {
        val r = p.roof
        if (!r.enabled || p.walls.isEmpty()) return
        val o = r.overhang
        val x0 = b[0] - o; val x1 = b[2] + o; val y0 = b[1] - o; val y1 = b[3] + o
        val th = r.thick; val bias = -1f
        shadow(f, floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1), zt)
        if (r.type == RoofType.FLAT) {
            prism(f, floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1), floatArrayOf(0f, x1 - x0, x1 - x0, 0f), floatArrayOf(0f, 0f, y1 - y0, y1 - y0), zt, zt + th, r.mat, r.tint, bias)
            return
        }
        val ax = r.ridgeX
        val a0 = if (ax) x0 else y0; val a1 = if (ax) x1 else y1
        val b0 = if (ax) y0 else x0; val b1 = if (ax) y1 else x1
        fun pt(a: Float, bb: Float, z: Float) = if (ax) W(a, bb, z) else W(bb, a, z)
        fun q(pts: List<FloatArray>, uv: FloatArray, m: Mat, t: Int) { f += Face(pts, bias = bias, mat = m, uv = uv, tint = t) }
        val bm = (b0 + b1) / 2; val hb = (b1 - b0) / 2; val la = a1 - a0
        val tanP = tan(Math.toRadians(r.pitch.toDouble())).toFloat()
        val d = if (r.type == RoofType.GABLE) 0f else min(hb, la / 2)
        val rise = (if (r.type == RoofType.GABLE) hb else d) * tanP
        val sl = hypot(if (r.type == RoofType.GABLE) hb else d, rise)
        val wm = p.walls.first()
        if (r.type == RoofType.SHED) {
            val rs = (b1 - b0) * tanP; val sls = hypot(b1 - b0, rs)
            q(listOf(pt(a0, b0, zt), pt(a1, b0, zt), pt(a1, b1, zt + rs), pt(a0, b1, zt + rs)), floatArrayOf(0f, 0f, la, 0f, la, sls, 0f, sls), r.mat, r.tint)
            for (a in listOf(a0, a1)) q(listOf(pt(a, b0, zt), pt(a, b1, zt), pt(a, b1, zt + rs)), floatArrayOf(0f, 0f, b1 - b0, 0f, b1 - b0, rs), wm.mat, wm.tint)
            q(listOf(pt(a0, b1, zt), pt(a1, b1, zt), pt(a1, b1, zt + rs), pt(a0, b1, zt + rs)), floatArrayOf(0f, 0f, la, 0f, la, rs, 0f, rs), wm.mat, wm.tint)
        } else if (r.type == RoofType.GABLE) {
            q(listOf(pt(a0, b0, zt), pt(a1, b0, zt), pt(a1, bm, zt + rise), pt(a0, bm, zt + rise)), floatArrayOf(0f, 0f, la, 0f, la, sl, 0f, sl), r.mat, r.tint)
            q(listOf(pt(a1, b1, zt), pt(a0, b1, zt), pt(a0, bm, zt + rise), pt(a1, bm, zt + rise)), floatArrayOf(la, 0f, 0f, 0f, 0f, sl, la, sl), r.mat, r.tint)
            for (a in listOf(a0, a1)) q(listOf(pt(a, b0, zt), pt(a, b1, zt), pt(a, bm, zt + rise)), floatArrayOf(0f, 0f, b1 - b0, 0f, hb, rise), wm.mat, wm.tint)
        } else {
            q(listOf(pt(a0, b0, zt), pt(a1, b0, zt), pt(a1 - d, bm, zt + rise), pt(a0 + d, bm, zt + rise)), floatArrayOf(0f, 0f, la, 0f, la - d, sl, d, sl), r.mat, r.tint)
            q(listOf(pt(a1, b1, zt), pt(a0, b1, zt), pt(a0 + d, bm, zt + rise), pt(a1 - d, bm, zt + rise)), floatArrayOf(la, 0f, 0f, 0f, d, sl, la - d, sl), r.mat, r.tint)
            q(listOf(pt(a0, b1, zt), pt(a0, b0, zt), pt(a0 + d, bm, zt + rise)), floatArrayOf(0f, 0f, b1 - b0, 0f, hb, sl), r.mat, r.tint)
            q(listOf(pt(a1, b0, zt), pt(a1, b1, zt), pt(a1 - d, bm, zt + rise)), floatArrayOf(0f, 0f, b1 - b0, 0f, hb, sl), r.mat, r.tint)
        }
        fun fascia(pa: FloatArray, pb: FloatArray, len: Float) =
            q(listOf(pa, pb, floatArrayOf(pb[0], pb[1], zt - th), floatArrayOf(pa[0], pa[1], zt - th)), floatArrayOf(0f, 0f, len, 0f, len, th, 0f, th), r.mat, r.tint)
        fascia(pt(a0, b0, zt), pt(a1, b0, zt), la); fascia(pt(a1, b1, zt), pt(a0, b1, zt), la)
        if (r.type == RoofType.HIP) { fascia(pt(a0, b1, zt), pt(a0, b0, zt), b1 - b0); fascia(pt(a1, b0, zt), pt(a1, b1, zt), b1 - b0) }
    }

    private fun decoPlanColor(t: DecoType): Int = when (t.cat) {
        DecoCat.SALON -> 0xFFD7CCC8.toInt(); DecoCat.CHAMBRE -> 0xFFE8DCC4.toInt(); DecoCat.CUISINE -> 0xFFEEEEEE.toInt()
        DecoCat.BAIN -> 0xFFD6EEF7.toInt(); DecoCat.JARDIN -> 0xFFC5E1A5.toInt(); DecoCat.EXT -> 0xFFCFD8DC.toInt()
    }

    private fun cl(v: Long): Int = v.toInt()

    private fun decoMain(t: DecoType): Int = when (t) {
        DecoType.CAR -> cl(0xFFC62828)
        DecoType.PARASOL -> cl(0xFFE57373)
        DecoType.COFFEE_TABLE, DecoType.DINING, DecoType.DESK, DecoType.SHELF, DecoType.WARDROBE, DecoType.NIGHT,
        DecoType.TV_UNIT, DecoType.TABLE_EXT, DecoType.CHAIR -> cl(0xFFB27B45)
        else -> when (t.cat) {
            DecoCat.SALON -> cl(0xFF7A8EA3); DecoCat.CHAMBRE -> cl(0xFFC8B79E); DecoCat.CUISINE -> cl(0xFFE0E0E0)
            DecoCat.BAIN -> cl(0xFFF5F5F5); DecoCat.JARDIN -> cl(0xFF4C9A3A); DecoCat.EXT -> cl(0xFF9E9E9E)
        }
    }

    /** Élément d'un objet : boîte ou cylindre, position et taille en fraction de l'objet (couleur 0 = couleur principale). */
    private class Part(val cyl: Boolean, val cx: Float, val cy: Float, val sx: Float, val sy: Float, val z0: Float, val z1: Float, val col: Int)

    private fun parts(t: DecoType): List<Part> {
        val l = ArrayList<Part>()
        fun box(cx: Float, cy: Float, sx: Float, sy: Float, z0: Float, z1: Float, col: Int = 0) { l.add(Part(false, cx, cy, sx, sy, z0, z1, col)) }
        fun cyl(cx: Float, cy: Float, sx: Float, sy: Float, z0: Float, z1: Float, col: Int = 0) { l.add(Part(true, cx, cy, sx, sy, z0, z1, col)) }
        fun legs(z1: Float, inset: Float = 0.45f, s: Float = 0.07f) {
            for (a in listOf(-1f, 1f)) for (b in listOf(-1f, 1f)) box(a * inset, b * inset, s, s, 0f, z1)
        }
        when (t) {
            DecoType.SOFA, DecoType.ARMCHAIR -> {
                box(0f, 0f, 1f, 1f, 0f, 0.4f)
                box(0f, -0.4f, 1f, 0.2f, 0.4f, 1f)
                box(-0.45f, 0.1f, 0.1f, 0.8f, 0.4f, 0.7f); box(0.45f, 0.1f, 0.1f, 0.8f, 0.4f, 0.7f)
                box(0f, 0.1f, 0.8f, 0.8f, 0.4f, 0.55f, cl(0xFFA7B6C4))
            }
            DecoType.COFFEE_TABLE, DecoType.DINING, DecoType.TABLE_EXT -> { box(0f, 0f, 1f, 1f, 0.92f, 1f); legs(0.92f) }
            DecoType.CHAIR -> { box(0f, 0f, 1f, 1f, 0.5f, 0.58f); box(0f, -0.45f, 1f, 0.1f, 0.58f, 1f); legs(0.5f, 0.4f, 0.1f) }
            DecoType.DESK -> { box(0f, 0f, 1f, 1f, 0.92f, 1f); box(-0.45f, 0f, 0.1f, 0.9f, 0f, 0.92f); box(0.45f, 0f, 0.1f, 0.9f, 0f, 0.92f) }
            DecoType.BED1, DecoType.BED2 -> {
                box(0f, 0f, 1f, 1f, 0f, 0.55f, cl(0xFF8D6E63))
                box(0f, 0.04f, 0.96f, 0.9f, 0.55f, 0.8f, cl(0xFFF5F0E6))
                box(0f, 0.15f, 0.96f, 0.7f, 0.8f, 0.84f)
                box(0f, -0.48f, 1f, 0.04f, 0f, 1f, cl(0xFF6D4C41))
                if (t == DecoType.BED2) {
                    box(-0.23f, -0.38f, 0.4f, 0.16f, 0.8f, 0.95f, cl(0xFFFFFFFF)); box(0.23f, -0.38f, 0.4f, 0.16f, 0.8f, 0.95f, cl(0xFFFFFFFF))
                } else {
                    box(0f, -0.38f, 0.6f, 0.16f, 0.8f, 0.95f, cl(0xFFFFFFFF))
                }
            }
            DecoType.WARDROBE, DecoType.SHELF, DecoType.TV_UNIT, DecoType.NIGHT, DecoType.FRIDGE, DecoType.HEDGE -> box(0f, 0f, 1f, 1f, 0f, 1f)
            DecoType.COUNTER, DecoType.ISLAND -> { box(0f, 0f, 1f, 1f, 0f, 0.92f); box(0f, 0f, 1.02f, 1.02f, 0.92f, 1f, cl(0xFF455A64)) }
            DecoType.STOVE -> {
                box(0f, 0f, 1f, 1f, 0f, 0.95f)
                for (a in listOf(-1f, 1f)) for (b in listOf(-1f, 1f)) cyl(a * 0.22f, b * 0.22f, 0.28f, 0.28f, 0.95f, 1f, cl(0xFF212121))
            }
            DecoType.BATH -> { box(0f, 0f, 1f, 1f, 0f, 1f); box(0f, 0f, 0.84f, 0.8f, 0.98f, 1.03f, cl(0xFF90CAF9)) }
            DecoType.SHOWER -> {
                box(0f, 0f, 1f, 1f, 0f, 0.06f)
                box(0f, 0.48f, 1f, 0.02f, 0.06f, 1f, cl(0x668FD3F4)); box(0.48f, 0f, 0.02f, 1f, 0.06f, 1f, cl(0x668FD3F4))
            }
            DecoType.WC -> { box(0f, -0.35f, 0.9f, 0.3f, 0.4f, 1f); cyl(0f, 0.1f, 0.9f, 0.7f, 0f, 0.45f) }
            DecoType.BASIN -> { cyl(0f, 0f, 0.3f, 0.3f, 0f, 0.6f); box(0f, 0f, 1f, 1f, 0.6f, 1f) }
            DecoType.TREE -> {
                cyl(0f, 0f, 0.12f, 0.12f, 0f, 0.45f, cl(0xFF6D4C41))
                cyl(0f, 0f, 1f, 1f, 0.3f, 0.6f); cyl(0f, 0f, 0.8f, 0.8f, 0.55f, 0.8f); cyl(0f, 0f, 0.5f, 0.5f, 0.75f, 1f)
            }
            DecoType.PALM -> {
                cyl(0f, 0f, 0.08f, 0.08f, 0f, 0.8f, cl(0xFF8D6E63))
                cyl(0f, 0f, 1f, 1f, 0.78f, 0.86f); cyl(0f, 0f, 0.6f, 0.6f, 0.86f, 0.95f)
            }
            DecoType.BUSH -> { cyl(0f, 0f, 1f, 1f, 0f, 0.6f); cyl(0f, 0f, 0.7f, 0.7f, 0.55f, 1f) }
            DecoType.FLOWERS -> {
                box(0f, 0f, 1f, 1f, 0f, 0.4f, cl(0xFF6D4C41))
                val cols = listOf(cl(0xFFE91E63), cl(0xFFFFEB3B), cl(0xFFF44336), cl(0xFFFF9800), cl(0xFFAB47BC))
                val xs = listOf(-0.35f, 0f, 0.35f, -0.15f, 0.2f); val ys = listOf(-0.2f, 0.15f, -0.1f, 0.28f, -0.32f)
                for (i in 0 until 5) cyl(xs[i], ys[i], 0.2f, 0.35f, 0.4f, 1f, cols[i])
            }
            DecoType.POT -> { cyl(0f, 0f, 1f, 1f, 0f, 0.7f, cl(0xFFB5532F)); cyl(0f, 0f, 0.8f, 0.8f, 0.7f, 1f) }
            DecoType.CAR -> {
                box(0f, 0f, 1f, 1f, 0.15f, 0.55f)
                box(-0.05f, 0f, 0.55f, 0.9f, 0.55f, 0.92f, cl(0xFF37474F)); box(-0.05f, 0f, 0.55f, 0.9f, 0.92f, 1f)
                for (a in listOf(-1f, 1f)) for (b in listOf(-1f, 1f)) box(a * 0.33f, b * 0.52f, 0.2f, 0.06f, 0f, 0.3f, cl(0xFF212121))
            }
            DecoType.PARASOL -> {
                cyl(0f, 0f, 0.04f, 0.04f, 0f, 0.95f, cl(0xFF8D6E63))
                cyl(0f, 0f, 1f, 1f, 0.8f, 0.86f); cyl(0f, 0f, 0.6f, 0.6f, 0.86f, 0.93f); cyl(0f, 0f, 0.2f, 0.2f, 0.93f, 1f)
            }
            DecoType.LOUNGER -> {
                box(0f, 0f, 1f, 1f, 0f, 0.4f); box(0f, -0.3f, 1f, 0.35f, 0.4f, 0.9f)
                box(0f, 0.1f, 0.9f, 0.5f, 0.4f, 0.5f, cl(0xFFFFFFFF))
            }
            DecoType.BBQ -> { box(0f, 0f, 1f, 1f, 0f, 0.6f, cl(0xFF424242)); cyl(0f, 0f, 0.9f, 0.9f, 0.6f, 1f, cl(0xFF212121)) }
            DecoType.LAMP -> {
                cyl(0f, 0f, 1f, 1f, 0f, 0.05f, cl(0xFF424242)); cyl(0f, 0f, 0.08f, 0.08f, 0.05f, 0.85f, cl(0xFF424242))
                cyl(0f, 0f, 1f, 1f, 0.85f, 1f, cl(0xFFFFF59D))
            }
        }
        return l
    }

    private fun addDeco(f: MutableList<Face>, dc: Deco) {
        val rad = Math.toRadians(dc.rot.toDouble())
        val cr = cos(rad).toFloat(); val sr = sin(rad).toFloat()
        val main = if (dc.tint != -1) dc.tint else decoMain(dc.type)
        fun wx(u: Float, v: Float) = dc.x + u * cr - v * sr
        fun wy(u: Float, v: Float) = dc.y + u * sr + v * cr
        for (pt in parts(dc.type)) {
            val col = if (pt.col == 0) main else pt.col
            val z0 = pt.z0 * dc.h; val z1 = pt.z1 * dc.h
            val hu = pt.sx * dc.w / 2; val hv = pt.sy * dc.d / 2
            val cu = pt.cx * dc.w; val cv = pt.cy * dc.d
            val n = if (pt.cyl) 12 else 4
            val us = FloatArray(n); val vs = FloatArray(n)
            for (i in 0 until n) {
                if (pt.cyl) {
                    val a = 2 * PI * i / n
                    us[i] = cu + hu * cos(a).toFloat(); vs[i] = cv + hv * sin(a).toFloat()
                } else {
                    us[i] = cu + hu * (if (i == 0 || i == 3) -1f else 1f)
                    vs[i] = cv + hv * (if (i < 2) -1f else 1f)
                }
            }
            for (i in 0 until n) {
                val j = (i + 1) % n
                f += Face(listOf(
                    W(wx(us[i], vs[i]), wy(us[i], vs[i]), z0), W(wx(us[j], vs[j]), wy(us[j], vs[j]), z0),
                    W(wx(us[j], vs[j]), wy(us[j], vs[j]), z1), W(wx(us[i], vs[i]), wy(us[i], vs[i]), z1)), color = col)
            }
            for (i in 1 until n - 1) {
                f += Face(listOf(
                    W(wx(us[0], vs[0]), wy(us[0], vs[0]), z1), W(wx(us[i], vs[i]), wy(us[i], vs[i]), z1),
                    W(wx(us[i + 1], vs[i + 1]), wy(us[i + 1], vs[i + 1]), z1)), color = col)
            }
        }
    }

    private fun triSign(p: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>) =
        (p.first - b.first) * (a.second - b.second) - (a.first - b.first) * (p.second - b.second)

    private fun inTri(p: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>, c: Pair<Float, Float>): Boolean {
        val d1 = triSign(p, a, b); val d2 = triSign(p, b, c); val d3 = triSign(p, c, a)
        return !((d1 < 0 || d2 < 0 || d3 < 0) && (d1 > 0 || d2 > 0 || d3 > 0))
    }

    /** Triangulation par découpe d'oreilles (polygone simple). */
    private fun triangulate(p: List<Pair<Float, Float>>): List<IntArray> {
        val n = p.size
        if (n < 3) return emptyList()
        val idx = (0 until n).toMutableList()
        var area = 0f
        for (i in 0 until n) { val j = (i + 1) % n; area += p[i].first * p[j].second - p[j].first * p[i].second }
        if (area < 0) idx.reverse()
        val out = ArrayList<IntArray>()
        var guard = 0
        while (idx.size > 3 && guard++ < 2000) {
            var clipped = false
            for (k in idx.indices) {
                val a = idx[(k + idx.size - 1) % idx.size]; val b = idx[k]; val c = idx[(k + 1) % idx.size]
                val cross = (p[b].first - p[a].first) * (p[c].second - p[a].second) - (p[b].second - p[a].second) * (p[c].first - p[a].first)
                if (cross <= 1e-6f) continue
                var hit = false
                for (m in idx) { if (m == a || m == b || m == c) continue; if (inTri(p[m], p[a], p[b], p[c])) { hit = true; break } }
                if (hit) continue
                out.add(intArrayOf(a, b, c)); idx.removeAt(k); clipped = true; break
            }
            if (!clipped) break
        }
        if (idx.size == 3) out.add(intArrayOf(idx[0], idx[1], idx[2]))
        return out
    }

    private fun extrude(f: MutableList<Face>, pts: List<Pair<Float, Float>>, z0: Float, z1: Float, mat: Mat, tint: Int, bias: Float) {
        for (t in triangulate(pts)) {
            val a = pts[t[0]]; val b = pts[t[1]]; val c = pts[t[2]]
            f += Face(listOf(W(a.first, a.second, z1), W(b.first, b.second, z1), W(c.first, c.second, z1)), bias = bias, mat = mat,
                uv = floatArrayOf(a.first, a.second, b.first, b.second, c.first, c.second), tint = tint)
        }
        var acc = 0f
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            val len = hypot(b.first - a.first, b.second - a.second)
            f += Face(listOf(W(a.first, a.second, z0), W(b.first, b.second, z0), W(b.first, b.second, z1), W(a.first, a.second, z1)), bias = bias, mat = mat,
                uv = floatArrayOf(acc, z0, acc + len, z0, acc + len, z1, acc, z1), tint = tint)
            acc += len
        }
    }

    private fun addSlab(f: MutableList<Face>, sl: Slab) =
        extrude(f, sl.pts, sl.z, sl.z + sl.t, sl.mat, sl.tint, if (sl.z <= 0.3f) (if (sl.t < 0.1f) 790f else 800f) else 0f)

    // ------------------------------------------------------------------ murs 3D : une face par morceau, ouvertures découpées
    private class OpSpan(val o: Opening, val a: Float, val e: Float, val sill: Float, val top: Float)
    private class PieceRef(val i: Int, val s0: Float, val s1: Float)
    private class Seg(val s0: Float, val s1: Float, val sp: OpSpan?)

    /** Porte ou ouverture qui descend jusqu'au sol (le mur est alors « entaillé » par le bas). */
    private fun isFloor(sp: OpSpan) = sp.sill <= 0.01f && sp.o.shape != OShape.ROUND

    /** Contour de l'ouverture dans le plan du mur (s le long du mur, z en hauteur), réduit de inset ; bottom relève le bas. */
    private fun opWire(sp: OpSpan, inset: Float, bottom: Float): List<Pair<Float, Float>> {
        val a = sp.a + inset; val e = sp.e - inset
        val sill = sp.sill + bottom; val top = sp.top - inset
        val mid = (sp.a + sp.e) / 2
        return when (sp.o.shape) {
            OShape.RECT -> listOf(a to sill, a to top, e to top, e to sill)
            OShape.ARCH -> {
                val rr = (sp.e - sp.a) / 2
                val cz = max(sp.top - rr, sp.sill + 0.05f)
                val r2 = max(rr - inset, 0.02f)
                val pts = ArrayList<Pair<Float, Float>>()
                pts.add(a to sill)
                for (k in 0..16) { val th = PI - PI * k / 16; pts.add((mid + r2 * cos(th).toFloat()) to (cz + r2 * sin(th).toFloat())) }
                pts.add(e to sill)
                pts
            }
            OShape.ROUND -> {
                val rr = (sp.top - sp.sill) / 2
                val r2 = max(rr - inset, 0.02f)
                val cz = sp.sill + rr
                (0 until 24).map { k -> val th = 2 * PI * k / 24; (mid + r2 * cos(th).toFloat()) to (cz + r2 * sin(th).toFloat()) }
            }
        }
    }

    private fun addWall3d(f: MutableList<Face>, p: Project, wl: Wall) {
        shadow(f, corners(p, wl), wl.h)
        val w0 = f.size
        val l = wl.len.coerceAtLeast(1e-4f)
        val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
        val nx = -dy; val ny = dx
        val en = p.ends(wl)
        val hw = wl.t / 2
        val h = wl.h
        fun px(s: Float) = wl.ax + dx * s
        fun py(s: Float) = wl.ay + dy * s
        /** Point du mur : s le long du mur, o = décalage en travers (m, positif = côté gauche), z = hauteur. */
        fun q(s: Float, o: Float, z: Float) = W(px(s) + nx * o, py(s) + ny * o, z)
        val sF0 = en[0]; val sF1 = l + en[2]; val sB0 = en[1]; val sB1 = l + en[3]

        // ---- ouvertures retenues (dans le mur, sans se chevaucher)
        val spans = ArrayList<OpSpan>()
        val lo = max(sF0, sB0) + 0.01f; val hi = min(sF1, sB1) - 0.01f
        var lastE = lo - 1f
        for (o in p.openings.filter { it.wallId == wl.id }.sortedBy { it.t }) {
            val a = max(o.t * l - o.w / 2, lo); val e = min(o.t * l + o.w / 2, hi)
            val sill = max(o.sill, 0f)
            val rr0 = (e - a) / 2
            val top = when (o.shape) {
                OShape.RECT -> min(o.sill + o.h, h - 0.01f)
                OShape.ARCH -> min(sill + max(o.h, rr0 + 0.1f), h - 0.01f)
                OShape.ROUND -> min(sill + 2 * min(rr0, o.w / 2), h - 0.01f)
            }
            if (e - a < 0.15f || top - sill < 0.1f || a < lastE + 0.02f) continue
            spans.add(OpSpan(o, a, e, sill, top)); lastE = e
        }

        // ---- morceaux de mur (1,5 m au plus) ; chaque ouverture a son propre morceau
        val sA = min(sF0, sB0); val sZ = max(sF1, sB1)
        val segs = ArrayList<Seg>()
        fun plain(s0: Float, s1: Float) {
            if (s1 - s0 < 1e-3f) return
            val n = max(1, ceil((s1 - s0) / 1.5f).toInt())
            for (k in 0 until n) segs.add(Seg(s0 + (s1 - s0) * k / n, s0 + (s1 - s0) * (k + 1) / n, null))
        }
        var cur = sA
        for (sp in spans) { plain(cur, sp.a); segs.add(Seg(sp.a, sp.e, sp)); cur = sp.e }
        plain(cur, sZ)

        // ---- faces avant et arrière : un seul polygone par morceau, l'ouverture y est découpée (pas de joint, pas de fissure)
        val refs = ArrayList<PieceRef>()
        for (side in 0..1) {
            val o = if (side == 0) hw else -hw
            val sS0 = if (side == 0) sF0 else sB0; val sS1 = if (side == 0) sF1 else sB1
            for (sg in segs) {
                val s0 = max(sg.s0, sS0); val s1 = min(sg.s1, sS1)
                if (s1 - s0 < 1e-3f) continue
                val map: List<FloatArray>; val uv: FloatArray
                if (side == 0) { map = listOf(q(s0, o, 0f), q(s1, o, 0f), q(s1, o, h), q(s0, o, h)); uv = floatArrayOf(s0, 0f, s1, 0f, s1, h, s0, h) }
                else { map = listOf(q(s1, o, 0f), q(s0, o, 0f), q(s0, o, h), q(s1, o, h)); uv = floatArrayOf(s1, 0f, s0, 0f, s0, h, s1, h) }
                var outline = map
                var holes: List<List<FloatArray>> = emptyList()
                val sp = sg.sp
                if (sp != null) {
                    val wire = opWire(sp, 0f, 0f)
                    if (isFloor(sp)) {
                        val pts = ArrayList<FloatArray>()
                        for (k in 1 until wire.size - 1) pts.add(q(wire[k].first, o, wire[k].second))
                        pts.add(q(sp.e, o, h)); pts.add(q(sp.a, o, h))
                        outline = pts
                    } else {
                        holes = listOf(wire.map { q(it.first, o, it.second) })
                    }
                }
                refs.add(PieceRef(f.size, s0, s1))
                f += Face(outline, mat = wl.mat, uv = uv, tint = wl.tint, map = map, holes = holes, noEdge = true)
            }
        }
        // dessus et bouts du mur
        f += Face(listOf(q(sF0, hw, h), q(sF1, hw, h), q(sB1, -hw, h), q(sB0, -hw, h)), mat = wl.mat,
            uv = floatArrayOf(sF0, 0f, sF1, 0f, sB1, wl.t, sB0, wl.t), tint = wl.tint)
        f += Face(listOf(q(sF1, hw, 0f), q(sB1, -hw, 0f), q(sB1, -hw, h), q(sF1, hw, h)), mat = wl.mat,
            uv = floatArrayOf(0f, 0f, wl.t, 0f, wl.t, h, 0f, h), tint = wl.tint)
        f += Face(listOf(q(sB0, -hw, 0f), q(sF0, hw, 0f), q(sF0, hw, h), q(sB0, -hw, h)), mat = wl.mat,
            uv = floatArrayOf(wl.t, 0f, 0f, 0f, 0f, h, wl.t, h), tint = wl.tint)

        // ---- chaînages (bandes en saillie), découpés comme le mur pour rester bien superposés
        val body = IntArray(f.size - w0) { w0 + it }
        fun chainBand(z0: Float, z1: Float) {
            val th = hw + wl.chainExtra / 2
            for (side in 0..1) {
                val o = if (side == 0) th else -th
                val sS0 = if (side == 0) sF0 else sB0; val sS1 = if (side == 0) sF1 else sB1
                for (sg in segs) {
                    val s0 = max(sg.s0, sS0); val s1 = min(sg.s1, sS1)
                    if (s1 - s0 < 1e-3f) continue
                    if (side == 0) f += Face(listOf(q(s0, o, z0), q(s1, o, z0), q(s1, o, z1), q(s0, o, z1)), bias = -0.02f, after = body, mat = wl.chainMat,
                        uv = floatArrayOf(s0, z0, s1, z0, s1, z1, s0, z1), noEdge = true)
                    else f += Face(listOf(q(s1, o, z0), q(s0, o, z0), q(s0, o, z1), q(s1, o, z1)), bias = -0.02f, after = body, mat = wl.chainMat,
                        uv = floatArrayOf(s1, z0, s0, z0, s0, z1, s1, z1), noEdge = true)
                }
            }
            f += Face(listOf(q(sF0, th, z1), q(sF1, th, z1), q(sB1, -th, z1), q(sB0, -th, z1)), bias = -0.02f, after = body, mat = wl.chainMat,
                uv = floatArrayOf(sF0, 0f, sF1, 0f, sB1, 2 * th, sB0, 2 * th))
            f += Face(listOf(q(sF1, th, z0), q(sB1, -th, z0), q(sB1, -th, z1), q(sF1, th, z1)), bias = -0.02f, after = body, mat = wl.chainMat,
                uv = floatArrayOf(0f, z0, 2 * th, z0, 2 * th, z1, 0f, z1))
            f += Face(listOf(q(sB0, -th, z0), q(sF0, th, z0), q(sF0, th, z1), q(sB0, -th, z1)), bias = -0.02f, after = body, mat = wl.chainMat,
                uv = floatArrayOf(2 * th, z0, 0f, z0, 0f, z1, 2 * th, z1))
        }
        fun hbeam(zTop: Float, dia: Float) {
            val rb = dia / 2; val zc = zTop - rb; val nb = 8
            fun bp(s: Float, k: Int): FloatArray {
                val an = 2 * PI * k / nb
                val off = rb * cos(an).toFloat()
                return W(px(s) - dy * off, py(s) + dx * off, zc + rb * sin(an).toFloat())
            }
            for (k in 0 until nb) {
                f += Face(listOf(bp(0f, k), bp(l, k), bp(l, k + 1), bp(0f, k + 1)), bias = -0.02f, after = body, mat = wl.chainMat,
                    uv = floatArrayOf(0f, k * rb, l, k * rb, l, (k + 1) * rb, 0f, (k + 1) * rb), tint = -1)
            }
            for (k in 1 until nb - 1) {
                f += Face(listOf(bp(0f, 0), bp(0f, k), bp(0f, k + 1)), bias = -0.02f, after = body, mat = wl.chainMat, uv = floatArrayOf(0f, 0f, rb, 0f, 0f, rb), tint = -1)
                f += Face(listOf(bp(l, 0), bp(l, k), bp(l, k + 1)), bias = -0.02f, after = body, mat = wl.chainMat, uv = floatArrayOf(0f, 0f, rb, 0f, 0f, rb), tint = -1)
            }
        }
        if (wl.chainH > 0.01f) { if (wl.chainRound) hbeam(h, wl.chainH) else chainBand(h - wl.chainH, h) }
        if (wl.chainBotH > 0.01f) { if (wl.chainRound) hbeam(wl.chainBotH, wl.chainBotH) else chainBand(0f, wl.chainBotH) }

        // ---- contenu de chaque ouverture : tableau (jambages), cadre, vantail ou vitrage, poignée…
        for (sp in spans) {
            val o = sp.o
            val near = refs.filter { it.s1 > sp.a - 1.5f && it.s0 < sp.e + 1.5f }.map { it.i }.toIntArray()
            val wire0 = opWire(sp, 0f, 0f)
            val clipF = wire0.map { q(it.first, hw, it.second) }
            val clipB = wire0.map { q(it.first, -hw, it.second) }
            fun cf(v: List<FloatArray>, mat: Mat?, color: Int, tint: Int, solid: Boolean = true, uv: FloatArray? = null, map: List<FloatArray>? = null) {
                f += Face(v, color = color, mat = mat, uv = uv, tint = tint, map = map, clipA = clipF, clipB = clipB, after = near, solid = solid)
            }
            fun box(s0: Float, s1: Float, z0: Float, z1: Float, o0: Float, o1: Float, mat: Mat, tint: Int) {
                cf(listOf(q(s0, o1, z0), q(s1, o1, z0), q(s1, o1, z1), q(s0, o1, z1)), mat, 0, tint)
                cf(listOf(q(s1, o0, z0), q(s0, o0, z0), q(s0, o0, z1), q(s1, o0, z1)), mat, 0, tint)
                cf(listOf(q(s0, o0, z1), q(s1, o0, z1), q(s1, o1, z1), q(s0, o1, z1)), mat, 0, tint)
                cf(listOf(q(s0, o0, z0), q(s0, o1, z0), q(s0, o1, z1), q(s0, o0, z1)), mat, 0, tint)
                cf(listOf(q(s1, o1, z0), q(s1, o0, z0), q(s1, o0, z1), q(s1, o1, z1)), mat, 0, tint)
            }
            val isDoor = o.type == OType.DOOR
            val floor = isFloor(sp)

            // tableau : l'épaisseur du mur à l'intérieur de l'ouverture (appui en béton pour les fenêtres)
            val closed = !floor
            val nSeg = if (closed) wire0.size else wire0.size - 1
            var acc = 0f
            for (i in 0 until nSeg) {
                val p0 = wire0[i]; val p1 = wire0[(i + 1) % wire0.size]
                val len = hypot(p1.first - p0.first, p1.second - p0.second)
                val sillSeg = closed && i == wire0.size - 1 && o.shape != OShape.ROUND
                val quadV = listOf(q(p0.first, hw, p0.second), q(p1.first, hw, p1.second), q(p1.first, -hw, p1.second), q(p0.first, -hw, p0.second))
                cf(quadV, if (sillSeg) Mat.BETON else wl.mat, 0, if (sillSeg) -1 else wl.tint, solid = o.shape != OShape.RECT,
                    uv = floatArrayOf(acc, 0f, acc + len, 0f, acc + len, wl.t, acc, wl.t))
                acc += len
            }

            // cadre (dormant)
            val fw = if (isDoor) 0.07f else 0.055f
            val fd = (if (isDoor) wl.t - 0.02f else min(0.10f, wl.t - 0.03f)).coerceIn(0.04f, 0.18f)
            val bf = if (isDoor && floor) 0f else fw
            val innerW = opWire(sp, fw, bf)
            val nr = if (bf > 0f) wire0.size else wire0.size - 1
            for (i in 0 until nr) {
                val i2 = (i + 1) % wire0.size
                val a0 = wire0[i]; val a1 = wire0[i2]; val b0 = innerW[i]; val b1 = innerW[i2]
                for (sd in listOf(1f, -1f)) {
                    val oo = sd * fd / 2
                    cf(listOf(q(a0.first, oo, a0.second), q(a1.first, oo, a1.second), q(b1.first, oo, b1.second), q(b0.first, oo, b0.second)), o.mat, 0, o.tint)
                }
                cf(listOf(q(b0.first, fd / 2, b0.second), q(b1.first, fd / 2, b1.second), q(b1.first, -fd / 2, b1.second), q(b0.first, -fd / 2, b0.second)), o.mat, 0, o.tint)
            }

            val sAi = sp.a + fw; val sEi = sp.e - fw
            val zb = sp.sill + bf; val zt = sp.top - fw
            val iw = sEi - sAi; val ih = zt - zb
            val mid = (sp.a + sp.e) / 2
            if (isDoor) {
                // vantail plein : deux faces (bois en fil vertical), panneaux en relief, poignée, charnières, seuil
                for (sd in listOf(1f, -1f)) {
                    val oo = sd * 0.02f
                    val mp = if (sd > 0) listOf(q(sAi, oo, zb), q(sEi, oo, zb), q(sEi, oo, zt), q(sAi, oo, zt))
                             else listOf(q(sEi, oo, zb), q(sAi, oo, zb), q(sAi, oo, zt), q(sEi, oo, zt))
                    val uvv = if (sd > 0) floatArrayOf(0f, 0f, 0f, iw, ih, iw, ih, 0f) else floatArrayOf(0f, iw, 0f, 0f, ih, 0f, ih, iw)
                    cf(innerW.map { q(it.first, oo, it.second) }, o.mat, 0, o.tint, solid = false, uv = uvv, map = mp)
                }
                if (o.shape == OShape.RECT && (o.mat == Mat.BOIS || o.mat == Mat.PVC) && iw > 0.5f && ih > 1.2f) {
                    val m = 0.11f
                    val cols = if (iw > 0.65f) 2 else 1
                    val pw = (iw - 2 * m - (cols - 1) * 0.09f) / cols
                    for (cI in 0 until cols) {
                        val s0 = sAi + m + cI * (pw + 0.09f); val s1 = s0 + pw
                        for ((z0, z1) in listOf((zb + 0.10f) to (zb + ih * 0.52f), (zb + ih * 0.58f) to (zt - 0.10f))) {
                            box(s0, s1, z0, z1, 0.02f, 0.031f, o.mat, 0xFFDADADA.toInt())
                            box(s0, s1, z0, z1, -0.031f, -0.02f, o.mat, 0xFFDADADA.toInt())
                        }
                    }
                }
                val hingeLow = !o.flipHinge
                val hs = if (hingeLow) sEi - 0.09f else sAi + 0.09f
                val hz = min(zb + 1.0f, zt - 0.2f)
                for (sd in listOf(1f, -1f)) {
                    val a0 = if (sd > 0) 0.02f else -0.037f
                    box(hs - 0.025f, hs + 0.025f, hz - 0.08f, hz + 0.08f, a0, a0 + 0.017f, Mat.ACIER, -1)
                    val l0 = if (sd > 0) 0.037f else -0.057f
                    val sa = if (hingeLow) hs - 0.11f else hs; val sb = if (hingeLow) hs else hs + 0.11f
                    box(sa, sb, hz - 0.01f, hz + 0.01f, l0, l0 + 0.02f, Mat.ACIER, -1)
                }
                if (o.shape == OShape.RECT) {
                    val sh = if (hingeLow) sAi - 0.004f else sEi - 0.012f
                    for (zz in listOf(zb + 0.2f, (zb + zt) / 2, zt - 0.2f)) box(sh, sh + 0.016f, zz - 0.05f, zz + 0.05f, -0.03f, 0.03f, Mat.ACIER, 0xFF9E9E9E.toInt())
                }
                if (floor) box(sp.a, sp.e, 0f, 0.02f, -hw, hw, Mat.BETON, -1)
            } else {
                // vitrage, ouvrants, traverse, reflet
                cf(innerW.map { q(it.first, 0f, it.second) }, null, 0x887FB8E6.toInt(), -1)
                val bo = fd * 0.35f
                when (o.shape) {
                    OShape.RECT -> {
                        val nS = when { iw < 0.7f -> 1; iw < 1.9f -> 2; iw < 3.0f -> 3; else -> 4 }
                        for (k in 1 until nS) { val s = sAi + iw * k / nS; box(s - 0.025f, s + 0.025f, zb, zt, -bo, bo, o.mat, o.tint) }
                        if (ih > 1.55f) { val z = zb + ih * 0.7f; box(sAi, sEi, z - 0.025f, z + 0.025f, -bo, bo, o.mat, o.tint) }
                        val p0 = sAi + 0.12f * iw; val p1 = sAi + 0.28f * iw; val shift = 0.32f * iw
                        cf(listOf(q(p0, 0.004f, zb), q(p1, 0.004f, zb), q(p1 + shift, 0.004f, zt), q(p0 + shift, 0.004f, zt)), null, 0x2EFFFFFF.toInt(), -1)
                    }
                    OShape.ARCH -> if (iw > 0.6f) box(mid - 0.02f, mid + 0.02f, zb, zt - 0.01f, -bo, bo, o.mat, o.tint)
                    OShape.ROUND -> {
                        val rr = (sp.top - sp.sill) / 2 - fw; val cz = sp.sill + (sp.top - sp.sill) / 2
                        if (rr > 0.05f) {
                            box(mid - 0.02f, mid + 0.02f, cz - rr, cz + rr, -bo, bo, o.mat, o.tint)
                            box(mid - rr, mid + rr, cz - 0.02f, cz + 0.02f, -bo, bo, o.mat, o.tint)
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ escaliers 3D
    /** Barre de section carrée entre deux points (x, y, z) en repère plan. */
    private fun bar3(f: MutableList<Face>, a: FloatArray, b: FloatArray, half: Float, col: Int, caps: Boolean = true) {
        val ex = b[0] - a[0]; val ey = b[1] - a[1]; val ez = b[2] - a[2]
        val len = sqrt(ex * ex + ey * ey + ez * ez)
        if (len < 1e-4f) return
        val ux = ex / len; val uy = ey / len; val uz = ez / len
        val rx = if (abs(uz) > 0.95f) 1f else 0f; val rz = if (abs(uz) > 0.95f) 0f else 1f
        var n1x = uy * rz; var n1y = uz * rx - ux * rz; var n1z = -uy * rx
        val nl = sqrt(n1x * n1x + n1y * n1y + n1z * n1z).coerceAtLeast(1e-6f)
        n1x /= nl; n1y /= nl; n1z /= nl
        val n2x = uy * n1z - uz * n1y; val n2y = uz * n1x - ux * n1z; val n2z = ux * n1y - uy * n1x
        val sg = arrayOf(floatArrayOf(-1f, -1f), floatArrayOf(1f, -1f), floatArrayOf(1f, 1f), floatArrayOf(-1f, 1f))
        fun pt(base: FloatArray, k: Int) = W(base[0] + (n1x * sg[k][0] + n2x * sg[k][1]) * half,
            base[1] + (n1y * sg[k][0] + n2y * sg[k][1]) * half, base[2] + (n1z * sg[k][0] + n2z * sg[k][1]) * half)
        for (i in 0 until 4) { val j = (i + 1) % 4; f += Face(listOf(pt(a, i), pt(a, j), pt(b, j), pt(b, i)), color = col) }
        if (caps) {
            f += Face(listOf(pt(a, 0), pt(a, 1), pt(a, 2), pt(a, 3)), color = col)
            f += Face(listOf(pt(b, 0), pt(b, 1), pt(b, 2), pt(b, 3)), color = col)
        }
    }

    private fun addStair3d(f: MutableList<Face>, st: Stair) {
        val g = stairGeo(st)
        val rr = Math.toRadians(st.rot.toDouble()); val cr = cos(rr).toFloat(); val sr = sin(rr).toFloat()
        fun wx(u: Float, v: Float) = st.x + u * cr - v * sr
        fun wy(u: Float, v: Float) = st.y + u * sr + v * cr
        for (t in g.treads) {
            val n = t.pts.size / 2
            val xs = FloatArray(n) { wx(t.pts[2 * it], t.pts[2 * it + 1]) }
            val ys = FloatArray(n) { wy(t.pts[2 * it], t.pts[2 * it + 1]) }
            val top = (0 until n).map { W(xs[it], ys[it], t.z) }
            val refN = if (n <= 4) n else 3
            val uvTop = FloatArray(2 * refN) { if (it % 2 == 0) xs[it / 2] else ys[it / 2] }
            f += Face(top, mat = st.mat, uv = uvTop, tint = st.tint, map = if (n <= 4) null else top.take(3))
            if (t.z0 > 0.001f) f += Face((0 until n).map { W(xs[it], ys[it], t.z0) }, mat = st.mat, uv = uvTop, tint = st.tint, map = if (n <= 4) null else top.take(3).map { floatArrayOf(it[0], it[1], t.z0) })
            var acc = 0f
            for (k in 0 until n) {
                val k2 = (k + 1) % n
                val len = hypot(xs[k2] - xs[k], ys[k2] - ys[k])
                val lw = t.low[k]
                if (lw < t.z - 0.004f) {
                    f += Face(listOf(W(xs[k], ys[k], lw), W(xs[k2], ys[k2], lw), W(xs[k2], ys[k2], t.z), W(xs[k], ys[k], t.z)),
                        mat = st.mat, uv = floatArrayOf(acc, lw, acc + len, lw, acc + len, t.z, acc, t.z), tint = st.tint)
                }
                acc += len
            }
        }
        g.pole?.let { pl ->
            val pts = (0 until 12).map { k -> val a = 2 * PI * k / 12; (wx(pl[0], pl[1]) + pl[2] * cos(a).toFloat()) to (wy(pl[0], pl[1]) + pl[2] * sin(a).toFloat()) }
            extrude(f, pts, 0f, pl[3], Mat.ACIER, -1, 0f)
        }
        if (st.rail && !st.kind.entry) {
            val wood = 0xFF6D4C41.toInt(); val metal = 0xFF455A64.toInt()
            for (rl in g.rails) {
                val m = rl.size / 3
                val pt = Array(m) { floatArrayOf(wx(rl[3 * it], rl[3 * it + 1]), wy(rl[3 * it], rl[3 * it + 1]), rl[3 * it + 2]) }
                for (i in 0 until m - 1) {
                    bar3(f, pt[i], pt[i + 1], 0.03f, wood)
                    val len = sqrt((pt[i + 1][0] - pt[i][0]).let { it * it } + (pt[i + 1][1] - pt[i][1]).let { it * it } + (pt[i + 1][2] - pt[i][2]).let { it * it })
                    val nb = max(1, ceil(len / 0.16f).toInt())
                    for (k in 0..nb) {
                        if (k == nb && i < m - 2) continue
                        val tt = k.toFloat() / nb
                        val x = pt[i][0] + (pt[i + 1][0] - pt[i][0]) * tt; val y = pt[i][1] + (pt[i + 1][1] - pt[i][1]) * tt
                        val z = pt[i][2] + (pt[i + 1][2] - pt[i][2]) * tt
                        val post = (k == 0 && i == 0) || (k == nb && i == m - 2)
                        bar3(f, floatArrayOf(x, y, z - 0.9f), floatArrayOf(x, y, z), if (post) 0.028f else 0.012f, metal, false)
                    }
                }
            }
        }
    }

    private fun buildFaces(p: Project, b: FloatArray): List<Face> {
        val f = ArrayList<Face>()
        val g = 4f
        f += Face(listOf(W(b[0] - g, b[1] - g, -0.01f), W(b[2] + g, b[1] - g, -0.01f), W(b[2] + g, b[3] + g, -0.01f), W(b[0] - g, b[3] + g, -0.01f)), 0xFFC9D6BE.toInt(), 1000f)
        for (wl in p.walls) addWall3d(f, p, wl)
        for (col in p.columns) {
            val hx = col.size / 2; val hy = col.depth / 2
            val c = floatArrayOf(col.x - hx, col.y - hy, col.x + hx, col.y - hy, col.x + hx, col.y + hy, col.x - hx, col.y + hy)
            shadow(f, c, col.h)
            if (col.round) {
                val pts = (0 until 14).map { k ->
                    val a = 2 * PI * k / 14
                    (col.x + hx * cos(a).toFloat()) to (col.y + hy * sin(a).toFloat())
                }
                extrude(f, pts, 0f, col.h, col.mat, col.tint, 0f)
            } else {
                prism(f, c, floatArrayOf(0f, col.size, col.size, 0f), floatArrayOf(0f, 0f, col.depth, col.depth), 0f, col.h, col.mat, col.tint)
            }
        }
        for (sl in p.slabs) if (sl.pts.size >= 3) addSlab(f, sl)
        for (st in p.stairs) addStair3d(f, st)
        for (dc in p.decos) addDeco(f, dc)
        roofFaces(f, p, b, p.walls.maxOfOrNull { it.h } ?: 2.5f)
        return f
    }

    /** yaw/pitch en radians. ortho=true → vue de façade orthographique. */
    fun view3d(c: Canvas, p: Project, w: Float, h: Float, yaw: Float, pitch: Float, zoom: Float, ortho: Boolean) {
        c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, 0xFF8DB9E4.toInt(), 0xFFEAF1F7.toInt(), Shader.TileMode.CLAMP) })
        val b = p.bounds()
        val cx = (b[0] + b[2]) / 2; val cy = -(b[1] + b[3]) / 2
        val ext = max(max(b[2] - b[0], b[3] - b[1]), 4f) + (if (p.roof.enabled) 2 * p.roof.overhang else 0f)
        val maxH = (p.walls.maxOfOrNull { it.h } ?: 2.5f) + roofRise(p, b)
        val cz = maxH / 2
        val cY = cos(yaw); val sY = sin(yaw); val cP = cos(pitch); val sP = sin(pitch)
        val dist = ext * 3f
        val s0 = if (ortho) min(w / (ext * 1.3f), h / (maxH * 2.5f)) * zoom else min(w, h) / (ext * 1.6f) * zoom
        val f = s0 * dist
        fun tr(v: FloatArray): FloatArray {
            val x = v[0] - cx; val y = v[1] - cy; val z = v[2] - cz
            val rx = x * cY - y * sY; val ry = x * sY + y * cY
            val up = z * cP + ry * sP; val dep = ry * cP - z * sP
            val k = if (ortho) s0 else f / (dist + dep)
            return floatArrayOf(w / 2 + rx * k, h / 2 - up * k, dep)
        }
        val lx = 0.35f; val ly = -0.5f; val lz = 0.8f
        val ll = sqrt(lx * lx + ly * ly + lz * lz)
        val faces = buildFaces(p, b)
        val nF = faces.size
        val tp = ArrayList<List<FloatArray>>(nF)
        val rp = ArrayList<List<FloatArray>>(nF)
        val keys = FloatArray(nF)
        for ((i, fc) in faces.withIndex()) {
            val pts = fc.v.map { tr(it) }
            tp.add(pts)
            val mp = fc.map
            val ref = if (mp != null) mp.map { tr(it) } else pts
            rp.add(ref)
            keys[i] = ref.map { it[2] }.average().toFloat() + fc.bias
        }
        // le contenu d'une ouverture (cadre, vantail, vitrage…) est toujours dessiné après les morceaux de mur voisins
        for ((i, fc) in faces.withIndex()) {
            val af = fc.after ?: continue
            var mn = Float.MAX_VALUE
            for (j in af) mn = min(mn, keys[j])
            if (mn < Float.MAX_VALUE) keys[i] = min(keys[i], mn - 0.001f)
        }
        val order = faces.indices.sortedByDescending { keys[it] }
        val edge = paint(0x22000000, Paint.Style.STROKE, 1f)
        val clipCache = java.util.IdentityHashMap<List<FloatArray>, Path>()
        fun polyPath(pts: List<FloatArray>) = Path().apply {
            moveTo(pts[0][0], pts[0][1]); for (i in 1 until pts.size) lineTo(pts[i][0], pts[i][1]); close()
        }
        fun clipFor(fc: Face): Path? {
            val ca = fc.clipA ?: return null
            val cb = fc.clipB ?: return null
            clipCache[ca]?.let { return it }
            val ta = ca.map { tr(it) }; val tb = cb.map { tr(it) }
            val da = ta.map { it[2] }.average(); val db = tb.map { it[2] }.average()
            val pa = polyPath(if (da <= db) ta else tb)
            clipCache[ca] = pa
            return pa
        }
        for (i in order) {
            val fc = faces[i]
            val pts = tp[i]; val ref = rp[i]
            val r3 = fc.map ?: fc.v
            val a = r3[0]; val bb = r3[1]; val cc = r3[2]
            val ux = bb[0] - a[0]; val uy = bb[1] - a[1]; val uz = bb[2] - a[2]
            val vx = cc[0] - a[0]; val vy = cc[1] - a[1]; val vz = cc[2] - a[2]
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            nx /= nl; ny /= nl; nz /= nl
            val sh = 0.6f + 0.4f * abs((nx * lx + ny * ly + nz * lz) / ll)
            val path = polyPath(pts)
            if (fc.holes.isNotEmpty()) {
                path.fillType = Path.FillType.EVEN_ODD
                for (hl in fc.holes) {
                    val hp = hl.map { tr(it) }
                    path.moveTo(hp[0][0], hp[0][1]); for (k in 1 until hp.size) path.lineTo(hp[k][0], hp[k][1]); path.close()
                }
            }
            val cp = clipFor(fc)
            if (cp != null) { c.save(); c.clipPath(cp) }
            val m = fc.mat; val uv = fc.uv
            val opaque = m != null || Color.alpha(fc.color) == 255
            var drawn = false
            if (m != null && uv != null && !fc.solid && ref.size <= 4 && uv.size >= 2 * ref.size) {
                val n = ref.size
                val k = Textures.S / m.tileM
                val src = FloatArray(2 * n) { uv[it] * k }
                val dst = FloatArray(2 * n) { ref[it / 2][it % 2] }
                val mx = Matrix()
                if (mx.setPolyToPoly(src, 0, dst, 0, n)) {
                    val shader = BitmapShader(Textures.get(m), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    shader.setLocalMatrix(mx)
                    val tpnt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.shader = shader; isFilterBitmap = true
                        colorFilter = LightingColorFilter(Color.rgb(
                            (Color.red(fc.tint) * sh).toInt().coerceIn(0, 255),
                            (Color.green(fc.tint) * sh).toInt().coerceIn(0, 255),
                            (Color.blue(fc.tint) * sh).toInt().coerceIn(0, 255)), 0)
                        // le léger contour de même teinte referme les jointures entre morceaux voisins
                        style = Paint.Style.FILL_AND_STROKE; strokeWidth = 0.8f; strokeJoin = Paint.Join.ROUND
                    }
                    c.drawPath(path, tpnt); drawn = true
                }
            }
            if (!drawn) {
                val base = if (m != null) m.base else fc.color
                val tn = if (m != null) fc.tint else -1
                val col = Color.argb(
                    if (m != null) 255 else Color.alpha(base),
                    (Color.red(base) * sh * Color.red(tn) / 255f).toInt().coerceIn(0, 255),
                    (Color.green(base) * sh * Color.green(tn) / 255f).toInt().coerceIn(0, 255),
                    (Color.blue(base) * sh * Color.blue(tn) / 255f).toInt().coerceIn(0, 255))
                val pt = paint(col, if (opaque) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL, 0.8f)
                pt.strokeJoin = Paint.Join.ROUND
                c.drawPath(path, pt)
            }
            if (!fc.noEdge) c.drawPath(path, edge)
            if (cp != null) c.restore()
        }
    }
}
