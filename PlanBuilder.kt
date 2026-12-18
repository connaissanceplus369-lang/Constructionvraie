package com.archiplan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Conversion du résultat de PlanVision (pixels) en plan à l'échelle (mètres).
 * Module sans dépendance Android.
 */

class BuiltWall(val ax: Float, val ay: Float, val bx: Float, val by: Float, val t: Float)

/** Ouverture : mur (index), position t (0..1 le long du mur), largeur en mètres. */
class BuiltOpening(val wall: Int, val t: Float, val w: Float, val window: Boolean)

/** Poteau : centre et dimensions en mètres. */
class BuiltColumn(val x: Float, val y: Float, val size: Float, val depth: Float, val round: Boolean)

/** Meuble : type (nom de DecoType), centre, dimensions et rotation (degrés). */
class BuiltDeco(val type: String, val x: Float, val y: Float, val w: Float, val d: Float, val rot: Float)

class BuiltPlan(
    val walls: List<BuiltWall>, val openings: List<BuiltOpening>,
    val columns: List<BuiltColumn>, val decos: List<BuiltDeco>,
    val widthM: Float, val depthM: Float
)

object PlanBuilder {
    private fun r2(v: Float) = (v * 100).roundToInt() / 100f
    private fun r5(v: Float) = (v * 20).roundToInt() / 20f

    /** Largeur et profondeur de la construction en pixels (faces extérieures des murs). */
    fun sizePx(scan: PlanScan): FloatArray {
        val e = scan.extents()
        return floatArrayOf(e[2] - e[0], e[3] - e[1])
    }

    /** Mètres par pixel d'après une largeur totale connue. */
    fun scaleForWidth(scan: PlanScan, widthM: Float): Float {
        val s = sizePx(scan)
        return if (s[0] > 1f) widthM / s[0] else 0.01f
    }

    /** Mètres par pixel d'après la longueur connue d'un mur (de bout en bout). */
    fun scaleForWall(scan: PlanScan, wallIndex: Int, lengthM: Float): Float {
        val w = scan.walls.getOrNull(wallIndex) ?: return defaultScale(scan)
        val len = w.b - w.a + w.t
        return if (len > 1f) lengthM / len else defaultScale(scan)
    }

    private fun median(v: MutableList<Float>): Float { v.sort(); return v[v.size / 2] }

    /**
     * Mesure choisie automatiquement quand rien n'est indiqué : on s'appuie sur ce qui a une taille
     * courante dans une maison (portes ≈ 0,80 m, fenêtres ≈ 1,20 m, murs ≈ 15 cm), puis on garde
     * une maison de taille plausible. La personne ajuste ensuite les mesures elle-même.
     */
    fun defaultScale(scan: PlanScan): Float {
        val doors = ArrayList<Float>()
        val wins = ArrayList<Float>()
        for (o in scan.openings) { val g = o.to - o.from; if (g > 4f) { if (o.window) wins.add(g) else doors.add(g) } }
        val logs = ArrayList<Double>(); val weights = ArrayList<Double>()
        if (doors.size >= 2) { logs.add(Math.log((0.80f / median(doors)).toDouble())); weights.add(2.0) }
        if (wins.size >= 2) { logs.add(Math.log((1.20f / median(wins)).toDouble())); weights.add(1.0) }
        if (logs.isEmpty() && scan.thick > 1f) { logs.add(Math.log((0.15f / scan.thick).toDouble())); weights.add(1.0) }
        var s = if (logs.isEmpty()) 0.012f else {
            var sum = 0.0; var ws = 0.0
            for (i in logs.indices) { sum += logs[i] * weights[i]; ws += weights[i] }
            Math.exp(sum / ws).toFloat()
        }
        // une maison fait en général entre 5 et 18 m sur son grand côté
        val sz = sizePx(scan)
        val longest = max(sz[0], sz[1])
        if (longest > 1f) {
            val m = longest * s
            if (m < 5f) s = 5f / longest else if (m > 18f) s = 18f / longest
            // largeur arrondie au demi-mètre : la mesure affichée paraît choisie, pas bricolée
            val wide = max(1f, (sz[0] * s * 2f).roundToInt() / 2f)
            if (sz[0] > 1f) s = wide / sz[0]
        }
        return s
    }

    /** Longueur d'un mur en pixels, de bout en bout. */
    fun wallLengthPx(scan: PlanScan, i: Int): Float {
        val w = scan.walls.getOrNull(i) ?: return 0f
        return w.b - w.a + w.t
    }

    /** Construit le plan à l'échelle ; (baseX, baseY) = coin haut-gauche de l'ensemble, en mètres. */
    fun build(scan: PlanScan, scale: Float, baseX: Float, baseY: Float, withItems: Boolean): BuiltPlan {
        val e = scan.extents()
        var mx = e[0]; var my = e[1]
        for (c in scan.columns) { mx = min(mx, c.x0); my = min(my, c.y0) }
        if (withItems) for (c in scan.items) { mx = min(mx, c.x0); my = min(my, c.y0) }
        fun px(v: Float) = r2(baseX + (v - mx) * scale)
        fun py(v: Float) = r2(baseY + (v - my) * scale)
        // murs au demi-décimètre près : les angles se ferment et les murs parallèles restent alignés
        fun qx(v: Float) = r5(baseX + (v - mx) * scale)
        fun qy(v: Float) = r5(baseY + (v - my) * scale)

        val walls = ArrayList<BuiltWall>()
        for (w in scan.walls) {
            // épaisseur dominante pour tous les murs de même épaisseur apparente ; sinon épaisseur propre, arrondie à 5 cm
            val own = if (w.t / scan.thick in 0.75f..1.3f) scan.thick else w.t
            val t = min(0.40f, max(0.10f, (own * scale / 0.05f).roundToInt() * 0.05f))
            if (w.horizontal) walls.add(BuiltWall(qx(w.a), qy(w.c), qx(w.b), qy(w.c), t))
            else walls.add(BuiltWall(qx(w.c), qy(w.a), qx(w.c), qy(w.b), t))
        }

        val openings = ArrayList<BuiltOpening>()
        for (o in scan.openings) {
            val w = scan.walls[o.wall]
            val len = w.b - w.a
            if (len < 1f) continue
            val width = (o.to - o.from) * scale
            if (width < 0.4f || width > 4.0f) continue
            val t = ((o.from + o.to) / 2 - w.a) / len
            openings.add(BuiltOpening(o.wall, min(0.98f, max(0.02f, t)), r2(min(4.0f, max(0.5f, width))), o.window))
        }

        val columns = ArrayList<BuiltColumn>()
        for (c in scan.columns) {
            val sz = min(0.6f, max(0.15f, r2(max(c.w, c.h) * scale)))
            val dp = if (c.round) sz else min(0.6f, max(0.15f, r2(min(c.w, c.h) * scale)))
            columns.add(BuiltColumn(px((c.x0 + c.x1) / 2), py((c.y0 + c.y1) / 2), sz, dp, c.round))
        }

        val decos = ArrayList<BuiltDeco>()
        if (withItems) for (c in scan.items) {
            val wm = c.w * scale; val hm = c.h * scale
            val lg = max(wm, hm); val sh = min(wm, hm)
            val type = classify(lg, sh, c.parts) ?: continue
            val wide = wm >= hm
            val square = lg / max(0.01f, sh) < 1.15f
            val longAlongD = type == "BED1" || type == "BED2"
            var a = lg; var b = sh
            if (type == "DINING") { a = max(0.7f, lg - 0.7f); b = max(0.7f, sh - 0.7f) }
            val dw = if (longAlongD) b else a
            val dd = if (longAlongD) a else b
            val rot = if (square) 0f else if (longAlongD) (if (wide) 90f else 0f) else (if (wide) 0f else 90f)
            decos.add(BuiltDeco(type, px((c.x0 + c.x1) / 2), py((c.y0 + c.y1) / 2), r2(dw), r2(dd), rot))
        }
        val sz = sizePx(scan)
        return BuiltPlan(walls, openings, columns, decos, r2(sz[0] * scale), r2(sz[1] * scale))
    }

    /** Type de meuble d'après ses dimensions réelles (longueur lg, largeur sh, en mètres) et son nombre de cases. */
    fun classify(lg: Float, sh: Float, parts: Int): String? {
        if (sh < 0.25f || lg < 0.3f || lg > 4.0f) return null
        val ratio = lg / max(0.01f, sh)
        if (parts >= 4 && ratio < 1.8f && lg >= 1.6f && sh >= 1.1f) return "DINING"
        if (sh in 1.25f..2.2f && lg in 1.6f..2.6f) return "BED2"
        if (lg in 1.5f..2.8f && sh in 0.65f..1.05f && parts >= 3) return "SOFA"
        if (lg in 1.7f..2.4f && sh in 0.75f..1.25f) return "BED1"
        if (lg in 1.5f..2.8f && sh in 0.65f..1.05f) return "SOFA"
        if (ratio >= 2.5f && lg in 1.8f..3.6f && sh in 0.3f..0.75f) return "WARDROBE"
        if (ratio >= 2.5f && lg in 0.6f..1.8f && sh < 0.5f) return "TV_UNIT"
        if (lg in 0.7f..1.5f && sh in 0.35f..0.8f && ratio >= 1.4f) return "COFFEE_TABLE"
        if (ratio < 1.3f && lg in 0.6f..1.1f) return "ARMCHAIR"
        if (lg in 0.45f..0.8f && sh in 0.28f..0.55f && ratio >= 1.3f) return "BASIN"
        if (lg in 0.35f..0.7f && sh in 0.3f..0.65f) return if (lg <= 0.45f) "NIGHT" else "WC"
        if (lg in 0.8f..3.0f) return "COFFEE_TABLE"
        return null
    }
}
