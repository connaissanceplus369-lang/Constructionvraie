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
            if (o.type == OType.DOOR) {
                val hx = sx(x1); val hy = sy(y1); val r = o.w * s
                c.drawLine(hx, hy, sx(x1 - dy * o.w), sy(y1 + dx * o.w), darkP)
                c.drawArc(RectF(hx - r, hy - r, hx + r, hy + r), Math.toDegrees(atan2(dy, dx).toDouble()).toFloat(), 90f, false, line)
            } else {
                c.drawLine(sx(x1), sy(y1), sx(x2), sy(y2), line)
                c.drawPath(quad(gap), darkP)
            }
            if (Sel.O(o.id) in sels) c.drawPath(quad(gap), hi)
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
        val mat: Mat? = null, val uv: FloatArray? = null, val tint: Int = -1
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

    private fun buildFaces(p: Project, b: FloatArray): List<Face> {
        val f = ArrayList<Face>()
        val g = 4f
        f += Face(listOf(W(b[0] - g, b[1] - g, -0.01f), W(b[2] + g, b[1] - g, -0.01f), W(b[2] + g, b[3] + g, -0.01f), W(b[0] - g, b[3] + g, -0.01f)), 0xFFC9D6BE.toInt(), 1000f)
        for (wl in p.walls) {
            shadow(f, corners(p, wl), wl.h)
            val l = wl.len.coerceAtLeast(1e-4f)
            val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
            fun px(s: Float) = wl.ax + dx * s
            fun py(s: Float) = wl.ay + dy * s
            val en = p.ends(wl)
            fun wbox(s0: Float, s1: Float, z0: Float, z1: Float, th: Float, mat: Mat, tint: Int, bias: Float = 0f) {
                val nx = -dy * th / 2; val ny = dx * th / 2
                val body = th >= wl.t - 1e-4f
                val st = body && s0 <= 1e-4f
                val ed = body && s1 >= l - 1e-4f
                val a0L = s0 + (if (st) en[0] else 0f); val a0R = s0 + (if (st) en[1] else 0f)
                val a1L = s1 + (if (ed) en[2] else 0f); val a1R = s1 + (if (ed) en[3] else 0f)
                val c = floatArrayOf(px(a0L) + nx, py(a0L) + ny, px(a1L) + nx, py(a1L) + ny, px(a1R) - nx, py(a1R) - ny, px(a0R) - nx, py(a0R) - ny)
                prism(f, c, floatArrayOf(a0L, a1L, a1R, a0R), floatArrayOf(0f, 0f, th, th), z0, z1, mat, tint, bias)
            }
            var cur = 0f
            for (o in p.openings.filter { it.wallId == wl.id }.sortedBy { it.t }) {
                val a = o.t * l - o.w / 2; val e = o.t * l + o.w / 2; val top = o.sill + o.h
                if (o.shape != OShape.RECT) {
                    if (a > cur + 1e-3f) wbox(cur, a, 0f, wl.h, wl.t, wl.mat, wl.tint)
                    val rr = o.w / 2; val mid = (a + e) / 2
                    val hTot = if (o.shape == OShape.ARCH) max(o.h, rr + 0.1f) else o.w
                    val cz = if (o.shape == OShape.ARCH) o.sill + hTot - rr else o.sill + rr
                    val n = 14
                    for (i in 0 until n) {
                        val s0 = a + o.w * i / n; val s1 = a + o.w * (i + 1) / n
                        val dxm = ((s0 + s1) / 2 - mid).coerceIn(-rr, rr)
                        val hh = sqrt(max(rr * rr - dxm * dxm, 0f))
                        val zl = if (o.shape == OShape.ARCH) o.sill else cz - hh
                        val zh = min(cz + hh, wl.h)
                        if (zl > 0.01f) wbox(s0, s1, 0f, zl, wl.t, wl.mat, wl.tint)
                        if (zh < wl.h - 0.01f) wbox(s0, s1, zh, wl.h, wl.t, wl.mat, wl.tint)
                    }
                    val prof = ArrayList<Pair<Float, Float>>()
                    if (o.shape == OShape.ARCH) {
                        prof.add(a to o.sill); prof.add(e to o.sill)
                        for (k in 0..16) { val th = PI * k / 16; prof.add((mid + rr * cos(th).toFloat()) to (cz + rr * sin(th).toFloat())) }
                    } else {
                        for (k in 0 until 24) { val th = 2 * PI * k / 24; prof.add((mid + rr * cos(th).toFloat()) to (cz + rr * sin(th).toFloat())) }
                    }
                    for (k in 1 until prof.size - 1) {
                        val p0 = prof[0]; val p1 = prof[k]; val p2 = prof[k + 1]
                        val pts3 = listOf(W(px(p0.first), py(p0.first), p0.second), W(px(p1.first), py(p1.first), p1.second), W(px(p2.first), py(p2.first), p2.second))
                        if (o.type == OType.WINDOW) f += Face(pts3, 0x887FB8E6.toInt(), -0.1f)
                        else f += Face(pts3, bias = -0.1f, mat = o.mat, uv = floatArrayOf(p0.first - a, p0.second, p1.first - a, p1.second, p2.first - a, p2.second), tint = o.tint)
                    }
                    cur = max(cur, e)
                    continue
                }
                if (a > cur + 1e-3f) wbox(cur, a, 0f, wl.h, wl.t, wl.mat, wl.tint)
                if (o.sill > 0.01f) wbox(a, e, 0f, o.sill, wl.t, wl.mat, wl.tint)
                if (top < wl.h - 0.01f) wbox(a, e, top, wl.h, wl.t, wl.mat, wl.tint)
                val fw = 0.06f; val ft = wl.t * 0.6f
                wbox(a, a + fw, o.sill, top, ft, o.mat, o.tint); wbox(e - fw, e, o.sill, top, ft, o.mat, o.tint)
                wbox(a + fw, e - fw, top - fw, top, ft, o.mat, o.tint)
                if (o.type == OType.WINDOW) {
                    wbox(a + fw, e - fw, o.sill, o.sill + fw, ft, o.mat, o.tint)
                    if (o.w > 1.0f) wbox((a + e) / 2 - fw / 2, (a + e) / 2 + fw / 2, o.sill, top, ft, o.mat, o.tint)
                    f += Face(listOf(W(px(a + fw), py(a + fw), o.sill + fw), W(px(e - fw), py(e - fw), o.sill + fw), W(px(e - fw), py(e - fw), top - fw), W(px(a + fw), py(a + fw), top - fw)), 0x887FB8E6.toInt(), -0.1f)
                } else {
                    val dw = o.w - 2 * fw
                    f += Face(listOf(W(px(a + fw), py(a + fw), 0f), W(px(e - fw), py(e - fw), 0f), W(px(e - fw), py(e - fw), top - fw), W(px(a + fw), py(a + fw), top - fw)),
                        bias = -0.1f, mat = o.mat, uv = floatArrayOf(0f, 0f, dw, 0f, dw, top - fw, 0f, top - fw), tint = o.tint)
                }
                cur = max(cur, e)
            }
            if (l > cur + 1e-3f) wbox(cur, l, 0f, wl.h, wl.t, wl.mat, wl.tint)
            fun hbeam(zTop: Float, dia: Float) {
                val rb = dia / 2; val zc = zTop - rb; val nb = 8
                fun bp(s: Float, k: Int): FloatArray {
                    val an = 2 * PI * k / nb
                    val off = rb * cos(an).toFloat()
                    return W(px(s) - dy * off, py(s) + dx * off, zc + rb * sin(an).toFloat())
                }
                for (k in 0 until nb) {
                    f += Face(listOf(bp(0f, k), bp(l, k), bp(l, k + 1), bp(0f, k + 1)), bias = -0.02f, mat = wl.chainMat,
                        uv = floatArrayOf(0f, k * rb, l, k * rb, l, (k + 1) * rb, 0f, (k + 1) * rb), tint = -1)
                }
                for (k in 1 until nb - 1) {
                    f += Face(listOf(bp(0f, 0), bp(0f, k), bp(0f, k + 1)), bias = -0.02f, mat = wl.chainMat, uv = floatArrayOf(0f, 0f, rb, 0f, 0f, rb), tint = -1)
                    f += Face(listOf(bp(l, 0), bp(l, k), bp(l, k + 1)), bias = -0.02f, mat = wl.chainMat, uv = floatArrayOf(0f, 0f, rb, 0f, 0f, rb), tint = -1)
                }
            }
            if (wl.chainH > 0.01f) { if (wl.chainRound) hbeam(wl.h, wl.chainH) else wbox(0f, l, wl.h - wl.chainH, wl.h, wl.t + wl.chainExtra, wl.chainMat, -1, -0.02f) }
            if (wl.chainBotH > 0.01f) { if (wl.chainRound) hbeam(wl.chainBotH, wl.chainBotH) else wbox(0f, l, 0f, wl.chainBotH, wl.t + wl.chainExtra, wl.chainMat, -1, -0.02f) }
        }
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
        val items = buildFaces(p, b).map { fc ->
            val pts = fc.v.map { tr(it) }
            Triple(fc, pts, pts.map { it[2] }.average().toFloat() + fc.bias)
        }.sortedByDescending { it.third }
        val edge = paint(0x22000000, Paint.Style.STROKE, 1f)
        for ((fc, pts, _) in items) {
            val a = fc.v[0]; val bb = fc.v[1]; val cc = fc.v[2]
            val ux = bb[0] - a[0]; val uy = bb[1] - a[1]; val uz = bb[2] - a[2]
            val vx = cc[0] - a[0]; val vy = cc[1] - a[1]; val vz = cc[2] - a[2]
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            nx /= nl; ny /= nl; nz /= nl
            val sh = 0.6f + 0.4f * abs((nx * lx + ny * ly + nz * lz) / ll)
            val path = Path().apply {
                moveTo(pts[0][0], pts[0][1]); for (i in 1 until pts.size) lineTo(pts[i][0], pts[i][1]); close()
            }
            val m = fc.mat; val uv = fc.uv
            var drawn = false
            if (m != null && uv != null && pts.size <= 4) {
                val n = pts.size
                val k = Textures.S / m.tileM
                val src = FloatArray(2 * n) { uv[it] * k }
                val dst = FloatArray(2 * n) { pts[it / 2][it % 2] }
                val mx = Matrix()
                if (mx.setPolyToPoly(src, 0, dst, 0, n)) {
                    val shader = BitmapShader(Textures.get(m), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    shader.setLocalMatrix(mx)
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.shader = shader; isFilterBitmap = true
                        colorFilter = LightingColorFilter(Color.rgb(
                            (Color.red(fc.tint) * sh).toInt().coerceIn(0, 255),
                            (Color.green(fc.tint) * sh).toInt().coerceIn(0, 255),
                            (Color.blue(fc.tint) * sh).toInt().coerceIn(0, 255)), 0)
                    }
                    c.drawPath(path, tp); drawn = true
                }
            }
            if (!drawn) {
                val base = if (m != null) m.base else fc.color
                val col = Color.argb(
                    if (m != null) 255 else Color.alpha(base),
                    (Color.red(base) * sh).toInt().coerceIn(0, 255),
                    (Color.green(base) * sh).toInt().coerceIn(0, 255),
                    (Color.blue(base) * sh).toInt().coerceIn(0, 255))
                c.drawPath(path, paint(col))
            }
            c.drawPath(path, edge)
        }
    }
}
