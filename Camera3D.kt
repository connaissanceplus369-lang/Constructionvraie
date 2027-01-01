package com.archiplan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.*

/** Façon de regarder la maison en 3D. « Façade » sert aux quatre vues de face (onglet Façades). */
enum class ViewMode(val label: String) { PERSP("Perspective"), AXO("Axonométrique"), INSIDE("Intérieur"), FACADE("Façade") }

/**
 * Position de la caméra en 3D.
 * Perspective et axonométrie : on tourne autour de la maison (yaw, pitch), on zoome (zoom) et on déplace la caméra (panX, panY, en mètres, dans le plan de l'écran).
 * Intérieur : un visiteur se tient en (eyeX, eyeY) à la hauteur eyeH au-dessus du plancher de l'étage eyeLv, regarde vers heading (0 = le haut du plan, sens des aiguilles
 * d'une montre) et vers le bas de look radians (négatif = vers le haut).
 */
data class Cam3D(
    val mode: ViewMode = ViewMode.PERSP,
    val yaw: Float = 0.6f, val pitch: Float = 0.5f, val zoom: Float = 1f,
    val panX: Float = 0f, val panY: Float = 0f,
    val eyeX: Float = 0f, val eyeY: Float = 0f, val eyeLv: Int = 0, val eyeH: Float = 1.6f,
    val heading: Float = 0f, val look: Float = 0f
)

/** Soleil, nuit et lampes : réglages de lumière de la vue 3D (communs à l'écran et aux images exportées). */
object Lumiere {
    /** heure par défaut : 9 h 20, soleil au sud-est, comme l'ancien rendu */
    const val HEURE_DEFAUT = 9.33f
    // état Compose : l'écran se redessine tout seul quand on touche à la lumière
    var heure by mutableStateOf(HEURE_DEFAUT)
    var nuit by mutableStateOf(false)
    /** la nuit : lampes et fenêtres éclairées */
    var lampes by mutableStateOf(true)

    /** Direction du soleil à l'heure h (6 h : à l'est, 12 h : au sud et haut, 18 h : à l'ouest). Angles en radians. */
    fun azimut(h: Float = heure): Float = (Math.PI.toFloat() / 2f) + Math.PI.toFloat() * ((h - 6f) / 12f).coerceIn(0f, 1f)
    fun hauteur(h: Float = heure): Float {
        val t = ((h - 6f) / 12f).coerceIn(0f, 1f)
        return Math.toRadians(8.0 + 52.0 * sin(Math.PI * t)).toFloat()
    }

    /** Vecteur unitaire vers le soleil, dans le repère 3D (x = est, y = nord, z = haut). L'heure par défaut redonne exactement l'ancien éclairage. */
    fun vecteur(): FloatArray {
        if (!nuit && abs(heure - HEURE_DEFAUT) < 1e-4f) return floatArrayOf(0.42f, -0.52f, 0.74f)
        if (nuit) return floatArrayOf(-0.30f, 0.40f, 0.86f)
        val az = azimut(); val el = hauteur()
        return floatArrayOf(sin(az) * cos(el), cos(az) * cos(el), sin(el))
    }

    /** Soleil bas (lever et coucher) : 0 en plein jour, 1 à la hauteur minimale ; sert à réchauffer les couleurs. */
    fun rasant(): Float {
        if (nuit) return 0f
        val el = Math.toDegrees(hauteur().toDouble()).toFloat()
        return ((25f - el) / 17f).coerceIn(0f, 1f)
    }

    fun libelle(): String {
        if (nuit) return "Nuit"
        val m = ((heure * 60f).roundToInt()) % 60
        return "%d h %02d".format(heure.toInt(), m)
    }

    fun reinit() { heure = HEURE_DEFAUT; nuit = false; lampes = true }

    /** Exécute block avec la lumière du jour d'origine (documents techniques : toujours de jour), puis remet les réglages de l'utilisateur. */
    fun <T> enJournee(block: () -> T): T {
        val h = heure; val n = nuit; val l = lampes
        heure = HEURE_DEFAUT; nuit = false; lampes = true
        try { return block() } finally { heure = h; nuit = n; lampes = l }
    }

    /** Moments de la journée proposés d'un geste. */
    val MOMENTS = listOf("Matin" to 7.5f, "Midi" to 12f, "Après-midi" to 15.5f, "Soir" to 17.5f)
}

object Camera3D {
    /** Hauteur des yeux d'un visiteur debout. */
    const val YEUX = 1.6f
    private const val RAYON = 0.22f
    /** Plan de coupe vers l'avant : rien de ce qui est plus près que cela n'est dessiné. */
    const val PROCHE = 0.06f

    // ------------------------------------------------------------------ vues préparées
    /** Perspective : le coin de la maison, comme à l'ouverture. Axonométrique : l'isométrique classique (45° et 35,26°). */
    fun coin(c: Cam3D): Cam3D =
        if (c.mode == ViewMode.AXO) c.copy(yaw = (Math.PI / 4).toFloat(), pitch = 0.6155f, zoom = 1f, panX = 0f, panY = 0f)
        else c.copy(yaw = 0.6f, pitch = 0.5f, zoom = 1f, panX = 0f, panY = 0f)

    fun dessus(c: Cam3D): Cam3D = c.copy(pitch = 1.5f, zoom = 1f, panX = 0f, panY = 0f)

    /** De face : côté 0 Sud, 1 Ouest, 2 Nord, 3 Est (même ordre que les façades). */
    fun face(c: Cam3D, cote: Int): Cam3D = c.copy(yaw = FACADES[cote].second, pitch = if (c.mode == ViewMode.AXO) 0.35f else 0.12f, zoom = 1f, panX = 0f, panY = 0f)

    /** Tourner autour de la maison, zoomer ; en intérieur : tourner la tête (le plan suit le doigt) et changer le champ de vision. */
    fun orbite(c: Cam3D, dx: Float, dy: Float, z: Float): Cam3D = when (c.mode) {
        ViewMode.INSIDE -> c.copy(
            heading = c.heading - dx * 0.006f,
            look = (c.look - dy * 0.006f).coerceIn(-1.2f, 1.2f),
            zoom = (c.zoom * z).coerceIn(0.6f, 2.5f)
        )
        else -> c.copy(
            yaw = c.yaw + dx * 0.01f,
            pitch = (c.pitch + dy * 0.01f).coerceIn(if (c.mode == ViewMode.AXO) 0.2f else 0.05f, 1.5f),
            zoom = (c.zoom * z).coerceIn(0.3f, 5f)
        )
    }

    /** Déplacer la caméra : en perspective et en axonométrie, le plan suit le doigt ; en intérieur, on marche (haut = avancer). */
    fun deplacer(p: Project, c: Cam3D, dx: Float, dy: Float, w: Float, h: Float): Cam3D {
        if (c.mode == ViewMode.INSIDE) return marcher(p, c, -dy * 0.012f, dx * 0.012f)
        val b = p.bounds()
        val ext = max(max(b[2] - b[0], b[3] - b[1]), 4f)
        // 1 pixel = ext / min(w, h) mètres environ, à l'échelle de l'écran
        val m = ext * 1.6f / max(min(w, h), 1f) / c.zoom
        val lim = ext * 0.9f
        return c.copy(panX = (c.panX - dx * m).coerceIn(-lim, lim), panY = (c.panY + dy * m).coerceIn(-lim, lim))
    }

    // ------------------------------------------------------------------ vue intérieure
    private fun facteurPiece(p: Project, lv: Int, pts: List<Pair<Float, Float>>): Float {
        var tot = 0f; var bat = 0f
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            val l = hypot(b.first - a.first, b.second - a.second)
            tot += l
            val w = p.walls.firstOrNull { it.lv == lv && ((hypot(it.ax - a.first, it.ay - a.second) < 0.05f && hypot(it.bx - b.first, it.by - b.second) < 0.05f) || (hypot(it.bx - a.first, it.by - a.second) < 0.05f && hypot(it.ax - b.first, it.ay - b.second) < 0.05f)) }
            if (w != null && w.cat != WallCat.CLOTURE && w.cat != WallCat.TOLE && w.cat != WallCat.SOUTENEMENT && w.cat != WallCat.ACROTERE) bat += l
        }
        return if (tot > 0f) bat / tot else 0f
    }

    /** Pièces habitables d'un niveau (on écarte les enclos de clôture). */
    fun pieces(p: Project, lv: Int): List<List<Pair<Float, Float>>> =
        p.rooms(lv).filter { facteurPiece(p, lv, it) >= 0.6f }

    /** Centre d'une pièce : le centre de son rectangle englobant s'il est dedans, sinon le centre de gravité. */
    private fun centre(pts: List<Pair<Float, Float>>): Pair<Float, Float> {
        val x0 = pts.minOf { it.first }; val x1 = pts.maxOf { it.first }; val y0 = pts.minOf { it.second }; val y1 = pts.maxOf { it.second }
        val bx = (x0 + x1) / 2; val by = (y0 + y1) / 2
        if (dansPoly(pts, bx, by)) return bx to by
        var a = 0f; var cx = 0f; var cy = 0f
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            val cr = pts[i].first * pts[j].second - pts[j].first * pts[i].second
            a += cr; cx += (pts[i].first + pts[j].first) * cr; cy += (pts[i].second + pts[j].second) * cr
        }
        return if (abs(a) < 1e-4f) bx to by else (cx / (3 * a)) to (cy / (3 * a))
    }

    private fun dansPoly(pts: List<Pair<Float, Float>>, x: Float, y: Float): Boolean {
        var dedans = false; var j = pts.size - 1
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[j]
            if ((a.second > y) != (b.second > y) && x < (b.first - a.first) * (y - a.second) / (b.second - a.second) + a.first) dedans = !dedans
            j = i
        }
        return dedans
    }

    /** Distance, dans la direction (dx, dy), jusqu'au premier mur du niveau (sans tenir compte des ouvertures). */
    private fun distanceMur(p: Project, lv: Int, x: Float, y: Float, dx: Float, dy: Float): Float {
        var best = 50f
        for (w in p.walls) {
            if (w.lv != lv) continue
            val ex = w.bx - w.ax; val ey = w.by - w.ay
            val den = dx * ey - dy * ex
            if (abs(den) < 1e-6f) continue
            val t = ((w.ax - x) * ey - (w.ay - y) * ex) / den
            val s = ((w.ax - x) * dy - (w.ay - y) * dx) / den
            if (t > 0.05f && s in 0f..1f && t < best) best = t
        }
        return best
    }

    /** Premier point de vue : au centre de la plus grande pièce de l'étage, face au côté le plus dégagé. */
    fun entrer(p: Project, lv: Int, base: Cam3D = Cam3D()): Cam3D {
        val ps = pieces(p, lv)
        val b = p.bounds()
        val (x, y) = if (ps.isNotEmpty()) centre(ps.maxByOrNull { polyArea(it) }!!) else (((b[0] + b[2]) / 2) to ((b[1] + b[3]) / 2))
        var bestA = 0f; var bestD = -1f
        for (k in 0 until 24) {
            val a = (2 * Math.PI * k / 24).toFloat()
            val d = distanceMur(p, lv, x, y, sin(a), -cos(a))
            if (d > bestD + 1e-3f) { bestD = d; bestA = a }
        }
        return base.copy(mode = ViewMode.INSIDE, eyeX = x, eyeY = y, eyeLv = lv, eyeH = YEUX, heading = bestA, look = 0.04f, zoom = 1f)
    }

    /** Hauteur de la caméra dans le repère 3D. */
    fun hauteurYeux(p: Project, c: Cam3D): Float = c.eyeLv * p.floorH + c.eyeH

    /** Le visiteur de rayon RAYON en (x, y) toucherait-il un mur du niveau (hors passage d'une porte) ? */
    private fun bloque(p: Project, lv: Int, x: Float, y: Float): Boolean {
        for (w in p.walls) {
            if (w.lv != lv || w.h - w.zb < 0.9f || w.zb >= 0.5f) continue   // un mur posé sur une dalle surélevée laisse passer dessous
            val ex = w.bx - w.ax; val ey = w.by - w.ay
            val l2 = ex * ex + ey * ey
            if (l2 < 1e-6f) continue
            val u = (((x - w.ax) * ex + (y - w.ay) * ey) / l2).coerceIn(0f, 1f)
            val d = hypot(x - (w.ax + ex * u), y - (w.ay + ey * u))
            if (d >= w.t / 2 + RAYON) continue
            val len = sqrt(l2)
            val s = (((x - w.ax) * ex + (y - w.ay) * ey) / len)
            var passe = false
            for (o in p.openings) {
                if (o.wallId != w.id) continue
                val porte = o.type == OType.DOOR || (o.sill < 0.1f && o.h >= 1.9f)
                if (porte && abs(s - o.t * len) <= o.w / 2 - 0.1f) { passe = true; break }
            }
            if (!passe) return true
        }
        return false
    }

    /** Avance de fwd mètres (négatif : recule) et de side mètres vers la droite ; les murs arrêtent le visiteur, les portes le laissent passer. */
    fun marcher(p: Project, c: Cam3D, fwd: Float, side: Float): Cam3D {
        val dx = sin(c.heading) * fwd + cos(c.heading) * side
        val dy = -cos(c.heading) * fwd + sin(c.heading) * side
        val n = max(1, ceil(hypot(dx, dy) / 0.08f).toInt())
        var x = c.eyeX; var y = c.eyeY
        for (i in 0 until n) {
            val sx = dx / n; val sy = dy / n
            if (!bloque(p, c.eyeLv, x + sx, y + sy)) { x += sx; y += sy }
            else if (!bloque(p, c.eyeLv, x + sx, y)) x += sx
            else if (!bloque(p, c.eyeLv, x, y + sy)) y += sy
            else break
        }
        return c.copy(eyeX = x, eyeY = y)
    }

    /** Étage de la vue intérieure : le visiteur est replacé au centre de la plus grande pièce de cet étage. */
    fun etage(p: Project, c: Cam3D, lv: Int): Cam3D = entrer(p, lv, c).copy(zoom = c.zoom)

    /** Étages où l'on peut entrer (il y a des murs). */
    fun etagesVisitables(p: Project): List<Int> = (p.lvMin..p.lvMax).filter { k -> p.walls.any { it.lv == k } }
}
