package com.archiplan

import kotlin.math.*

/*
 * Escaliers et marches d'entrée : données et calcul de la géométrie (sans dépendance Android).
 * Repère local : u vers la droite, v vers l'avant ; la montée se fait vers +v (ou autour de l'axe pour le colimaçon).
 * Le dessin (2D et 3D) utilise le résultat de stairGeo() : une liste de marches (polygones convexes avec leur hauteur).
 */

enum class StairKind(val label: String, val entry: Boolean) {
    STRAIGHT("Droit", false), QUARTER("Quart tournant", false), HALF("Demi-tour", false), SPIRAL("Colimaçon", false),
    ENTRY("Marches droites", true), ENTRY3("Perron 3 côtés", true)
}

/**
 * x, y : centre de l'emprise ; rot : rotation en degrés ; w : largeur (diamètre pour le colimaçon) ;
 * steps : nombre de marches ; tread : giron (profondeur d'une marche) ; rise : hauteur totale à monter ;
 * landing : profondeur du palier devant la porte (marches d'entrée) ; mirror : tourne à gauche au lieu de droite.
 */
data class Stair(
    val id: Long, val kind: StairKind, val x: Float, val y: Float, val rot: Float = 0f,
    val w: Float = 1.0f, val steps: Int = 15, val tread: Float = 0.27f, val rise: Float = 2.8f,
    val landing: Float = 0.9f, val mirror: Boolean = false, val rail: Boolean = true,
    val mat: Mat = Mat.BETON, val tint: Int = -1, val lv: Int = 0
)

fun stairDefaults(kind: StairKind): Stair = when (kind) {
    StairKind.STRAIGHT -> Stair(0, kind, 0f, 0f, w = 1.0f, steps = 15, tread = 0.27f, rise = 2.8f)
    StairKind.QUARTER -> Stair(0, kind, 0f, 0f, w = 1.0f, steps = 15, tread = 0.27f, rise = 2.8f)
    StairKind.HALF -> Stair(0, kind, 0f, 0f, w = 0.9f, steps = 15, tread = 0.27f, rise = 2.8f)
    StairKind.SPIRAL -> Stair(0, kind, 0f, 0f, w = 1.5f, steps = 16, tread = 0.27f, rise = 2.8f)
    StairKind.ENTRY -> Stair(0, kind, 0f, 0f, w = 1.5f, steps = 2, tread = 0.30f, rise = 0.45f, landing = 0.9f, rail = false)
    StairKind.ENTRY3 -> Stair(0, kind, 0f, 0f, w = 1.5f, steps = 2, tread = 0.30f, rise = 0.45f, landing = 1.2f, rail = false)
}

/** Une marche : polygone convexe (u,v,u,v…), dessus à la hauteur z, matière de z0 à z ; low[k] = bas visible de l'arête k (arête k : point k vers point k+1). */
class Tread(val pts: FloatArray, val z: Float, val z0: Float, val low: FloatArray, val landing: Boolean = false)

/**
 * treads : marches ; rails : lignes de main courante (triplets u,v,z) ; walk : ligne de montée (paires u,v) ;
 * pole : colimaçon (u, v, rayon, hauteur) ou null ; hu/hv : demi-dimensions de l'emprise.
 */
class StairGeo(val treads: List<Tread>, val rails: List<FloatArray>, val walk: FloatArray, val pole: FloatArray?, val hu: Float, val hv: Float)

/** Hauteur d'une contremarche (m). */
fun stairRiser(s: Stair): Float {
    val n = max(1, s.steps)
    return if (s.kind.entry) s.rise / (n + 1) else s.rise / n
}

/** Confort selon la formule de Blondel (2 × hauteur + giron, idéal 60 à 64 cm). */
fun stairComfort(s: Stair): String {
    if (s.kind == StairKind.SPIRAL) return "Escalier de service"
    val v = 2 * stairRiser(s) + s.tread
    return when {
        v < 0.57f -> "Marches basses : à vérifier"
        v <= 0.66f -> "Confort : bon"
        v <= 0.72f -> "Marches raides : à vérifier"
        else -> "Trop raide : à corriger"
    }
}

fun stairGeo(s: Stair): StairGeo {
    val n = max(1, s.steps)
    val g = s.tread.coerceAtLeast(0.1f)
    val w = s.w.coerceAtLeast(0.3f)
    val treads = ArrayList<Tread>()
    val rails = ArrayList<FloatArray>()
    var walk = FloatArray(0)
    var pole: FloatArray? = null

    fun rect(u0: Float, v0: Float, u1: Float, v1: Float) = floatArrayOf(u0, v0, u1, v0, u1, v1, u0, v1)
    fun add(pts: FloatArray, z: Float, low: FloatArray, landing: Boolean = false) { treads.add(Tread(pts, z, 0f, low, landing)) }
    fun rail(vararg p: Float) { rails.add(floatArrayOf(*p)) }
    val hr = 0.9f   // hauteur de la main courante au-dessus du nez de marche

    when (s.kind) {
        StairKind.STRAIGHT -> {
            val r = s.rise / n
            for (i in 0 until n) {
                val z = (i + 1) * r
                add(rect(-w / 2, i * g, w / 2, (i + 1) * g), z, floatArrayOf(i * r, 0f, if (i == n - 1) 0f else z, 0f))
            }
            walk = floatArrayOf(0f, 0.2f, 0f, n * g - 0.2f)
            for (sd in listOf(-1f, 1f)) { val u = sd * (w / 2 - 0.03f); rail(u, 0f, r + hr, u, n * g, n * r + hr) }
        }
        StairKind.QUARTER -> {
            val r = s.rise / n
            val n1 = max(0, (n - 1) / 2); val n2 = max(0, n - 1 - n1)
            for (i in 0 until n1) {
                val z = (i + 1) * r
                add(rect(-w / 2, i * g, w / 2, (i + 1) * g), z, floatArrayOf(i * r, 0f, z, 0f))
            }
            val zl = (n1 + 1) * r
            val v0 = n1 * g
            add(rect(-w / 2, v0, w / 2, v0 + w), zl, floatArrayOf(n1 * r, if (n2 > 0) zl else 0f, 0f, 0f), true)
            for (j in 0 until n2) {
                val z = (n1 + 2 + j) * r
                add(rect(w / 2 + j * g, v0, w / 2 + (j + 1) * g, v0 + w), z, floatArrayOf(0f, if (j == n2 - 1) 0f else z, 0f, (n1 + 1 + j) * r))
            }
            walk = floatArrayOf(0f, 0.2f, 0f, v0 + w / 2, w / 2 + n2 * g - 0.2f, v0 + w / 2)
            val zr = zl + hr
            rail(-w / 2 + 0.03f, 0f, r + hr, -w / 2 + 0.03f, v0, zr, -w / 2 + 0.03f, v0 + w - 0.03f, zr,
                w / 2, v0 + w - 0.03f, zr, w / 2 + n2 * g, v0 + w - 0.03f, zr + n2 * r)
            rail(w / 2 - 0.03f, 0f, r + hr, w / 2 - 0.03f, v0, zr)
            if (n2 > 0) rail(w / 2, v0 + 0.03f, zr, w / 2 + n2 * g, v0 + 0.03f, zr + n2 * r)
        }
        StairKind.HALF -> {
            val r = s.rise / n
            val n1 = max(0, n / 2); val n2 = max(0, n - 1 - n1)
            val gap = 0.10f; val hg = gap / 2
            for (i in 0 until n1) {
                val z = (i + 1) * r
                add(rect(-w - hg, i * g, -hg, (i + 1) * g), z, floatArrayOf(i * r, 0f, z, 0f))
            }
            val zl = (n1 + 1) * r
            val v0 = n1 * g
            add(rect(-w - hg, v0, -hg, v0 + w), zl, floatArrayOf(n1 * r, zl, 0f, 0f), true)
            add(rect(-hg, v0, hg, v0 + w), zl, floatArrayOf(0f, zl, 0f, zl), true)
            add(rect(hg, v0, w + hg, v0 + w), zl, floatArrayOf(if (n2 > 0) zl else 0f, 0f, 0f, zl), true)
            for (j in 0 until n2) {
                val z = (n1 + 2 + j) * r
                add(rect(hg, v0 - (j + 1) * g, w + hg, v0 - j * g), z, floatArrayOf(if (j == n2 - 1) 0f else z, 0f, (n1 + 1 + j) * r, 0f))
            }
            walk = floatArrayOf(-w / 2 - hg, 0.2f, -w / 2 - hg, v0 + w / 2, w / 2 + hg, v0 + w / 2, w / 2 + hg, v0 - n2 * g + 0.2f)
            val zr = zl + hr
            rail(-w - hg + 0.02f, 0f, r + hr, -w - hg + 0.02f, v0, zr, -w - hg + 0.02f, v0 + w - 0.03f, zr,
                w + hg - 0.02f, v0 + w - 0.03f, zr, w + hg - 0.02f, v0, zr, w + hg - 0.02f, v0 - n2 * g, zr + n2 * r)
            rail(-hg - 0.02f, 0f, r + hr, -hg - 0.02f, v0, zr, hg + 0.02f, v0, zr, hg + 0.02f, v0 - n2 * g, zr + n2 * r)
        }
        StairKind.SPIRAL -> {
            val r = s.rise / n
            val rad = w / 2; val core = 0.07f
            val da = (2 * PI / max(n, 12)).toFloat()
            val a0 = (PI / 2).toFloat()
            val walkPts = ArrayList<Float>()
            val railPts = ArrayList<Float>()
            for (i in 0 until n) {
                val t0 = a0 + i * da; val t1 = t0 + da
                val z = (i + 1) * r
                val pts = ArrayList<Float>()
                fun pt(rr: Float, t: Float) { pts.add(rr * cos(t)); pts.add(rr * sin(t)) }
                pt(core, t0); pt(rad, t0); pt(rad, t0 + da / 3); pt(rad, t0 + 2 * da / 3); pt(rad, t1); pt(core, t1)
                val zb = z - 0.06f
                treads.add(Tread(pts.toFloatArray(), z, zb, FloatArray(6) { zb }))
                val tm = t0 + da / 2
                walkPts.add(rad * 0.62f * cos(tm)); walkPts.add(rad * 0.62f * sin(tm))
                railPts.add((rad - 0.03f) * cos(tm)); railPts.add((rad - 0.03f) * sin(tm)); railPts.add(z + hr)
            }
            walk = walkPts.toFloatArray()
            rails.add(railPts.toFloatArray())
            pole = floatArrayOf(0f, 0f, core, s.rise + hr)
        }
        StairKind.ENTRY, StairKind.ENTRY3 -> {
            val m = n                       // marches, hors palier
            val rho = s.rise / (m + 1)
            val p = s.landing.coerceAtLeast(0.3f)
            val zl = s.rise
            val tri = s.kind == StairKind.ENTRY3
            val lowL = if (m > 0) zl - rho else 0f
            add(rect(-w / 2, 0f, w / 2, p), zl, floatArrayOf(zl, if (tri) lowL else 0f, lowL, if (tri) lowL else 0f), true)
            for (j in 1..m) {
                val z = zl - j * rho
                val zn = if (j == m) 0f else zl - (j + 1) * rho
                val wj = w / 2 + (if (tri) j * g else 0f)
                val wp = w / 2 + (if (tri) (j - 1) * g else 0f)
                val vA = p + (j - 1) * g; val vB = p + j * g
                if (!tri) {
                    add(rect(-wj, vA, wj, vB), z, floatArrayOf(z, 0f, zn, 0f))
                } else {
                    add(rect(-wj, vA, wj, vB), z, floatArrayOf(z, zn, zn, zn))
                    add(rect(wp, 0f, wj, vA), z, floatArrayOf(z, zn, z, z))
                    add(rect(-wj, 0f, -wp, vA), z, floatArrayOf(z, z, z, zn))
                }
            }
            walk = floatArrayOf(0f, p + m * g - 0.1f, 0f, 0.25f)
        }
    }

    // recentrage sur le centre de l'emprise
    var minU = Float.MAX_VALUE; var maxU = -Float.MAX_VALUE; var minV = Float.MAX_VALUE; var maxV = -Float.MAX_VALUE
    for (t in treads) {
        var k = 0
        while (k < t.pts.size) {
            minU = min(minU, t.pts[k]); maxU = max(maxU, t.pts[k]); minV = min(minV, t.pts[k + 1]); maxV = max(maxV, t.pts[k + 1]); k += 2
        }
    }
    val cu = (minU + maxU) / 2; val cv = (minV + maxV) / 2
    val sg = if (s.mirror && !s.kind.entry) -1f else 1f
    fun fixPairs(a: FloatArray, stride: Int): FloatArray {
        val o = a.copyOf()
        var k = 0
        while (k + 1 < o.size) { o[k] = (o[k] - cu) * sg; o[k + 1] = o[k + 1] - cv; k += stride }
        return o
    }
    val out = treads.map { Tread(fixPairs(it.pts, 2), it.z, it.z0, it.low, it.landing) }
    val rl = rails.map { fixPairs(it, 3) }
    val pl = pole?.let { floatArrayOf((it[0] - cu) * sg, it[1] - cv, it[2], it[3]) }
    return StairGeo(out, rl, fixPairs(walk, 2), pl, (maxU - minU) / 2, (maxV - minV) / 2)
}
