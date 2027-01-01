package com.archiplan

import kotlin.math.*

/** Réglages des fondations : h = hauteur de la semelle, d = profondeur d'assise (du niveau fini du plancher au dessous de la semelle), soub = soubassement monté sur la semelle. */
data class FondSet(val h: Float = 0.40f, val d: Float = 0.80f, val soub: Boolean = true)

/** Une ligne du métré : désignation, quantité, unité. */
class LigneMetre(val label: String, val qte: Float, val unite: String, val decimales: Int = 2)

/** Fondations : génération automatique sous les murs et les poteaux, et métré. Les semelles sont des dalles de genre « Semelle » (elles se choisissent, se déplacent, se modifient comme les autres). */
object Fond {
    /** Étiquettes (Slab.tag) des semelles posées par « Générer » ; le nom de la dalle reste « Dalle » comme pour les autres dalles. */
    const val FILANTE = "filante"
    const val ISOLEE = "isolee"
    const val RADIER = "radier"
    fun libelle(s: Slab): String = when (s.tag) { FILANTE -> "Semelle filante"; ISOLEE -> "Semelle isolée"; RADIER -> "Radier"; else -> "Semelle" }
    /** Marge de travail de la fouille de chaque côté de la semelle, et béton de propreté (m). */
    const val TRAVAIL = 0.10f
    const val PROPRETE = 0.05f

    /** Les semelles posées par « Générer » portent un nom précis : elles se refont sans toucher à celles dessinées à la main. */
    fun auto(s: Slab) = s.sub == SlabSub.FONDATION && s.tag.isNotEmpty()

    /** Niveau des fondations : le plus bas niveau qui a des murs (le rez-de-chaussée, ou le sous-sol). */
    fun niveau(p: Project): Int = min(0, p.walls.minOfOrNull { it.lv } ?: 0)

    private fun arrondi(v: Float, pas: Float = 0.05f) = (v / pas).roundToInt() * pas

    /** Largeur de semelle sous un mur : environ 2,5 fois son épaisseur (50 cm au moins pour un mur porteur). */
    fun largeur(wl: Wall): Float = when (wl.cat) {
        WallCat.SOUTENEMENT -> max(0.80f, arrondi(wl.t * 3f))
        WallCat.CLOTURE -> max(0.35f, arrondi(wl.t * 2.5f))
        else -> max(0.50f, arrondi(wl.t * 2.5f))
    }

    /** Les murs qui reçoivent une semelle : porteurs, façades, soutènements et clôtures (pas les cloisons, ni les acrotères, ni la tôle). */
    private fun porteur(wl: Wall) = wl.cat == WallCat.PORTEUR || wl.cat == WallCat.FACADE || wl.cat == WallCat.SOUTENEMENT || wl.cat == WallCat.CLOTURE

    private fun modele(p: Project, tag: String, pts: List<Pair<Float, Float>>, s: FondSet, soub: Float, t: Float = s.h, d: Float = s.d) =
        Slab(0, pts, z = -d, t = t, mat = Mat.BETON, name = "Dalle", lv = niveau(p), sub = SlabSub.FONDATION, soub = soub, tag = tag)

    /** Semelles filantes sous chaque mur porteur et semelles isolées sous chaque poteau du plus bas niveau. */
    fun generer(p: Project, s: FondSet): List<Slab> {
        val lv0 = niveau(p)
        val out = ArrayList<Slab>()
        for (wl in p.walls) {
            if (wl.lv != lv0 || wl.zb > 0f || !porteur(wl) || wl.len < 0.05f) continue          // un mur posé sur une dalle n'a pas de semelle
            val w = largeur(wl); val hw = w / 2
            val ux = (wl.bx - wl.ax) / wl.len; val uy = (wl.by - wl.ay) / wl.len
            val nx = -uy * hw; val ny = ux * hw
            val ax = wl.ax - ux * hw; val ay = wl.ay - uy * hw; val bx = wl.bx + ux * hw; val by = wl.by + uy * hw
            val pts = listOf(ax + nx to ay + ny, bx + nx to by + ny, bx - nx to by - ny, ax - nx to ay - ny)
            out.add(modele(p, FILANTE, pts, s, if (s.soub) wl.t else 0f))
        }
        for (c in p.columns) {
            if (c.lv != lv0) continue
            val sx = max(0.80f, arrondi(max(c.size, c.depth) * 3f)); val h2 = sx / 2
            val pts = listOf(c.x - h2 to c.y - h2, c.x + h2 to c.y - h2, c.x + h2 to c.y + h2, c.x - h2 to c.y + h2)
            out.add(modele(p, ISOLEE, pts, s, 0f))
        }
        return out
    }

    /** Radier : une dalle épaisse sous tout le bâtiment (un rectangle qui dépasse de 30 cm). */
    fun radier(p: Project, s: FondSet): List<Slab> {
        val lv0 = niveau(p)
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (wl in p.walls) if (wl.lv == lv0 && wl.zb <= 0f) for (pt in listOf(wl.ax to wl.ay, wl.bx to wl.by)) {
            x0 = min(x0, pt.first - wl.t / 2); y0 = min(y0, pt.second - wl.t / 2); x1 = max(x1, pt.first + wl.t / 2); y1 = max(y1, pt.second + wl.t / 2)
        }
        if (x0 > x1) return emptyList()
        val m = 0.30f
        val ep = max(0.20f, s.h * 0.6f)
        return listOf(modele(p, RADIER, listOf(x0 - m to y0 - m, x1 + m to y0 - m, x1 + m to y1 + m, x0 - m to y1 + m), s, 0f, t = ep, d = ep + 0.10f))
    }

    /** Dimensions d'un contour à quatre points : (longueur, largeur) ; null si ce n'est pas un rectangle. */
    fun rect(pts: List<Pair<Float, Float>>): Pair<Float, Float>? {
        if (pts.size != 4) return null
        val a = hypot(pts[1].first - pts[0].first, pts[1].second - pts[0].second); val b = hypot(pts[2].first - pts[1].first, pts[2].second - pts[1].second)
        return max(a, b) to min(a, b)
    }

    private fun cm(v: Float) = (v * 100f).roundToInt().toString()

    /** Texte écrit sur le plan à côté d'une semelle : son genre et ses dimensions en centimètres. */
    fun etiquette(s: Slab): String {
        val r = rect(s.pts)
        return when {
            s.tag == FILANTE && r != null -> "Semelle ${cm(r.second)}×${cm(s.t)}"
            s.tag == ISOLEE && r != null -> "Isolée ${cm(r.first)}×${cm(r.second)}×${cm(s.t)}"
            s.tag == RADIER -> "Radier ép. ${cm(s.t)}"
            r != null -> "${libelle(s)} ${cm(r.second)}×${cm(s.t)}"
            else -> "${libelle(s)} %.1f m²".format(polyArea(s.pts))
        }
    }

    /** Le soubassement monté sur une semelle rectangulaire : un rectangle de la largeur du mur, centré sur la semelle (null s'il n'y en a pas). */
    fun soubassement(s: Slab): List<Pair<Float, Float>>? {
        if (s.soub <= 0f || s.pts.size != 4) return null
        val a = s.pts
        val l1 = hypot(a[1].first - a[0].first, a[1].second - a[0].second); val l2 = hypot(a[2].first - a[1].first, a[2].second - a[1].second)
        if (max(l1, l2) < 0.05f) return null
        val (p0, p1) = if (l1 >= l2) a[0] to a[1] else a[1] to a[2]
        val (q0, q1) = if (l1 >= l2) a[3] to a[2] else a[0] to a[3]
        // axe de la semelle : milieu des deux petits côtés ; largeur du soubassement : soub, sans dépasser la semelle
        val ax = (p0.first + q0.first) / 2; val ay = (p0.second + q0.second) / 2
        val bx = (p1.first + q1.first) / 2; val by = (p1.second + q1.second) / 2
        val len = hypot(bx - ax, by - ay); if (len < 0.05f) return null
        val ux = (bx - ax) / len; val uy = (by - ay) / len
        val wmax = min(l1, l2)
        val hw = min(s.soub, wmax) / 2
        val nx = -uy * hw; val ny = ux * hw
        // le soubassement va jusqu'au bout du mur (moins le débord de la semelle, plus la demi-épaisseur du mur : les angles sont pleins)
        val e = min(max(0f, wmax / 2 - hw), len / 2 - 0.01f)
        val x0 = ax + ux * e; val y0 = ay + uy * e; val x1 = bx - ux * e; val y1 = by - uy * e
        return listOf(x0 + nx to y0 + ny, x1 + nx to y1 + ny, x1 - nx to y1 - ny, x0 - nx to y0 - ny)
    }

    /** Rectangle qui entoure toutes les semelles, agrandi de `marge` : x0, y0, x1, y1 (null s'il n'y en a pas). */
    fun emprise(p: Project, marge: Float): FloatArray? {
        val fs = p.slabs.filter { it.sub == SlabSub.FONDATION && it.pts.size >= 3 }
        if (fs.isEmpty()) return null
        val xs = fs.flatMap { s -> s.pts.map { it.first } }; val ys = fs.flatMap { s -> s.pts.map { it.second } }
        return floatArrayOf(xs.min() - marge, ys.min() - marge, xs.max() + marge, ys.max() + marge)
    }

    /** Le métré des fondations : longueurs, volumes de béton, de fouille et de soubassement. */
    fun metre(p: Project): List<LigneMetre> {
        val fs = p.slabs.filter { it.sub == SlabSub.FONDATION && it.pts.size >= 3 }
        if (fs.isEmpty()) return emptyList()
        var nFil = 0; var lFil = 0f; var nIso = 0; var nAut = 0
        var beton = 0f; var prop = 0f; var fouille = 0f; var soub = 0f; var surfSoub = 0f
        for (s in fs) {
            val r = rect(s.pts)
            val prof = -s.z
            val fo: Float
            // semelle filante : on compte à la longueur du mur (axe) × la largeur, comme un métreur ; les angles et les jonctions ne sont ainsi comptés qu'une fois
            val long = if (s.tag == FILANTE && r != null) max(0f, r.first - r.second) else 0f
            val aire = if (s.tag == FILANTE && r != null) long * r.second else polyArea(s.pts)
            if (s.tag == FILANTE && r != null) {
                nFil++
                lFil += long
                fo = long * (r.second + 2 * TRAVAIL) * (prof + PROPRETE)
                if (s.soub > 0f) { val ht = max(0f, -(s.z + s.t)); soub += long * s.soub * ht; surfSoub += long * ht * 2f }
            } else if (s.tag == ISOLEE) { nIso++; fo = (aire + 4 * TRAVAIL * sqrt(aire) + 4 * TRAVAIL * TRAVAIL) * (prof + PROPRETE) }
            else { nAut++; fo = (aire * 1.1f) * (prof + PROPRETE) }
            beton += aire * s.t; prop += aire * PROPRETE; fouille += fo
        }
        val out = ArrayList<LigneMetre>()
        if (nFil > 0) { out.add(LigneMetre("Semelles filantes (longueur)", lFil, "m", 1)); out.add(LigneMetre("Semelles filantes (nombre)", nFil.toFloat(), "u", 0)) }
        if (nIso > 0) out.add(LigneMetre("Semelles isolées", nIso.toFloat(), "u", 0))
        if (nAut > 0) out.add(LigneMetre("Autres semelles et radier", nAut.toFloat(), "u", 0))
        out.add(LigneMetre("Fouille (terre à enlever)", fouille, "m³"))
        out.add(LigneMetre("Béton de propreté (5 cm)", prop, "m³"))
        out.add(LigneMetre("Béton des semelles", beton, "m³"))
        if (soub > 0f) { out.add(LigneMetre("Soubassement (volume)", soub, "m³")); out.add(LigneMetre("Soubassement (faces, parpaings)", surfSoub, "m²", 1)) }
        return out
    }
}
