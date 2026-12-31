package com.archiplan

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.*

// ======================================================================================================
// Coupes et élévations : le dessin technique (hachures, traits, niveaux, cotes) d'un « Doc » calculé par Coupes.
// ======================================================================================================

/** Ce qu'on affiche en plus du dessin lui-même. */
class Opt(val cotes: Boolean = true, val pieces: Boolean = true, val reperes: Boolean = true, val titre: Boolean = true)

object CoupesDessin {
    private const val BLANC = 0xFFFFFFFF.toInt()
    private const val GRIS = 0xFF607D8B.toInt()
    private const val TERRE = 0xFFEADFCB.toInt()
    private const val VITRE = 0xFFCFE6F4.toInt()

    private class Marges(val g: Float, val d: Float, val h: Float, val b: Float)
    private fun marges(k: Float): Marges = Marges(66f * k, 84f * k, 48f * k, 80f * k)

    /**
     * Pour une feuille de papier (w, h en points, textes de taille k) : la plus grande échelle (1/N, N au moins égal à `min`) où le dessin tient,
     * et les points par mètre qui en découlent.
     */
    fun ajuste(d: Doc, w: Float, h: Float, k: Float = 1f, min: Int = 0): Pair<Int, Float> {
        val m = marges(k)
        val aw = w - m.g - m.d; val ah = h - m.h - m.b
        val zh = d.zmax - d.zmin
        for (n in ECHELLES) {
            if (n < min) continue
            val ppm = 2834.6f / n
            if (d.v.len * ppm <= aw && zh * ppm <= ah) return n to ppm
        }
        return ECHELLES.last() to 2834.6f / ECHELLES.last()
    }

    fun coupe(c: Canvas, p: Project, k: Coupe, w: Float, h: Float, o: Opt = Opt()) { tracer(c, Coupes.doc(p, k), w, h, null, null, o) }
    fun elevation(c: Canvas, p: Project, cote: Int, w: Float, h: Float, o: Opt = Opt()) { tracer(c, Coupes.docElevation(p, cote), w, h, null, null, o) }

    // ---------------------------------------------------------------------------------------------- le dessin
    fun tracer(c: Canvas, d: Doc, w: Float, h: Float, ppmFixe: Float? = null, echelle: String? = null, o: Opt = Opt(), fond: Int? = BLANC, kFixe: Float? = null): Float {
        val k = kFixe ?: (min(w, h) / 600f)
        val mg = marges(k)
        val aw = w - mg.g - mg.d; val ah = h - mg.h - mg.b
        val uw = d.v.len.coerceAtLeast(0.1f); val zh = (d.zmax - d.zmin).coerceAtLeast(0.1f)
        val ppm = ppmFixe ?: min(aw / uw, ah / zh)
        val ox = mg.g + (aw - uw * ppm) / 2
        val oy = mg.h + (ah - zh * ppm) / 2
        fun X(u: Float) = ox + u * ppm
        fun Y(z: Float) = oy + (d.zmax - z) * ppm
        val sw = max(1.1f * k, 0.8f)                                   // épaisseur du trait des surfaces coupées

        c.save()
        c.clipRect(0f, 0f, w, h)
        if (fond != null) c.drawRect(0f, 0f, w, h, Paint().also { it.color = fond; it.style = Paint.Style.FILL })

        val pf = Paint(Paint.ANTI_ALIAS_FLAG).also { it.style = Paint.Style.FILL }
        val ps = Paint(Paint.ANTI_ALIAS_FLAG).also { it.style = Paint.Style.STROKE }
        val pt = Paint(Paint.ANTI_ALIAS_FLAG).also { it.style = Paint.Style.FILL }

        fun chemin(pts: List<Pt>): Path = Path().also { pa ->
            pts.forEachIndexed { i, q -> if (i == 0) pa.moveTo(X(q.first), Y(q.second)) else pa.lineTo(X(q.first), Y(q.second)) }
            pa.close()
        }
        fun texte(s: String, x: Float, y: Float, size: Float, col: Int, gras: Boolean = false, align: Paint.Align = Paint.Align.CENTER) {
            pt.color = col; pt.textSize = size; pt.textAlign = align; pt.isFakeBoldText = gras
            c.drawText(s, x, y, pt)
            pt.isFakeBoldText = false
        }

        // ---- lignes de niveau
        ps.color = 0xFF90A4AE.toInt(); ps.strokeWidth = max(0.7f * k, 0.6f); ps.pathEffect = DashPathEffect(floatArrayOf(9f * k, 3f * k, 2f * k, 3f * k), 0f)
        for ((_, z) in d.niveaux) c.drawLine(ox - 10f * k, Y(z), X(uw) + 8f * k, Y(z), ps)
        ps.pathEffect = null

        // ---- terre (coupe) ou ligne du sol (élévation)
        val coupe = d.v.coupe
        val profil = if (coupe) d.sol.dropLast(2) else d.sol
        if (coupe && d.sol.size >= 4) {
            val path = chemin(d.sol)
            pf.color = TERRE; c.drawPath(path, pf)
            hachurer(c, path, bornes(d.sol, ::X, ::Y), Coupes_H.TERRE, ppm, k)
        }
        // sous-sols : le vide à l'intérieur de la terre
        for (vd in d.vides) { pf.color = vd.fill; c.drawPath(chemin(vd.pts), pf) }

        // ---- ce qu'on voit derrière le plan (du plus loin au plus proche). Les éléments à la même profondeur (murs
        // côte à côte, bout à bout) forment un groupe : on trace d'abord leurs contours puis leur remplissage, pour qu'il
        // n'y ait pas de trait entre deux murs qui se touchent.
        run {
            val lw = max(0.8f * k, 0.6f)
            var i = 0
            while (i < d.fond.size) {
                var j = i + 1
                while (j < d.fond.size && abs(d.fond[j].depth - d.fond[i].depth) <= 0.02f) j++
                val groupe = d.fond.subList(i, j)
                val polys = groupe.mapNotNull { it.poly }
                val chemins = polys.map { chemin(it.pts) }
                ps.color = 0xFF546E7A.toInt(); ps.strokeWidth = 2f * lw + 1f
                for (pa in chemins) c.drawPath(pa, ps)
                for ((n, pa) in chemins.withIndex()) {
                    pf.color = polys[n].fill; pf.style = Paint.Style.FILL_AND_STROKE; pf.strokeWidth = 1f
                    ps.color = polys[n].fill
                    c.drawPath(pa, pf)
                    pf.style = Paint.Style.FILL; pf.strokeWidth = 1f
                }
                // en élévation, un fin trait marque la hauteur des planchers sur les murs
                if (!coupe) for (po in polys) {
                    if (po.pts.size != 4) continue
                    val zl = po.pts.minOf { it.second }; val zh2 = po.pts.maxOf { it.second }
                    val ul = po.pts.minOf { it.first }; val uh = po.pts.maxOf { it.first }
                    ps.color = 0xFF78909C.toInt(); ps.strokeWidth = max(0.6f * k, 0.5f)
                    for ((_, z) in d.niveaux) if (abs(z) > 0.05f && z > zl - 0.01f && z < zh2 - 0.05f) c.drawLine(X(ul), Y(z), X(uh), Y(z), ps)
                }
                for (it in groupe) { val ov = it.ouv; if (ov != null) ouverture(c, ov, ::X, ::Y, ppm, k, o.reperes, pf, ps, pt) }
                i = j
            }
        }

        // ---- en élévation, le terrain cache ce qui est en dessous (sous-sol, fondations)
        if (!coupe && profil.size >= 2) {
            val masque = Path()
            profil.forEachIndexed { i, q -> if (i == 0) masque.moveTo(X(q.first), Y(q.second)) else masque.lineTo(X(q.first), Y(q.second)) }
            masque.lineTo(X(profil.last().first), h); masque.lineTo(X(profil.first().first), h); masque.close()
            pf.color = fond ?: BLANC; c.drawPath(masque, pf)
            val bande = profil + profil.reversed().map { it.first to (it.second - 7f * k / ppm) }
            val pb = chemin(bande)
            pf.color = 0xFFF1EFEA.toInt(); c.drawPath(pb, pf)
            hachurer(c, pb, bornes(bande, ::X, ::Y), Coupes_H.TERRE, ppm, k)
        }

        // ---- ligne du sol
        if (profil.size >= 2) {
            ps.color = TRAIT_SOL; ps.strokeWidth = 2.2f * k
            val pa = Path()
            profil.forEachIndexed { i, q -> if (i == 0) pa.moveTo(X(q.first), Y(q.second)) else pa.lineTo(X(q.first), Y(q.second)) }
            c.drawPath(pa, ps)
        }

        // ---- surfaces coupées : le contour d'abord, puis le remplissage qui recouvre la moitié intérieure du trait
        // (les surfaces qui se touchent n'ont ainsi pas de trait entre elles), puis les hachures
        val paths = d.coupe.map { chemin(it.pts) }
        ps.color = Coupes.TRAIT; ps.strokeWidth = 2f * sw + 1f
        for (pa in paths) c.drawPath(pa, ps)
        for ((i, pa) in paths.withIndex()) {
            pf.color = d.coupe[i].fill; pf.style = Paint.Style.FILL_AND_STROKE; pf.strokeWidth = 1f
            ps.color = d.coupe[i].fill
            c.drawPath(pa, pf)
            pf.style = Paint.Style.FILL; pf.strokeWidth = 1f
        }
        for ((i, pa) in paths.withIndex()) hachurer(c, pa, bornes(d.coupe[i].pts, ::X, ::Y), d.coupe[i].hach, ppm, k)

        // ---- portes et fenêtres coupées
        for (ov in d.ouvCoupe) ouvertureCoupe(c, ov, ::X, ::Y, ppm, k, pf, ps)

        // ---- noms des pièces
        if (o.pieces && coupe) for (pc in d.pieces) {
            if (pc.nom.isBlank()) continue
            val x0 = X(pc.u0); val x1 = X(pc.u1)
            val tailleT = 9f * k
            pt.textSize = tailleT; pt.isFakeBoldText = false
            var t = pc.nom
            if (pt.measureText(t) > (x1 - x0) * 0.95f) t = pc.nom.split(' ').first()
            if (pt.measureText(t) > (x1 - x0) * 0.95f) continue
            texte(t, (x0 + x1) / 2, Y(pc.z) - 7f * k, tailleT, 0xFF455A64.toInt())
        }

        // ---- niveaux : repères à gauche
        for ((lab, z) in d.niveaux) {
            val xm = ox - 8f * k; val y = Y(z)
            pf.color = Coupes.TRAIT
            val tri = Path().also { it.moveTo(xm - 5f * k, y - 8f * k); it.lineTo(xm + 5f * k, y - 8f * k); it.lineTo(xm, y); it.close() }
            c.drawPath(tri, pf)
            ps.color = Coupes.TRAIT; ps.strokeWidth = max(0.8f * k, 0.6f)
            c.drawLine(xm - 14f * k, y, xm + 5f * k, y, ps)
            texte(lab, xm - 10f * k, y - 10f * k, 8.6f * k, Coupes.TRAIT, true, Paint.Align.RIGHT)
        }

        // ---- cotes
        if (o.cotes) {
            val zb = Y(d.zmin)
            if (d.chaineU.size >= 2) {
                val y1 = zb + 18f * k; val y2 = y1 + 15f * k
                ps.color = 0xFF90A4AE.toInt(); ps.strokeWidth = max(0.5f * k, 0.5f)
                for (u in d.chaineU) c.drawLine(X(u), zb + 3f * k, X(u), y2 + 4f * k, ps)
                for (i in 0 until d.chaineU.size - 1) {
                    val a = d.chaineU[i]; val b = d.chaineU[i + 1]
                    if (b - a >= 0.02f) cotH(c, X(a), X(b), y1, "%.2f".format(b - a), k, pt, ps)
                }
                if (d.chaineU.size > 2) cotH(c, X(d.chaineU.first()), X(d.chaineU.last()), y2, "%.2f".format(d.chaineU.last() - d.chaineU.first()), k, pt, ps)
            }
            if (d.chaineZ.size >= 2) {
                val x1 = X(uw) + 18f * k; val x2 = x1 + 22f * k
                ps.color = 0xFF90A4AE.toInt(); ps.strokeWidth = max(0.5f * k, 0.5f)
                for (z in d.chaineZ) c.drawLine(X(uw) + 3f * k, Y(z), x2 + 4f * k, Y(z), ps)
                for (i in 0 until d.chaineZ.size - 1) {
                    val a = d.chaineZ[i]; val b = d.chaineZ[i + 1]
                    if (b - a >= 0.02f) cotV(c, Y(a), Y(b), x1, "%.2f".format(b - a), k, pt, ps)
                }
                if (d.chaineZ.size > 2) cotV(c, Y(d.chaineZ.first()), Y(d.chaineZ.last()), x2, "%.2f".format(d.chaineZ.last() - d.chaineZ.first()), k, pt, ps)
            }
        }

        // ---- titre, échelle graphique
        if (o.titre) texte(d.titre, 10f * k, 22f * k, 14f * k, Coupes.TRAIT, true, Paint.Align.LEFT)
        texte("Regard vers " + d.regard + (if (echelle != null) "  ·  Échelle $echelle" else ""), 10f * k, (if (o.titre) 36f else 22f) * k, 9f * k, GRIS, false, Paint.Align.LEFT)
        val barre = listOf(1f, 2f, 5f, 10f).firstOrNull { it * ppm >= 44f * k } ?: 10f
        val bx = 10f * k; val by = h - 14f * k; val seg = barre / 2f
        for (i in 0 until 2) {
            pf.color = if (i == 0) Coupes.TRAIT else BLANC
            c.drawRect(bx + i * seg * ppm, by, bx + (i + 1) * seg * ppm, by + 4f * k, pf)
        }
        ps.color = Coupes.TRAIT; ps.strokeWidth = max(0.7f * k, 0.5f)
        c.drawRect(bx, by, bx + barre * ppm, by + 4f * k, ps)
        texte("0", bx, by - 2f * k, 7.5f * k, Coupes.TRAIT)
        texte(if (barre >= 1f) "${barre.roundToInt()} m" else "%.1f m".format(barre), bx + barre * ppm, by - 2f * k, 7.5f * k, Coupes.TRAIT)
        c.restore()
        return ppm
    }

    private const val TRAIT_SOL = 0xFF3E2723.toInt()

    private fun bornes(pts: List<Pt>, fx: (Float) -> Float, fy: (Float) -> Float): RectF {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (q in pts) { val x = fx(q.first); val y = fy(q.second); l = min(l, x); r = max(r, x); t = min(t, y); b = max(b, y) }
        return RectF(l, t, r, b)
    }

    // ---------------------------------------------------------------------------------------------- hachures
    private fun hachurer(c: Canvas, path: Path, bb: RectF, kind: Int, ppm: Float, k: Float) {
        if (kind == H_AUCUN || bb.width() < 1f || bb.height() < 1f) return
        val pl = Paint(Paint.ANTI_ALIAS_FLAG).also { it.style = Paint.Style.STROKE }
        c.save(); c.clipPath(path)
        fun montante(sp: Float) {            // traits « / » : x + y = n·sp
            var n = floor((bb.left + bb.top) / sp).toInt()
            val fin = ceil((bb.right + bb.bottom) / sp).toInt()
            while (n <= fin) { c.drawLine(n * sp - bb.top, bb.top, n * sp - bb.bottom, bb.bottom, pl); n++ }
        }
        fun descendante(sp: Float) {         // traits « \ » : x − y = n·sp
            var n = floor((bb.left - bb.bottom) / sp).toInt()
            val fin = ceil((bb.right - bb.top) / sp).toInt()
            while (n <= fin) { c.drawLine(n * sp + bb.top, bb.top, n * sp + bb.bottom, bb.bottom, pl); n++ }
        }
        when (kind) {
            H_MACON -> { pl.color = 0xFF37474F.toInt(); pl.strokeWidth = max(0.55f * k, 0.5f); montante(max(4f * k, 0.085f * ppm)) }
            H_BETON -> {
                pl.color = 0xFF37474F.toInt(); pl.strokeWidth = max(0.5f * k, 0.5f); montante(max(3.4f * k, 0.06f * ppm))
                pl.color = 0xFF78909C.toInt(); pl.strokeWidth = max(0.4f * k, 0.4f); descendante(max(8f * k, 0.15f * ppm))
            }
            H_TOIT -> { pl.color = 0xFF6D4C41.toInt(); pl.strokeWidth = max(0.5f * k, 0.5f); montante(max(3.4f * k, 0.055f * ppm)) }
            H_TERRE -> {
                pl.color = 0xFF8D6E63.toInt(); pl.strokeWidth = max(0.6f * k, 0.5f)
                val sp = max(9f * k, 0.2f * ppm)
                var j = floor(bb.top / sp).toInt()
                val jf = ceil(bb.bottom / sp).toInt()
                while (j <= jf) {
                    var i = floor(bb.left / sp).toInt() - 1
                    val fi = ceil(bb.right / sp).toInt()
                    while (i <= fi) {
                        val hsh = (i * 73856093) xor (j * 19349663)
                        val ox = ((hsh and 255) / 255f - 0.5f) * sp * 0.6f
                        val oy = (((hsh shr 8) and 255) / 255f - 0.5f) * sp * 0.6f
                        val x = (i + (if (j % 2 == 0) 0f else 0.5f)) * sp + ox; val y = j * sp + oy
                        val l = sp * (0.18f + ((hsh shr 16) and 7) / 40f)
                        c.drawLine(x, y, x + l, y - l * 0.3f, pl)
                        i++
                    }
                    j++
                }
            }
        }
        c.restore()
    }

    // ---------------------------------------------------------------------------------------------- portes et fenêtres
    private fun couleurCadre(o: Opening): Int {
        val b = if (o.tint != -1) o.tint else o.mat.base
        val r = ((b shr 16) and 255) * 0.55f; val g = ((b shr 8) and 255) * 0.55f; val bl = (b and 255) * 0.55f
        return (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or bl.toInt()
    }

    /** Porte ou fenêtre vue de face (élévation, ou derrière le plan de coupe). */
    private fun ouverture(c: Canvas, ov: OuvIt, fx: (Float) -> Float, fy: (Float) -> Float, ppm: Float, k: Float, reperes: Boolean, pf: Paint, ps: Paint, pt: Paint) {
        val x0 = fx(ov.u0); val x1 = fx(ov.u1); val yTop = fy(ov.z1); val yBot = fy(ov.z0)
        if (x1 - x0 < 1f || yBot - yTop < 1f) return
        val o = ov.o
        val cadre = couleurCadre(o)
        val porte = o.type == OType.DOOR
        val path = Path()
        when (o.shape) {
            OShape.ARCH -> {
                val r = (x1 - x0) / 2
                path.moveTo(x0, yBot); path.lineTo(x0, yTop + r)
                for (i in 1..10) { val a = PI * i / 10; path.lineTo((x0 + r - r * cos(a)).toFloat(), (yTop + r - r * sin(a)).toFloat()) }
                path.lineTo(x1, yBot); path.close()
            }
            OShape.ROUND -> { path.addCircle((x0 + x1) / 2, (yTop + yBot) / 2, min(x1 - x0, yBot - yTop) / 2, Path.Direction.CW) }
            else -> { path.moveTo(x0, yTop); path.lineTo(x1, yTop); path.lineTo(x1, yBot); path.lineTo(x0, yBot); path.close() }
        }
        pf.color = if (porte) melange(o.mat.base, 0xFFFFFFFF.toInt(), 0.15f) else VITRE
        c.drawPath(path, pf)
        val ft = max(1.5f * k, 0.05f * ppm)
        ps.color = cadre; ps.strokeWidth = ft; ps.strokeJoin = Paint.Join.MITER
        c.drawPath(path, ps)
        ps.strokeJoin = Paint.Join.MITER
        val fin = max(0.6f * k, 0.5f)
        ps.strokeWidth = fin
        val xm = (x0 + x1) / 2; val ym = (yTop + yBot) / 2
        if (o.kind == OKind.DOUBLE || o.kind == OKind.COULISSANT) { ps.strokeWidth = max(1.1f * k, ft * 0.7f); c.drawLine(xm, yTop, xm, yBot, ps) }
        if (porte) {
            // panneaux de la porte
            ps.color = melange(cadre, 0xFFFFFFFF.toInt(), 0.2f); ps.strokeWidth = fin
            val mgx = (x1 - x0) * 0.14f; val mgy = (yBot - yTop) * 0.06f
            if (o.kind != OKind.DOUBLE && o.kind != OKind.COULISSANT) {
                c.drawRect(x0 + mgx, yTop + mgy + 0.02f * ppm, x1 - mgx, ym - mgy, ps)
                c.drawRect(x0 + mgx, ym + mgy, x1 - mgx, yBot - mgy, ps)
                pf.color = cadre; c.drawCircle(if (o.flipHinge) x0 + mgx * 0.9f else x1 - mgx * 0.9f, ym + mgy * 2, max(1.3f * k, 0.025f * ppm), pf)
            }
        } else if (o.shape == OShape.RECT && o.kind != OKind.FIXE) {
            // sens d'ouverture : deux traits qui se rejoignent du côté des gonds
            ps.color = 0xFF5D7585.toInt(); ps.strokeWidth = fin
            ps.pathEffect = DashPathEffect(floatArrayOf(4f * k, 2.5f * k), 0f)
            val gond = if (o.flipHinge) x1 else x0; val libre = if (o.flipHinge) x0 else x1
            if (o.kind == OKind.BATTANT) { c.drawLine(libre, yTop, gond, ym, ps); c.drawLine(libre, yBot, gond, ym, ps) }
            ps.pathEffect = null
            // appui de fenêtre
            ps.color = 0xFF455A64.toInt(); ps.strokeWidth = max(1.8f * k, 0.04f * ppm)
            c.drawLine(x0 - 0.03f * ppm, yBot + ps.strokeWidth / 2, x1 + 0.03f * ppm, yBot + ps.strokeWidth / 2, ps)
        }
        if (reperes && ov.rep.isNotEmpty() && x1 - x0 > 20f * k && yBot - yTop > 14f * k) {
            pt.color = 0xFF37474F.toInt(); pt.textSize = 8.5f * k; pt.textAlign = Paint.Align.CENTER; pt.isFakeBoldText = true
            c.drawText(ov.rep, xm, yTop - 3f * k, pt)
            pt.isFakeBoldText = false
        }
    }

    /** Porte ou fenêtre coupée : un vide dans le mur avec le profil du cadre. */
    private fun ouvertureCoupe(c: Canvas, ov: OuvIt, fx: (Float) -> Float, fy: (Float) -> Float, ppm: Float, k: Float, pf: Paint, ps: Paint) {
        val x0 = fx(ov.u0); val x1 = fx(ov.u1); val yTop = fy(ov.z1); val yBot = fy(ov.z0)
        if (x1 - x0 < 0.5f) return
        val cadre = couleurCadre(ov.o)
        pf.color = BLANC
        c.drawRect(x0, yTop, x1, yBot, pf)
        val xm = (x0 + x1) / 2
        val ep = max(1.2f * k, 0.035f * ppm)
        if (ov.o.type == OType.WINDOW) {
            ps.color = cadre; ps.strokeWidth = ep
            c.drawLine(xm, yTop, xm, yBot, ps)
            pf.color = cadre
            val lg = (x1 - x0) * 0.7f
            c.drawRect(xm - lg / 2, yTop - ep / 2, xm + lg / 2, yTop + ep, pf)
            c.drawRect(xm - lg / 2, yBot - ep, xm + lg / 2, yBot + ep / 2, pf)
        } else {
            pf.color = cadre
            c.drawRect(xm - ep / 2, yTop, xm + ep / 2, yBot, pf)
            c.drawRect(x0, yBot - max(1.5f * k, 0.02f * ppm), x1, yBot, pf)
        }
        // arêtes des tableaux : le mur se termine proprement de chaque côté
        ps.color = Coupes.TRAIT; ps.strokeWidth = max(1.1f * k, 0.8f)
        c.drawLine(x0, yTop, x0, yBot, ps); c.drawLine(x1, yTop, x1, yBot, ps)
    }

    private fun melange(a: Int, b: Int, t: Float): Int {
        fun ch(sh: Int) = ((((a shr sh) and 255) * (1 - t) + ((b shr sh) and 255) * t).roundToInt()).coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    // ---------------------------------------------------------------------------------------------- cotes
    private fun tick(c: Canvas, x: Float, y: Float, k: Float, ps: Paint) { c.drawLine(x - 3.5f * k, y + 3.5f * k, x + 3.5f * k, y - 3.5f * k, ps) }

    private fun cotH(c: Canvas, xa: Float, xb: Float, y: Float, txt: String, k: Float, pt: Paint, ps: Paint) {
        ps.color = Coupes.TRAIT; ps.strokeWidth = max(0.7f * k, 0.5f)
        c.drawLine(xa, y, xb, y, ps); tick(c, xa, y, k, ps); tick(c, xb, y, k, ps)
        pt.color = Coupes.TRAIT; pt.textSize = 8.2f * k; pt.textAlign = Paint.Align.CENTER
        if (pt.measureText(txt) + 2f <= xb - xa) c.drawText(txt, (xa + xb) / 2, y - 2.5f * k, pt)
        else { c.save(); c.translate((xa + xb) / 2 + 3f * k, y - 3f * k); c.rotate(-90f); pt.textAlign = Paint.Align.LEFT; c.drawText(txt, 0f, 0f, pt); c.restore() }
    }

    private fun cotV(c: Canvas, ya: Float, yb: Float, x: Float, txt: String, k: Float, pt: Paint, ps: Paint) {
        ps.color = Coupes.TRAIT; ps.strokeWidth = max(0.7f * k, 0.5f)
        c.drawLine(x, ya, x, yb, ps); tick(c, x, ya, k, ps); tick(c, x, yb, k, ps)
        pt.color = Coupes.TRAIT; pt.textSize = 8.2f * k; pt.textAlign = Paint.Align.CENTER
        if (abs(ya - yb) < 10f * k) return
        c.save(); c.translate(x - 3f * k, (ya + yb) / 2); c.rotate(-90f); c.drawText(txt, 0f, 0f, pt); c.restore()
    }
}

/** Genres de hachure (même valeurs que H_* de Coupes.kt). */
private object Coupes_H {
    const val TERRE = H_TERRE
}
