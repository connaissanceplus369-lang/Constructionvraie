package com.archiplan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Géométrie de la sélection par zone (rectangle tendu au doigt) : un élément est « dedans » si tous ses points sont dans le rectangle,
 * « touché » si une partie de son contour traverse le rectangle ou si le rectangle est posé dessus.
 */
object Zones {
    /** Rectangle normalisé (x0 ≤ x1, y0 ≤ y1). */
    class Rect(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        fun has(x: Float, y: Float) = x >= x0 && x <= x1 && y >= y0 && y <= y1
    }

    fun rect(ax: Float, ay: Float, bx: Float, by: Float) = Rect(min(ax, bx), min(ay, by), max(ax, bx), max(ay, by))

    /** Tous les points sont dans le rectangle. */
    fun inside(r: Rect, pts: List<Pair<Float, Float>>): Boolean = pts.isNotEmpty() && pts.all { r.has(it.first, it.second) }

    /** Le segment (ax,ay)-(bx,by) traverse ou touche le rectangle (méthode de Liang–Barsky). */
    fun segTouches(r: Rect, ax: Float, ay: Float, bx: Float, by: Float): Boolean {
        var t0 = 0f; var t1 = 1f
        val dx = bx - ax; val dy = by - ay
        fun clip(p: Float, q: Float): Boolean {
            if (abs(p) < 1e-9f) return q >= 0f
            val u = q / p
            if (p < 0f) { if (u > t1) return false; if (u > t0) t0 = u }
            else { if (u < t0) return false; if (u < t1) t1 = u }
            return true
        }
        return clip(-dx, ax - r.x0) && clip(dx, r.x1 - ax) && clip(-dy, ay - r.y0) && clip(dy, r.y1 - ay)
    }

    private fun polyHas(pts: List<Pair<Float, Float>>, x: Float, y: Float): Boolean {
        var c = false; var j = pts.size - 1
        for (i in pts.indices) {
            val xi = pts[i].first; val yi = pts[i].second; val xj = pts[j].first; val yj = pts[j].second
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    /** Une partie du contour est dans le rectangle ; pour une forme fermée, le rectangle posé en entier sur la forme compte aussi. */
    fun touches(r: Rect, pts: List<Pair<Float, Float>>, closed: Boolean): Boolean {
        if (pts.isEmpty()) return false
        if (pts.any { r.has(it.first, it.second) }) return true
        val n = pts.size
        val last = if (closed && n >= 3) n else n - 1
        for (i in 0 until last) {
            val a = pts[i]; val b = pts[(i + 1) % n]
            if (segTouches(r, a.first, a.second, b.first, b.second)) return true
        }
        return closed && n >= 3 && polyHas(pts, (r.x0 + r.x1) / 2f, (r.y0 + r.y1) / 2f)
    }

    /** Rectangle tourné de w × d centré en (cx, cy), angle en degrés : ses quatre coins. */
    fun box(cx: Float, cy: Float, w: Float, d: Float, deg: Float = 0f): List<Pair<Float, Float>> {
        val a = Math.toRadians(deg.toDouble()); val c = Math.cos(a).toFloat(); val s = Math.sin(a).toFloat()
        fun pt(u: Float, v: Float) = (cx + u * c - v * s) to (cy + u * s + v * c)
        return listOf(pt(-w / 2, -d / 2), pt(w / 2, -d / 2), pt(w / 2, d / 2), pt(-w / 2, d / 2))
    }

    /** Les quatre coins d'un mur (axe de (ax,ay) à (bx,by), épaisseur t). */
    fun wallBox(ax: Float, ay: Float, bx: Float, by: Float, t: Float): List<Pair<Float, Float>> {
        val l = Math.hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
        if (l < 1e-6f) return listOf(ax to ay)
        val nx = -(by - ay) / l * t / 2; val ny = (bx - ax) / l * t / 2
        return listOf((ax + nx) to (ay + ny), (bx + nx) to (by + ny), (bx - nx) to (by - ny), (ax - nx) to (ay - ny))
    }
}
