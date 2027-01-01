package com.archiplan

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Le cordeau : ce qu'on pose (mur, poteau, porte, fenêtre) s'aligne sur ce qui existe déjà.
 *
 * Comme le cordeau du maçon, il tend un trait entre le nouvel élément et un élément ancien : bouts de murs,
 * centres de poteaux, centres et bords des portes et fenêtres (de tous les étages), piquets, axes.
 * Si le doigt passe près de l'alignement, l'élément « colle » dessus et le trait de guidage s'affiche en pointillés.
 */
object Cordeau {
    /** Valeur de départ du cordeau pour un nouveau projet : tendu. (Les essais automatiques peuvent le détendre pour comparer des images.) */
    var parDefaut = true

    /** Un trait de guidage, en mètres : du repère ancien jusqu'au nouvel élément. */
    class Guide(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

    /** Un repère ancien (point du plan). */
    class Ref(val x: Float, val y: Float)

    /** Résultat : position corrigée, quels axes sont alignés, traits à dessiner. */
    class Res(val x: Float, val y: Float, val alignX: Boolean, val alignY: Boolean, val guides: List<Guide>)

    /** Points de repère : bouts des murs, centres des poteaux, sommets des dalles du niveau, centres et bords des ouvertures, piquets, extrémités des axes. */
    fun refs(p: Project, skipWall: Long = -1L): List<Ref> {
        val r = ArrayList<Ref>()
        for (w in p.walls) { if (w.id == skipWall) continue; r.add(Ref(w.ax, w.ay)); r.add(Ref(w.bx, w.by)) }
        for (c in p.columns) r.add(Ref(c.x, c.y))
        for (s in p.slabs) if (s.lv == p.level) for (q in s.pts) r.add(Ref(q.first, q.second))
        for (g in p.pegs) r.add(Ref(g.x, g.y))
        for (a in p.axes) { r.add(Ref(a.x1, a.y1)); r.add(Ref(a.x2, a.y2)) }
        for (o in p.openings) {
            val wl = p.walls.firstOrNull { it.id == o.wallId } ?: continue
            val len = wl.len
            if (len < 1e-4f) continue
            val ux = (wl.bx - wl.ax) / len; val uy = (wl.by - wl.ay) / len
            val cx = wl.ax + (wl.bx - wl.ax) * o.t; val cy = wl.ay + (wl.by - wl.ay) * o.t
            r.add(Ref(cx, cy))
            r.add(Ref(cx - ux * o.w / 2, cy - uy * o.w / 2)); r.add(Ref(cx + ux * o.w / 2, cy + uy * o.w / 2))
        }
        return r
    }

    /** Aligne le point (x, y) sur les repères dont l'abscisse ou l'ordonnée est à moins de tol (m). */
    fun align(rs: List<Ref>, x: Float, y: Float, tol: Float): Res {
        var bx: Float? = null; var bdx = tol
        var by: Float? = null; var bdy = tol
        for (r in rs) {
            val dx = abs(r.x - x); if (dx < bdx) { bdx = dx; bx = r.x }
            val dy = abs(r.y - y); if (dy < bdy) { bdy = dy; by = r.y }
        }
        val nx = bx ?: x; val ny = by ?: y
        val g = ArrayList<Guide>()
        if (bx != null) {
            var ref: Ref? = null; var dd = Float.MAX_VALUE
            for (r in rs) if (abs(r.x - bx) < 0.002f) { val d = abs(r.y - ny); if (d < dd) { dd = d; ref = r } }
            if (ref != null && hypot(ref.x - nx, ref.y - ny) > 0.02f) g.add(Guide(ref.x, ref.y, nx, ny))
        }
        if (by != null) {
            var ref: Ref? = null; var dd = Float.MAX_VALUE
            for (r in rs) if (abs(r.y - by) < 0.002f) { val d = abs(r.x - nx); if (d < dd) { dd = d; ref = r } }
            if (ref != null && hypot(ref.x - nx, ref.y - ny) > 0.02f) g.add(Guide(ref.x, ref.y, nx, ny))
        }
        return Res(nx, ny, bx != null, by != null, g)
    }

    private class Cand(val center: Float, val at: Float, val rx: Float, val ry: Float)

    /**
     * Position d'une ouverture de largeur w sur le mur wl : t (de 0 à 1 le long du mur) et traits de guidage.
     * Le centre de l'ouverture s'aligne sur le centre d'une autre ouverture, sur un poteau ou un bout de mur ;
     * son bord gauche ou droit peut aussi s'aligner sur le bord d'une autre ouverture.
     * Ne sert que pour un mur horizontal ou vertical (sur un mur oblique, t est rendu tel quel).
     */
    fun alignOpening(p: Project, wl: Wall, t: Float, w: Float, tol: Float, skipOpening: Long = -1L): Pair<Float, List<Guide>> {
        val len = wl.len
        if (len < 0.2f) return t to emptyList()
        val dx = wl.bx - wl.ax; val dy = wl.by - wl.ay
        val horiz = abs(dy) <= len * 0.02f
        val vert = abs(dx) <= len * 0.02f
        if (!horiz && !vert) return t to emptyList()
        val a0 = if (horiz) wl.ax else wl.ay
        val a1 = if (horiz) wl.bx else wl.by
        val perp = if (horiz) (wl.ay + wl.by) / 2f else (wl.ax + wl.bx) / 2f
        val cur = a0 + (a1 - a0) * t
        val cands = ArrayList<Cand>()
        fun ptCand(x: Float, y: Float) { val c = if (horiz) x else y; cands.add(Cand(c, c, x, y)) }
        for (o in p.openings) {
            if (o.id == skipOpening) continue
            val ow = p.walls.firstOrNull { it.id == o.wallId } ?: continue
            val l2 = ow.len
            if (l2 < 0.2f) continue
            val oh = abs(ow.by - ow.ay) <= l2 * 0.02f; val ov = abs(ow.bx - ow.ax) <= l2 * 0.02f
            if (horiz && !oh || vert && !ov) continue        // seulement les ouvertures de murs parallèles
            val cx = ow.ax + (ow.bx - ow.ax) * o.t; val cy = ow.ay + (ow.by - ow.ay) * o.t
            val c = if (horiz) cx else cy
            cands.add(Cand(c, c, cx, cy))                                           // centre sur centre
            cands.add(Cand(c - o.w / 2 + w / 2, c - o.w / 2, cx, cy))               // bord gauche (ou haut) sur bord gauche
            cands.add(Cand(c + o.w / 2 - w / 2, c + o.w / 2, cx, cy))               // bord droit (ou bas) sur bord droit
        }
        for (c in p.columns) ptCand(c.x, c.y)
        for (m in p.walls) { if (m.id == wl.id) continue; ptCand(m.ax, m.ay); ptCand(m.bx, m.by) }
        for (g in p.pegs) ptCand(g.x, g.y)
        var best: Cand? = null; var bd = tol
        for (c in cands) { val d = abs(c.center - cur); if (d < bd) { bd = d; best = c } }
        val b = best ?: return t to emptyList()
        val half = w / 2f / len
        val nt = ((b.center - a0) / (a1 - a0)).coerceIn(half, 1f - half)
        // le trait va du repère ancien jusqu'au mur, à l'endroit aligné
        val g = if (horiz) Guide(b.at, b.ry, b.at, perp) else Guide(b.rx, b.at, perp, b.at)
        return nt to (if (hypot(g.x2 - g.x1, g.y2 - g.y1) > 0.02f) listOf(g) else emptyList())
    }
}
