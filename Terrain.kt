package com.archiplan

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

/** Un segment de courbe de niveau (en m, repère du plan) à la cote z. */
class Courbe(val z: Float, val x1: Float, val y1: Float, val x2: Float, val y2: Float)

/**
 * Terrain en relief : une grille de points cotés (maillage). Les cotes sont en mètres, mesurées depuis le niveau fini du rez-de-chaussée (0,00).
 * h = terrain naturel (rangée par rangée, du haut du plan vers le bas). Plateforme : la zone sous la maison (et sa marge) est aplanie à la cote platZ,
 * puis le terrain rejoint le sol naturel par des talus (talus = mètres à l'horizontale pour 1 m de hauteur).
 * Un objet Terrain ne change jamais : chaque modification en donne un nouveau (c'est ce qui permet « Retour »).
 */
class Terrain(
    val x0: Float = 0f, val y0: Float = 0f, val cs: Float = 2f, val nx: Int = 0, val ny: Int = 0,
    val h: FloatArray = FloatArray(0),
    val platform: Boolean = true, val platZ: Float = -0.15f, val margin: Float = 1.5f, val talus: Float = 1.5f
) {
    val on: Boolean get() = nx >= 2 && ny >= 2 && h.size == nx * ny
    val x1: Float get() = x0 + (nx - 1) * cs
    val y1: Float get() = y0 + (ny - 1) * cs
    fun px(i: Int) = x0 + i * cs
    fun py(j: Int) = y0 + j * cs
    fun at(i: Int, j: Int) = h[j * nx + i]

    fun copy(
        h: FloatArray = this.h, platform: Boolean = this.platform, platZ: Float = this.platZ, margin: Float = this.margin, talus: Float = this.talus
    ) = Terrain(x0, y0, cs, nx, ny, h, platform, platZ, margin, talus)

    /** Cote du terrain naturel en (x, y) : interpolation entre les quatre points voisins. */
    fun naturel(x: Float, y: Float): Float {
        if (!on) return 0f
        val fx = ((x - x0) / cs).coerceIn(0f, (nx - 1).toFloat() - 1e-4f); val fy = ((y - y0) / cs).coerceIn(0f, (ny - 1).toFloat() - 1e-4f)
        val i = fx.toInt(); val j = fy.toInt(); val u = fx - i; val v = fy - j
        return at(i, j) * (1 - u) * (1 - v) + at(i + 1, j) * u * (1 - v) + at(i, j + 1) * (1 - u) * v + at(i + 1, j + 1) * u * v
    }

    /** Cote en (x, y) dans un tableau de cotes `a` (par exemple le terrain fini) : interpolation entre les quatre points voisins. */
    fun hauteur(a: FloatArray, x: Float, y: Float): Float {
        if (!on || a.size != h.size) return 0f
        val fx = ((x - x0) / cs).coerceIn(0f, (nx - 1).toFloat() - 1e-4f); val fy = ((y - y0) / cs).coerceIn(0f, (ny - 1).toFloat() - 1e-4f)
        val i = fx.toInt(); val j = fy.toInt(); val u = fx - i; val v = fy - j
        return a[j * nx + i] * (1 - u) * (1 - v) + a[j * nx + i + 1] * u * (1 - v) + a[(j + 1) * nx + i] * (1 - u) * v + a[(j + 1) * nx + i + 1] * u * v
    }

    /** Rectangle de la plateforme, calé sur les lignes de la grille et contenu dans le terrain : x0, y0, x1, y1 (null s'il n'y a pas de bâtiment). */
    fun plateau(b: FloatArray?): FloatArray? {
        if (!on || b == null) return null
        fun lo(v: Float, o: Float, n: Int) = (o + floor((v - o) / cs).coerceIn(0f, (n - 1).toFloat()) * cs)
        fun hi(v: Float, o: Float, n: Int) = (o + ceil((v - o) / cs).coerceIn(0f, (n - 1).toFloat()) * cs)
        val r = floatArrayOf(lo(b[0] - margin, x0, nx), lo(b[1] - margin, y0, ny), hi(b[2] + margin, x0, nx), hi(b[3] + margin, y0, ny))
        return if (r[2] - r[0] < cs * 0.5f || r[3] - r[1] < cs * 0.5f) null else r
    }

    /** Cotes du terrain fini (avec plateforme et talus) à chaque point de la grille ; sans plateforme, c'est le terrain naturel. */
    fun fini(b: FloatArray?): FloatArray {
        val r = if (platform) plateau(b) else null
        if (r == null) return h
        val out = FloatArray(h.size)
        for (j in 0 until ny) for (i in 0 until nx) {
            val x = px(i); val y = py(j)
            val dx = max(max(r[0] - x, x - r[2]), 0f); val dy = max(max(r[1] - y, y - r[3]), 0f)
            val d = hypot(dx, dy)
            val k = d / max(talus, 0.3f)
            out[j * nx + i] = at(i, j).coerceIn(platZ - k, platZ + k)
        }
        return out
    }

    /** Déblai (terre enlevée) et remblai (terre apportée) en m³, en comparant le terrain fini au terrain naturel (cellule par cellule). */
    fun volumes(b: FloatArray?): Pair<Float, Float> {
        if (!on) return 0f to 0f
        val f = fini(b)
        var deb = 0f; var rem = 0f
        for (j in 0 until ny - 1) for (i in 0 until nx - 1) {
            var d = 0f
            for ((di, dj) in listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1)) { val k = (j + dj) * nx + i + di; d += f[k] - h[k] }
            d /= 4f
            if (d > 0) rem += d * cs * cs else deb -= d * cs * cs
        }
        return deb to rem
    }

    fun minMax(a: FloatArray = h): Pair<Float, Float> = if (a.isEmpty()) 0f to 0f else a.min() to a.max()

    // ---------- modifications (elles rendent un nouveau terrain)

    /** Pinceau : mode 0 = monter, 1 = descendre, 2 = aplanir (vers la cote sous le pinceau), 3 = lisser. delta en m. */
    fun pinceau(x: Float, y: Float, r: Float, delta: Float, mode: Int): Terrain {
        if (!on) return this
        val n = h.copyOf()
        val ref = naturel(x, y)
        val i0 = max(0, floor((x - r - x0) / cs).toInt()); val i1 = min(nx - 1, ceil((x + r - x0) / cs).toInt())
        val j0 = max(0, floor((y - r - y0) / cs).toInt()); val j1 = min(ny - 1, ceil((y + r - y0) / cs).toInt())
        for (j in j0..j1) for (i in i0..i1) {
            val d = hypot(px(i) - x, py(j) - y)
            if (d > r) continue
            val t = 1f - (d / r) * (d / r)
            val w = t * t
            val k = j * nx + i
            when (mode) {
                0 -> n[k] = h[k] + delta * w
                1 -> n[k] = h[k] - delta * w
                2 -> n[k] = h[k] + (ref - h[k]) * min(1f, w * 0.7f * (delta / 0.2f).coerceIn(0.2f, 1.5f))
                else -> {
                    var s = 0f; var c = 0
                    if (i > 0) { s += h[k - 1]; c++ }; if (i < nx - 1) { s += h[k + 1]; c++ }
                    if (j > 0) { s += h[k - nx]; c++ }; if (j < ny - 1) { s += h[k + nx]; c++ }
                    n[k] = h[k] + (s / c - h[k]) * min(1f, w * 0.8f)
                }
            }
        }
        return copy(h = rond(n))
    }

    /** Terrain plat à la cote donnée. */
    fun plat(z: Float = 0f): Terrain = copy(h = FloatArray(h.size) { z })

    /**
     * Terrain en pente : cap = direction vers laquelle le sol monte (0 = vers le haut du plan, 90 = vers la droite), pente en %.
     * La cote 0,00 passe par le point (cx, cy) : la maison se trouve à mi-pente.
     */
    fun pente(cap: Float, pct: Float, cx: Float, cy: Float): Terrain {
        if (!on) return this
        val a = Math.toRadians(cap.toDouble()); val ux = sin(a).toFloat(); val uy = -cos(a).toFloat()
        val n = FloatArray(h.size)
        for (j in 0 until ny) for (i in 0 until nx) n[j * nx + i] = ((px(i) - cx) * ux + (py(j) - cy) * uy) * pct / 100f
        return copy(h = rond(n))
    }

    /** Butte (hauteur positive) ou creux (négative) centré en (x, y), de rayon r. S'ajoute au relief. */
    fun butte(x: Float, y: Float, r: Float, hauteur: Float): Terrain {
        if (!on) return this
        val n = h.copyOf()
        for (j in 0 until ny) for (i in 0 until nx) {
            val d = hypot(px(i) - x, py(j) - y)
            if (d >= r) continue
            val t = 0.5f + 0.5f * cos((PI * d / r).toFloat())
            n[j * nx + i] += hauteur * t
        }
        return copy(h = rond(n))
    }

    /** Courbes de niveau tous les `pas` mètres (sur le terrain fini si b est donné). */
    fun courbes(pas: Float, b: FloatArray?): List<Courbe> {
        if (!on || pas < 0.05f) return emptyList()
        val f = fini(b)
        val out = ArrayList<Courbe>()
        val (lo, hi) = minMax(f)
        val k0 = ceil(lo / pas).toInt(); val k1 = floor(hi / pas).toInt()
        if (k1 - k0 > 200) return emptyList()
        fun tri(z: Float, ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float) {
            val pts = ArrayList<FloatArray>(2)
            fun edge(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float) {
                if ((z1 < z) == (z2 < z) || z1 == z2) return
                val t = (z - z1) / (z2 - z1)
                pts.add(floatArrayOf(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t))
            }
            edge(ax, ay, az, bx, by, bz); edge(bx, by, bz, cx, cy, cz); edge(cx, cy, cz, ax, ay, az)
            if (pts.size == 2) out.add(Courbe(z, pts[0][0], pts[0][1], pts[1][0], pts[1][1]))
        }
        for (k in k0..k1) {
            val z = k * pas + 1e-4f
            for (j in 0 until ny - 1) for (i in 0 until nx - 1) {
                val xa = px(i); val xb = px(i + 1); val ya = py(j); val yb = py(j + 1)
                val a = f[j * nx + i]; val bb = f[j * nx + i + 1]; val c = f[(j + 1) * nx + i]; val d = f[(j + 1) * nx + i + 1]
                if (z < min(min(a, bb), min(c, d)) || z > max(max(a, bb), max(c, d))) continue
                tri(z, xa, ya, a, xb, ya, bb, xa, yb, c)
                tri(z, xb, ya, bb, xb, yb, d, xa, yb, c)
            }
        }
        return out
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("x0", x0.toDouble()); o.put("y0", y0.toDouble()); o.put("cs", cs.toDouble()); o.put("nx", nx); o.put("ny", ny)
        val a = JSONArray(); for (v in h) a.put((v * 100f).roundToInt()); o.put("h", a)      // en centimètres
        o.put("platform", platform); o.put("platZ", platZ.toDouble()); o.put("margin", margin.toDouble()); o.put("talus", talus.toDouble())
        return o
    }

    companion object {
        /** Arrondit les cotes au centimètre (les fichiers restent petits et les valeurs lisibles). */
        fun rond(a: FloatArray): FloatArray { for (i in a.indices) a[i] = (a[i] * 100f).roundToInt() / 100f; return a }

        /** Terrain plat qui entoure le bâtiment (b = x0, y0, x1, y1) de `marge` mètres ; le pas de la grille s'adapte à la taille. */
        fun creer(b: FloatArray, marge: Float = 6f): Terrain {
            val w = b[2] - b[0] + 2 * marge; val hh = b[3] - b[1] + 2 * marge
            val cs = (max(w, hh) / 24f).let { max(1f, (it * 2f).roundToInt() / 2f) }
            val nx = ceil(w / cs).toInt() + 1; val ny = ceil(hh / cs).toInt() + 1
            val x0 = floor((b[0] - marge) / cs) * cs; val y0 = floor((b[1] - marge) / cs) * cs
            return Terrain(x0, y0, cs, nx.coerceIn(2, 60), ny.coerceIn(2, 60), FloatArray(nx.coerceIn(2, 60) * ny.coerceIn(2, 60)))
        }

        fun fromJson(o: JSONObject): Terrain {
            val nx = o.optInt("nx", 0); val ny = o.optInt("ny", 0)
            val a = o.optJSONArray("h")
            if (nx < 2 || ny < 2 || nx > 80 || ny > 80 || a == null || a.length() != nx * ny) return Terrain()
            val h = FloatArray(nx * ny) { a.getDouble(it).toFloat() / 100f }
            fun f(k: String, d: Float) = if (o.has(k)) o.getDouble(k).toFloat() else d
            return Terrain(f("x0", 0f), f("y0", 0f), f("cs", 2f).coerceIn(0.5f, 20f), nx, ny, h,
                o.optBoolean("platform", true), f("platZ", -0.15f).coerceIn(-2f, -0.02f), f("margin", 1.5f).coerceIn(0f, 10f), f("talus", 1.5f).coerceIn(0.3f, 5f))
        }
    }
}
