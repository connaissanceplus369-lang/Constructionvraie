package com.archiplan

import android.graphics.*
import kotlin.math.*

/** Rendu partagé écran / export (PNG, PDF) sur un android.graphics.Canvas. */
object Render {
    private fun paint(col: Int, st: Paint.Style = Paint.Style.FILL, sw: Float = 1f) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; style = st; strokeWidth = sw }

    private fun dark(c: Int, f: Float) = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    fun fitPlan(p: Project, w: Float, h: Float): Triple<Float, Float, Float> {
        val b0 = p.bounds()
        // pendant la retouche du terrain, l'écran montre tout le terrain
        val b = if (p.terrain.on && p.terrainEdit) floatArrayOf(min(b0[0], p.terrain.x0), min(b0[1], p.terrain.y0), max(b0[2], p.terrain.x1), max(b0[3], p.terrain.y1)) else b0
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

    private fun capPath(pts: List<Pair<Float, Float>>, fx: (Float) -> Float, fy: (Float) -> Float) = Path().apply {
        pts.forEachIndexed { i, q -> if (i == 0) moveTo(fx(q.first), fy(q.second)) else lineTo(fx(q.first), fy(q.second)) }
        close()
    }

    // ------------------------------------------------------------------ TEXTES
    private val typefaces = HashMap<String, Typeface>()

    /** Police réelle d'un texte (la même pour l'écran de réglages, le plan 2D et la vue 3D). */
    fun typefaceOf(pol: Police, bold: Boolean, italic: Boolean): Typeface {
        val key = pol.name + (if (bold) "B" else "") + (if (italic) "I" else "")
        return typefaces.getOrPut(key) {
            Typeface.create(pol.family, if (bold && italic) Typeface.BOLD_ITALIC else if (bold) Typeface.BOLD else if (italic) Typeface.ITALIC else Typeface.NORMAL)
        }
    }

    private fun textPaint(t: Texte, px: Float, color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = px; this.color = color; typeface = typefaceOf(t.police, t.bold, t.italic)
        isUnderlineText = t.underline; textAlign = Paint.Align.CENTER
    }

    /** Largeur et hauteur (m) du bloc de texte, pour le choisir au doigt et l'encadrer. */
    fun textBox(t: Texte): FloatArray {
        val lines = t.text.split('\n')
        val pp = textPaint(t, 100f, Color.BLACK)
        var w = 0f
        for (l in lines) w = max(w, pp.measureText(l))
        return floatArrayOf(max(w / 100f * t.size, t.size * 0.6f), t.size * 1.15f * lines.size)
    }

    /** Dessine le texte centré sur (0, 0) ; px = hauteur des lettres. Un fin contour clair (ou sombre pour un texte clair) le garde lisible sur les murs. */
    private fun drawTextBlock(c: Canvas, t: Texte, px: Float, alpha: Int = 255) {
        val lines = t.text.split('\n')
        val lh = px * 1.15f; val total = lh * lines.size
        val col = Color.argb(alpha * Color.alpha(t.color) / 255, Color.red(t.color), Color.green(t.color), Color.blue(t.color))
        val lum = (0.299f * Color.red(t.color) + 0.587f * Color.green(t.color) + 0.114f * Color.blue(t.color)) / 255f
        val halo = if (lum > 0.72f) Color.argb(alpha * 200 / 255, 27, 42, 65) else Color.argb(alpha * 215 / 255, 255, 255, 255)
        val fill = textPaint(t, px, col)
        val ring = textPaint(t, px, halo).apply { style = Paint.Style.STROKE; strokeWidth = max(px * 0.16f, 1.2f); strokeJoin = Paint.Join.ROUND }
        for ((k, ln) in lines.withIndex()) {
            val by = -total / 2 + lh * (k + 0.5f) + px * 0.35f
            c.drawText(ln, 0f, by, ring)
            c.drawText(ln, 0f, by, fill)
        }
    }

    // ------------------------------------------------------------------ PLAN 2D
    fun plan(c: Canvas, p: Project, w: Float, h: Float, s: Float, ox: Float, oy: Float, draft: List<Wall> = emptyList(), sels: List<Sel> = emptyList(), draftColor: Int = 0x881E88E5.toInt(), showHidden: Boolean = false) {
        val u = min(w, h) / 900f
        fun sx(x: Float) = x * s + ox
        fun sy(y: Float) = y * s + oy
        c.drawRect(0f, 0f, w, h, paint(Color.WHITE))
        val gst = p.gridStep
        if (gst > 0f && gst * s >= 7f) {
            // grille réglable : un trait tous les « pas » ; avec un pas fin, chaque mètre est un peu plus marqué
            val gp = paint(0xFFE3E8EC.toInt(), Paint.Style.STROKE, 1f)
            val gm = paint(0xFFCDD5DB.toInt(), Paint.Style.STROKE, 1.4f)
            fun major(v: Float) = gst < 1f && abs(v - v.roundToInt()) < 1e-3f
            var kx = floor(-ox / (s * gst)).toInt()
            while (kx * gst * s + ox <= w) { val xx = kx * gst * s + ox; c.drawLine(xx, 0f, xx, h, if (major(kx * gst)) gm else gp); kx++ }
            var ky = floor(-oy / (s * gst)).toInt()
            while (ky * gst * s + oy <= h) { val yy = ky * gst * s + oy; c.drawLine(0f, yy, w, yy, if (major(ky * gst)) gm else gp); ky++ }
        }
        fun quad(f: FloatArray) = Path().apply {
            moveTo(sx(f[0]), sy(f[1])); lineTo(sx(f[2]), sy(f[3])); lineTo(sx(f[4]), sy(f[5])); lineTo(sx(f[6]), sy(f[7])); close()
        }
        val hi = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 3.5f * u)
        val ap = paint(0xFF37474F.toInt()).apply { textSize = 22f * u; textAlign = Paint.Align.CENTER }
        val lvl = p.level
        fun on(k: Calque) = p.calqueVisible(k)
        // niveau du dessous : en gris clair, comme un calque, pour s'y repérer
        if (lvl > p.lvMin) {
            val gp = paint(0x33607D8B)
            val gs = paint(0x33607D8B, Paint.Style.STROKE, 1f)
            for (wl in p.walls) if (wl.lv == lvl - 1) { val q = quad(corners(p, wl)); c.drawPath(q, gp); c.drawPath(q, gs) }
            for (cp in p.nodeCaps(lvl - 1)) c.drawPath(capPath(cp.pts, ::sx, ::sy), gp)
            for (col in p.columns) if (col.lv == lvl - 1) {
                val r = RectF(sx(col.x - col.size / 2), sy(col.y - col.depth / 2), sx(col.x + col.size / 2), sy(col.y + col.depth / 2))
                if (col.round) c.drawOval(r, gp) else c.drawRect(r, gp)
            }
        }
        // terrain en relief : courbes de niveau, plateforme, et (outil Terrain) le maillage avec son dégradé de hauteurs
        if (p.terrain.on && on(Calque.TERRAIN) && (lvl <= 0 || p.terrainEdit)) drawTerrain2d(c, p, u, p.terrainEdit && showHidden, ::sx, ::sy)
        val slabTags = ArrayList<RectF>()                                   // étiquettes de dalles : les cotes de murs les contournent
        class FondLbl(val x: Float, val y: Float, val ang: Float, val txt: String, val room: Float)
        val fondLbls = ArrayList<FondLbl>()                                 // étiquettes de semelles : écrites par-dessus les murs
        for (sl in p.slabs) {
            if (sl.lv != lvl || !on(slabCalque(sl))) continue
            if (sl.pts.size < 3) continue
            val path = Path().apply {
                sl.pts.forEachIndexed { i, pt -> if (i == 0) moveTo(sx(pt.first), sy(pt.second)) else lineTo(sx(pt.first), sy(pt.second)) }
                close()
            }
            val fond = sl.sub == SlabSub.FONDATION
            val bc = if (fond) 0xFFA1887F.toInt() else sl.mat.base
            val ceiling = sl.sub == SlabSub.PLAFOND
            c.drawPath(path, paint(Color.argb(if (fond) 85 else if (sl.name != "Dalle") 200 else if (ceiling) 45 else 110, Color.red(bc), Color.green(bc), Color.blue(bc))))
            c.drawPath(path, paint(if (fond) 0xFF6D4C41.toInt() else if (ceiling) 0xFF90A4AE.toInt() else 0xFF607D8B.toInt(), Paint.Style.STROKE, 2f * u).apply {
                if (ceiling) pathEffect = DashPathEffect(floatArrayOf(4f * u, 6f * u), 0f)
                if (fond) pathEffect = DashPathEffect(floatArrayOf(11f * u, 6f * u), 0f)
            })
            // garde-corps du balcon : un trait épais sur chaque côté libre, avec un poteau à chaque bout
            if (sl.rail > 0f) {
                val rp = paint(0xFF37474F.toInt(), Paint.Style.STROKE, 3.4f * u)
                val dp = paint(0xFF37474F.toInt())
                for ((a, b) in p.railEdges(sl)) {
                    c.drawLine(sx(a.first), sy(a.second), sx(b.first), sy(b.second), rp)
                    c.drawCircle(sx(a.first), sy(a.second), 3.6f * u, dp); c.drawCircle(sx(b.first), sy(b.second), 3.6f * u, dp)
                }
            }
            if (Sel.S(sl.id) in sels) c.drawPath(path, hi)
            val mx = sl.pts.map { it.first }.average().toFloat(); val my = sl.pts.map { it.second }.average().toFloat()
            if (fond) {
                val r = Fond.rect(sl.pts)
                var ang = 0f; var room = 1e6f; var ly = my
                if (r != null) {
                    val a0 = sl.pts[0]; val a1 = sl.pts[1]; val a2 = sl.pts[2]
                    val l1 = hypot(a1.first - a0.first, a1.second - a0.second); val l2 = hypot(a2.first - a1.first, a2.second - a1.second)
                    val d0 = if (l1 >= l2) a0 else a1; val d1 = if (l1 >= l2) a1 else a2
                    ang = Math.toDegrees(atan2((sy(d1.second) - sy(d0.second)).toDouble(), (sx(d1.first) - sx(d0.first)).toDouble())).toFloat()
                    if (ang > 90f) ang -= 180f
                    if (ang < -90f) ang += 180f
                    room = r.first * s
                    if (sl.tag == Fond.ISOLEE) ly = my + r.second / 2 + 0.22f
                }
                fondLbls.add(FondLbl(mx, ly, ang, Fond.etiquette(sl), room))
                continue
            }
            val slTxt = "${if (sl.name == "Dalle") sl.sub.label else sl.name} %.1f m²".format(polyArea(sl.pts))
            c.drawText(slTxt, sx(mx), sy(my), ap)
            val slW = ap.measureText(slTxt) / 2f + 4f
            slabTags.add(RectF(sx(mx) - slW, sy(my) - 22f * u, sx(mx) + slW, sy(my) + 8f * u))
        }
        if (on(Calque.DESSINS)) drawDessins(c, p, lvl, u, s, sels, { v -> sx(v) }, { v -> sy(v) }, true)
        for (wl in p.walls) {
            if (wl.lv != lvl || !on(Calque.MURS)) continue
            val q = quad(corners(p, wl))
            val fc = dark(wl.mat.base, 0.45f)
            c.drawPath(q, paint(fc))
            c.drawPath(q, paint(fc, Paint.Style.STROKE, 1.2f))   // referme les jointures entre murs voisins
        }
        // jonctions à plusieurs murs (T, croix) : la zone centrale est remplie
        if (on(Calque.MURS)) for (cp in p.nodeCaps(lvl)) {
            val fc = dark(cp.wall.mat.base, 0.45f)
            val cpath = capPath(cp.pts, ::sx, ::sy)
            c.drawPath(cpath, paint(fc)); c.drawPath(cpath, paint(fc, Paint.Style.STROKE, 1.2f))
        }
        for (wl in p.walls) {
            if (wl.lv == lvl && on(Calque.MURS) && Sel.W(wl.id) in sels) c.drawPath(quad(corners(p, wl)), hi)
        }
        // poutres (au-dessus du plan de coupe : en tirets) et garde-corps (trait plein avec poteaux)
        for (b in p.barres) {
            if (b.lv != lvl || !on(Calque.STRUCTURE)) continue
            val l = b.len; if (l < 0.01f) continue
            val ux = (b.bx - b.ax) / l; val uy = (b.by - b.ay) / l
            val hw = if (b.kind == BarKind.POUTRE) b.w / 2 else max(b.w, 0.12f) / 2
            val nx = -uy * hw; val ny = ux * hw
            val bp = Path().apply {
                moveTo(sx(b.ax + nx), sy(b.ay + ny)); lineTo(sx(b.bx + nx), sy(b.by + ny)); lineTo(sx(b.bx - nx), sy(b.by - ny)); lineTo(sx(b.ax - nx), sy(b.ay - ny)); close()
            }
            if (b.kind == BarKind.POUTRE) {
                c.drawPath(bp, paint(Color.argb(70, 109, 76, 65)))
                c.drawPath(bp, paint(0xFF6D4C41.toInt(), Paint.Style.STROKE, 1.8f * u).apply { pathEffect = DashPathEffect(floatArrayOf(9f * u, 6f * u), 0f) })
            } else {
                c.drawLine(sx(b.ax), sy(b.ay), sx(b.bx), sy(b.by), paint(0xFF37474F.toInt(), Paint.Style.STROKE, max(4.6f * max(u, 0.85f), b.w * s)))
                val n = ceil(l / 1.2f).toInt().coerceAtLeast(1)
                val dp = paint(0xFF37474F.toInt())
                for (k in 0..n) c.drawCircle(sx(b.ax + (b.bx - b.ax) * k / n), sy(b.ay + (b.by - b.ay) * k / n), 5.2f * max(u, 0.85f), dp)
            }
            if (Sel.B(b.id) in sels) c.drawPath(bp, hi)
        }
        val white = paint(Color.WHITE)
        val line = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 2.5f * u)
        val darkP = paint(0xFF37474F.toInt(), Paint.Style.STROKE, 2f * u)
        for (o in p.openings) {
            val wl = p.walls.firstOrNull { it.id == o.wallId } ?: continue
            if (wl.lv != lvl || !on(Calque.OUVERTURES)) continue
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
            // double battant et coulissant n'existent qu'en rectangle ; une forme cintrée ou ronde reste à un battant
            val kind = if (o.shape == OShape.RECT) o.kind else OKind.BATTANT
            val iw = o.w - 2 * fw
            val side = if (o.flipSide) -1f else 1f
            /** Vantail ouvert à 90° autour d'un pivot, avec son arc de débattement (dashed = trait pointillé léger pour les fenêtres). */
            fun swing(pivotS: Float, hingeAtB: Boolean, len: Float, fill: Int, dashed: Boolean) {
                val lf = box(pivotS - 0.02f, pivotS + 0.02f, 0f, side * len)
                c.drawPath(quad(lf), paint(fill)); c.drawPath(quad(lf), darkP)
                val pv = lp(pivotS, 0f)
                val closed = floatArrayOf(if (hingeAtB) -dx else dx, if (hingeAtB) -dy else dy)
                val open = floatArrayOf(-dy * side, dx * side)
                val sweep = if (closed[0] * open[1] - closed[1] * open[0] > 0f) 90f else -90f
                val r = len * s
                val lpnt = if (dashed) paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 1.6f * u).apply { pathEffect = DashPathEffect(floatArrayOf(7f * u, 5f * u), 0f) } else line
                c.drawArc(RectF(sx(pv[0]) - r, sy(pv[1]) - r, sx(pv[0]) + r, sy(pv[1]) + r),
                    Math.toDegrees(atan2(closed[1].toDouble(), closed[0].toDouble())).toFloat(), sweep, false, lpnt)
            }
            /** Deux panneaux qui se croisent sur deux rails, avec la flèche du sens de glissement. */
            fun sliding(fill: Int, arrowCol: Int) {
                val ov = 0.06f
                val half = (iw + ov) / 2
                val p1 = box(fw, fw + half, -hn * 0.55f, -hn * 0.12f)
                val p2 = box(o.w - fw - half, o.w - fw, hn * 0.12f, hn * 0.55f)
                for (pp in listOf(p1, p2)) { c.drawPath(quad(pp), paint(fill)); c.drawPath(quad(pp), darkP) }
                val ap = paint(arrowCol, Paint.Style.STROKE, 2f * u)
                val ta = hn + 0.09f
                val a0 = lp(fw + iw * 0.3f, ta * side); val a1 = lp(fw + iw * 0.7f, ta * side)
                c.drawLine(sx(a0[0]), sy(a0[1]), sx(a1[0]), sy(a1[1]), ap)
                for (sgn in listOf(-1f, 1f)) {
                    val h = lp(fw + iw * 0.7f - 0.09f, (ta + sgn * 0.05f) * side)
                    c.drawLine(sx(a1[0]), sy(a1[1]), sx(h[0]), sy(h[1]), ap)
                }
            }
            if (o.type == OType.DOOR) {
                // dormant : deux montants
                for (s0 in listOf(0f, o.w - fw)) { c.drawPath(quad(box(s0, s0 + fw, -hn, hn)), jambFill); c.drawPath(quad(box(s0, s0 + fw, -hn, hn)), darkP) }
                val doorFill = 0xFFE0C9A0.toInt()
                when (kind) {
                    OKind.DOUBLE -> {
                        val len = (iw / 2f).coerceAtLeast(0.2f)
                        swing(fw, false, len, doorFill, false); swing(o.w - fw, true, len, doorFill, false)
                    }
                    OKind.COULISSANT -> sliding(doorFill, 0xFF455A64.toInt())
                    else -> swing(if (o.flipHinge) o.w - fw else fw, o.flipHinge, (o.w - 2 * fw).coerceAtLeast(0.2f), doorFill, false)
                }
            } else {
                // fenêtre : cadre, vitrage, ouvrants
                c.drawPath(quad(box(0f, o.w, -hn, hn)), darkP)
                for (s0 in listOf(0f, o.w - fw)) { c.drawPath(quad(box(s0, s0 + fw, -hn, hn)), jambFill); c.drawPath(quad(box(s0, s0 + fw, -hn, hn)), darkP) }
                if (kind == OKind.COULISSANT) {
                    sliding(0xFFBBDEFB.toInt(), 0xFF1E88E5.toInt())
                } else {
                    for (tt in listOf(-hn / 3, hn / 3)) {
                        val a = lp(fw, tt); val b = lp(o.w - fw, tt)
                        c.drawLine(sx(a[0]), sy(a[1]), sx(b[0]), sy(b[1]), line)
                    }
                    val nS = when (kind) { OKind.FIXE -> 1; OKind.DOUBLE -> 2; else -> when { iw < 0.7f -> 1; iw < 1.9f -> 2; iw < 3.0f -> 3; else -> 4 } }
                    for (k in 1 until nS) {
                        val a = lp(fw + iw * k / nS, -hn / 2); val b = lp(fw + iw * k / nS, hn / 2)
                        c.drawLine(sx(a[0]), sy(a[1]), sx(b[0]), sy(b[1]), darkP)
                    }
                    if (kind == OKind.DOUBLE) {
                        // les deux battants s'ouvrent : leur débattement est montré en pointillé léger
                        val len = (iw / 2f).coerceAtLeast(0.15f)
                        swing(fw, false, len, 0xFFE3F2FD.toInt(), true); swing(o.w - fw, true, len, 0xFFE3F2FD.toInt(), true)
                    }
                }
            }
            if (Sel.O(o.id) in sels) c.drawPath(quad(gap), hi)
        }
        for (st in p.stairs) {
            if (st.lv != lvl || !on(Calque.ESCALIERS)) continue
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
            if (col.lv != lvl || !on(Calque.STRUCTURE)) continue
            val hx = col.size / 2; val hy = col.depth / 2
            val r = RectF(sx(col.x - hx), sy(col.y - hy), sx(col.x + hx), sy(col.y + hy))
            val fill = paint(dark(col.mat.base, 0.45f))
            if (col.round) c.drawOval(r, fill) else c.drawRect(r, fill)
            val xp = paint(Color.WHITE, Paint.Style.STROKE, 1.5f * u)
            c.drawLine(r.left, r.top, r.right, r.bottom, xp); c.drawLine(r.right, r.top, r.left, r.bottom, xp)
            if (Sel.C(col.id) in sels) { if (col.round) c.drawOval(r, hi) else c.drawRect(r, hi) }
        }
        for (dc in p.decos) {
            if (dc.lv != lvl || !on(Calque.MOBILIER)) continue
            c.save()
            c.translate(sx(dc.x), sy(dc.y)); c.rotate(dc.rot)
            val rw = dc.w * s / 2; val rd = dc.d * s / 2
            val rect = RectF(-rw, -rd, rw, rd)
            val fill = paint(decoPlanColor(dc.type))
            val outline = paint(0xFF8D6E63.toInt(), Paint.Style.STROKE, 2f * u)
            if (dc.isRound) { c.drawOval(rect, fill); c.drawOval(rect, outline) }
            else { c.drawRoundRect(rect, 6f * u, 6f * u, fill); c.drawRoundRect(rect, 6f * u, 6f * u, outline) }
            val ip = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = (min(rw, rd) * 1.2f).coerceIn(14f * u, 70f * u); textAlign = Paint.Align.CENTER }
            c.drawText(if (dc.type == DecoType.CUSTOM) (if (dc.shape == 1) "●" else if (dc.shape == 2) "╤" else "◼") else dc.type.icon, 0f, ip.textSize * 0.35f, ip)
            if (dc.type == DecoType.ROOF_WIN) {
                // une croix légère montre le vitrage et le trait fort la ligne de pente
                val cp = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 1.4f * u)
                c.drawLine(-rw, -rd, rw, rd, cp); c.drawLine(rw, -rd, -rw, rd, cp)
            }
            if (Sel.D(dc.id) in sels) c.drawRect(rect, hi)
            c.restore()
        }
        if (on(Calque.DESSINS)) drawDessins(c, p, lvl, u, s, sels, { v -> sx(v) }, { v -> sy(v) }, false)
        // textes (écrits sur le plan) ; ceux réservés à la 3D n'apparaissent, en pâle, que pendant la modification
        for (tx in p.texts) {
            if (tx.lv != lvl || !on(Calque.TEXTES)) continue
            if (tx.show == 2 && !showHidden) continue
            if (tx.lead) drawLeader(c, tx, s, u, sx(tx.x), sy(tx.y), sx(tx.lx), sy(tx.ly), if (tx.show == 2) 90 else 255)
            c.save()
            c.translate(sx(tx.x), sy(tx.y)); c.rotate(tx.rot)
            drawTextBlock(c, tx, tx.size * s, if (tx.show == 2) 90 else 255)
            if (Sel.L(tx.id) in sels) {
                val b = textBox(tx); val pd = 5f * u
                c.drawRoundRect(RectF(-b[0] * s / 2 - pd, -b[1] * s / 2 - pd, b[0] * s / 2 + pd, b[1] * s / 2 + pd), 6f * u, 6f * u, hi)
            }
            c.restore()
        }
        val eqP = paint(0xFF2E7D32.toInt(), Paint.Style.STROKE, 2.5f * u)
        val angP = paint(0xFF2E7D32.toInt()).apply { textSize = 20f * u; textAlign = Paint.Align.CENTER }
        val peu = sels.count { it is Sel.W } <= 8
        // angles et marques d'angle droit : seulement avec les cotes automatiques (sinon on mesure avec la règle)
        if (p.cotesAuto && on(Calque.COTES)) for (j in p.joints()) {
            val px = sx(j.x); val py = sy(j.y)
            val k = max(0.3f * s, 16f * u)
            if (abs(j.angle - 90f) < 1f) {
                val path = Path()
                path.moveTo(px + j.ux * k, py + j.uy * k)
                path.lineTo(px + (j.ux + j.vx) * k, py + (j.uy + j.vy) * k)
                path.lineTo(px + j.vx * k, py + j.vy * k)
                c.drawPath(path, eqP)
            } else if (peu && (Sel.W(j.idA) in sels || Sel.W(j.idB) in sels)) {
                c.drawText("%d°".format(j.angle.roundToInt()), px + (j.ux + j.vx) * k * 1.3f, py + (j.uy + j.vy) * k * 1.3f + 7f * u, angP)
            }
        }
        val topLv = p.walls.maxOfOrNull { it.lv } ?: 0
        // contour du toit (en pointillés) : un par toit, sur l'étage qui le porte
        val nRoofs = p.allRoofs.count { it.enabled }
        for ((ri, rf) in p.allRoofs.withIndex()) {
            if (!rf.enabled || p.walls.isEmpty()) continue
            val b: FloatArray; val onLv: Int
            if (rf.zone == null) { b = p.bounds(); onLv = topLv }
            else { val g = p.roofGeom(rf, true) ?: continue; b = g.b; onLv = g.lv }
            if (lvl != onLv) continue
            val o = rf.overhang
            val dp = paint(0xFF78909C.toInt(), Paint.Style.STROKE, 2f * u).apply { pathEffect = DashPathEffect(floatArrayOf(14f * u, 9f * u), 0f) }
            c.drawRect(sx(b[0] - o), sy(b[1] - o), sx(b[2] + o), sy(b[3] + o), dp)
            if (nRoofs > 1) c.drawText("Toit " + (ri + 1), sx(b[0] - o) + 8f * u, sy(b[1] - o) + 22f * u, paint(0xFF607D8B.toInt()).apply { textSize = 19f * u; isFakeBoldText = true })
        }
        val lt = max(24f * u, 20f)
        val tp = paint(0xFF455A64.toInt()).apply { textSize = lt; textAlign = Paint.Align.CENTER }
        val placed = ArrayList<RectF>()
        // zones à ne pas recouvrir : le débattement de chaque porte (du côté où elle s'ouvre), celui des fenêtres à deux battants
        // et la flèche des coulissants
        val avoid = ArrayList<RectF>()
        avoid.addAll(slabTags)
        // poutres droites (à peu près horizontales ou verticales à l'écran) : les cotes de murs ne les recouvrent pas
        for (b in p.barres) {
            if (b.lv != lvl || b.kind != BarKind.POUTRE || b.len < 0.01f) continue
            val bx0 = sx(min(b.ax, b.bx) - b.w / 2); val bx1 = sx(max(b.ax, b.bx) + b.w / 2)
            val by0 = sy(min(b.ay, b.by) - b.w / 2); val by1 = sy(max(b.ay, b.by) + b.w / 2)
            val bw = abs(bx1 - bx0); val bh = abs(by1 - by0)
            if (min(bw, bh) <= 0.35f * max(bw, bh)) avoid.add(RectF(min(bx0, bx1), min(by0, by1), max(bx0, bx1), max(by0, by1)))
        }
        for (o in p.openings) {
            val okd = if (o.shape == OShape.RECT) o.kind else OKind.BATTANT
            val depth = when {
                o.type == OType.DOOR -> o.w + 0.05f
                okd == OKind.DOUBLE -> (o.w - 0.1f) / 2f + 0.05f
                okd == OKind.COULISSANT -> 0.3f
                else -> continue
            }
            val ow = p.walls.firstOrNull { it.id == o.wallId } ?: continue
            if (ow.lv != lvl) continue
            val ol = ow.len.coerceAtLeast(1e-4f)
            val dx = (ow.bx - ow.ax) / ol; val dy = (ow.by - ow.ay) / ol
            val ocx = ow.ax + (ow.bx - ow.ax) * o.t; val ocy = ow.ay + (ow.by - ow.ay) * o.t
            val sd = if (o.flipSide) -1f else 1f
            val hw = o.w / 2 + 0.05f
            val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
            for (a1 in floatArrayOf(-hw, hw)) for (a2 in floatArrayOf(-ow.t / 2, sd * depth)) {
                xs.add(sx(ocx + dx * a1 - dy * a2)); ys.add(sy(ocy + dy * a1 + dx * a2))
            }
            avoid.add(RectF(xs.min(), ys.min(), xs.max(), ys.max()))
        }
        // les cotes des murs ne passent pas sur un texte écrit
        for (tx in p.texts) {
            if (tx.lv != lvl || (tx.show == 2 && !showHidden)) continue
            val b = textBox(tx); val rr = Math.toRadians(tx.rot.toDouble())
            val ca = abs(cos(rr)).toFloat(); val sa = abs(sin(rr)).toFloat()
            val hw = (b[0] * ca + b[1] * sa) * s / 2; val hh = (b[0] * sa + b[1] * ca) * s / 2
            avoid.add(RectF(sx(tx.x) - hw, sy(tx.y) - hh, sx(tx.x) + hw, sy(tx.y) + hh))
        }
        fun label(wl: Wall, force: Boolean = true) {
            val l = wl.len.coerceAtLeast(1e-4f)
            val ux = (wl.bx - wl.ax) / l; val uy = (wl.by - wl.ay) / l
            val nx = -uy; val ny = ux
            val txt = fmtM(wl.len, p.mmOn)
            val tw = tp.measureText(txt)
            if (!force && wl.len * s < tw * 0.95f) return                  // mur trop court à l'écran pour porter sa cote : elle réapparaît en zoomant
            // la cote se place le long du mur, juste à côté de lui (elle ne le recouvre pas) ; si une porte ou une autre cote est
            // déjà là, elle glisse le long du mur puis, au besoin, passe de l'autre côté
            val gap = wl.t / 2f * s + 5f * max(u, 1f)
            val mx = sx((wl.ax + wl.bx) / 2); val my = sy((wl.ay + wl.by) / 2)
            val room = wl.len * s / 2f - tw / 2f - 0.3f * s                    // course disponible de chaque côté du milieu (hors des coins)
            var best: RectF? = null; var bx = 0f; var by = 0f
            search@ for (side in floatArrayOf(1f, -1f)) for (sh in floatArrayOf(0f, -0.15f, 0.15f, -0.25f, 0.25f, -0.35f, 0.35f)) {
                val along = sh * wl.len * s
                if (abs(along) > room.coerceAtLeast(0f)) continue
                val cx = mx + ux * along + side * nx * (gap + tw / 2f + 2f)
                val cy = my + uy * along + side * ny * (gap + lt * 0.55f)
                val rc = RectF(cx - tw / 2 - 4f, cy - lt * 0.65f, cx + tw / 2 + 4f, cy + lt * 0.65f)
                if (avoid.any { overlaps(it, rc) } || placed.any { overlaps(it, rc) }) continue
                best = rc; bx = cx; by = cy; break@search
            }
            if (best == null) {
                if (!force) return
                bx = mx + nx * (gap + tw / 2f + 2f); by = my + ny * (gap + lt * 0.55f)
                best = RectF(bx - tw / 2 - 4f, by - lt * 0.65f, bx + tw / 2 + 4f, by + lt * 0.65f)
            }
            placed.add(best)
            c.drawText(txt, bx, by + lt * 0.36f, tp)
        }
        // cotes : une seule par paire de côtés opposés égaux (haut / bas, gauche / droite), jamais l'une sur l'autre
        run {
            val cand = p.walls.filter { it.lv == lvl && it.len >= 0.05f }
            val selW = sels.filterIsInstance<Sel.W>().map { it.id }.toSet()
            val skip = oppositeDupes(cand, selW)
            // de 1 à 8 murs choisis : chacun garde sa cote ; au-delà (un arc, tout le plan), elles se règlent comme les autres pour ne pas saturer le plan
            if (p.cotesAuto && on(Calque.COTES)) {
                for (wl in cand.filter { it.id in selW }) label(wl, selW.size <= 8)
                for (wl in cand.filter { it.id !in selW && it.id !in skip }.sortedByDescending { it.len }) label(wl, false)
            }
        }
        for (d in draft) { c.drawPath(quad(corners(p, d)), paint(draftColor)); if (p.cotesAuto && on(Calque.COTES)) label(d) }
        // poignées aux deux bouts du mur choisi : on les attrape au doigt pour allonger ou raccourcir de chaque côté
        if (sels.size == 1) {
            val ss = sels[0]
            if (ss is Sel.W) p.walls.firstOrNull { it.id == ss.id && it.lv == lvl }?.let { wl ->
                val hr = maxOf(11f * u, 17f)      // assez grosses pour être vues et attrapées au doigt
                val fillH = paint(Color.WHITE); val ringH = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, maxOf(3f * u, 3f))
                val tpH = paint(0xFF1E88E5.toInt()).apply { textSize = hr * 1.3f; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
                for ((k, pt) in listOf(wl.ax to wl.ay, wl.bx to wl.by).withIndex()) {
                    c.drawCircle(sx(pt.first), sy(pt.second), hr, fillH); c.drawCircle(sx(pt.first), sy(pt.second), hr, ringH)
                    c.drawText(if (k == 0) "A" else "B", sx(pt.first), sy(pt.second) + hr * 0.46f, tpH)
                }
            }
        }
        // outil Mètre : traits de cote
        if (p.measures.isNotEmpty() && on(Calque.COTES)) {
            val mp = paint(0xFFD81B60.toInt(), Paint.Style.STROKE, 3f * u)
            val mt = paint(Color.WHITE).apply { textSize = 22f * u; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            val mb = paint(0xFFD81B60.toInt())
            for (ml in p.measures) {
                val x1 = sx(ml.x1); val y1 = sy(ml.y1); val x2 = sx(ml.x2); val y2 = sy(ml.y2)
                val len = hypot(x2 - x1, y2 - y1)
                if (len < 2f) { c.drawCircle(x1, y1, 7f * u, mb); continue }
                c.drawLine(x1, y1, x2, y2, mp)
                val ux = (x2 - x1) / len; val uy = (y2 - y1) / len
                val tk = 9f * u
                c.drawLine(x1 - uy * tk, y1 + ux * tk, x1 + uy * tk, y1 - ux * tk, mp)
                c.drawLine(x2 - uy * tk, y2 + ux * tk, x2 + uy * tk, y2 - ux * tk, mp)
                if (ml.label.isNotEmpty()) {
                    // largeur et longueur d'une pièce se croisent au point touché : chaque étiquette se place près du début de son trait
                    val fr = if (p.measures.size >= 2) 0.28f else 0.5f
                    val mx = x1 + (x2 - x1) * fr; val my = y1 + (y2 - y1) * fr
                    val tw = mt.measureText(ml.label) + 16f * u
                    val rc = RectF(mx - tw / 2, my - 15f * u, mx + tw / 2, my + 15f * u)
                    c.drawRoundRect(rc, 8f * u, 8f * u, mb)
                    c.drawText(ml.label, mx, my + 7.5f * u, mt)
                }
            }
        }
        // documentation : surface de chaque pièce et repères des portes et fenêtres (deux calques, éteints au départ)
        if (on(Calque.SURFACES) || on(Calque.REPERES)) Dossier.planLayers(c, p, lvl, u, s, on(Calque.SURFACES), on(Calque.REPERES), { v -> sx(v) }, { v -> sy(v) })
        if (on(Calque.COTES)) drawRegles(c, p, lvl, u, s, sels, { v -> sx(v) }, { v -> sy(v) })
        // axes de construction (bulles A–A et intervalles), puis le piquetage : cordeau et distances entre piquets, diagonales, piquets lettrés
        if (on(Calque.PIQUETS)) {
            drawAxes2d(c, p, u, s, sels, { v -> sx(v) }, { v -> sy(v) })
            drawPegs2d(c, p, lvl, u, sels, { v -> sx(v) }, { v -> sy(v) })
        }
        // traits de coupe (A–A, B–B…) : visibles à tous les niveaux
        if (on(Calque.COUPES)) drawCoupes2d(c, p, u, s, sels, { v -> sx(v) }, { v -> sy(v) })
        // étiquettes des semelles : par-dessus les murs et les ouvertures
        if (fondLbls.isNotEmpty()) {
            val fp = paint(0xFF4E342E.toInt()).apply { textSize = 15f * u; textAlign = Paint.Align.CENTER }
            val halo = paint(0xE6FFFFFF.toInt(), Paint.Style.STROKE, 4.5f * u).apply { textSize = fp.textSize; textAlign = Paint.Align.CENTER }
            for (l in fondLbls) {
                var txt = l.txt
                if (fp.measureText(txt) > l.room - 6f * u) txt = txt.substringAfterLast(' ')        // « Semelle 50×40 » devient « 50×40 »
                if (fp.measureText(txt) > l.room - 6f * u) continue
                c.save(); c.translate(sx(l.x), sy(l.y)); c.rotate(l.ang)
                c.drawText(txt, 0f, 5f * u, halo); c.drawText(txt, 0f, 5f * u, fp)
                c.restore()
            }
        }
        drawDraft2d(c, p, u, { v -> sx(v) }, { v -> sy(v) })
        if (showHidden) drawAides(c, p, u, s, { v -> sx(v) }, { v -> sy(v) })
    }

    // ------------------------------------------------------------------ DESSINS 2D : polyligne, arc, hachure, étiquette
    private fun dessinPath(pts: List<Pair<Float, Float>>, close: Boolean, sx: (Float) -> Float, sy: (Float) -> Float) = Path().apply {
        pts.forEachIndexed { i, q -> if (i == 0) moveTo(sx(q.first), sy(q.second)) else lineTo(sx(q.first), sy(q.second)) }
        if (close) close()
    }

    /** Hachures (hatches = true : sous les murs) ou traits (polylignes et arcs : au-dessus) du niveau affiché. */
    // ---- terrain en relief sur le plan
    private var cT: Terrain? = null; private var cE = FloatArray(0); private var cPas = 0f; private var cL: List<Courbe> = emptyList()
    /** Les courbes de niveau ne se recalculent que si le terrain ou le bâtiment a changé. */
    private fun courbesCache(t: Terrain, eb: FloatArray, pas: Float): List<Courbe> {
        if (cT === t && cPas == pas && cE.contentEquals(eb)) return cL
        cL = t.courbes(pas, eb); cT = t; cE = eb.copyOf(); cPas = pas
        return cL
    }

    /** Le pinceau du terrain : un cercle à l'endroit touché, de la taille du rayon réglé. */
    fun pinceau(c: Canvas, x: Float, y: Float, r: Float) {
        c.drawCircle(x, y, r, paint(0x331565C0))
        c.drawCircle(x, y, r, paint(Color.WHITE, Paint.Style.STROKE, 4f))
        c.drawCircle(x, y, r, paint(0xFF1565C0.toInt(), Paint.Style.STROKE, 2f))
    }

    private fun pasCourbes(range: Float) = if (range <= 1.5f) 0.25f else if (range <= 4f) 0.5f else if (range <= 10f) 1f else 2f

    private fun fmtCote(z: Float) = if (abs(z) < 0.005f) "0.00" else "%+.2f".format(z)

    /** Couleur de la rampe de hauteurs (bleu = bas, vert, ocre = haut). */
    private fun rampe(u: Float): Int {
        val k = u.coerceIn(0f, 1f)
        val (r, g, b) = if (k < 0.5f) { val q = k * 2f; Triple(66 + (129 - 66) * q, 165 + (199 - 165) * q, 245 + (132 - 245) * q) }
        else { val q = (k - 0.5f) * 2f; Triple(129 + (215 - 129) * q, 199 + (170 - 199) * q, 132 + (85 - 132) * q) }
        return Color.rgb(r.toInt(), g.toInt(), b.toInt())
    }

    private fun drawTerrain2d(c: Canvas, p: Project, u: Float, edit: Boolean, sx: (Float) -> Float, sy: (Float) -> Float) {
        val t = p.terrain
        val eb = p.emprise()
        val fin = t.fini(eb)
        // limite de la parcelle
        c.drawRect(RectF(sx(t.x0), sy(t.y0), sx(t.x1), sy(t.y1)), paint(0xFF8D6E63.toInt(), Paint.Style.STROKE, 1.6f * u).apply { pathEffect = DashPathEffect(floatArrayOf(3f * u, 5f * u), 0f) })
        if (edit) {
            val (lo, hi) = t.minMax()
            val span = max(hi - lo, 0.5f)
            for (j in 0 until t.ny - 1) for (i in 0 until t.nx - 1) {
                val z = (t.at(i, j) + t.at(i + 1, j) + t.at(i, j + 1) + t.at(i + 1, j + 1)) / 4f
                val col = rampe((z - lo) / span)
                c.drawRect(RectF(sx(t.px(i)), sy(t.py(j)), sx(t.px(i + 1)), sy(t.py(j + 1))), paint(Color.argb(105, Color.red(col), Color.green(col), Color.blue(col))))
            }
            val dot = paint(0xFF6D4C41.toInt())
            for (j in 0 until t.ny) for (i in 0 until t.nx) c.drawCircle(sx(t.px(i)), sy(t.py(j)), 2.2f * u, dot)
        }
        // plateforme (la zone aplanie sous la maison)
        val pl = if (t.platform) t.plateau(eb) else null
        if (pl != null) {
            val rc = RectF(sx(pl[0]), sy(pl[1]), sx(pl[2]), sy(pl[3]))
            c.drawRect(rc, paint(0x24FFB300))
            c.drawRect(rc, paint(0xFFF57C00.toInt(), Paint.Style.STROKE, 2f * u).apply { pathEffect = DashPathEffect(floatArrayOf(12f * u, 6f * u), 0f) })
            val tp = paint(0xFFE65100.toInt()).apply { textSize = 15f * u; textAlign = Paint.Align.LEFT }
            c.drawText("Plateforme ${fmtCote(t.platZ)}", rc.left + 6f * u, rc.top + 18f * u, tp)
        }
        // courbes de niveau, avec leur cote
        val (flo, fhi) = t.minMax(fin)
        val pas = pasCourbes(fhi - flo)
        val cv = courbesCache(t, eb, pas)
        if (cv.isNotEmpty()) {
            val byZ = LinkedHashMap<Int, ArrayList<Courbe>>()
            for (k in cv) byZ.getOrPut((k.z / pas).roundToInt()) { ArrayList() }.add(k)
            val lab = paint(0xFF5D4037.toInt()).apply { textSize = 13f * u; textAlign = Paint.Align.CENTER }
            val halo = paint(0xE6FFFFFF.toInt(), Paint.Style.STROKE, 4f * u).apply { textSize = lab.textSize; textAlign = Paint.Align.CENTER }
            for ((k, list) in byZ) {
                val z = k * pas
                val zero = abs(z) < 0.005f
                val path = Path()
                var best: Courbe? = null; var bl = 0f
                for (sg in list) {
                    path.moveTo(sx(sg.x1), sy(sg.y1)); path.lineTo(sx(sg.x2), sy(sg.y2))
                    val l = hypot(sg.x2 - sg.x1, sg.y2 - sg.y1)
                    if (l > bl) { bl = l; best = sg }
                }
                c.drawPath(path, paint(if (zero) 0xFF1565C0.toInt() else 0xFF8D6E63.toInt(), Paint.Style.STROKE, (if (zero) 2.4f else 1.3f) * u))
                if (best != null && !edit) {
                    val mx = sx((best.x1 + best.x2) / 2); val my = sy((best.y1 + best.y2) / 2)
                    c.drawText(fmtCote(z), mx, my + 4f * u, halo); c.drawText(fmtCote(z), mx, my + 4f * u, lab)
                }
            }
        }
    }

    private fun drawDessins(c: Canvas, p: Project, lvl: Int, u: Float, s: Float, sels: List<Sel>, sx: (Float) -> Float, sy: (Float) -> Float, hatches: Boolean) {
        val hi = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 3.5f * u)
        for (d in p.drawings) {
            if (d.lv != lvl || (d.kind == DKind.HATCH) != hatches) continue
            val pts = dessinPts(d)
            if (pts.size < 2) continue
            val chosen = Sel.G(d.id) in sels
            val lw = max(d.width * u, 1.2f)
            val lp = paint(d.color, Paint.Style.STROKE, lw).apply {
                strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
                if (d.dash) pathEffect = DashPathEffect(floatArrayOf(lw * 5f, lw * 3.5f), 0f)
            }
            if (d.kind == DKind.HATCH) {
                if (pts.size < 3) continue
                val path = dessinPath(pts, true, sx, sy)
                if (d.fill != 0) c.drawPath(path, paint(d.fill))
                val x0 = pts.minOf { sx(it.first) }; val x1 = pts.maxOf { sx(it.first) }
                val y0 = pts.minOf { sy(it.second) }; val y1 = pts.maxOf { sy(it.second) }
                val step = max(d.spacing * s, 6f * u)                     // jamais plus serré que 6 points à l'écran
                val hp = paint(d.color, Paint.Style.STROKE, max(1.2f * u, 1f))
                c.save(); c.clipPath(path)
                val hh = y1 - y0
                val st = d.hatch
                if (st == HatchStyle.DIAG || st == HatchStyle.CROSS) {
                    var xx = x0 - hh
                    while (xx <= x1) { c.drawLine(xx, y1, xx + hh, y0, hp); xx += step * 1.4142f }
                }
                if (st == HatchStyle.CROSS) {
                    var xx = x0 - hh
                    while (xx <= x1) { c.drawLine(xx, y0, xx + hh, y1, hp); xx += step * 1.4142f }
                }
                if (st == HatchStyle.HORIZ) { var yy = y0 + step / 2; while (yy <= y1) { c.drawLine(x0, yy, x1, yy, hp); yy += step } }
                if (st == HatchStyle.VERT) { var xx = x0 + step / 2; while (xx <= x1) { c.drawLine(xx, y0, xx, y1, hp); xx += step } }
                if (st == HatchStyle.DOTS) {
                    val dp = paint(d.color); val rr = max(1.6f * u, 1.4f)
                    var yy = y0 + step / 2
                    while (yy <= y1) { var xx = x0 + step / 2; while (xx <= x1) { c.drawCircle(xx, yy, rr, dp); xx += step }; yy += step }
                }
                c.restore()
                c.drawPath(path, lp)
                if (chosen) c.drawPath(path, hi)
            } else {
                val path = dessinPath(pts, d.closed, sx, sy)
                c.drawPath(path, lp)
                if (chosen) {
                    c.drawPath(path, hi)
                    // les points qui définissent le dessin
                    val ring = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, max(2.5f * u, 2f)); val dot = paint(Color.WHITE)
                    for (q in d.pts) { c.drawCircle(sx(q.first), sy(q.second), max(7f * u, 6f), dot); c.drawCircle(sx(q.first), sy(q.second), max(7f * u, 6f), ring) }
                }
            }
        }
    }

    /** Trait d'une étiquette : du bord du texte jusqu'à la pointe, avec une petite flèche. Coordonnées en points d'écran. */
    private fun drawLeader(c: Canvas, t: Texte, s: Float, u: Float, cx: Float, cy: Float, tx: Float, ty: Float, alpha: Int) {
        val b = textBox(t)
        val r = -Math.toRadians(t.rot.toDouble())
        val dx = tx - cx; val dy = ty - cy
        // le même vecteur, dans le repère du texte (sans rotation)
        val lx = dx * cos(r).toFloat() - dy * sin(r).toFloat()
        val ly = dx * sin(r).toFloat() + dy * cos(r).toFloat()
        val hw = b[0] * s / 2 + 5f * u; val hh = b[1] * s / 2 + 3f * u
        val ax = abs(lx).coerceAtLeast(1e-3f); val ay = abs(ly).coerceAtLeast(1e-3f)
        val k = min(hw / ax, hh / ay)
        if (k >= 1f) return                                      // la pointe est sous le texte : rien à relier
        val sx0 = cx + dx * k; val sy0 = cy + dy * k
        val len = hypot(tx - sx0, ty - sy0)
        if (len < 2f) return
        val col = Color.argb(alpha * Color.alpha(t.color) / 255, Color.red(t.color), Color.green(t.color), Color.blue(t.color))
        val lp = paint(col, Paint.Style.STROKE, max(1.8f * u, 1.5f)).apply { strokeCap = Paint.Cap.ROUND }
        c.drawLine(sx0, sy0, tx, ty, lp)
        val ux = (tx - sx0) / len; val uy = (ty - sy0) / len
        val ah = max(11f * u, 8f)
        val head = Path().apply {
            moveTo(tx, ty)
            lineTo(tx - ux * ah + (-uy) * ah * 0.38f, ty - uy * ah + ux * ah * 0.38f)
            lineTo(tx - ux * ah - (-uy) * ah * 0.38f, ty - uy * ah - ux * ah * 0.38f)
            close()
        }
        c.drawPath(head, paint(col))
    }

    /** Ce que l'on est en train de dessiner : points posés, trait provisoire, pointe d'étiquette. */
    /** Aides à l'écran seulement (jamais sur les exports) : traits du cordeau, aperçu de pose, rectangle de sélection. */
    private fun drawAides(c: Canvas, p: Project, u: Float, s: Float, sx: (Float) -> Float, sy: (Float) -> Float) {
        val rose = 0xFFE91E63.toInt()
        // aperçu de la porte, de la fenêtre ou du poteau qu'on va poser
        p.ghost?.let { g ->
            if (g.kind == 0) {
                val pg = paint(0x88E91E63.toInt(), Paint.Style.STROKE, max(g.th * s, 6f * u)).apply { strokeCap = Paint.Cap.BUTT }
                c.drawLine(sx(g.x1), sy(g.y1), sx(g.x2), sy(g.y2), pg)
            } else {
                val r = RectF(sx(g.x1 - g.x2 / 2), sy(g.y1 - g.y2 / 2), sx(g.x1 + g.x2 / 2), sy(g.y1 + g.y2 / 2))
                c.drawRect(r, paint(0x66E91E63.toInt())); c.drawRect(r, paint(rose, Paint.Style.STROKE, max(2.5f * u, 2f)))
            }
        }
        // traits du cordeau : pointillés du repère ancien jusqu'à ce qu'on pose, avec un petit rond sur le repère
        if (p.guides.isNotEmpty()) {
            val gl = paint(rose, Paint.Style.STROKE, max(2.2f * u, 1.8f)).apply { pathEffect = DashPathEffect(floatArrayOf(11f * u, 7f * u), 0f) }
            val gd = paint(rose)
            for (g in p.guides) {
                val x1 = sx(g.x1); val y1 = sy(g.y1); val x2 = sx(g.x2); val y2 = sy(g.y2)
                val dx = x2 - x1; val dy = y2 - y1; val l = hypot(dx, dy)
                if (l < 2f) continue
                // le trait dépasse un peu au-delà du nouvel élément, comme un cordeau tendu
                val ex = dx / l * 14f * u; val ey = dy / l * 14f * u
                c.drawLine(x1, y1, x2 + ex, y2 + ey, gl)
                c.drawCircle(x1, y1, max(5f * u, 4f), gd)
            }
        }
        // cadenas sur chaque élément verrouillé du niveau
        if (p.locks.isNotEmpty()) {
            val orange = 0xFFEF6C00.toInt()
            val fond = paint(0xF2FFFFFF.toInt()); val bord = paint(orange, Paint.Style.STROKE, max(2f * u, 1.6f))
            val rr = max(11f * u, 9f)
            for (sl in p.lockedList()) {
                val q = p.lockAnchor(sl) ?: continue
                val cx = sx(q.first); val cy = sy(q.second)
                c.drawCircle(cx, cy, rr, fond); c.drawCircle(cx, cy, rr, bord)
                Icons.draw(c, Ico.LOCK, cx - rr * 0.62f, cy - rr * 0.62f, rr * 1.24f, orange)
            }
        }
        // rectangle de sélection : de gauche à droite = tout ce qui est entièrement dedans (bleu) ; de droite à gauche = tout ce qu'il touche (vert)
        p.marquee?.let { m ->
            val crossing = m[2] < m[0]
            val col = if (crossing) 0xFF2E7D32.toInt() else 0xFF1E88E5.toInt()
            val r = RectF(sx(min(m[0], m[2])), sy(min(m[1], m[3])), sx(max(m[0], m[2])), sy(max(m[1], m[3])))
            c.drawRect(r, paint((col and 0x00FFFFFF) or 0x26000000))
            val bp = paint(col, Paint.Style.STROKE, max(2.5f * u, 2f))
            if (crossing) bp.pathEffect = DashPathEffect(floatArrayOf(12f * u, 8f * u), 0f)
            c.drawRect(r, bp)
        }
    }

    private fun drawDraft2d(c: Canvas, p: Project, u: Float, sx: (Float) -> Float, sy: (Float) -> Float) {
        val tip = p.drawTip
        val pts = p.drawPts
        if (tip == null && pts.isEmpty()) return
        val blue = 0xFF1E88E5.toInt()
        val lp = paint(blue, Paint.Style.STROKE, max(2.5f * u, 2f)).apply { pathEffect = DashPathEffect(floatArrayOf(10f * u, 7f * u), 0f) }
        val dot = paint(Color.WHITE); val ring = paint(blue, Paint.Style.STROKE, max(3f * u, 2.5f)); val r0 = max(8f * u, 7f)
        if (tip != null) {
            c.drawCircle(sx(tip.first), sy(tip.second), r0, dot); c.drawCircle(sx(tip.first), sy(tip.second), r0, ring)
            c.drawCircle(sx(tip.first), sy(tip.second), r0 * 0.35f, paint(blue))
        }
        if (pts.isEmpty()) return
        if (p.drawMode == 1 && pts.size == 2) {
            // arc : on voit déjà le départ et le passage
            c.drawPath(dessinPath(pts, false, sx, sy), lp)
        } else if (pts.size >= 2) {
            c.drawPath(dessinPath(pts, p.drawMode == 2, sx, sy), lp)
        }
        for ((i, q) in pts.withIndex()) {
            val first = i == 0 && pts.size >= 3 && p.drawMode != 1
            val rr = if (first) r0 * 1.3f else r0
            c.drawCircle(sx(q.first), sy(q.second), rr, dot); c.drawCircle(sx(q.first), sy(q.second), rr, ring)
        }
    }

    /**
     * Règles : ligne de cote écartée de la mesure, traits de rappel, repères obliques aux deux bouts et pastille bleue portant la valeur
     * (on la touche pour régler la dimension). Les règles posées du niveau sont toujours tracées ; celle d'un mur n'apparaît que pour le mur
     * que l'on vient de toucher, tant que les cotes automatiques sont coupées.
     */
    private fun drawRegles(c: Canvas, p: Project, lvl: Int, u: Float, s: Float, sels: List<Sel>, sx: (Float) -> Float, sy: (Float) -> Float) {
        val blue = 0xFF1565C0.toInt()
        val lp = paint(blue, Paint.Style.STROKE, max(2f * u, 1.6f))
        val ext = paint(0xFF64B5F6.toInt(), Paint.Style.STROKE, max(1.2f * u, 1f))
        val fill = paint(blue)
        val tt = paint(Color.WHITE).apply { textSize = 22f * u; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
        fun one(x1: Float, y1: Float, x2: Float, y2: Float, off: Float) {
            val px1 = sx(x1); val py1 = sy(y1); val px2 = sx(x2); val py2 = sy(y2)
            val len = hypot(px2 - px1, py2 - py1)
            if (len < 2f) return
            val g = p.regleGeo(x1, y1, x2, y2, off)
            val ax = sx(g[0]); val ay = sy(g[1]); val bx = sx(g[2]); val by = sy(g[3])
            val dx = (px2 - px1) / len; val dy = (py2 - py1) / len
            val nx = g[6]; val ny = g[7]
            val sg = if (off >= 0f) 1f else -1f
            if (abs(off) * s > 3f * u) {
                val gap = 3f * u * sg; val over = 6f * u * sg
                c.drawLine(px1 + nx * gap, py1 + ny * gap, ax + nx * over, ay + ny * over, ext)
                c.drawLine(px2 + nx * gap, py2 + ny * gap, bx + nx * over, by + ny * over, ext)
            }
            c.drawLine(ax, ay, bx, by, lp)
            val tk = 7f * u
            for (q in listOf(ax to ay, bx to by)) {
                c.drawLine(q.first - (dx + nx) * tk, q.second - (dy + ny) * tk, q.first + (dx + nx) * tk, q.second + (dy + ny) * tk, lp)
            }
            val txt = fmtM(hypot(x2 - x1, y2 - y1), p.mmOn)
            val tw = tt.measureText(txt) + 18f * u
            val mx = sx(g[4]); val my = sy(g[5])
            val rc = RectF(mx - tw / 2, my - 15f * u, mx + tw / 2, my + 15f * u)
            c.drawRoundRect(rc, 9f * u, 9f * u, fill)
            c.drawText(txt, mx, my + 7.5f * u, tt)
        }
        for (r in p.regles) if (r.lv == lvl) one(r.x1, r.y1, r.x2, r.y2, r.off)
        if (!p.cotesAuto && sels.size == 1) {
            val ss = sels[0]
            if (ss is Sel.W && ss.id == p.regleSur) {
                p.walls.firstOrNull { it.id == ss.id && it.lv == lvl }?.let { w -> if (w.len >= 0.05f) one(w.ax, w.ay, w.bx, w.by, p.wallRegleOff(w)) }
            }
        }
        p.reglePending?.let { pt ->
            c.drawCircle(sx(pt.first), sy(pt.second), 8f * u, fill)
            c.drawCircle(sx(pt.first), sy(pt.second), 8f * u, paint(Color.WHITE, Paint.Style.STROKE, 2.5f * u))
        }
    }

    /**
     * Axes de construction : ligne d'axe en traits-points rouges, bulle lettrée à chaque bout (A–A), et chaîne de cotes entre axes voisins
     * (l'intervalle d'axe à axe) au-delà des bulles. L'axe choisi est entouré de bleu.
     */
    private fun drawAxes2d(c: Canvas, p: Project, u: Float, s: Float, sels: List<Sel>, sx: (Float) -> Float, sy: (Float) -> Float) {
        val pend = p.axePending
        if (p.axes.isEmpty() && pend == null) return
        val red = 0xFFC62828.toInt(); val teal = 0xFF00695C.toInt()
        val lay = p.axeLayout(s / u)
        val byAxe = lay.bubbles.groupBy { it.axe.id }
        val line = paint(red, Paint.Style.STROKE, 1.8f * u).apply { pathEffect = DashPathEffect(floatArrayOf(18f * u, 5f * u, 3f * u, 5f * u), 0f) }
        val hi = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 4f * u)
        for (a in p.axes) {
            val b = byAxe[a.id] ?: continue
            if (b.size < 2) continue
            if (Sel.X(a.id) in sels) c.drawLine(sx(b[0].x), sy(b[0].y), sx(b[1].x), sy(b[1].y), hi)
            c.drawLine(sx(b[0].x), sy(b[0].y), sx(b[1].x), sy(b[1].y), line)
        }
        if (p.axeDims && lay.gaps.isNotEmpty()) {
            val ln = paint(teal, Paint.Style.STROKE, 1.6f * u)
            val ext = paint(0xFF4DB6AC.toInt(), Paint.Style.STROKE, 1f * u).apply { pathEffect = DashPathEffect(floatArrayOf(5f * u, 5f * u), 0f) }
            val fill = paint(0xE6006A5C.toInt())
            val pillText = paint(Color.WHITE).apply { textSize = 16f * u; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            val done = HashSet<Pair<Long, Boolean>>()
            for (g in lay.gaps) {
                val x1 = sx(g.ax); val y1 = sy(g.ay); val x2 = sx(g.bx); val y2 = sy(g.by)
                val dl = hypot(x2 - x1, y2 - y1)
                if (dl < 1f) continue
                // lignes de rappel : de la bulle de chaque axe jusqu'à la chaîne de cotes
                for ((ax2, px, py) in listOf(Triple(g.a, x1, y1), Triple(g.b, x2, y2))) {
                    if (!done.add(ax2.id to true)) continue
                    val lb = byAxe[ax2.id]?.firstOrNull() ?: continue
                    c.drawLine(sx(lb.x), sy(lb.y), px, py, ext)
                }
                c.drawLine(x1, y1, x2, y2, ln)
                val tx = -(y2 - y1) / dl * 7f * u; val ty = (x2 - x1) / dl * 7f * u
                c.drawLine(x1 - tx, y1 - ty, x1 + tx, y1 + ty, ln); c.drawLine(x2 - tx, y2 - ty, x2 + tx, y2 + ty, ln)
                val txt = "%.2f m".format(g.d)
                val tw = pillText.measureText(txt) + 14f * u
                val mx = sx(g.lx); val my = sy(g.ly)
                c.drawRoundRect(RectF(mx - tw / 2, my - 12f * u, mx + tw / 2, my + 12f * u), 8f * u, 8f * u, fill)
                c.drawText(txt, mx, my + 6f * u, pillText)
            }
        }
        val br = max(14f * u, 11f)
        val ring = paint(red, Paint.Style.STROKE, 2.2f * u)
        for (b in lay.bubbles) {
            val x = sx(b.x); val y = sy(b.y)
            val tp = paint(0xFF263238.toInt()).apply { textSize = br * (if (b.axe.name.length > 2) 0.85f else 1.15f); textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            val hw = max(br, tp.measureText(b.axe.name) / 2 + 5f * u)
            val rc = RectF(x - hw, y - br, x + hw, y + br)
            c.drawRoundRect(rc, br, br, paint(Color.WHITE)); c.drawRoundRect(rc, br, br, ring)
            c.drawText(b.axe.name, x, y + tp.textSize * 0.35f, tp)
            if (Sel.X(b.axe.id) in sels) c.drawRoundRect(RectF(rc.left - 4f * u, rc.top - 4f * u, rc.right + 4f * u, rc.bottom + 4f * u), br + 4f * u, br + 4f * u, hi)
        }
        if (pend != null) {
            c.drawCircle(sx(pend.first), sy(pend.second), 8f * u, paint(red))
            c.drawCircle(sx(pend.first), sy(pend.second), 8f * u, paint(Color.WHITE, Paint.Style.STROKE, 2.5f * u))
        }
    }

    /**
     * Traits de coupe : ligne en traits-points rouge sombre, bouts épaissis, une flèche à chaque bout qui montre le côté regardé,
     * et une bulle lettrée (A, B…) au-delà de chaque bout. Le trait choisi est entouré de bleu.
     */
    private fun drawCoupes2d(c: Canvas, p: Project, u: Float, s: Float, sels: List<Sel>, sx: (Float) -> Float, sy: (Float) -> Float) {
        val pend = p.coupePending
        if (p.coupes.isEmpty() && pend == null) return
        val col = 0xFF8E0000.toInt()
        val line = paint(col, Paint.Style.STROKE, 1.8f * u).apply { pathEffect = DashPathEffect(floatArrayOf(22f * u, 5f * u, 3f * u, 5f * u), 0f) }
        val thick = paint(col, Paint.Style.STROKE, 5f * u)
        val arrow = paint(col, Paint.Style.STROKE, 3f * u)
        val head = paint(col)
        val hi = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 4f * u)
        val su = s / u
        val br = max(14f * u, 11f)
        val ring = paint(col, Paint.Style.STROKE, 2.2f * u)
        for (k in p.coupes) {
            val g = p.coupeGeo(k, su)
            val x1 = sx(k.x1); val y1 = sy(k.y1); val x2 = sx(k.x2); val y2 = sy(k.y2)
            val l = hypot(x2 - x1, y2 - y1)
            if (l < 2f) continue
            val dx = (x2 - x1) / l; val dy = (y2 - y1) / l
            val selected = Sel.K(k.id) in sels
            if (selected) c.drawLine(x1, y1, x2, y2, hi)
            c.drawLine(x1, y1, x2, y2, line)
            val tk = min(20f * u, l / 3)
            c.drawLine(x1, y1, x1 + dx * tk, y1 + dy * tk, thick); c.drawLine(x2 - dx * tk, y2 - dy * tk, x2, y2, thick)
            // flèches du regard
            val vx = g[8]; val vy = g[9]
            for ((px, py, tx, ty) in listOf(listOf(x1, y1, sx(g[4]), sy(g[5])), listOf(x2, y2, sx(g[6]), sy(g[7])))) {
                c.drawLine(px, py, tx, ty, arrow)
                val hl = 11f * u; val hw = 6.5f * u
                val tri = Path()
                tri.moveTo(tx + vx * 3f * u, ty + vy * 3f * u)
                tri.lineTo(tx - vx * hl - vy * hw, ty - vy * hl + vx * hw)
                tri.lineTo(tx - vx * hl + vy * hw, ty - vy * hl - vx * hw)
                tri.close()
                c.drawPath(tri, head)
            }
            // bulles
            for ((bx, by) in listOf(sx(g[0]) to sy(g[1]), sx(g[2]) to sy(g[3]))) {
                val tp = paint(0xFF263238.toInt()).apply { textSize = br * (if (k.nom.length > 2) 0.85f else 1.15f); textAlign = Paint.Align.CENTER; isFakeBoldText = true }
                val hw = max(br, tp.measureText(k.nom) / 2 + 5f * u)
                val rc = RectF(bx - hw, by - br, bx + hw, by + br)
                c.drawRoundRect(rc, br, br, paint(Color.WHITE)); c.drawRoundRect(rc, br, br, ring)
                c.drawText(k.nom, bx, by + tp.textSize * 0.35f, tp)
                if (selected) c.drawRoundRect(RectF(rc.left - 4f * u, rc.top - 4f * u, rc.right + 4f * u, rc.bottom + 4f * u), br + 4f * u, br + 4f * u, hi)
            }
        }
        if (pend != null) {
            c.drawCircle(sx(pend.first), sy(pend.second), 8f * u, paint(col))
            c.drawCircle(sx(pend.first), sy(pend.second), 8f * u, paint(Color.WHITE, Paint.Style.STROKE, 2.5f * u))
        }
    }

    /** Piquets de chantier : trait de cordeau avec la distance, diagonales d'équerrage, piquet (point) relié à sa pastille lettrée placée vers l'extérieur. */
    private fun drawPegs2d(c: Canvas, p: Project, lvl: Int, u: Float, sels: List<Sel>, sx: (Float) -> Float, sy: (Float) -> Float) {
        val pg = p.pegs.filter { it.lv == lvl }
        if (pg.isEmpty()) return
        val orange = 0xFFE65100.toInt()
        var cx = 0f; var cy = 0f
        for (g in pg) { cx += sx(g.x); cy += sy(g.y) }
        cx /= pg.size; cy /= pg.size
        fun outward(x: Float, y: Float): FloatArray {
            val dx = x - cx; val dy = y - cy; val l = hypot(dx, dy)
            return if (l < 3f || pg.size < 2) floatArrayOf(0.7071f, -0.7071f) else floatArrayOf(dx / l, dy / l)
        }
        val pillText = paint(Color.WHITE).apply { textSize = 17f * u; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
        fun pill(txt: String, x: Float, y: Float, fill: Paint) {
            val tw = pillText.measureText(txt) + 14f * u
            c.drawRoundRect(RectF(x - tw / 2, y - 12f * u, x + tw / 2, y + 12f * u), 8f * u, 8f * u, fill)
            c.drawText(txt, x, y + 6f * u, pillText)
        }
        if (p.pegLines && pg.size >= 2) {
            val dash = paint(orange, Paint.Style.STROKE, 2.5f * u).apply { pathEffect = DashPathEffect(floatArrayOf(12f * u, 8f * u), 0f) }
            val fill = paint(0xE6BF360C.toInt())
            for (sg in p.pegSegments()) {
                if (sg.a.lv != lvl) continue
                val x1 = sx(sg.a.x); val y1 = sy(sg.a.y); val x2 = sx(sg.b.x); val y2 = sy(sg.b.y)
                c.drawLine(x1, y1, x2, y2, dash)
                val mx = (x1 + x2) / 2; val my = (y1 + y2) / 2
                val o = outward(mx, my)
                pill("%.2f m".format(sg.len), mx + o[0] * 24f * u, my + o[1] * 24f * u, fill)
            }
        }
        if (p.pegDiag) {
            val dash = paint(0xFF6A1B9A.toInt(), Paint.Style.STROKE, 2f * u).apply { pathEffect = DashPathEffect(floatArrayOf(6f * u, 8f * u), 0f) }
            val fill = paint(0xE64A148C.toInt())
            for ((i, sg) in p.pegDiagonals().withIndex()) {
                val x1 = sx(sg.a.x); val y1 = sy(sg.a.y); val x2 = sx(sg.b.x); val y2 = sy(sg.b.y)
                c.drawLine(x1, y1, x2, y2, dash)
                val fr = if (i == 0) 0.3f else 0.7f          // les deux étiquettes ne se recouvrent pas au croisement
                pill("%.2f m".format(sg.len), x1 + (x2 - x1) * fr, y1 + (y2 - y1) * fr, fill)
            }
        }
        val br = max(13f * u, 11f)
        val ring = paint(Color.WHITE, Paint.Style.STROKE, 2.5f * u)
        val lead = paint(orange, Paint.Style.STROKE, 2f * u)
        val hi = paint(0xFF1E88E5.toInt(), Paint.Style.STROKE, 3.5f * u)
        val dot = max(5f * u, 4f)
        for (g in pg) {
            val x = sx(g.x); val y = sy(g.y)
            val o = outward(x, y)
            val tp = paint(Color.WHITE).apply { textSize = br * (if (g.name.length > 2) 0.95f else 1.25f); textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            val hw = max(br, tp.measureText(g.name) / 2 + 6f * u)
            val bx = x + o[0] * (hw + 12f * u); val by = y + o[1] * (br + 12f * u)
            c.drawLine(x, y, bx, by, lead)
            c.drawCircle(x, y, dot, paint(orange)); c.drawCircle(x, y, dot, ring)
            val rc = RectF(bx - hw, by - br, bx + hw, by + br)
            c.drawRoundRect(rc, br, br, paint(orange)); c.drawRoundRect(rc, br, br, ring)
            c.drawText(g.name, bx, by + tp.textSize * 0.35f, tp)
            if (Sel.P(g.id) in sels) {
                c.drawRoundRect(RectF(rc.left - 5f * u, rc.top - 5f * u, rc.right + 5f * u, rc.bottom + 5f * u), br + 5f * u, br + 5f * u, hi)
                c.drawCircle(x, y, dot + 5f * u, hi)
            }
        }
    }


    /** Page « Piquetage » (PDF) : le plan du niveau affiché avec ses piquets, et la fiche des distances, diagonales et angles à reporter sur le terrain. */
    fun pegSheet(c: Canvas, p: Project, w: Float, h: Float) {
        val pw = w * 0.58f
        c.save(); c.clipRect(0f, 0f, pw, h)
        val (s, ox, oy) = fitPlan(p, pw, h)
        plan(c, p, pw, h, s, ox, oy)
        c.restore()
        val x0 = pw + 20f; val maxW = w - x0 - 16f
        val head = paint(0xFF0D2A6B.toInt()).apply { textSize = 15f; isFakeBoldText = true }
        val tight = p.axes.isNotEmpty()                  // avec les axes, la fiche est plus longue : lignes plus serrées
        val body = paint(0xFF263238.toInt()).apply { textSize = if (tight) 11.5f else 13f }
        val bold = paint(0xFF263238.toInt()).apply { textSize = if (tight) 11.5f else 13f; isFakeBoldText = true }
        val rule = paint(0xFFCFD8DC.toInt(), Paint.Style.STROKE, 1f)
        var y = 24f
        fun title(t: String) { y += if (tight) 6f else 10f; c.drawText(t, x0, y, head); y += 5f; c.drawLine(x0, y, x0 + maxW, y, rule); y += if (tight) 13f else 17f }
        fun row(a: String, b: String) {
            if (y > h - 10f) return
            c.drawText(a, x0, y, body)
            val bw = bold.measureText(b); c.drawText(b, x0 + maxW - bw, y, bold); y += if (tight) 14.5f else 18f
        }
        fun wrap(t: String, pt: Paint) {
            var line = ""
            for (word in t.split(' ')) {
                val tryLine = if (line.isEmpty()) word else "$line $word"
                if (pt.measureText(tryLine) > maxW && line.isNotEmpty()) { if (y <= h - 12f) c.drawText(line, x0, y, pt); y += 17f; line = word } else line = tryLine
            }
            if (line.isNotEmpty()) { if (y <= h - 12f) c.drawText(line, x0, y, pt); y += 17f }
        }
        val lst = p.pegList()
        title("Fiche de piquetage · " + levelName(p.level))
        row("Position des piquets", if (p.pegOuter) "angle extérieur" else "axe des murs")
        row("Nombre de piquets", lst.size.toString())
        val segs = p.pegSegments()
        if (segs.isNotEmpty()) {
            title("Distances (cordeau)")
            for (sg in segs) row(sg.a.name + " → " + sg.b.name, "%.2f m".format(sg.len))
        }
        val dg = p.pegDiagonals()
        if (dg.isNotEmpty()) {
            title("Diagonales")
            for (sg in dg) row(sg.a.name + " → " + sg.b.name, "%.2f m".format(sg.len))
        }
        if (lst.size >= 3) {
            title("Angles aux piquets")
            for (i in lst.indices) p.pegAngle(i)?.let { row("Piquet " + lst[i].name, "%.1f°".format(it)) }
        }
        p.pegSquareReport()?.let { rep -> title("Contrôle d'équerre"); wrap(rep, bold) }
        if (p.axes.isNotEmpty()) {
            val small = paint(0xFF607D8B.toInt()).apply { textSize = 10f }
            title("Axes · intervalles")
            val gp = p.axeGaps()
            if (gp.isEmpty()) row("Axes tracés", p.axes.size.toString())
            for (g in gp) {
                row(g.a.name + " → " + g.b.name + " (d'axe en axe)", "%.2f m".format(g.d))
                if ((g.ta > 0f || g.tb > 0f) && y <= h - 10f) {
                    c.drawText("faces intérieures %.2f m · hors tout %.2f m".format(g.inner, g.outer), x0 + 10f, y - 4f, small); y += 10f
                }
            }
        }
    }


    /**
     * Murs dont la cote est inutile : de deux côtés opposés parallèles de même longueur (haut / bas, gauche / droite d'une même pièce),
     * on garde un seul chiffre (celui du haut ou de gauche). Les murs de keep gardent toujours leur cote.
     */
    private fun oppositeDupes(cand: List<Wall>, keep: Set<Long>): Set<Long> {
        class Pair2(val keeper: Wall, val dropped: Wall, val pos: Float, val horiz: Boolean)
        val pairs = ArrayList<Pair2>()
        for (i in cand.indices) for (j in i + 1 until cand.size) {
            val a = cand[i]; val b = cand[j]
            if (a.id in keep || b.id in keep) continue
            if (abs(a.len - b.len) > 0.015f) continue
            val ux = (a.bx - a.ax) / a.len; val uy = (a.by - a.ay) / a.len
            val vx = (b.bx - b.ax) / b.len; val vy = (b.by - b.ay) / b.len
            if (abs(ux * vy - uy * vx) > 0.02f) continue                // pas parallèles
            val mdx = (b.ax + b.bx) / 2 - (a.ax + a.bx) / 2; val mdy = (b.ay + b.by) / 2 - (a.ay + a.by) / 2
            val perp = abs(-mdx * uy + mdy * ux); val along = abs(mdx * ux + mdy * uy)
            if (perp < 0.3f || perp > 12f || along > a.len * 0.5f) continue   // bout à bout, trop loin ou pas en face
            val sideB = -mdx * uy + mdy * ux
            val between = cand.any { m ->
                if (m.id == a.id || m.id == b.id) return@any false
                val wx = (m.bx - m.ax) / m.len; val wy = (m.by - m.ay) / m.len
                if (abs(ux * wy - uy * wx) > 0.02f) return@any false
                val qx = (m.ax + m.bx) / 2 - (a.ax + a.bx) / 2; val qy = (m.ay + m.by) / 2 - (a.ay + a.by) / 2
                val side = -qx * uy + qy * ux
                val al = abs(qx * ux + qy * uy)
                side * sideB > 0f && abs(side) < abs(sideB) - 0.05f && abs(side) > 0.05f && al < a.len * 0.6f
            }
            if (between) continue                                        // un autre mur sépare les deux : pas les côtés d'une même pièce
            val horiz = abs(ux) >= abs(uy)
            val ca = if (horiz) (a.ay + a.by) / 2 else (a.ax + a.bx) / 2
            val cb = if (horiz) (b.ay + b.by) / 2 else (b.ax + b.bx) / 2
            // on garde la cote du côté haut (ou gauche), on retire celle du côté bas (ou droite)
            if (ca <= cb) pairs.add(Pair2(a, b, ca, horiz)) else pairs.add(Pair2(b, a, cb, horiz))
        }
        // du haut vers le bas : un mur déjà retiré ne retire pas son vis-à-vis (chaque pièce garde au moins une cote)
        val skip = HashSet<Long>()
        for (pr in pairs.sortedBy { it.pos }) {
            if (pr.keeper.id in skip) continue
            skip.add(pr.dropped.id)
        }
        return skip
    }

    private fun overlaps(a: RectF, b: RectF) = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    /**
     * Mesures de la vue 3D. mode 1 : longueur, largeur et hauteur du bâtiment (3 cotes seulement).
     * mode 2 : en plus la longueur de chaque mur extérieur visible, sans doublon et sans chevauchement.
     */
    private fun drawDims3d(c: Canvas, p: Project, vis: List<Wall>, mode: Int, w: Float, h: Float, zBot: Float, zTop: Float, tr: (FloatArray) -> FloatArray) {
        val u = min(w, h) / 900f
        val fs = max(22f * u, 19f)
        var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (wl in vis) {
            val q = corners(p, wl)
            for (k in 0 until 4) { x0 = min(x0, q[2 * k]); x1 = max(x1, q[2 * k]); y0 = min(y0, q[2 * k + 1]); y1 = max(y1, q[2 * k + 1]) }
        }
        if (x1 - x0 < 0.2f || y1 - y0 < 0.2f) return
        val ink = 0xFF263A5A.toInt()
        val lineP = paint(ink, Paint.Style.STROKE, max(1.8f * u, 2f)).apply { strokeCap = Paint.Cap.ROUND }
        val extP = paint(0x99263A5A.toInt(), Paint.Style.STROKE, max(1f * u, 1.2f))
        val txt = paint(ink).apply { textSize = fs; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
        val pill = paint(0xF4FFFFFF.toInt())
        val edge = paint(0xFF9FB1C5.toInt(), Paint.Style.STROKE, max(1.2f * u, 1.2f))
        val placed = ArrayList<RectF>()
        fun P(x: Float, y: Float, z: Float): FloatArray = tr(W(x, y, z))
        fun pillAt(text: String, cx: Float, cy: Float, scale: Float, force: Boolean): Boolean {
            val tp = paint(ink).apply { textSize = fs * scale; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            val tw = tp.measureText(text)
            var rc = RectF(cx - tw / 2 - 8f * u, cy - fs * scale * 0.85f, cx + tw / 2 + 8f * u, cy + fs * scale * 0.4f)
            // une cote n'est jamais coupée par le bord de l'écran : on la rentre dans la vue (ou on l'omet si elle est facultative)
            val mg = 6f * max(u, 1f)
            val outside = rc.left < mg || rc.top < mg || rc.right > w - mg || rc.bottom > h - mg
            if (outside) {
                if (!force) return false
                val dx = if (rc.left < mg) mg - rc.left else if (rc.right > w - mg) (w - mg) - rc.right else 0f
                val dy = if (rc.top < mg) mg - rc.top else if (rc.bottom > h - mg) (h - mg) - rc.bottom else 0f
                rc = RectF(rc.left + dx, rc.top + dy, rc.right + dx, rc.bottom + dy)
            }
            if (!force && placed.any { overlaps(it, rc) }) return false
            placed.add(rc)
            c.drawRoundRect(rc, 8f * u, 8f * u, pill); c.drawRoundRect(rc, 8f * u, 8f * u, edge)
            c.drawText(text, (rc.left + rc.right) / 2, rc.top + fs * scale * 1.15f, tp)
            return true
        }
        fun slash(sx: Float, sy: Float, dx: Float, dy: Float) {
            val l = hypot(dx, dy).coerceAtLeast(1e-3f); val ux = dx / l; val uy = dy / l
            val k = 7f * max(u, 0.8f)
            c.drawLine(sx - (ux - uy) * k, sy - (uy + ux) * k, sx + (ux - uy) * k, sy + (uy + ux) * k, lineP)
        }
        // une cote entre deux points du sol, décalée vers l'extérieur
        fun dim(ax: Float, ay: Float, bx: Float, by: Float, ox: Float, oy: Float, z: Float, text: String) {
            val a0 = P(ax, ay, z); val b0 = P(bx, by, z)
            val a1 = P(ax + ox, ay + oy, z); val b1 = P(bx + ox, by + oy, z)
            c.drawLine(a0[0], a0[1], a1[0], a1[1], extP); c.drawLine(b0[0], b0[1], b1[0], b1[1], extP)
            c.drawLine(a1[0], a1[1], b1[0], b1[1], lineP)
            slash(a1[0], a1[1], b1[0] - a1[0], b1[1] - a1[1]); slash(b1[0], b1[1], b1[0] - a1[0], b1[1] - a1[1])
            pillAt(text, (a1[0] + b1[0]) / 2, (a1[1] + b1[1]) / 2, 1f, true)
        }
        val ext = max(x1 - x0, y1 - y0)
        val off = (0.07f * ext).coerceIn(0.6f, 1.6f) + (if (mode >= 2) 1.0f else 0f)
        val xm = (x0 + x1) / 2; val ym = (y0 + y1) / 2
        // côté le plus proche de la caméra pour chaque cote (plus petite profondeur)
        val yEdge = if (P(xm, y0 - off, zBot)[2] <= P(xm, y1 + off, zBot)[2]) y0 else y1
        val xEdge = if (P(x0 - off, ym, zBot)[2] <= P(x1 + off, ym, zBot)[2]) x0 else x1
        val yo = if (yEdge == y0) -off else off
        val xo = if (xEdge == x0) -off else off
        dim(x0, yEdge, x1, yEdge, 0f, yo, zBot, "%.2f m".format(x1 - x0))
        dim(xEdge, y0, xEdge, y1, xo, 0f, zBot, "%.2f m".format(y1 - y0))
        // hauteur : sur l'angle le plus à gauche de l'écran
        var bestX = x0; var bestY = y0; var bestS = Float.MAX_VALUE
        val corners4 = ArrayList<Triple<Float, Float, Float>>()
        for (cx in listOf(x0, x1)) for (cy in listOf(y0, y1)) corners4.add(Triple(cx, cy, P(cx, cy, zBot)[0]))
        corners4.sortBy { it.third }
        // le coin le plus à gauche de l'écran ; s'il sort de la vue, le plus à droite
        val pickC = if (corners4.first().third > fs * 3f) corners4.first() else corners4.last()
        bestX = pickC.first; bestY = pickC.second; bestS = pickC.third
        val hx = bestX + (if (bestX == x0) -off else off) * 0.8f; val hy = bestY + (if (bestY == y0) -off else off) * 0.8f
        val g0 = P(hx, hy, zBot); val g1 = P(hx, hy, zTop)
        c.drawLine(g0[0], g0[1], g1[0], g1[1], lineP)
        slash(g0[0], g0[1], 1f, 0f); slash(g1[0], g1[1], 1f, 0f)
        val levels = vis.map { it.lv }.distinct().sorted()
        if (mode >= 2 && levels.size > 1) {
            for (lv in levels) {
                val top = lv * p.floorH + (vis.filter { it.lv == lv }.maxOf { it.h })
                val bot = lv * p.floorH
                val m = P(hx, hy, (top + bot) / 2)
                pillAt("%.2f m".format(top - bot), m[0] - fs * 2.2f, m[1], 0.8f, true)
                val t = P(hx, hy, top); slash(t[0], t[1], 1f, 0f)
            }
        }
        val gm = P(hx, hy, (zBot + zTop) / 2)
        pillAt("%.2f m".format(zTop - zBot), gm[0], gm[1], 1f, true)
        if (mode < 2) return
        // détail : longueur de chaque mur extérieur tourné vers la caméra, au pied du mur, une seule fois par côtés opposés égaux
        val base = if (vis.any { it.lv == 0 }) 0 else levels.first()
        val ground = vis.filter { it.lv == base && it.len >= 0.5f }
        val outSide = HashMap<Long, Int>()
        for (wl in ground) outSide[wl.id] = p.outsideSide(wl)
        val base0 = base * p.floorH + 0.02f
        fun normalOf(wl: Wall): FloatArray {
            val l = wl.len; val os = (outSide[wl.id] ?: 0).toFloat()
            return floatArrayOf(-(wl.by - wl.ay) / l * os, (wl.bx - wl.ax) / l * os)
        }
        // seuls les murs extérieurs tournés vers la caméra portent une cote (les autres seraient cachés)
        val facing = ground.filter { wl ->
            if ((outSide[wl.id] ?: 0) == 0) return@filter false
            val nv = normalOf(wl)
            val mx = (wl.ax + wl.bx) / 2; val my = (wl.ay + wl.by) / 2
            P(mx + nv[0], my + nv[1], base0)[2] < P(mx, my, base0)[2]
        }
        val skip = oppositeDupes(facing, emptySet())
        for (wl in facing.filter { it.id !in skip }.sortedByDescending { it.len }.take(16)) {
            val nv = normalOf(wl)
            val mx = (wl.ax + wl.bx) / 2; val my = (wl.ay + wl.by) / 2
            val d = wl.t / 2 + 0.45f
            val q = P(mx + nv[0] * d, my + nv[1] * d, base0)
            pillAt("%.2f m".format(wl.len), q[0], q[1], 0.8f, false)
        }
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
        val solid: Boolean = false, val noEdge: Boolean = false,
        /** direction « vers l'extérieur » (repère 3D) : la face n'est dessinée que si la caméra est de ce côté */
        val outDir: FloatArray? = null,
        /** vrai pour le toit : tout le groupe est dessiné après le reste de la maison, en gardant son ordre interne */
        val late: Boolean = false
    )

    private fun W(x: Float, y: Float, z: Float) = floatArrayOf(x, -y, z)

    /** Prisme vertical. c = 4 coins (plan), ua/ut = coordonnées de texture (m) le long / en travers. */
    private fun prism(f: MutableList<Face>, c: FloatArray, ua: FloatArray, ut: FloatArray, z0: Float, z1: Float, mat: Mat, tint: Int, bias: Float = 0f, late: Boolean = false) {
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val ui = if (i % 2 == 0) ua[i] else ut[i]
            val uj = if (i % 2 == 0) ua[j] else ut[j]
            f += Face(listOf(W(c[2 * i], c[2 * i + 1], z0), W(c[2 * j], c[2 * j + 1], z0), W(c[2 * j], c[2 * j + 1], z1), W(c[2 * i], c[2 * i + 1], z1)),
                bias = bias, mat = mat, uv = floatArrayOf(ui, z0, uj, z0, uj, z1, ui, z1), tint = tint, late = late)
        }
        f += Face((0 until 4).map { W(c[2 * it], c[2 * it + 1], z1) }, bias = bias, mat = mat,
            uv = floatArrayOf(ua[0], ut[0], ua[1], ut[1], ua[2], ut[2], ua[3], ut[3]), tint = tint, late = late)
    }

    // ------------------------------------------------------------------ rendu réaliste (lumière, ombres, sol, horizon)
    /** Vrai : la 3D est éclairée par le soleil (ombres portées, herbe, horizon). Faux : l'ancien rendu simple. */
    var realistic = true
    /** Afficher les plafonds en 3D (ils cachent l'intérieur vu d'en haut). */
    var ceilings = true
    /** Un sol carrelé dans les pièces du rez-de-chaussée (sinon on voit l'herbe à l'intérieur de la maison). */
    var groundFloors = true
    /** Vue « fouille » : la terre est ouverte autour du bâtiment pour montrer les semelles (sans sous-sol). */
    var fondations = false
    /** Montrer le terrain en relief quand il existe (sinon : sol plat). */
    var terrain3d = true
    /** Niveau du sol de fond (plus bas que le terrain quand il est en relief) et son rang de tri ; vrai si le terrain est dessiné. */
    private var gz = -0.01f
    private var gBias = 1000f
    private var terrOn = false
    private var fouilleOn = false

    /** Réglages de lumière lus au début de chaque image (voir Lumiere) : direction du soleil, soleil bas, nuit, lampes allumées. */
    private var sunV = floatArrayOf(0.42f, -0.52f, 0.74f)
    private var sunWarm = 0f
    private var night = false
    private var lampsOn = false
    private var SKY_TOP = 0xFF5B9BD5.toInt()
    private var SKY_HORIZON = 0xFFD9E7F0.toInt()
    /** herbe très lointaine, vue à travers la brume */
    private var FOG_GROUND = 0xFFC4D9C6.toInt()
    private val LAMP_COLOR = 0xFFFFF59D.toInt()
    private val GLASS_DAY = 0x887FB8E6.toInt()
    private val GLASS_MODERN = 0xB82A3745.toInt()
    private val GLASS_LIT = 0xC8FFD98A.toInt()

    private fun mixCol(a: Int, b: Int, t: Float): Int {
        if (t <= 0f) return a
        fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
        return Color.argb(255, ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
    }

    private fun lightSetup() {
        sunV = Lumiere.vecteur(); night = Lumiere.nuit; lampsOn = Lumiere.nuit && Lumiere.lampes; sunWarm = Lumiere.rasant()
        if (night) { SKY_TOP = 0xFF08122B.toInt(); SKY_HORIZON = 0xFF263E66.toInt(); FOG_GROUND = 0xFF1A2938.toInt() }
        else {
            SKY_TOP = 0xFF5B9BD5.toInt()
            SKY_HORIZON = mixCol(0xFFD9E7F0.toInt(), 0xFFF3B684.toInt(), sunWarm)
            FOG_GROUND = mixCol(0xFFC4D9C6.toInt(), 0xFFCDB394.toInt(), sunWarm)
        }
    }

    /**
     * Lumière reçue par une face (multiplicateurs rouge, vert, bleu), pour une normale unitaire tournée vers la caméra.
     * Soleil chaud d'un côté, ombre bleutée de l'autre, ciel au-dessus et reflet du sol en dessous.
     */
    private fun lightInto(out: FloatArray, nx: Float, ny: Float, nz: Float) {
        val lam = (max(0f, nx * sunV[0] + ny * sunV[1] + nz * sunV[2]) / 0.668f)
        var ar: Float; var ag: Float; var ab: Float
        if (nz < 0f) {
            val t = nz + 1f
            ar = 0.38f + (0.56f - 0.38f) * t; ag = 0.36f + (0.57f - 0.36f) * t; ab = 0.33f + (0.59f - 0.33f) * t
        } else {
            ar = 0.56f + (0.64f - 0.56f) * nz; ag = 0.57f + (0.68f - 0.57f) * nz; ab = 0.59f + (0.76f - 0.59f) * nz
        }
        if (night) {
            // nuit : ciel sombre et bleuté, un peu de clarté de lune
            ar *= 0.30f; ag *= 0.35f; ab *= 0.52f
            out[0] = min(1f, ar + 0.10f * lam); out[1] = min(1f, ag + 0.14f * lam); out[2] = min(1f, ab + 0.22f * lam)
            return
        }
        // soleil bas : lumière plus orangée
        val wr = 0.42f + 0.10f * sunWarm; val wg = 0.38f - 0.06f * sunWarm; val wb = 0.30f - 0.14f * sunWarm
        out[0] = min(1f, ar + wr * lam); out[1] = min(1f, ag + wg * lam); out[2] = min(1f, ab + wb * lam)
    }

    /** Sol réaliste : un grand carré d'herbe aligné sur la caméra, qui se perd dans la brume de l'horizon. */
    private fun realGround(g: Face, cx: Float, cy: Float, cY: Float, sY: Float, cP: Float, sP: Float, zRel: Float, dist: Float, ext: Float): Face {
        val rw = 60f + ext * 5f
        val ryN = max(-rw, (-0.55f * dist + zRel * sP) / cP)
        fun at(rx: Float, ry: Float) = floatArrayOf(cx + rx * cY + ry * sY, cy - rx * sY + ry * cY, gz)
        val pts = listOf(at(-rw, ryN), at(rw, ryN), at(rw, rw), at(-rw, rw))
        val sc = Mat.GAZON.tileM / 2.4f
        val uv = FloatArray(8)
        for ((i, q) in pts.withIndex()) { uv[2 * i] = q[0] * sc; uv[2 * i + 1] = -q[1] * sc }
        return Face(pts, color = g.color, bias = gBias, mat = Mat.GAZON, uv = uv, tint = 0xFFEEEDD6.toInt(), holes = g.holes, noEdge = true)
    }

    /** Ombres portées du soleil sur le sol, en une seule surface : deux ombres qui se recouvrent ne s'assombrissent pas deux fois. */
    private fun castShadows(p: Project, show: Int, tr: (FloatArray) -> FloatArray, contact: Path): Path {
        val path = Path()
        val fh = p.floorH
        val kx = sunV[0] / sunV[2]; val ky = sunV[1] / sunV[2]
        fun gp(x: Float, y: Float, z: Float) = tr(floatArrayOf(x - kx * z, -y - ky * z, -0.01f))
        fun poly(q: List<FloatArray>) {
            var area = 0f
            for (i in q.indices) { val a = q[i]; val d = q[(i + 1) % q.size]; area += a[0] * d[1] - d[0] * a[1] }
            val l = if (area >= 0f) q else q.reversed()
            path.moveTo(l[0][0], l[0][1]); for (i in 1 until l.size) path.lineTo(l[i][0], l[i][1]); path.close()
        }
        fun prismShadow(c: FloatArray, z0: Float, z1: Float) {
            val a = (0 until 4).map { gp(c[2 * it], c[2 * it + 1], z0) }
            val t = (0 until 4).map { gp(c[2 * it], c[2 * it + 1], z1) }
            poly(a); poly(t)
            for (i in 0 until 4) { val j = (i + 1) % 4; poly(listOf(a[i], a[j], t[j], t[i])) }
        }
        fun above(k: Int) = p.walls.any { it.lv > k && it.lv <= show }
        for (wl in p.walls) {
            if (wl.lv > show || wl.lv < 0) continue
            val z0 = wl.lv * fh + wl.zb
            val cn = corners(p, wl)
            prismShadow(cn, z0, wl.lv * fh + (if (above(wl.lv)) max(wl.h, fh) else wl.h))
            if (wl.lv == 0 && wl.zb <= 0f) {
                // le pied du mur est un peu plus sombre : la maison « repose » sur le sol
                val mx = (cn[0] + cn[2] + cn[4] + cn[6]) / 4; val my = (cn[1] + cn[3] + cn[5] + cn[7]) / 4
                val q = (0 until 4).map { k ->
                    val dx = cn[2 * k] - mx; val dy = cn[2 * k + 1] - my
                    val dl = hypot(dx, dy).coerceAtLeast(1e-4f)
                    tr(floatArrayOf(cn[2 * k] + dx / dl * 0.22f, -(cn[2 * k + 1] + dy / dl * 0.22f), -0.01f))
                }
                var area = 0f
                for (i in q.indices) { val a = q[i]; val d = q[(i + 1) % 4]; area += a[0] * d[1] - d[0] * a[1] }
                val l = if (area >= 0f) q else q.reversed()
                contact.moveTo(l[0][0], l[0][1]); for (i in 1 until 4) contact.lineTo(l[i][0], l[i][1]); contact.close()
            }
        }
        for (col in p.columns) {
            if (col.lv > show || col.lv < 0) continue
            val hx = col.size / 2; val hy = col.depth / 2
            prismShadow(floatArrayOf(col.x - hx, col.y - hy, col.x + hx, col.y - hy, col.x + hx, col.y + hy, col.x - hx, col.y + hy), col.lv * fh, col.lv * fh + col.h)
        }
        for (rf in p.allRoofs) {
            if (!rf.enabled) continue
            val g = p.roofGeom(rf) ?: continue
            val bb = g.b; val o = rf.overhang
            prismShadow(floatArrayOf(bb[0] - o, bb[1] - o, bb[2] + o, bb[1] - o, bb[2] + o, bb[3] + o, bb[0] - o, bb[3] + o), g.zt, g.zt + roofRise(p, rf, bb) * 0.5f)
        }
        return path
    }

    private fun shadow(f: MutableList<Face>, k: FloatArray, h: Float) {
        val sx = -0.45f * h; val sy = -0.62f * h; val col = 0xFFA9BBA2.toInt()
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            f += Face(listOf(W(k[2 * i], k[2 * i + 1], 0f), W(k[2 * j], k[2 * j + 1], 0f), W(k[2 * j] + sx, k[2 * j + 1] + sy, 0f), W(k[2 * i] + sx, k[2 * i + 1] + sy, 0f)), col, 900f)
        }
        f += Face((0 until 4).map { W(k[2 * it] + sx, k[2 * it + 1] + sy, 0f) }, col, 900f)
    }

    private fun roofRise(p: Project, r: Roof, b: FloatArray): Float {
        if (!r.enabled) return 0f
        if (r.type == RoofType.FLAT) return r.thick + (if (p.style == HouseStyle.MODERN) 0.6f else 0f)
        val bw = b[2] - b[0] + 2 * r.overhang; val bd = b[3] - b[1] + 2 * r.overhang
        if (r.type == RoofType.SHED) return (if (r.ridgeX) bd else bw) * tan(Math.toRadians(r.pitch.toDouble())).toFloat()
        val hb = (if (r.ridgeX) bd else bw) / 2
        val d = if (r.type == RoofType.GABLE) hb else min(hb, (if (r.ridgeX) bw else bd) / 2)
        return d * tan(Math.toRadians(r.pitch.toDouble())).toFloat()
    }

    private fun roofFaces(f: MutableList<Face>, p: Project, r: Roof, b: FloatArray, zt: Float, wm: Wall?) {
        if (!r.enabled || wm == null) return
        val o = r.overhang
        val x0 = b[0] - o; val x1 = b[2] + o; val y0 = b[1] - o; val y1 = b[3] + o
        val th = r.thick; val bias = -1f
        shadow(f, floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1), zt)
        if (r.type == RoofType.FLAT) {
            prism(f, floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1), floatArrayOf(0f, x1 - x0, x1 - x0, 0f), floatArrayOf(0f, 0f, y1 - y0, y1 - y0), zt, zt + th, r.mat, r.tint, bias, true)
            if (p.style == HouseStyle.MODERN) {
                // terrasse moderne : acrotère blanc avec couvertine grise tout autour
                fun strip(xa: Float, ya: Float, xb: Float, yb: Float, z0: Float, z1: Float, m: Mat, tn: Int) {
                    if (xb - xa < 1e-3f || yb - ya < 1e-3f) return
                    prism(f, floatArrayOf(xa, ya, xb, ya, xb, yb, xa, yb), floatArrayOf(0f, xb - xa, xb - xa, 0f), floatArrayOf(0f, 0f, yb - ya, yb - ya), z0, z1, m, tn, bias, true)
                }
                fun ring(xa: Float, ya: Float, xb: Float, yb: Float, wd: Float, z0: Float, z1: Float, m: Mat, tn: Int) {
                    strip(xa, ya, xb, ya + wd, z0, z1, m, tn); strip(xa, yb - wd, xb, yb, z0, z1, m, tn)
                    strip(xa, ya + wd, xa + wd, yb - wd, z0, z1, m, tn); strip(xb - wd, ya + wd, xb, yb - wd, z0, z1, m, tn)
                }
                val pw = 0.16f; val ph = 0.5f; val cw = 0.04f; val chh = 0.06f
                val zb = zt + th
                ring(x0, y0, x1, y1, pw, zb, zb + ph, Mat.ENDUIT, -1)
                ring(x0 - cw, y0 - cw, x1 + cw, y1 + cw, pw + 2 * cw, zb + ph, zb + ph + chh, Mat.BETON, 0xFFB4B8BC.toInt())
            }
            return
        }
        val ax = r.ridgeX
        val a0 = if (ax) x0 else y0; val a1 = if (ax) x1 else y1
        val b0 = if (ax) y0 else x0; val b1 = if (ax) y1 else x1
        fun pt(a: Float, bb: Float, z: Float) = if (ax) W(a, bb, z) else W(bb, a, z)
        fun q(pts: List<FloatArray>, uv: FloatArray, m: Mat, t: Int) { f += Face(pts, bias = bias, mat = m, uv = uv, tint = t, late = true) }
        val bm = (b0 + b1) / 2; val hb = (b1 - b0) / 2; val la = a1 - a0
        val tanP = tan(Math.toRadians(r.pitch.toDouble())).toFloat()
        val d = if (r.type == RoofType.GABLE) 0f else min(hb, la / 2)
        val rise = (if (r.type == RoofType.GABLE) hb else d) * tanP
        val sl = hypot(if (r.type == RoofType.GABLE) hb else d, rise)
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
        DecoCat.VEH -> 0xFFCFD8DC.toInt(); DecoCat.LUM -> 0xFFFFF59D.toInt(); DecoCat.TOIT -> 0xFFBBDEFB.toInt(); DecoCat.MINE -> 0xFFE1BEE7.toInt()
        DecoCat.FORME -> 0xFFDDE3E8.toInt()
    }

    private fun cl(v: Long): Int = v.toInt()

    private fun decoMain(t: DecoType): Int = when (t) {
        DecoType.CAR -> cl(0xFFC62828)
        DecoType.VAN -> cl(0xFFECEFF1); DecoType.PICKUP -> cl(0xFF1565C0); DecoType.TRUCK -> cl(0xFFEF6C00)
        DecoType.MOTO -> cl(0xFF212121); DecoType.BIKE -> cl(0xFF2E7D32)
        DecoType.PARASOL -> cl(0xFFE57373)
        DecoType.COFFEE_TABLE, DecoType.DINING, DecoType.DESK, DecoType.SHELF, DecoType.WARDROBE, DecoType.NIGHT,
        DecoType.TV_UNIT, DecoType.TABLE_EXT, DecoType.CHAIR -> cl(0xFFB27B45)
        else -> when (t.cat) {
            DecoCat.SALON -> cl(0xFF7A8EA3); DecoCat.CHAMBRE -> cl(0xFFC8B79E); DecoCat.CUISINE -> cl(0xFFE0E0E0)
            DecoCat.BAIN -> cl(0xFFF5F5F5); DecoCat.JARDIN -> cl(0xFF4C9A3A); DecoCat.EXT -> cl(0xFF9E9E9E)
            DecoCat.VEH -> cl(0xFF607D8B); DecoCat.LUM -> cl(0xFF455A64); DecoCat.TOIT -> cl(0xFF546E7A); DecoCat.MINE -> cl(0xFF9575CD); DecoCat.FORME -> cl(0xFFB0BEC5)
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
            // ---- véhicules : l'avant est du côté + de la longueur
            DecoType.VAN -> {
                box(-0.1f, 0f, 0.8f, 1f, 0.12f, 0.95f, cl(0xFFECEFF1))
                box(0.4f, 0f, 0.2f, 1f, 0.12f, 0.52f)
                box(0.3f, 0f, 0.18f, 0.92f, 0.52f, 0.88f, cl(0xFF37474F))
                box(0.5f, 0f, 0.02f, 0.9f, 0.12f, 0.22f, cl(0xFFFFEE58))
                for (a in listOf(-0.33f, 0.33f)) for (b in listOf(-1f, 1f)) box(a, b * 0.52f, 0.18f, 0.06f, 0f, 0.26f, cl(0xFF212121))
            }
            DecoType.PICKUP -> {
                box(0.12f, 0f, 0.3f, 1f, 0.15f, 0.5f)
                box(0.1f, 0f, 0.24f, 0.92f, 0.5f, 0.92f, cl(0xFF37474F)); box(0.1f, 0f, 0.26f, 0.94f, 0.92f, 1f)
                box(0.38f, 0f, 0.24f, 1f, 0.15f, 0.48f)
                box(-0.28f, 0f, 0.44f, 1f, 0.15f, 0.42f, cl(0xFF455A64))
                box(-0.28f, -0.47f, 0.44f, 0.06f, 0.42f, 0.62f); box(-0.28f, 0.47f, 0.44f, 0.06f, 0.42f, 0.62f)
                box(-0.49f, 0f, 0.03f, 1f, 0.42f, 0.62f)
                for (a in listOf(-0.3f, 0.33f)) for (b in listOf(-1f, 1f)) box(a, b * 0.52f, 0.17f, 0.06f, 0f, 0.28f, cl(0xFF212121))
            }
            DecoType.TRUCK -> {
                box(0f, 0f, 1f, 0.8f, 0.1f, 0.2f, cl(0xFF37474F))
                box(-0.2f, 0f, 0.6f, 1f, 0.2f, 1f, cl(0xFFECEFF1))
                box(0.38f, 0f, 0.24f, 1f, 0.2f, 0.78f)
                box(0.46f, 0f, 0.07f, 0.92f, 0.5f, 0.72f, cl(0xFF37474F))
                for (a in listOf(-0.36f, -0.2f, 0.36f)) for (b in listOf(-1f, 1f)) box(a, b * 0.5f, 0.14f, 0.1f, 0f, 0.22f, cl(0xFF212121))
            }
            DecoType.MOTO -> {
                box(0.36f, 0f, 0.26f, 0.16f, 0f, 0.5f, cl(0xFF212121)); box(-0.36f, 0f, 0.26f, 0.2f, 0f, 0.5f, cl(0xFF212121))
                box(0.0f, 0f, 0.62f, 0.4f, 0.28f, 0.58f, cl(0xFF455A64)); box(0.1f, 0f, 0.3f, 0.46f, 0.58f, 0.78f)
                box(-0.16f, 0f, 0.34f, 0.4f, 0.58f, 0.7f, cl(0xFF212121))
                box(0.34f, 0f, 0.05f, 0.14f, 0.4f, 0.9f, cl(0xFF9E9E9E)); box(0.3f, 0f, 0.06f, 1f, 0.88f, 0.93f, cl(0xFF212121))
            }
            DecoType.BIKE -> {
                box(0.34f, 0f, 0.32f, 0.1f, 0f, 0.58f, cl(0xFF212121)); box(-0.34f, 0f, 0.32f, 0.1f, 0f, 0.58f, cl(0xFF212121))
                box(0f, 0f, 0.62f, 0.08f, 0.34f, 0.46f); box(-0.05f, 0f, 0.05f, 0.08f, 0.3f, 0.78f); box(0.22f, 0f, 0.05f, 0.08f, 0.3f, 0.88f)
                box(-0.12f, 0f, 0.16f, 0.2f, 0.78f, 0.84f, cl(0xFF212121)); box(0.33f, 0f, 0.05f, 0.7f, 0.9f, 0.96f, cl(0xFF212121))
            }
            // ---- luminaires
            DecoType.FLOORLAMP -> {
                cyl(0f, 0f, 0.6f, 0.6f, 0f, 0.03f, cl(0xFF424242)); cyl(0f, 0f, 0.05f, 0.05f, 0.03f, 0.8f, cl(0xFF424242))
                cyl(0f, 0f, 1f, 1f, 0.7f, 1f, cl(0xFFFFF59D))
            }
            DecoType.TABLELAMP -> {
                cyl(0f, 0f, 0.55f, 0.55f, 0f, 0.1f, cl(0xFF6D4C41)); cyl(0f, 0f, 0.12f, 0.12f, 0.1f, 0.55f, cl(0xFF6D4C41))
                cyl(0f, 0f, 1f, 1f, 0.5f, 1f, cl(0xFFFFF59D))
            }
            DecoType.PENDANT -> {
                cyl(0f, 0f, 0.03f, 0.03f, 0.55f, 1f, cl(0xFF424242))
                cyl(0f, 0f, 1f, 1f, 0f, 0.2f, cl(0xFFFFF59D)); cyl(0f, 0f, 0.55f, 0.55f, 0.2f, 0.55f, cl(0xFFFFF59D))
            }
            DecoType.CEILING -> { cyl(0f, 0f, 1f, 1f, 0.3f, 1f, cl(0xFFF5F5F5)); cyl(0f, 0f, 0.8f, 0.8f, 0f, 0.3f, cl(0xFFFFF59D)) }
            DecoType.WALLLIGHT -> { box(0f, -0.42f, 0.6f, 0.16f, 0f, 1f, cl(0xFF424242)); box(0f, 0.08f, 0.8f, 0.84f, 0.1f, 0.9f, cl(0xFFFFF59D)) }
            DecoType.BORNE -> { cyl(0f, 0f, 1f, 1f, 0f, 0.8f, cl(0xFF78909C)); cyl(0f, 0f, 0.9f, 0.9f, 0.8f, 1f, cl(0xFFFFF59D)) }
            // ---- escaliers décoratifs : l'objet monte vers le côté + de sa largeur (perron : vers le côté + de sa profondeur)
            DecoType.ESC_JARDIN -> for (k in 0 until 4) box(-0.5f + (k + 0.5f) / 4f, 0f, 1f / 4f, 1f, 0f, (k + 1f) / 4f, cl(0xFFB0A89C))
            DecoType.ESC_PERRON -> for (k in 0 until 3) box(0f, -0.5f + (k + 0.5f) / 3f, 1f, 1f / 3f, 0f, (k + 1f) / 3f, cl(0xFFC9C3B8))
            DecoType.ESC_ROND -> { cyl(0f, 0f, 1f, 1f, 0f, 0.34f, cl(0xFFB0A89C)); cyl(0f, 0f, 0.7f, 0.7f, 0.34f, 0.67f, cl(0xFFC9C3B8)); cyl(0f, 0f, 0.4f, 0.4f, 0.67f, 1f, cl(0xFFD8D3CA)) }
            DecoType.ESC_COLIMACON -> {
                cyl(0f, 0f, 0.1f, 0.1f, 0f, 1f, cl(0xFF455A64))
                for (k in 0 until 12) {
                    val a = Math.toRadians(k * 30.0)
                    val z0 = (k + 1f) / 12f * 0.93f
                    cyl(0.3f * cos(a).toFloat(), 0.3f * sin(a).toFloat(), 0.42f, 0.42f, z0, z0 + 0.025f, cl(0xFF8D6E63))
                }
            }
            // ---- fenêtre de toit : dessinée à part, sur la pente du toit ; objet personnel : forme choisie
            DecoType.ROOF_WIN, DecoType.CUBE, DecoType.CYL3D, DecoType.SPHERE, DecoType.CONE, DecoType.PYRAMID, DecoType.PRISM, DecoType.DOME, DecoType.VAULT -> {}
            DecoType.CUSTOM -> box(0f, 0f, 1f, 1f, 0f, 1f)
        }
        return l
    }

    /** Forme d'un objet personnel : 0 bloc, 1 cylindre, 2 table à quatre pieds. */
    private fun customParts(shape: Int): List<Part> = when (shape) {
        1 -> listOf(Part(true, 0f, 0f, 1f, 1f, 0f, 1f, 0))
        2 -> {
            val l = ArrayList<Part>()
            l.add(Part(false, 0f, 0f, 1f, 1f, 0.9f, 1f, 0))
            for (a in listOf(-1f, 1f)) for (b in listOf(-1f, 1f)) l.add(Part(false, a * 0.45f, b * 0.45f, 0.07f, 0.07f, 0f, 0.9f, 0))
            l
        }
        else -> listOf(Part(false, 0f, 0f, 1f, 1f, 0f, 1f, 0))
    }

    /** Plan du pan de toit au point (x, y) : hauteur au point et pente en x et en y ; null si le toit est plat, absent, ou si le point est hors du toit. */
    private fun roofPlane(r: Roof, b: FloatArray, zt: Float, x: Float, y: Float): FloatArray? {
        if (!r.enabled || r.type == RoofType.FLAT) return null
        val o = r.overhang
        val x0 = b[0] - o; val x1 = b[2] + o; val y0 = b[1] - o; val y1 = b[3] + o
        if (x < x0 || x > x1 || y < y0 || y > y1) return null
        val ax = r.ridgeX
        val a = if (ax) x else y; val bb = if (ax) y else x
        val a0 = if (ax) x0 else y0; val a1 = if (ax) x1 else y1
        val b0 = if (ax) y0 else x0; val b1 = if (ax) y1 else x1
        val bm = (b0 + b1) / 2; val hb = ((b1 - b0) / 2).coerceAtLeast(0.01f); val la = a1 - a0
        val tanP = tan(Math.toRadians(r.pitch.toDouble())).toFloat()
        val zc: Float; var ga = 0f; var gb = 0f
        when (r.type) {
            RoofType.SHED -> { zc = zt + (bb - b0) * tanP; gb = tanP }
            RoofType.GABLE -> { zc = zt + (hb - abs(bb - bm)) * tanP; gb = if (bb < bm) tanP else -tanP }
            else -> {
                val d = min(hb, la / 2); val rise = d * tanP
                val zfb = zt + rise * min(bb - b0, b1 - bb) / hb
                val ze = zt + tanP * min(a - a0, a1 - a)
                if (zfb <= ze) { zc = zfb; gb = (if (bb < bm) 1f else -1f) * rise / hb }
                else { zc = ze; ga = if (a - a0 < a1 - a) tanP else -tanP }
            }
        }
        return if (ax) floatArrayOf(zc, ga, gb) else floatArrayOf(zc, gb, ga)
    }

    /** Fenêtre de toit : tablier en zinc, cadre gris anthracite en saillie et vitrage, posés dans le plan du pan de toit. */
    private fun roofWindow(f: MutableList<Face>, p: Project, r: Roof, dc: Deco, b: FloatArray, zt: Float, roofIdx: IntArray) {
        val pl = roofPlane(r, b, zt, dc.x, dc.y) ?: return
        val gx = pl[1]; val gy = pl[2]
        val rad = Math.toRadians(dc.rot.toDouble()); val cr = cos(rad).toFloat(); val sr = sin(rad).toFloat()
        fun pt(u: Float, v: Float, up: Float): FloatArray {
            val x = dc.x + u * cr - v * sr; val y = dc.y + u * sr + v * cr
            return W(x, y, pl[0] + gx * (x - dc.x) + gy * (y - dc.y) + up)
        }
        val od = floatArrayOf(-gx, gy, 1f)
        fun fc(color: Int, vararg v: FloatArray) { f += Face(v.toList(), color = color, bias = -1.3f, after = roofIdx, solid = true, outDir = od, late = true) }
        val hw = dc.w / 2; val hd = dc.d / 2
        val ap = 0.10f; val fr = 0.07f
        val zinc = 0xFF9AA2A8.toInt(); val frame = 0xFF3A3F45.toInt(); val side = 0xFF50575E.toInt()
        // tablier (solin) : une plaque un peu plus large que le cadre
        fc(zinc, pt(-hw - ap, -hd - ap, 0.012f), pt(hw + ap, -hd - ap, 0.012f), pt(hw + ap, hd + ap, 0.012f), pt(-hw - ap, hd + ap, 0.012f))
        // flancs du cadre
        fc(side, pt(-hw, -hd, 0.012f), pt(hw, -hd, 0.012f), pt(hw, -hd, 0.08f), pt(-hw, -hd, 0.08f))
        fc(side, pt(hw, -hd, 0.012f), pt(hw, hd, 0.012f), pt(hw, hd, 0.08f), pt(hw, -hd, 0.08f))
        fc(side, pt(hw, hd, 0.012f), pt(-hw, hd, 0.012f), pt(-hw, hd, 0.08f), pt(hw, hd, 0.08f))
        fc(side, pt(-hw, hd, 0.012f), pt(-hw, -hd, 0.012f), pt(-hw, -hd, 0.08f), pt(-hw, hd, 0.08f))
        // dessus du cadre (quatre bandes) puis vitrage en retrait
        val iw = hw - fr; val id = hd - fr
        fc(frame, pt(-hw, -hd, 0.08f), pt(hw, -hd, 0.08f), pt(iw, -id, 0.08f), pt(-iw, -id, 0.08f))
        fc(frame, pt(hw, -hd, 0.08f), pt(hw, hd, 0.08f), pt(iw, id, 0.08f), pt(iw, -id, 0.08f))
        fc(frame, pt(hw, hd, 0.08f), pt(-hw, hd, 0.08f), pt(-iw, id, 0.08f), pt(iw, id, 0.08f))
        fc(frame, pt(-hw, hd, 0.08f), pt(-hw, -hd, 0.08f), pt(-iw, -id, 0.08f), pt(-iw, id, 0.08f))
        fc(if (p.style == HouseStyle.MODERN) 0xC02A3745.toInt() else 0xB07FB8E6.toInt(), pt(-iw, -id, 0.055f), pt(iw, -id, 0.055f), pt(iw, id, 0.055f), pt(-iw, id, 0.055f))
        // traverse centrale et reflet
        fc(frame, pt(-iw, -0.018f, 0.062f), pt(iw, -0.018f, 0.062f), pt(iw, 0.018f, 0.062f), pt(-iw, 0.018f, 0.062f))
        fc(0x40FFFFFF, pt(-iw * 0.7f, -id * 0.8f, 0.058f), pt(-iw * 0.3f, -id * 0.8f, 0.058f), pt(iw * 0.3f, id * 0.4f, 0.058f), pt(-iw * 0.1f, id * 0.4f, 0.058f))
    }

    /**
     * Formes 3D : cube, cylindre, sphère, cône, pyramide, prisme et deux coques (dôme, voûte).
     * Le dessous est ouvert (jamais vu d'en haut). Dôme et voûte ont une paroi mince, dont on voit l'épaisseur au bord.
     */
    private fun formeFaces(f: MutableList<Face>, dc: Deco) {
        val rad = Math.toRadians(dc.rot.toDouble())
        val cr = cos(rad).toFloat(); val sr = sin(rad).toFloat()
        val col = if (dc.tint != -1) dc.tint else decoMain(dc.type)
        val hu = dc.w / 2; val hv = dc.d / 2; val hh = dc.h; val z0 = dc.z
        fun pt(u: Float, v: Float, z: Float) = W(dc.x + u * cr - v * sr, dc.y + u * sr + v * cr, z0 + z)
        fun quad(c0: Int, a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray) { f += Face(listOf(a, b, c, d), color = c0) }
        fun tri(c0: Int, a: FloatArray, b: FloatArray, c: FloatArray) { f += Face(listOf(a, b, c), color = c0) }
        fun ring(n: Int, rx: Float, ry: Float, z: Float, k: Int) = pt(rx * cos(2 * PI * k / n).toFloat(), ry * sin(2 * PI * k / n).toFloat(), z)
        when (dc.type) {
            DecoType.CUBE -> {
                val c4 = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
                for (i in 0 until 4) { val j = (i + 1) % 4
                    quad(col, pt(c4[i].first * hu, c4[i].second * hv, 0f), pt(c4[j].first * hu, c4[j].second * hv, 0f), pt(c4[j].first * hu, c4[j].second * hv, hh), pt(c4[i].first * hu, c4[i].second * hv, hh)) }
                quad(col, pt(-hu, -hv, hh), pt(hu, -hv, hh), pt(hu, hv, hh), pt(-hu, hv, hh))
            }
            DecoType.CYL3D -> {
                val n = 18
                for (k in 0 until n) { val j = (k + 1) % n
                    quad(col, ring(n, hu, hv, 0f, k), ring(n, hu, hv, 0f, j), ring(n, hu, hv, hh, j), ring(n, hu, hv, hh, k)) }
                f += Face((0 until n).map { ring(n, hu, hv, hh, it) }, color = col)
            }
            DecoType.CONE, DecoType.PYRAMID -> {
                val n = if (dc.type == DecoType.CONE) 18 else 4
                val apex = pt(0f, 0f, hh)
                for (k in 0 until n) {
                    val j = (k + 1) % n
                    if (dc.type == DecoType.CONE) tri(col, ring(n, hu, hv, 0f, k), ring(n, hu, hv, 0f, j), apex)
                    else {
                        val a = floatArrayOf(-1f, 1f, 1f, -1f); val b = floatArrayOf(-1f, -1f, 1f, 1f)
                        tri(col, pt(a[k] * hu, b[k] * hv, 0f), pt(a[j] * hu, b[j] * hv, 0f), apex)
                    }
                }
            }
            DecoType.PRISM -> {
                // toit à deux pentes : le faîtage suit la profondeur
                quad(col, pt(-hu, -hv, 0f), pt(-hu, hv, 0f), pt(0f, hv, hh), pt(0f, -hv, hh))
                quad(col, pt(hu, hv, 0f), pt(hu, -hv, 0f), pt(0f, -hv, hh), pt(0f, hv, hh))
                tri(col, pt(-hu, -hv, 0f), pt(hu, -hv, 0f), pt(0f, -hv, hh))
                tri(col, pt(hu, hv, 0f), pt(-hu, hv, 0f), pt(0f, hv, hh))
            }
            DecoType.SPHERE, DecoType.DOME -> {
                val sphere = dc.type == DecoType.SPHERE
                val n = 16; val rows = if (sphere) 10 else 7
                fun lat(rx: Float, ry: Float, rz: Float, row: Int, k: Int): FloatArray {
                    val phi = if (sphere) (-PI / 2 + PI * row / rows) else (PI / 2 * row / rows)
                    val cp = cos(phi).toFloat(); val sp = sin(phi).toFloat()
                    return pt(rx * cp * cos(2 * PI * k / n).toFloat(), ry * cp * sin(2 * PI * k / n).toFloat(), if (sphere) rz * (1f + sp) / 2 else rz * sp)
                }
                fun shell(rx: Float, ry: Float, rz: Float, c0: Int) {
                    for (row in 0 until rows) for (k in 0 until n) {
                        val j = (k + 1) % n
                        val a = lat(rx, ry, rz, row, k); val b = lat(rx, ry, rz, row, j); val c = lat(rx, ry, rz, row + 1, j); val d = lat(rx, ry, rz, row + 1, k)
                        if (row + 1 == rows) tri(c0, a, b, d) else if (row == 0 && sphere) tri(c0, a, b, c) else quad(c0, a, b, c, d)
                    }
                }
                shell(hu, hv, hh, col)
                if (!sphere) {
                    val th = (min(min(hu, hv), hh) * 0.06f).coerceIn(0.03f, 0.15f)
                    shell(hu - th, hv - th, hh - th, 0xFFECEFF1.toInt())
                    for (k in 0 until n) { val j = (k + 1) % n
                        quad(col, lat(hu, hv, hh, 0, k), lat(hu, hv, hh, 0, j), lat(hu - th, hv - th, hh - th, 0, j), lat(hu - th, hv - th, hh - th, 0, k)) }
                }
            }
            DecoType.VAULT -> {
                // voûte en berceau : demi-ellipse dans la largeur, étirée sur la profondeur
                val m = 10; val th = (min(hu, hh) * 0.06f).coerceIn(0.03f, 0.15f)
                fun prof(k: Int, rx: Float, rz: Float, v: Float): FloatArray {
                    val a = PI * k / m
                    return pt(-rx * cos(a).toFloat(), v, rz * sin(a).toFloat())
                }
                for (k in 0 until m) {
                    quad(col, prof(k, hu, hh, -hv), prof(k + 1, hu, hh, -hv), prof(k + 1, hu, hh, hv), prof(k, hu, hh, hv))
                    quad(0xFFECEFF1.toInt(), prof(k, hu - th, hh - th, -hv), prof(k + 1, hu - th, hh - th, -hv), prof(k + 1, hu - th, hh - th, hv), prof(k, hu - th, hh - th, hv))
                    for (v in listOf(-hv, hv)) quad(col, prof(k, hu, hh, v), prof(k + 1, hu, hh, v), prof(k + 1, hu - th, hh - th, v), prof(k, hu - th, hh - th, v))
                }
                for (v in listOf(-hv, hv)) { quad(col, pt(-hu, v, 0f), pt(-hu + th, v, 0f), prof(0, hu - th, hh - th, v), prof(0, hu, hh, v)); quad(col, pt(hu - th, v, 0f), pt(hu, v, 0f), prof(m, hu, hh, v), prof(m, hu - th, hh - th, v)) }
            }
            else -> {}
        }
    }

    private fun addDeco(f: MutableList<Face>, dc: Deco) {
        if (dc.type.cat == DecoCat.FORME) { formeFaces(f, dc); return }
        val rad = Math.toRadians(dc.rot.toDouble())
        val cr = cos(rad).toFloat(); val sr = sin(rad).toFloat()
        val main = if (dc.tint != -1) dc.tint else decoMain(dc.type)
        fun wx(u: Float, v: Float) = dc.x + u * cr - v * sr
        fun wy(u: Float, v: Float) = dc.y + u * sr + v * cr
        for (pt in (if (dc.type == DecoType.CUSTOM) customParts(dc.shape) else parts(dc.type))) {
            val col = if (pt.col == 0) main else pt.col
            val z0 = pt.z0 * dc.h + dc.z; val z1 = pt.z1 * dc.h + dc.z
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

    private fun extrude(f: MutableList<Face>, pts: List<Pair<Float, Float>>, z0: Float, z1: Float, mat: Mat, tint: Int, bias: Float, sides: Boolean = true) {
        val tris = triangulate(pts)
        for (t in tris) {
            val a = pts[t[0]]; val b = pts[t[1]]; val c = pts[t[2]]
            // le dessus est découpé en triangles : on n'en trace pas le contour (la diagonale se verrait comme un trait) ;
            // le bord du dessus est déjà tracé par les faces de côté
            f += Face(listOf(W(a.first, a.second, z1), W(b.first, b.second, z1), W(c.first, c.second, z1)), bias = bias, mat = mat,
                uv = floatArrayOf(a.first, a.second, b.first, b.second, c.first, c.second), tint = tint, noEdge = tris.size > 1)
        }
        if (!sides) return
        var acc = 0f
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            val len = hypot(b.first - a.first, b.second - a.second)
            f += Face(listOf(W(a.first, a.second, z0), W(b.first, b.second, z0), W(b.first, b.second, z1), W(a.first, a.second, z1)), bias = bias, mat = mat,
                uv = floatArrayOf(acc, z0, acc + len, z0, acc + len, z1, acc, z1), tint = tint)
            acc += len
        }
    }

    private fun addSlab(f: MutableList<Face>, p: Project, sl: Slab) {
        extrude(f, sl.pts, sl.z, sl.z + sl.t, sl.mat, sl.tint, if (sl.z <= 0.3f && sl.sub != SlabSub.PLAFOND) (if (sl.t < 0.1f) 790f else 800f) else 0f)
        if (sl.rail > 0f) for ((a, b) in p.railEdges(sl)) {
            railFaces(f, a.first, a.second, b.first, b.second, sl.z + sl.t, sl.rail, 0.05f, if (sl.railStyle == RailStyle.PLEIN) sl.mat else Mat.ACIER, if (sl.railStyle == RailStyle.PLEIN) sl.tint else -1, sl.railStyle)
        }
    }

    /** Boîte posée sur le plan, orientée selon (ux, uy) : hu = demi-longueur, hv = demi-largeur. Faces unies (pour les pièces fines). */
    private fun obox(f: MutableList<Face>, cx: Float, cy: Float, ux: Float, uy: Float, hu: Float, hv: Float, z0: Float, z1: Float, col: Int) {
        val vx = -uy; val vy = ux
        val su = floatArrayOf(-1f, 1f, 1f, -1f); val sv = floatArrayOf(-1f, -1f, 1f, 1f)
        val xs = FloatArray(4) { cx + ux * hu * su[it] + vx * hv * sv[it] }
        val ys = FloatArray(4) { cy + uy * hu * su[it] + vy * hv * sv[it] }
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            f += Face(listOf(W(xs[i], ys[i], z0), W(xs[j], ys[j], z0), W(xs[j], ys[j], z1), W(xs[i], ys[i], z1)), color = col)
        }
        f += Face((0 until 4).map { W(xs[it], ys[it], z1) }, color = col)
    }

    private fun railColor(mat: Mat, tint: Int): Int = if (tint != -1) tint else when (mat) {
        Mat.ACIER -> 0xFF39424B.toInt(); Mat.ALU -> 0xFF9AA4AB.toInt(); Mat.BOIS -> 0xFF8D5A2B.toInt(); else -> mat.base
    }

    /**
     * Garde-corps entre deux points : poteaux tous les 1,2 m au plus, main courante, et garnissage (barreaux tous les 11 cm,
     * verre entre les poteaux, câbles tendus, ou muret plein). z = pied, h = hauteur, w = grosseur des poteaux (ou épaisseur du muret).
     */
    private fun railFaces(f: MutableList<Face>, ax: Float, ay: Float, bx: Float, by: Float, z: Float, h: Float, w: Float, mat: Mat, tint: Int, style: RailStyle) {
        val l = hypot(bx - ax, by - ay); if (l < 0.02f) return
        val ux = (bx - ax) / l; val uy = (by - ay) / l
        val col = railColor(mat, tint)
        val mx = (ax + bx) / 2; val my = (ay + by) / 2
        if (style == RailStyle.PLEIN) {
            val hw = max(w, 0.10f) / 2
            val nx = -uy * hw; val ny = ux * hw
            val pts = listOf((ax + nx) to (ay + ny), (bx + nx) to (by + ny), (bx - nx) to (by - ny), (ax - nx) to (ay - ny))
            extrude(f, pts, z, z + h - 0.05f, mat, tint, 0f)
            obox(f, mx, my, ux, uy, l / 2 + 0.01f, hw + 0.02f, z + h - 0.05f, z + h, 0xFF9E9E9A.toInt())
            return
        }
        val sp = max(w, 0.04f) / 2
        val n = ceil(l / 1.2f).toInt().coerceAtLeast(1)
        val pos = FloatArray(n + 1) { l * it / n }
        for (t in pos) obox(f, ax + ux * t, ay + uy * t, ux, uy, sp, sp, z, z + h, col)
        obox(f, mx, my, ux, uy, l / 2 + sp, sp * 1.1f, z + h - 0.045f, z + h, col)
        obox(f, mx, my, ux, uy, l / 2, sp * 0.6f, z + 0.04f, z + 0.08f, col)
        val zb = z + 0.08f; val zt = z + h - 0.045f
        when (style) {
            RailStyle.BARREAUX -> {
                val cnt = ceil(l / 0.11f).toInt().coerceAtLeast(2)
                for (i in 0 until cnt) {
                    val t = l * (i + 0.5f) / cnt
                    obox(f, ax + ux * t, ay + uy * t, ux, uy, 0.0125f, 0.0125f, zb, zt, col)
                }
            }
            RailStyle.VERRE -> {
                val glass = 0x66BFE3F0
                for (k in 0 until n) {
                    val t0 = pos[k] + sp; val t1 = pos[k + 1] - sp
                    if (t1 - t0 < 0.05f) continue
                    f += Face(listOf(W(ax + ux * t0, ay + uy * t0, zb), W(ax + ux * t1, ay + uy * t1, zb), W(ax + ux * t1, ay + uy * t1, zt), W(ax + ux * t0, ay + uy * t0, zt)), color = glass, solid = true, noEdge = true)
                }
            }
            RailStyle.CABLES -> {
                for (k in 1..4) {
                    val zc = zb + (zt - zb) * k / 5f
                    obox(f, mx, my, ux, uy, l / 2, 0.006f, zc - 0.006f, zc + 0.006f, col)
                }
            }
            RailStyle.PLEIN -> {}
        }
    }

    private fun ptInPoly(pts: List<Pair<Float, Float>>, x: Float, y: Float): Boolean {
        var ins = false; var j = pts.size - 1
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[j]
            if ((a.second > y) != (b.second > y) && x < (b.first - a.first) * (y - a.second) / (b.second - a.second) + a.first) ins = !ins
            j = i
        }
        return ins
    }

    private fun addBarre3d(f: MutableList<Face>, p: Project, b: Barre) {
        val l = b.len; if (l < 0.01f) return
        val ux = (b.bx - b.ax) / l; val uy = (b.by - b.ay) / l
        if (b.kind == BarKind.POUTRE) {
            val hw = b.w / 2; val nx = -uy * hw; val ny = ux * hw
            // sous un plafond, la poutre est cachée tant que le plafond est affiché (on la découpe par tronçons de 25 cm)
            val full = b.z + b.h
            val n = ceil(l / 0.25f).toInt().coerceAtLeast(1)
            fun capAt(t: Float): Float {
                var top = full
                if (!ceilings) return top
                val x = b.ax + (b.bx - b.ax) * t; val y = b.ay + (b.by - b.ay) * t
                for (sl in p.slabs) {
                    if (sl.sub != SlabSub.PLAFOND || sl.lv != b.lv || sl.pts.size < 3 || !ptInPoly(sl.pts, x, y)) continue
                    if (sl.z > b.z + 0.02f && sl.z < top) top = sl.z
                }
                return top
            }
            var t0 = 0f; var cur = capAt(0.5f / n)
            for (i in 1..n) {
                val nxt = if (i < n) capAt((i + 0.5f) / n) else Float.NaN
                if (i == n || abs(nxt - cur) > 1e-4f) {
                    val t1 = i.toFloat() / n
                    val xa = b.ax + (b.bx - b.ax) * t0; val ya = b.ay + (b.by - b.ay) * t0
                    val xb = b.ax + (b.bx - b.ax) * t1; val yb = b.ay + (b.by - b.ay) * t1
                    val pts = listOf((xa + nx) to (ya + ny), (xb + nx) to (yb + ny), (xb - nx) to (yb - ny), (xa - nx) to (ya - ny))
                    if (cur >= full - 1e-4f) extrude(f, pts, b.z, cur, b.mat, b.tint, 0f)   // le tronçon sous le plafond n'est pas dessiné (invisible d'en haut)
                    t0 = t1; cur = nxt
                }
            }
        } else {
            railFaces(f, b.ax, b.ay, b.bx, b.by, b.z, b.h, b.w, b.mat, b.tint, b.style)
        }
    }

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

    /** Côté extérieur d'un mur au point s : +1 (côté gauche), -1 (côté droit) ou 0 si on ne peut pas savoir. */
    private fun outerSide(p: Project, wl: Wall, s: Float): Int {
        val l = wl.len.coerceAtLeast(1e-4f)
        val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
        val nx = -dy; val ny = dx
        val mx = wl.ax + dx * s; val my = wl.ay + dy * s
        fun isBuilding(o: Wall) = o.cat == WallCat.PORTEUR || o.cat == WallCat.CLOISON || o.cat == WallCat.FACADE
        fun hits(sg: Int): Int {
            val rx = nx * sg; val ry = ny * sg
            val ox = mx + rx * (wl.t / 2 + 0.05f); val oy = my + ry * (wl.t / 2 + 0.05f)
            var n = 0
            for (o in p.walls) {
                if (o.id == wl.id || o.lv != wl.lv || !isBuilding(o)) continue
                val ex = o.bx - o.ax; val ey = o.by - o.ay
                val den = rx * ey - ry * ex
                if (abs(den) < 1e-5f) continue
                val u = ((o.ax - ox) * ey - (o.ay - oy) * ex) / den
                val t = ((o.ax - ox) * ry - (o.ay - oy) * rx) / den
                if (u > 0f && t >= 0f && t <= 1f) n++
            }
            return n
        }
        val h1 = hits(1); val h2 = hits(-1)
        if (h1 == 0 && h2 > 0) return 1
        if (h2 == 0 && h1 > 0) return -1
        if (h1 == 0) return 0
        // des deux côtés il y a des murs (forme en L, cour) : on s'éloigne du centre de la maison
        var cx = 0f; var cy = 0f; var k = 0
        for (o in p.walls) if (o.lv == wl.lv && isBuilding(o)) { cx += (o.ax + o.bx) / 2; cy += (o.ay + o.by) / 2; k++ }
        if (k == 0) return 0
        val d = (mx - cx / k) * nx + (my - cy / k) * ny
        return if (d >= 0f) 1 else -1
    }

    private fun addWall3d(f: MutableList<Face>, p: Project, wl: Wall, hh: Float = wl.h) {
        val modern = p.style == HouseStyle.MODERN
        val chainTint = if (modern) 0xFFC4C8CC.toInt() else -1
        // style moderne : les murs en parpaing sont présentés enduits (peinture blanche), comme sur une maison finie
        val wMat = if (modern && wl.mat == Mat.PARPAING) Mat.ENDUIT else wl.mat
        if (wl.lv == 0 && wl.zb <= 0f) shadow(f, corners(p, wl), hh)
        val w0 = f.size
        val l = wl.len.coerceAtLeast(1e-4f)
        val dx = (wl.bx - wl.ax) / l; val dy = (wl.by - wl.ay) / l
        val nx = -dy; val ny = dx
        val en = p.ends(wl)
        val hw = wl.t / 2
        val h = hh
        val so = wl.ax * dx + wl.ay * dy   // la texture se prolonge d'un mur à l'autre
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
                if (side == 0) { map = listOf(q(s0, o, 0f), q(s1, o, 0f), q(s1, o, h), q(s0, o, h)); uv = floatArrayOf(s0 + so, 0f, s1 + so, 0f, s1 + so, h, s0 + so, h) }
                else { map = listOf(q(s1, o, 0f), q(s0, o, 0f), q(s0, o, h), q(s1, o, h)); uv = floatArrayOf(s1 + so, 0f, s0 + so, 0f, s0 + so, h, s1 + so, h) }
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
                f += Face(outline, mat = wMat, uv = uv, tint = wl.tint, map = map, holes = holes, noEdge = true)
            }
        }
        // dessus et bouts du mur
        f += Face(listOf(q(sF0, hw, h), q(sF1, hw, h), q(sB1, -hw, h), q(sB0, -hw, h)), mat = wMat,
            uv = floatArrayOf(sF0 + so, 0f, sF1 + so, 0f, sB1 + so, wl.t, sB0 + so, wl.t), tint = wl.tint, noEdge = true)
        // un bout n'est fermé que s'il est libre : à un coin, un T ou un croisement, le mur se prolonge dans l'autre (pas de joint visible)
        if (p.endFree(wl, true)) f += Face(listOf(q(sF1, hw, 0f), q(sB1, -hw, 0f), q(sB1, -hw, h), q(sF1, hw, h)), mat = wMat,
            uv = floatArrayOf(0f, 0f, wl.t, 0f, wl.t, h, 0f, h), tint = wl.tint)
        if (p.endFree(wl, false)) f += Face(listOf(q(sB0, -hw, 0f), q(sF0, hw, 0f), q(sF0, hw, h), q(sB0, -hw, h)), mat = wMat,
            uv = floatArrayOf(wl.t, 0f, 0f, 0f, 0f, h, wl.t, h), tint = wl.tint)

        // ---- chaînages (bandes en saillie), découpés comme le mur pour rester bien superposés
        val body = IntArray(f.size - w0) { w0 + it }
        fun chainBand(z0: Float, z1: Float) {
            val th = hw + wl.chainExtra / 2
            // le bandeau est un peu plus large que le mur : sa coupe d'onglet s'agrandit dans la même proportion ;
            // le long d'un mur « hôte » (T, croisement) il passe tout droit
            val kb = th / hw
            val t0 = p.isThrough(wl, false); val t1 = p.isThrough(wl, true)
            val bF0 = if (t0) 0f else en[0] * kb; val bB0 = if (t0) 0f else en[1] * kb
            val bF1 = if (t1) l else l + en[2] * kb; val bB1 = if (t1) l else l + en[3] * kb
            for (side in 0..1) {
                val o = if (side == 0) th else -th
                val sS0 = if (side == 0) bF0 else bB0; val sS1 = if (side == 0) bF1 else bB1
                for (sg in segs) {
                    val s0 = max(sg.s0, sS0); val s1 = min(sg.s1, sS1)
                    if (s1 - s0 < 1e-3f) continue
                    if (side == 0) f += Face(listOf(q(s0, o, z0), q(s1, o, z0), q(s1, o, z1), q(s0, o, z1)), bias = -0.02f, after = body, mat = wl.chainMat, tint = chainTint,
                        uv = floatArrayOf(s0 + so, z0, s1 + so, z0, s1 + so, z1, s0 + so, z1), noEdge = true)
                    else f += Face(listOf(q(s1, o, z0), q(s0, o, z0), q(s0, o, z1), q(s1, o, z1)), bias = -0.02f, after = body, mat = wl.chainMat, tint = chainTint,
                        uv = floatArrayOf(s1 + so, z0, s0 + so, z0, s0 + so, z1, s1 + so, z1), noEdge = true)
                }
            }
            f += Face(listOf(q(bF0, th, z1), q(bF1, th, z1), q(bB1, -th, z1), q(bB0, -th, z1)), bias = -0.02f, after = body, mat = wl.chainMat, tint = chainTint,
                uv = floatArrayOf(bF0 + so, 0f, bF1 + so, 0f, bB1 + so, 2 * th, bB0 + so, 2 * th), noEdge = true)
            if (p.endFree(wl, true)) f += Face(listOf(q(bF1, th, z0), q(bB1, -th, z0), q(bB1, -th, z1), q(bF1, th, z1)), bias = -0.02f, after = body, mat = wl.chainMat, tint = chainTint,
                uv = floatArrayOf(0f, z0, 2 * th, z0, 2 * th, z1, 0f, z1))
            if (p.endFree(wl, false)) f += Face(listOf(q(bB0, -th, z0), q(bF0, th, z0), q(bF0, th, z1), q(bB0, -th, z1)), bias = -0.02f, after = body, mat = wl.chainMat, tint = chainTint,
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
            // style moderne : menuiseries anthracite, portes en bois sombre
            var fMat = o.mat; var fTint = o.tint
            if (modern && !isDoor && (o.mat == Mat.PVC || (o.mat == Mat.ALU && o.tint == -1))) { fMat = Mat.ALU; fTint = 0xFF3A3F45.toInt() }
            else if (modern && isDoor && o.mat == Mat.BOIS && o.tint == -1) { fMat = Mat.BOIS; fTint = 0xFF8F7F70.toInt() }

            // tableau : l'épaisseur du mur à l'intérieur de l'ouverture (appui en béton pour les fenêtres)
            val closed = !floor
            val nSeg = if (closed) wire0.size else wire0.size - 1
            var acc = 0f
            for (i in 0 until nSeg) {
                val p0 = wire0[i]; val p1 = wire0[(i + 1) % wire0.size]
                val len = hypot(p1.first - p0.first, p1.second - p0.second)
                val sillSeg = closed && i == wire0.size - 1 && o.shape != OShape.ROUND
                val quadV = listOf(q(p0.first, hw, p0.second), q(p1.first, hw, p1.second), q(p1.first, -hw, p1.second), q(p0.first, -hw, p0.second))
                cf(quadV, if (sillSeg) Mat.BETON else wMat, 0, if (sillSeg) -1 else wl.tint, solid = o.shape != OShape.RECT,
                    uv = floatArrayOf(acc, 0f, acc + len, 0f, acc + len, wl.t, acc, wl.t))
                acc += len
            }

            // cadre (dormant)
            val fw = if (isDoor || modern) 0.07f else 0.055f
            val fd = (if (isDoor) wl.t - 0.02f else min(0.10f, wl.t - 0.03f)).coerceIn(0.04f, 0.18f)
            val bf = if (isDoor && floor) 0f else fw
            val innerW = opWire(sp, fw, bf)
            val nr = if (bf > 0f) wire0.size else wire0.size - 1
            for (i in 0 until nr) {
                val i2 = (i + 1) % wire0.size
                val a0 = wire0[i]; val a1 = wire0[i2]; val b0 = innerW[i]; val b1 = innerW[i2]
                for (sd in listOf(1f, -1f)) {
                    val oo = sd * fd / 2
                    cf(listOf(q(a0.first, oo, a0.second), q(a1.first, oo, a1.second), q(b1.first, oo, b1.second), q(b0.first, oo, b0.second)), fMat, 0, fTint)
                }
                cf(listOf(q(b0.first, fd / 2, b0.second), q(b1.first, fd / 2, b1.second), q(b1.first, -fd / 2, b1.second), q(b0.first, -fd / 2, b0.second)), fMat, 0, fTint)
            }

            val sAi = sp.a + fw; val sEi = sp.e - fw
            val zb = sp.sill + bf; val zt = sp.top - fw
            val iw = sEi - sAi; val ih = zt - zb
            val mid = (sp.a + sp.e) / 2
            val kd = if (o.shape == OShape.RECT) o.kind else OKind.BATTANT
            val glassCol = if (modern) 0xB82A3745.toInt() else 0x887FB8E6.toInt()
            /** Vantail de porte : deux faces pleines entre s0 et s1 (même habillage que la porte simple). */
            fun leafFaces(s0: Float, s1: Float) {
                val lw = s1 - s0
                for (sd in listOf(1f, -1f)) {
                    val oo = sd * 0.02f
                    val mp = if (sd > 0) listOf(q(s0, oo, zb), q(s1, oo, zb), q(s1, oo, zt), q(s0, oo, zt))
                             else listOf(q(s1, oo, zb), q(s0, oo, zb), q(s0, oo, zt), q(s1, oo, zt))
                    val uvv = if (modern) {
                        if (sd > 0) floatArrayOf(s0, zb, s1, zb, s1, zt, s0, zt) else floatArrayOf(s1, zb, s0, zb, s0, zt, s1, zt)
                    } else if (sd > 0) floatArrayOf(0f, 0f, 0f, lw, ih, lw, ih, 0f) else floatArrayOf(0f, lw, 0f, 0f, ih, 0f, ih, lw)
                    cf(listOf(q(s0, oo, zb), q(s0, oo, zt), q(s1, oo, zt), q(s1, oo, zb)), fMat, 0, fTint, solid = false, uv = uvv, map = mp)
                }
            }
            /** Panneau vitré coulissant : vitrage et petit cadre, à la profondeur oc. */
            fun slidePane(s0: Float, s1: Float, oc: Float, glass: Boolean) {
                val fr = 0.04f; val th = 0.016f
                if (glass) {
                    cf(listOf(q(s0 + fr, oc, zb + fr), q(s1 - fr, oc, zb + fr), q(s1 - fr, oc, zt - fr), q(s0 + fr, oc, zt - fr)), null, glassCol, -1)
                    box(s0, s0 + fr, zb, zt, oc - th, oc + th, fMat, fTint); box(s1 - fr, s1, zb, zt, oc - th, oc + th, fMat, fTint)
                    box(s0 + fr, s1 - fr, zt - fr, zt, oc - th, oc + th, fMat, fTint); box(s0 + fr, s1 - fr, zb, zb + fr + 0.03f, oc - th, oc + th, fMat, fTint)
                } else {
                    box(s0, s1, zb, zt, oc - 0.018f, oc + 0.018f, fMat, fTint)
                }
            }
            if (isDoor && kd == OKind.DOUBLE) {
                // deux vantaux : chacun pivote sur son montant, ils se rejoignent au milieu (feuillure centrale)
                val gap = 0.004f
                val hingeLowOf = listOf(true, false)
                for (h in 0..1) {
                    val s0 = if (h == 0) sAi else mid + gap; val s1 = if (h == 0) mid - gap else sEi
                    val lw = s1 - s0
                    leafFaces(s0, s1)
                    if (!modern && (o.mat == Mat.BOIS || o.mat == Mat.PVC) && lw > 0.3f && ih > 1.2f) {
                        val m = 0.11f
                        for ((z0, z1) in listOf((zb + 0.10f) to (zb + ih * 0.52f), (zb + ih * 0.58f) to (zt - 0.10f))) {
                            box(s0 + m, s1 - m, z0, z1, 0.02f, 0.031f, o.mat, 0xFFDADADA.toInt())
                            box(s0 + m, s1 - m, z0, z1, -0.031f, -0.02f, o.mat, 0xFFDADADA.toInt())
                        }
                    }
                    val hingeLow = hingeLowOf[h]
                    val hs = if (hingeLow) s1 - 0.07f else s0 + 0.07f
                    val hz = min(zb + 1.0f, zt - 0.2f)
                    if (modern) {
                        val bz0 = zb + 0.45f; val bz1 = min(zb + 1.5f, zt - 0.15f)
                        for (sd in listOf(1f, -1f)) {
                            val ba = if (sd > 0) 0.045f else -0.065f; val bb = if (sd > 0) 0.065f else -0.045f
                            box(hs - 0.014f, hs + 0.014f, bz0, bz1, ba, bb, Mat.ACIER, 0xFFD0D4D8.toInt())
                        }
                    } else for (sd in listOf(1f, -1f)) {
                        val a0 = if (sd > 0) 0.02f else -0.037f
                        box(hs - 0.025f, hs + 0.025f, hz - 0.08f, hz + 0.08f, a0, a0 + 0.017f, Mat.ACIER, -1)
                        val l0 = if (sd > 0) 0.037f else -0.057f
                        val sa = if (hingeLow) hs - 0.11f else hs; val sb = if (hingeLow) hs else hs + 0.11f
                        box(sa, sb, hz - 0.01f, hz + 0.01f, l0, l0 + 0.02f, Mat.ACIER, -1)
                    }
                    val sh = if (hingeLow) sAi - 0.004f else sEi - 0.012f
                    for (zz in listOf(zb + 0.2f, (zb + zt) / 2, zt - 0.2f)) box(sh, sh + 0.016f, zz - 0.05f, zz + 0.05f, -0.03f, 0.03f, Mat.ACIER, 0xFF9E9E9E.toInt())
                }
                box(mid - 0.012f, mid + 0.012f, zb, zt, -0.03f, 0.03f, fMat, fTint)
                if (floor) box(sp.a, sp.e, 0f, 0.02f, -hw, hw, Mat.BETON, -1)
            } else if (isDoor && kd == OKind.COULISSANT) {
                // deux panneaux sur deux rails : celui de devant glisse devant celui de derrière
                val half = (iw + 0.06f) / 2
                val glass = o.mat == Mat.ALU
                slidePane(sAi, sAi + half, 0.03f, glass)
                slidePane(sEi - half, sEi, -0.03f, glass)
                box(sAi, sEi, zb, zb + 0.015f, -0.055f, 0.055f, Mat.ACIER, 0xFF9E9E9E.toInt())
                box(sAi, sEi, zt - 0.035f, zt, -0.06f, 0.06f, Mat.ACIER, 0xFF9E9E9E.toInt())
                val hz0 = zb + 0.85f; val hz1 = min(zb + 1.35f, zt - 0.2f)
                box(sAi + half - 0.07f, sAi + half - 0.045f, hz0, hz1, 0.048f, 0.07f, Mat.ACIER, 0xFFD0D4D8.toInt())
                box(sEi - half + 0.045f, sEi - half + 0.07f, hz0, hz1, -0.07f, -0.048f, Mat.ACIER, 0xFFD0D4D8.toInt())
                if (floor) box(sp.a, sp.e, 0f, 0.02f, -hw, hw, Mat.BETON, -1)
            } else if (isDoor) {
                // vantail plein : deux faces (bois en fil vertical), panneaux en relief, poignée, charnières, seuil
                for (sd in listOf(1f, -1f)) {
                    val oo = sd * 0.02f
                    val mp = if (sd > 0) listOf(q(sAi, oo, zb), q(sEi, oo, zb), q(sEi, oo, zt), q(sAi, oo, zt))
                             else listOf(q(sEi, oo, zb), q(sAi, oo, zb), q(sAi, oo, zt), q(sEi, oo, zt))
                    val uvv = if (modern) {
                        if (sd > 0) floatArrayOf(sAi, zb, sEi, zb, sEi, zt, sAi, zt) else floatArrayOf(sEi, zb, sAi, zb, sAi, zt, sEi, zt)
                    } else if (sd > 0) floatArrayOf(0f, 0f, 0f, iw, ih, iw, ih, 0f) else floatArrayOf(0f, iw, 0f, 0f, ih, 0f, ih, iw)
                    cf(innerW.map { q(it.first, oo, it.second) }, fMat, 0, fTint, solid = false, uv = uvv, map = mp)
                }
                if (!modern && o.shape == OShape.RECT && (o.mat == Mat.BOIS || o.mat == Mat.PVC) && iw > 0.5f && ih > 1.2f) {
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
                if (modern && iw > 0.5f) {
                    // longue poignée verticale en acier, fixée par deux pattes
                    val bz0 = zb + 0.45f; val bz1 = min(zb + 1.5f, zt - 0.15f)
                    for (sd in listOf(1f, -1f)) {
                        val oa = if (sd > 0) 0.02f else -0.045f
                        val ob = if (sd > 0) 0.045f else -0.02f
                        val ba = if (sd > 0) 0.045f else -0.065f
                        val bb = if (sd > 0) 0.065f else -0.045f
                        box(hs - 0.012f, hs + 0.012f, bz0, bz0 + 0.03f, oa, ob, Mat.ACIER, -1)
                        box(hs - 0.012f, hs + 0.012f, bz1 - 0.03f, bz1, oa, ob, Mat.ACIER, -1)
                        box(hs - 0.014f, hs + 0.014f, bz0, bz1, ba, bb, Mat.ACIER, 0xFFD0D4D8.toInt())
                    }
                } else for (sd in listOf(1f, -1f)) {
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
                if (kd != OKind.COULISSANT) cf(innerW.map { q(it.first, 0f, it.second) }, null, glassCol, -1)
                val bo = fd * 0.35f
                when (o.shape) {
                    OShape.RECT -> {
                        if (kd == OKind.COULISSANT) {
                            // deux châssis vitrés qui se croisent sur deux rails
                            val half = (iw + 0.06f) / 2
                            slidePane(sAi, sAi + half, 0.026f, true)
                            slidePane(sEi - half, sEi, -0.026f, true)
                            val hz = zb + ih * 0.5f
                            box(sAi + half - 0.065f, sAi + half - 0.045f, hz - 0.08f, hz + 0.08f, 0.04f, 0.058f, Mat.ACIER, 0xFFD0D4D8.toInt())
                            box(sEi - half + 0.045f, sEi - half + 0.065f, hz - 0.08f, hz + 0.08f, -0.058f, -0.04f, Mat.ACIER, 0xFFD0D4D8.toInt())
                        } else {
                            val nS = when (kd) { OKind.FIXE -> 1; OKind.DOUBLE -> 2; else -> when { iw < 0.7f -> 1; iw < 1.9f -> 2; iw < 3.0f -> 3; else -> 4 } }
                            for (k in 1 until nS) {
                                val s = sAi + iw * k / nS
                                val th = if (kd == OKind.DOUBLE) 0.035f else 0.025f
                                box(s - th, s + th, zb, zt, -bo, bo, fMat, fTint)
                            }
                            if (kd == OKind.DOUBLE) {
                                // poignée centrale, de chaque côté
                                val hz = zb + ih * 0.5f
                                box(mid - 0.012f, mid + 0.012f, hz - 0.07f, hz + 0.07f, bo, bo + 0.022f, Mat.ACIER, 0xFFD0D4D8.toInt())
                                box(mid - 0.012f, mid + 0.012f, hz - 0.07f, hz + 0.07f, -bo - 0.022f, -bo, Mat.ACIER, 0xFFD0D4D8.toInt())
                            }
                            if (ih > 1.55f && kd != OKind.FIXE) { val z = zb + ih * 0.7f; box(sAi, sEi, z - 0.025f, z + 0.025f, -bo, bo, fMat, fTint) }
                            val p0 = sAi + 0.12f * iw; val p1 = sAi + 0.28f * iw; val shift = 0.32f * iw
                            cf(listOf(q(p0, 0.004f, zb), q(p1, 0.004f, zb), q(p1 + shift, 0.004f, zt), q(p0 + shift, 0.004f, zt)), null, if (modern) 0x40FFFFFF else 0x2EFFFFFF, -1)
                        }
                    }
                    OShape.ARCH -> if (iw > 0.6f) box(mid - 0.02f, mid + 0.02f, zb, zt - 0.01f, -bo, bo, fMat, fTint)
                    OShape.ROUND -> {
                        val rr = (sp.top - sp.sill) / 2 - fw; val cz = sp.sill + (sp.top - sp.sill) / 2
                        if (rr > 0.05f) {
                            box(mid - 0.02f, mid + 0.02f, cz - rr, cz + rr, -bo, bo, fMat, fTint)
                            box(mid - rr, mid + rr, cz - 0.02f, cz + 0.02f, -bo, bo, fMat, fTint)
                        }
                    }
                }
            }

            // style moderne : encadrement gris en saillie autour des fenêtres, côté extérieur seulement
            if (modern && !isDoor && o.shape == OShape.RECT) {
                val so = outerSide(p, wl, mid)
                if (so != 0) {
                    val bw = 0.11f; val pr = 0.06f
                    val oi = so * hw; val oe = so * (hw + pr)
                    val od = floatArrayOf(so * nx, -so * ny, 0f)
                    val sa = sp.a - bw; val se = sp.e + bw
                    val hasBottom = sp.sill > 0.05f
                    val z0 = if (hasBottom) sp.sill - bw else sp.sill; val z1 = sp.top + bw
                    val col = 0xFF9A9EA3.toInt()
                    fun sf(vararg v: FloatArray) { f += Face(v.toList(), color = col, after = near, solid = true, outDir = od) }
                    // face avant (4 bandes)
                    sf(q(sa, oe, sp.top), q(se, oe, sp.top), q(se, oe, z1), q(sa, oe, z1))
                    if (hasBottom) sf(q(sa, oe, z0), q(se, oe, z0), q(se, oe, sp.sill), q(sa, oe, sp.sill))
                    sf(q(sa, oe, sp.sill), q(sp.a, oe, sp.sill), q(sp.a, oe, sp.top), q(sa, oe, sp.top))
                    sf(q(sp.e, oe, sp.sill), q(se, oe, sp.sill), q(se, oe, sp.top), q(sp.e, oe, sp.top))
                    // épaisseur extérieure
                    sf(q(sa, oi, z1), q(se, oi, z1), q(se, oe, z1), q(sa, oe, z1))
                    if (hasBottom) sf(q(sa, oi, z0), q(se, oi, z0), q(se, oe, z0), q(sa, oe, z0))
                    sf(q(sa, oi, z0), q(sa, oe, z0), q(sa, oe, z1), q(sa, oi, z1))
                    sf(q(se, oi, z0), q(se, oe, z0), q(se, oe, z1), q(se, oi, z1))
                    // retours vers l'ouverture
                    sf(q(sp.a, oi, sp.sill), q(sp.a, oe, sp.sill), q(sp.a, oe, sp.top), q(sp.a, oi, sp.top))
                    sf(q(sp.e, oi, sp.sill), q(sp.e, oe, sp.sill), q(sp.e, oe, sp.top), q(sp.e, oi, sp.top))
                    sf(q(sp.a, oi, sp.top), q(sp.e, oi, sp.top), q(sp.e, oe, sp.top), q(sp.a, oe, sp.top))
                    if (hasBottom) sf(q(sp.a, oi, sp.sill), q(sp.e, oi, sp.sill), q(sp.e, oe, sp.sill), q(sp.a, oe, sp.sill))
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

    /** Décale en hauteur toutes les faces ajoutées depuis l'indice from (niveau du bâtiment). */
    private fun shiftZ(f: MutableList<Face>, from: Int, dz: Float) {
        if (abs(dz) < 1e-6f) return
        val seen = java.util.IdentityHashMap<FloatArray, Boolean>()
        fun sh(a: FloatArray?) { if (a != null && seen.put(a, true) == null) a[2] += dz }
        for (i in from until f.size) {
            val fc = f[i]
            for (v in fc.v) sh(v)
            fc.map?.forEach { sh(it) }
            for (hl in fc.holes) for (v in hl) sh(v)
            fc.clipA?.forEach { sh(it) }
            fc.clipB?.forEach { sh(it) }
        }
    }

    /** Emprise (minX, minY, maxX, maxY) des murs d'un niveau. */
    private fun levelBounds(p: Project, lv: Int): FloatArray {
        val ws = p.walls.filter { it.lv == lv }
        if (ws.isEmpty()) return p.bounds()
        return floatArrayOf(ws.minOf { min(it.ax, it.bx) }, ws.minOf { min(it.ay, it.by) }, ws.maxOf { max(it.ax, it.bx) }, ws.maxOf { max(it.ay, it.by) })
    }

    /** Niveau le plus haut visible qui contient des murs. */
    private fun topLevel(p: Project): Int = p.walls.filter { it.lv <= p.viewTo }.maxOfOrNull { it.lv } ?: 0

    /** Ajoute dz au tri de profondeur de toutes les faces ajoutées depuis from (dessinées plus tôt si dz > 0). */
    private fun addBias(f: MutableList<Face>, from: Int, dz: Float) {
        for (i in from until f.size) {
            val c = f[i]
            f[i] = Face(c.v, c.color, c.bias + dz, c.mat, c.uv, c.tint, c.map, c.holes, c.clipA, c.clipB, c.after, c.solid, c.noEdge, c.outDir, c.late)
        }
    }

    /** Plafond en enduit (vue intérieure) : un dessus plat posé juste sous la dalle, qui couvre aussi le dessous des murs de l'étage. */
    private fun plafond(f: MutableList<Face>, pts: List<Pair<Float, Float>>, z: Float) {
        val tris = triangulate(pts)
        for (t in tris) {
            val a = pts[t[0]]; val b = pts[t[1]]; val c = pts[t[2]]
            // décalage de -100 : avec les +2500 donnés en vue intérieure, le plafond se dessine après le dessus des dalles et le dessous des murs (même plan)
            f += Face(listOf(W(a.first, a.second, z), W(b.first, b.second, z), W(c.first, c.second, z)), bias = -100f, mat = Mat.ENDUIT,
                uv = floatArrayOf(a.first, a.second, b.first, b.second, c.first, c.second), noEdge = true)
        }
    }

    private const val EARTH = 0xFF8D6E4F.toInt()

    /** Faces latérales seules d'un contour (sans dessus) : sert aux soubassements sous les murs. */
    private fun sidesOnly(f: MutableList<Face>, pts: List<Pair<Float, Float>>, z0: Float, z1: Float, mat: Mat, tint: Int, bias: Float) {
        var acc = 0f
        for (i in pts.indices) {
            val a = pts[i]; val b = pts[(i + 1) % pts.size]
            val len = hypot(b.first - a.first, b.second - a.second)
            f += Face(listOf(W(a.first, a.second, z0), W(b.first, b.second, z0), W(b.first, b.second, z1), W(a.first, a.second, z1)), bias = bias, mat = mat,
                uv = floatArrayOf(acc, z0, acc + len, z0, acc + len, z1, acc, z1), tint = tint)
            acc += len
        }
    }

    /** Terrain en relief : un maillage de triangles d'herbe, la plateforme plane sous le bâtiment, et des bords en terre (comme une maquette). */
    private fun terrainFaces(f: MutableList<Face>, t: Terrain, eb: FloatArray, fin: FloatArray, plat: FloatArray?, gTop: Float, baseZ: Float, holes: List<List<FloatArray>>) {
        val (lo, hi) = t.minMax(fin)
        val span = max(hi - lo, 0.3f)
        val sc = Mat.GAZON.tileM / 2.4f
        fun tint(z: Float): Int {
            val k = ((z - lo) / span).coerceIn(0f, 1f)
            return Color.rgb((206 + 40 * k).toInt(), (222 + 18 * k).toInt(), (180 + 24 * k).toInt())
        }
        fun tri(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float, bias: Float) {
            f += Face(listOf(W(x1, y1, z1), W(x2, y2, z2), W(x3, y3, z3)), color = 0xFF9BB784.toInt(), bias = bias, mat = Mat.GAZON,
                uv = floatArrayOf(x1 * sc, y1 * sc, x2 * sc, y2 * sc, x3 * sc, y3 * sc), tint = tint((z1 + z2 + z3) / 3f), noEdge = true)
        }
        val nx = t.nx; val ny = t.ny
        for (j in 0 until ny - 1) for (i in 0 until nx - 1) {
            val xa = t.px(i); val xb = t.px(i + 1); val ya = t.py(j); val yb = t.py(j + 1)
            val cxm = (xa + xb) / 2; val cym = (ya + yb) / 2
            if (plat != null && cxm > plat[0] && cxm < plat[2] && cym > plat[1] && cym < plat[3]) continue      // la plateforme est dessinée d'un seul tenant
            // une maille qui touche le bâtiment est dessinée avant lui (sol) ; les autres se trient avec le reste (une butte cache le bas des murs)
            val under = xb > eb[0] - 0.05f && xa < eb[2] + 0.05f && yb > eb[1] - 0.05f && ya < eb[3] + 0.05f
            val bias = if (under) 990f else 0f
            val a = fin[j * nx + i]; val bb = fin[j * nx + i + 1]; val c = fin[(j + 1) * nx + i]; val d = fin[(j + 1) * nx + i + 1]
            tri(xa, ya, a, xb, ya, bb, xa, yb, c, bias)
            tri(xb, ya, bb, xb, yb, d, xa, yb, c, bias)
        }
        if (plat != null) {
            val pts = listOf(W(plat[0], plat[1], gTop), W(plat[2], plat[1], gTop), W(plat[2], plat[3], gTop), W(plat[0], plat[3], gTop))
            f += Face(pts, color = 0xFF9BB784.toInt(), bias = 990f, mat = Mat.GAZON,
                uv = floatArrayOf(plat[0] * sc, plat[1] * sc, plat[2] * sc, plat[1] * sc, plat[2] * sc, plat[3] * sc, plat[0] * sc, plat[3] * sc),
                tint = tint(gTop), holes = holes, noEdge = true)
        }
        // bords de la maquette : de la terre jusqu'au fond, visibles seulement de l'extérieur
        fun skirt(xa: Float, ya: Float, za: Float, xb: Float, yb: Float, zb: Float, od: FloatArray) {
            f += Face(listOf(W(xa, ya, za), W(xb, yb, zb), W(xb, yb, baseZ), W(xa, ya, baseZ)), color = EARTH, outDir = od, noEdge = true)
        }
        for (i in 0 until nx - 1) {
            skirt(t.px(i), t.y0, fin[i], t.px(i + 1), t.y0, fin[i + 1], floatArrayOf(0f, 1f, 0f))
            skirt(t.px(i), t.y1, fin[(ny - 1) * nx + i], t.px(i + 1), t.y1, fin[(ny - 1) * nx + i + 1], floatArrayOf(0f, -1f, 0f))
        }
        for (j in 0 until ny - 1) {
            skirt(t.x0, t.py(j), fin[j * nx], t.x0, t.py(j + 1), fin[(j + 1) * nx], floatArrayOf(-1f, 0f, 0f))
            skirt(t.x1, t.py(j), fin[j * nx + nx - 1], t.x1, t.py(j + 1), fin[(j + 1) * nx + nx - 1], floatArrayOf(1f, 0f, 0f))
        }
    }

    /** Fouille des semelles : le fond et les quatre parois en terre (une paroi ne se voit que de l'intérieur de la fouille). */
    private fun fouilleFaces(f: MutableList<Face>, fe: FloatArray, zTop: Float, zBot: Float) {
        val x0 = fe[0]; val y0 = fe[1]; val x1 = fe[2]; val y1 = fe[3]
        f += Face(listOf(W(x0, y0, zBot), W(x1, y0, zBot), W(x1, y1, zBot), W(x0, y1, zBot)), color = 0xFF6F553C.toInt(), bias = 850f, noEdge = true)
        fun wall(ax: Float, ay: Float, bx: Float, by: Float, od: FloatArray) {
            f += Face(listOf(W(ax, ay, zTop), W(bx, by, zTop), W(bx, by, zBot), W(ax, ay, zBot)), color = EARTH, bias = 850f, outDir = od, noEdge = true)
        }
        wall(x0, y0, x0, y1, floatArrayOf(1f, 0f, 0f))
        wall(x1, y0, x1, y1, floatArrayOf(-1f, 0f, 0f))
        wall(x0, y0, x1, y0, floatArrayOf(0f, -1f, 0f))
        wall(x0, y1, x1, y1, floatArrayOf(0f, 1f, 0f))
    }

    /** Vue fouille : seulement la terre ouverte, les semelles, leur soubassement et une assise de 15 cm de murs (on ne voit ni murs, ni toit). */
    private fun fouilleModele(f: ArrayList<Face>, p: Project, modern: Boolean): List<Face> {
        for (sl in p.slabs) if (sl.sub == SlabSub.FONDATION && sl.pts.size >= 3) {
            val i0 = f.size
            addSlab(f, p, sl)
            Fond.soubassement(sl)?.let { extrude(f, it, sl.z + sl.t, 0f, if (modern) Mat.ENDUIT else Mat.PARPAING, -1, 760f) }
            shiftZ(f, i0, sl.lv * p.floorH)
        }
        for (wl in p.walls) {
            if (wl.lv != 0) continue
            val cn = corners(p, wl)
            extrude(f, (0 until cn.size / 2).map { cn[2 * it] to cn[2 * it + 1] }, 0f, 0.15f, if (modern && wl.mat == Mat.PARPAING) Mat.ENDUIT else wl.mat, wl.tint, 0f)
        }
        for (cp in p.nodeCaps(0)) extrude(f, cp.pts, 0f, 0.15f, if (modern && cp.wall.mat == Mat.PARPAING) Mat.ENDUIT else cp.wall.mat, cp.wall.tint, 0f)
        for (col in p.columns) if (col.lv == 0) {
            val hx = col.size / 2; val hy = col.depth / 2
            extrude(f, listOf(col.x - hx to col.y - hy, col.x + hx to col.y - hy, col.x + hx to col.y + hy, col.x - hx to col.y + hy), 0f, 0.15f, col.mat, col.tint, 0f)
        }
        return f
    }

    private fun buildFaces(p: Project, b: FloatArray, indoor: Boolean = false, eyeLv: Int = 0): List<Face> {
        val f = ArrayList<Face>()
        val g = 4f
        val show = p.viewTo; val fh = p.floorH
        // le sous-sol est dessiné d'abord, puis le sol (percé au-dessus du sous-sol) : on voit le sous-sol comme dans une fouille
        val bsmt = p.walls.any { it.lv < 0 && it.lv <= show }
        val modern = p.style == HouseStyle.MODERN
        // terrain en relief : plateforme sous le bâtiment, talus, bords en terre (avec un sous-sol, la plateforme est toujours posée)
        val terr = terrain3d && !indoor && p.terrain.on
        val tt = if (terr && !p.terrain.platform && bsmt) p.terrain.copy(platform = true) else p.terrain
        val eb = if (terr) p.emprise() else null
        val plat = if (terr && tt.platform) tt.plateau(eb) else null
        val fin = if (terr) tt.fini(eb) else null
        val gTop = if (plat != null) tt.platZ else -0.01f              // cote du sol sous le bâtiment
        terrOn = terr
        gz = if (terr) min(tt.minMax(fin!!).first, min(gTop, 0f)) - 0.6f else -0.01f
        gBias = if (terr) 5000f else 1000f
        // vue fouille : un trou rectangulaire dans le sol, autour des semelles
        var fouille = fondations && !indoor && !bsmt && (!terr || plat != null)
        var fe = if (fouille) Fond.emprise(p, 0.4f) else null
        if (fe != null && plat != null) fe = floatArrayOf(max(fe[0], plat[0] + 0.05f), max(fe[1], plat[1] + 0.05f), min(fe[2], plat[2] - 0.05f), min(fe[3], plat[3] - 0.05f))
        if (fe == null || fe[2] - fe[0] < 0.2f || fe[3] - fe[1] < 0.2f) { fouille = false; fe = null }
        fouilleOn = fouille
        val pit = if (bsmt) p.rooms(-1).map { r -> r.map { W(it.first, it.second, gTop) } } else emptyList()
        val holeFond = if (fe != null) listOf(listOf(W(fe[0], fe[1], gTop), W(fe[2], fe[1], gTop), W(fe[2], fe[3], gTop), W(fe[0], fe[3], gTop))) else emptyList()
        f += Face(listOf(W(b[0] - g, b[1] - g, gz), W(b[2] + g, b[1] - g, gz), W(b[2] + g, b[3] + g, gz), W(b[0] - g, b[3] + g, gz)), 0xFFC9D6BE.toInt(), 1000f, holes = if (terr) emptyList() else pit + holeFond)
        if (terr) terrainFaces(f, tt, eb!!, fin!!, plat, gTop, gz, pit + holeFond)
        if (fe != null) {
            val zb = (p.slabs.filter { it.sub == SlabSub.FONDATION }.minOfOrNull { it.z } ?: -0.8f) - 0.05f
            fouilleFaces(f, fe, gTop, zb)
        }
        if (fouille) return fouilleModele(f, p, modern)
        if (terr && plat != null && gTop < -0.01f && !bsmt) {
            // le sol de la plateforme est plus bas que le plancher : un soubassement monte sous chaque mur
            for (wl in p.walls) {
                if (wl.lv != 0) continue
                val cn = corners(p, wl)
                val pts = (0 until cn.size / 2).map { cn[2 * it] to cn[2 * it + 1] }
                sidesOnly(f, pts, gTop, 0f, if (modern && wl.mat == Mat.PARPAING) Mat.ENDUIT else wl.mat, wl.tint, 5f)
            }
            for (cp in p.nodeCaps(0)) sidesOnly(f, cp.pts, gTop, 0f, if (modern && cp.wall.mat == Mat.PARPAING) Mat.ENDUIT else cp.wall.mat, cp.wall.tint, 5f)
        }
        // un mur dont un étage se trouve au-dessus monte jusqu'au plancher de l'étage (le chaînage est alors sous la dalle)
        fun above(k: Int) = p.walls.any { it.lv > k && it.lv <= show }
        for (wl in p.walls) {
            if (wl.lv > show) continue
            val i0 = f.size
            // le mur est construit à partir de son pied (sol, ou dessus d'une dalle surélevée) jusqu'à son haut
            addWall3d(f, p, wl, max((if (above(wl.lv)) max(wl.h, fh) else wl.h) - wl.zb, 0.1f))
            shiftZ(f, i0, wl.lv * fh + wl.zb)
            if (wl.lv < 0) addBias(f, i0, 2000f)
        }
        // centre des nœuds à 3 murs ou plus : dessus plein
        for (lv in p.walls.map { it.lv }.distinct()) {
            if (lv > show) continue
            for (cp in p.nodeCaps(lv)) {
                val i0 = f.size
                val hh = if (above(lv)) max(cp.top, fh) else cp.top
                val m = if (modern && cp.wall.mat == Mat.PARPAING) Mat.ENDUIT else cp.wall.mat
                val top = cp.pts.map { W(it.first, it.second, hh) }
                val n = top.size
                val refN = if (n <= 4) n else 3
                val uvTop = FloatArray(2 * refN) { if (it % 2 == 0) cp.pts[it / 2].first else cp.pts[it / 2].second }
                f += Face(top, mat = m, uv = uvTop, tint = cp.wall.tint, map = if (n <= 4) null else top.take(3), noEdge = true)
                shiftZ(f, i0, lv * fh)
                if (lv < 0) addBias(f, i0, 2000f)
            }
            // plancher : au-dessus du sous-sol et à chaque étage, il ferme chaque pièce par le dessous
            // (vue intérieure : le sol du rez-de-chaussée existe aussi, et tous les planchers sont carrelés)
            val gFloor = lv == 0 && !bsmt
            val floorRooms = if (gFloor) (if (groundFloors) Camera3D.pieces(p, 0) else emptyList()) else if (lv >= 1 || (lv == 0 && bsmt) || (indoor && lv < 0)) p.rooms(lv) else emptyList()
            for (room in floorRooms) {
                // pièce portée par une dalle surélevée : c'est la dalle qui fait le plancher (le dessous reste libre, sur poteaux)
                if (room.isNotEmpty() && p.slabTopAt(room.sumOf { it.first.toDouble() }.toFloat() / room.size, room.sumOf { it.second.toDouble() }.toFloat() / room.size, lv) > 0f) continue
                val i0 = f.size
                // vue intérieure : la tranche de la dalle est cachée dans l'épaisseur des murs, on ne la dessine pas (elle pendrait sous le plafond)
                if (gFloor) extrude(f, room, -0.18f, 0f, Mat.CARRELAGE, -1, 800f, !indoor)
                else if (indoor) extrude(f, room, -0.18f, 0f, Mat.CARRELAGE, -1, 0f, false)
                else extrude(f, room, -0.18f, 0f, Mat.BETON, 0xFFD6D6D2.toInt(), 0f)
                shiftZ(f, i0, lv * fh)
            }
        }
        // vue intérieure : le plafond de l'étage où l'on se trouve est uni (enduit), sans joint sous les murs de l'étage du dessus
        if (indoor && eyeLv + 1 <= show) {
            val lc = eyeLv + 1
            val zc = lc * fh - 0.005f
            for (room in p.rooms(lc)) plafond(f, room, zc)
            for (wl in p.walls) if (wl.lv == lc) {
                val c = corners(p, wl)
                if (c.size >= 8) plafond(f, listOf(c[0] to c[1], c[2] to c[3], c[4] to c[5], c[6] to c[7]), zc)
            }
        }
        for (col in p.columns) {
            if (col.lv > show) continue
            val i0 = f.size
            val hx = col.size / 2; val hy = col.depth / 2
            val c = floatArrayOf(col.x - hx, col.y - hy, col.x + hx, col.y - hy, col.x + hx, col.y + hy, col.x - hx, col.y + hy)
            if (col.lv == 0) shadow(f, c, col.h)
            if (col.round) {
                val pts = (0 until 14).map { k ->
                    val a = 2 * PI * k / 14
                    (col.x + hx * cos(a).toFloat()) to (col.y + hy * sin(a).toFloat())
                }
                extrude(f, pts, 0f, col.h, col.mat, col.tint, 0f)
            } else {
                prism(f, c, floatArrayOf(0f, col.size, col.size, 0f), floatArrayOf(0f, 0f, col.depth, col.depth), 0f, col.h, col.mat, col.tint)
            }
            shiftZ(f, i0, col.lv * fh)
        }
        for (sl in p.slabs) if (sl.pts.size >= 3 && sl.lv <= show && (ceilings || sl.sub != SlabSub.PLAFOND) && sl.sub != SlabSub.FONDATION) { val i0 = f.size; addSlab(f, p, sl); shiftZ(f, i0, sl.lv * fh) }
        for (b in p.barres) if (b.lv <= show) { val i0 = f.size; addBarre3d(f, p, b); shiftZ(f, i0, b.lv * fh) }
        for (st in p.stairs) if (st.lv <= show) { val i0 = f.size; addStair3d(f, st); shiftZ(f, i0, st.lv * fh) }
        for (dc in p.decos) if (dc.lv <= show && dc.type != DecoType.ROOF_WIN) {
            val i0 = f.size; addDeco(f, dc)
            shiftZ(f, i0, dc.lv * fh + (if (terr && dc.lv == 0) tt.hauteur(fin!!, dc.x, dc.y) else 0f))
        }
        // les toits : chacun sur sa zone (le toit principal couvre tout le bâtiment tant qu'aucune zone n'est choisie)
        val geoms = ArrayList<Pair<Roof, RoofGeom>>()
        val r0 = f.size
        for (rf in p.allRoofs) {
            if (!rf.enabled) continue
            val g = p.roofGeom(rf) ?: continue
            roofFaces(f, p, rf, g.b, g.zt, g.wall)
            geoms.add(rf to g)
        }
        val r1 = f.size
        // fenêtres de toit : posées sur le pan, dessinées après les faces des toits
        if (r1 > r0) {
            val roofIdx = IntArray(r1 - r0) { r0 + it }
            for (dc in p.decos) if (dc.type == DecoType.ROOF_WIN) {
                val hit = geoms.firstOrNull { (rf, g) ->
                    g.lv == dc.lv && dc.x >= g.b[0] - rf.overhang && dc.x <= g.b[2] + rf.overhang && dc.y >= g.b[1] - rf.overhang && dc.y <= g.b[3] + rf.overhang
                } ?: continue
                roofWindow(f, p, hit.first, dc, hit.second.b, hit.second.zt, roofIdx)
            }
        }
        return f
    }

    /** Ancienne forme d'appel : yaw/pitch en radians ; ortho = vrai → vue de face orthographique (façades). */
    fun view3d(c: Canvas, p: Project, w: Float, h: Float, yaw: Float, pitch: Float, zoom: Float, ortho: Boolean, dims: Int = 0, texts: Boolean = true, pegs: Boolean = true) =
        view3d(c, p, w, h, Cam3D(if (ortho) ViewMode.FACADE else ViewMode.PERSP, yaw, pitch, zoom), dims, texts, pegs)

    /** Vrai pendant un geste du doigt : textures simplifiées et ombres portées supprimées, pour que le mouvement reste fluide. */
    var draft = false

    /** Garde la partie d'un polygone (repère de la caméra) où a·x + b·y + c·z + e ≥ 0. Les points peuvent porter d'autres valeurs (texture), interpolées au passage. */
    private fun clipPlane(pts: List<FloatArray>, a: Float, b: Float, c: Float, e: Float): List<FloatArray> {
        if (pts.isEmpty()) return pts
        val out = ArrayList<FloatArray>(pts.size + 2)
        val n = pts.size
        for (i in 0 until n) {
            val p0 = pts[i]; val p1 = pts[(i + 1) % n]
            val d0 = a * p0[0] + b * p0[1] + c * p0[2] + e; val d1 = a * p1[0] + b * p1[1] + c * p1[2] + e
            val in0 = d0 >= 0f; val in1 = d1 >= 0f
            if (in0) out.add(p0)
            if (in0 != in1) {
                val t = d0 / (d0 - d1)
                out.add(FloatArray(p0.size) { p0[it] + (p1[it] - p0[it]) * t })
            }
        }
        return out
    }

    /** Vue de l'intérieur : découpe devant la caméra et sur les quatre côtés de l'écran (avec une marge), pour que rien ne passe derrière l'observateur ni ne parte à l'infini. */
    private fun clipView(pts: List<FloatArray>, fov: Float, w: Float, h: Float): List<FloatArray> {
        var q = clipPlane(pts, 0f, 0f, 1f, -Camera3D.PROCHE)
        val hx = w; val hy = h   // marge : un écran de plus de chaque côté
        q = clipPlane(q, fov, 0f, hx, 0f)
        q = clipPlane(q, -fov, 0f, hx, 0f)
        q = clipPlane(q, 0f, fov, hy, 0f)
        q = clipPlane(q, 0f, -fov, hy, 0f)
        return q
    }

    /** Terrain très étendu, centré sur (ex, ey) (repère 3D), pour la vue intérieure et l'axonométrie. */
    private fun worldGround(g: Face, ex: Float, ey: Float, rw: Float): Face {
        val pts = listOf(floatArrayOf(ex - rw, ey - rw, gz), floatArrayOf(ex + rw, ey - rw, gz), floatArrayOf(ex + rw, ey + rw, gz), floatArrayOf(ex - rw, ey + rw, gz))
        val sc = Mat.GAZON.tileM / 2.4f
        val uv = FloatArray(8)
        for ((i, q) in pts.withIndex()) { uv[2 * i] = q[0] * sc; uv[2 * i + 1] = -q[1] * sc }
        return Face(pts, color = g.color, bias = gBias, mat = Mat.GAZON, uv = uv, tint = 0xFFEEEDD6.toInt(), holes = g.holes, noEdge = true)
    }

    /**
     * Dessine la maison en 3D selon la caméra : perspective (on tourne autour), axonométrique (projection parallèle, sans fuite),
     * intérieur (un visiteur debout dans la maison) ou façade de face.
     */
    fun view3d(c: Canvas, p: Project, w: Float, h: Float, cam: Cam3D, dims: Int = 0, texts: Boolean = true, pegs: Boolean = true) {
        lightSetup()
        val yaw = cam.yaw; val pitch = cam.pitch; val zoom = cam.zoom
        val ortho = cam.mode == ViewMode.FACADE         // vue de face, projection parallèle
        val axo = cam.mode == ViewMode.AXO              // vue axonométrique, projection parallèle
        val inside = cam.mode == ViewMode.INSIDE        // visiteur dans la maison
        val flat = ortho || axo
        val real = realistic
        if (!real) c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, 0xFF8DB9E4.toInt(), 0xFFEAF1F7.toInt(), Shader.TileMode.CLAMP) })
        val b = p.bounds()
        val cx = (b[0] + b[2]) / 2; val cy = -(b[1] + b[3]) / 2
        val terrV = terrain3d && !inside && p.terrain.on        // le terrain en relief entre dans le cadrage
        val ext0 = max(max(b[2] - b[0], b[3] - b[1]), 4f) + (p.allRoofs.filter { it.enabled }.maxOfOrNull { 2 * it.overhang } ?: 0f)
        val ext = if (terrV) max(ext0, max(p.terrain.x1 - p.terrain.x0, p.terrain.y1 - p.terrain.y0) * 0.8f) else ext0
        val tlv = topLevel(p)
        val vis = p.walls.filter { it.lv <= p.viewTo }
        val zTop = (vis.filter { it.lv == tlv }.maxOfOrNull { tlv * p.floorH + it.h } ?: 2.5f)
        val zBot = min(0f, vis.minOfOrNull { it.lv * p.floorH } ?: 0f)
        val zBotV = if (terrV) min(zBot, min(p.terrain.minMax().first, min(p.terrain.platZ, 0f)) - 0.6f) else zBot
        val maxH = zTop - zBotV + (p.allRoofs.filter { it.enabled }.maxOfOrNull { rf -> p.roofGeom(rf)?.let { g -> roofRise(p, rf, g.b) } ?: 0f } ?: 0f)
        val cz = zBotV + maxH / 2
        val cY = cos(yaw); val sY = sin(yaw); val cP = cos(pitch); val sP = sin(pitch)
        val dist = ext * 3f
        val dimK = if (dims >= 2) 0.84f else if (dims == 1) 0.9f else 1f
        val s0 = when {
            ortho -> min(w / (ext * 1.3f), h / (maxH * 2.5f)) * zoom * dimK
            axo -> min(w, h) / (sqrt(2f * ext * ext + maxH * maxH) * 1.1f) * zoom * dimK
            else -> min(w, h) / (ext * 1.6f) * zoom * dimK
        }
        val f = s0 * dist
        // vue intérieure : base de la caméra (x droite, y haut, z profondeur) et distance focale en pixels
        val eyeZ = if (inside) Camera3D.hauteurYeux(p, cam) else 0f
        val eX = cam.eyeX; val eY = -cam.eyeY
        val chd = cos(cam.heading); val shd = sin(cam.heading); val clk = cos(cam.look); val slk = sin(cam.look)
        val fovF = (min(w, h) / 2f) / tan(0.65f) * zoom
        fun camSpace(v: FloatArray): FloatArray {
            val dx = v[0] - eX; val dy = v[1] - eY; val dz = v[2] - eyeZ
            return floatArrayOf(dx * chd - dy * shd, dx * shd * slk + dy * chd * slk + dz * clk, dx * shd * clk + dy * chd * clk - dz * slk)
        }
        fun projCam(q: FloatArray): FloatArray { val d = max(q[2], Camera3D.PROCHE); return floatArrayOf(w / 2 + q[0] * fovF / d, h / 2 - q[1] * fovF / d, q[2]) }
        fun tr(v: FloatArray): FloatArray {
            if (inside) return projCam(camSpace(v))
            val x = v[0] - cx; val y = v[1] - cy; val z = v[2] - cz
            val rx = x * cY - y * sY - cam.panX; val ry = x * sY + y * cY
            val up = z * cP + ry * sP - cam.panY; val dep = ry * cP - z * sP
            val k = if (flat) s0 else f / (dist + dep)
            return floatArrayOf(w / 2 + rx * k, h / 2 - up * k, dep)
        }
        val lx = 0.35f; val ly = -0.5f; val lz = 0.8f
        val ll = sqrt(lx * lx + ly * ly + lz * lz)
        // direction de la caméra dans le repère du monde : une face est vue du côté où sa normale regarde vers la caméra
        val vfx = sY * cP; val vfy = cY * cP; val vfz = -sP
        val lt = FloatArray(3)
        val faces: List<Face>
        var groundIdx = -1
        var shadowPath: Path? = null
        val contactPath = Path()
        if (real) {
            val fl = ArrayList<Face>(buildFaces(p, b, inside, cam.eyeLv))
            groundIdx = fl.indexOfFirst { it.bias == 1000f && it.mat == null }
            if (groundIdx >= 0) {
                if (inside) fl[groundIdx] = worldGround(fl[groundIdx], eX, eY, 150f)
                else if (axo) fl[groundIdx] = worldGround(fl[groundIdx], cx, cy, 400f)
                else if (!ortho) fl[groundIdx] = realGround(fl[groundIdx], cx, cy, cY, sY, cP, sP, gz - cz, dist, ext)
                if (!ortho && !inside && !night && !draft && !terrOn && !fouilleOn) shadowPath = castShadows(p, p.viewTo, ::tr, contactPath)
            }
            faces = fl
            // ciel, avec l'horizon à sa vraie place (façades : ligne du sol)
            if (inside) {
                val yH = (h / 2 - fovF * tan(cam.look)).coerceIn(1f, h)
                c.drawRect(0f, 0f, w, yH, Paint().apply { shader = LinearGradient(0f, 0f, 0f, yH, SKY_TOP, SKY_HORIZON, Shader.TileMode.CLAMP) })
                c.drawRect(0f, yH, w, h, Paint().apply { shader = LinearGradient(0f, yH, 0f, yH + 90f, SKY_HORIZON, FOG_GROUND, Shader.TileMode.CLAMP) })
            } else if (axo) {
                c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, SKY_TOP, SKY_HORIZON, Shader.TileMode.CLAMP) })
            } else if (!ortho) {
                val yH = (h / 2 - f * tan(pitch)).coerceIn(1f, h)
                c.drawRect(0f, 0f, w, yH, Paint().apply { shader = LinearGradient(0f, 0f, 0f, yH, SKY_TOP, SKY_HORIZON, Shader.TileMode.CLAMP) })
                c.drawRect(0f, yH, w, h, Paint().apply { shader = LinearGradient(0f, yH, 0f, yH + 90f, SKY_HORIZON, FOG_GROUND, Shader.TileMode.CLAMP) })
            } else {
                val yG = tr(floatArrayOf(cx, cy, gz))[1].coerceIn(1f, h)
                c.drawRect(0f, 0f, w, yG, Paint().apply { shader = LinearGradient(0f, 0f, 0f, yG, SKY_TOP, SKY_HORIZON, Shader.TileMode.CLAMP) })
                c.drawRect(0f, yG, w, h, Paint().apply { shader = LinearGradient(0f, yG, 0f, h, 0xFF7DAE5A.toInt(), 0xFF4E7F3C.toInt(), Shader.TileMode.CLAMP) })
            }
        } else faces = buildFaces(p, b, inside, cam.eyeLv)
        val nF = faces.size
        val tp = ArrayList<List<FloatArray>>(nF)
        val rp = ArrayList<List<FloatArray>>(nF)
        val keys = FloatArray(nF)
        val gone = BooleanArray(nF)
        // vue intérieure : pour les faces texturées, quatre points de la partie visible avec leur place dans la texture
        val texSrc = arrayOfNulls<FloatArray>(nF); val texDst = arrayOfNulls<FloatArray>(nF)
        // plafond de l'étage où l'on se trouve : plan sous le plancher de l'étage du dessus
        val zCeil = (cam.eyeLv + 1) * p.floorH
        for ((i, fc) in faces.withIndex()) {
            if (!inside) {
                val pts = fc.v.map { tr(it) }
                tp.add(pts)
                val mp = fc.map
                val ref = if (mp != null) mp.map { tr(it) } else pts
                rp.add(ref)
                keys[i] = ref.map { it[2] }.average().toFloat() + fc.bias
                continue
            }
            val vis3 = clipView(fc.v.map { camSpace(it) }, fovF, w, h)
            if (vis3.size < 3) { gone[i] = true; tp.add(emptyList()); rp.add(emptyList()); continue }
            val pts = vis3.map { projCam(it) }
            tp.add(pts); rp.add(pts)
            var dsum = 0f; for (q in vis3) dsum += q[2]
            keys[i] = dsum / vis3.size + fc.bias
            // ce qui se trouve au-dessus du plafond est caché par lui : on le dessine d'abord (derrière), puis le plafond lui-même, puis le reste
            run {
                var zs = 0f; var zmn = Float.MAX_VALUE; var zmx = -Float.MAX_VALUE
                for (v in fc.v) { zs += v[2]; zmn = min(zmn, v[2]); zmx = max(zmx, v[2]) }
                val zm = zs / fc.v.size
                if (zmx - zmn < 0.01f && abs(zm - zCeil) < 0.025f) keys[i] += 2500f
                else if (zmn >= zCeil - 0.01f) keys[i] += 3000f
            }
            val m = fc.mat; val uv = fc.uv
            if (m != null && uv != null && !fc.solid && !draft) {
                val src3 = fc.map ?: fc.v
                if (src3.size <= 4 && uv.size >= 2 * src3.size) {
                    val withUv = src3.mapIndexed { k, v -> val q = camSpace(v); floatArrayOf(q[0], q[1], q[2], uv[2 * k], uv[2 * k + 1]) }
                    var tq = clipView(withUv, fovF, w, h)
                    if (tq.size >= 3) {
                        if (tq.size == 3) tq = tq + listOf(FloatArray(5) { j -> (tq[0][j] + tq[1][j] + tq[2][j]) / 3f })
                        val sc = tq.map { projCam(it) }
                        var pick = (0 until min(4, tq.size)).toList()
                        if (tq.size > 4) {
                            var bestA = -1f
                            for (skip in tq.indices) {
                                val ids = tq.indices.filter { it != skip }
                                if (ids.size != 4) continue
                                var a = 0f
                                for (k in 0 until 4) { val s1 = sc[ids[k]]; val s2 = sc[ids[(k + 1) % 4]]; a += s1[0] * s2[1] - s2[0] * s1[1] }
                                if (abs(a) > bestA) { bestA = abs(a); pick = ids }
                            }
                        }
                        val kk = Textures.S / m.tileM
                        texSrc[i] = FloatArray(8) { tq[pick[it / 2]][3 + it % 2] * kk }
                        texDst[i] = FloatArray(8) { sc[pick[it / 2]][it % 2] }
                    }
                }
            }
        }
        // le toit est dessiné après tout le reste (son ordre interne est conservé) ; vu de l'intérieur, il est derrière
        run {
            if (inside) {
                for ((i, fc) in faces.withIndex()) if (fc.late) keys[i] += 500f
                return@run
            }
            var mnOther = Float.MAX_VALUE; var mxLate = -Float.MAX_VALUE; var anyLate = false
            for ((i, fc) in faces.withIndex()) {
                if (fc.late) { anyLate = true; mxLate = max(mxLate, keys[i]) }
                else if (fc.bias < 100f) mnOther = min(mnOther, keys[i])
            }
            if (anyLate && mnOther < Float.MAX_VALUE) {
                val shift = mxLate - (mnOther - 0.01f)
                if (shift > 0f) for ((i, fc) in faces.withIndex()) if (fc.late) keys[i] -= shift
            }
        }
        // les éléments extérieurs (encadrements…) ne se dessinent que si la caméra est de leur côté
        val hidden = BooleanArray(nF)
        for ((i, fc) in faces.withIndex()) {
            if (gone[i]) { hidden[i] = true; continue }
            val od = fc.outDir ?: continue
            var ax = 0f; var ay = 0f; var az = 0f
            for (v in fc.v) { ax += v[0]; ay += v[1]; az += v[2] }
            val nv = fc.v.size.toFloat(); ax /= nv; ay /= nv; az /= nv
            if (inside) {
                // vu de l'intérieur : l'extérieur d'un mur est invisible si la caméra est du côté intérieur
                if (od[0] * (eX - ax) + od[1] * (eY - ay) + od[2] * (eyeZ - az) <= 0f) hidden[i] = true
                continue
            }
            val d0 = tr(floatArrayOf(ax, ay, az))[2]; val d1 = tr(floatArrayOf(ax + od[0], ay + od[1], az + od[2]))[2]
            if (d1 > d0 + 1e-4f) hidden[i] = true
        }
        // les anciennes ombres « posées » sont remplacées par de vraies ombres portées (les faces restent dans la liste : les indices ne bougent pas)
        if (real) for (i in 0 until nF) if (faces[i].bias == 900f && faces[i].mat == null) hidden[i] = true
        // le contenu d'une ouverture (cadre, vantail, vitrage…) est toujours dessiné après les morceaux de mur voisins
        for ((i, fc) in faces.withIndex()) {
            if (hidden[i]) continue
            val af = fc.after ?: continue
            var mn = Float.MAX_VALUE
            for (j in af) if (!gone[j]) mn = min(mn, keys[j])
            if (mn < Float.MAX_VALUE) keys[i] = min(keys[i], mn - 0.001f)
        }
        val order = faces.indices.sortedByDescending { keys[it] }
        val edge = paint(if (real) 0x12000000 else 0x22000000, Paint.Style.STROKE, 1f)
        val clipCache = java.util.IdentityHashMap<List<FloatArray>, Path>()
        fun polyPath(pts: List<FloatArray>) = Path().apply {
            moveTo(pts[0][0], pts[0][1]); for (i in 1 until pts.size) lineTo(pts[i][0], pts[i][1]); close()
        }
        /** contour projeté d'une liste de points 3D ; vue intérieure : après découpe (null si rien n'est visible) */
        fun outline(v3: List<FloatArray>): List<FloatArray>? {
            if (!inside) return v3.map { tr(it) }
            val q = clipView(v3.map { camSpace(it) }, fovF, w, h)
            return if (q.size < 3) null else q.map { projCam(it) }
        }
        fun clipFor(fc: Face): Path? {
            val ca = fc.clipA ?: return null
            val cb = fc.clipB ?: return null
            clipCache[ca]?.let { return it }
            val ta = outline(ca); val tb = outline(cb)
            val pa = when {
                ta == null && tb == null -> Path()
                ta == null -> polyPath(tb!!)
                tb == null -> polyPath(ta)
                else -> polyPath(if (ta.map { it[2] }.average() <= tb.map { it[2] }.average()) ta else tb)
            }
            clipCache[ca] = pa
            return pa
        }
        for (i in order) {
            if (hidden[i]) continue
            val fc = faces[i]
            val pts = tp[i]; val ref = rp[i]
            val r3 = fc.map ?: fc.v
            val a = r3[0]; val bb = r3[1]; val cc = r3[2]
            val ux = bb[0] - a[0]; val uy = bb[1] - a[1]; val uz = bb[2] - a[2]
            val vx = cc[0] - a[0]; val vy = cc[1] - a[1]; val vz = cc[2] - a[2]
            var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            nx /= nl; ny /= nl; nz /= nl
            val shR: Float; val shG: Float; val shB: Float
            // la nuit, les lampes et les vitres éclairées de l'intérieur brillent d'elles-mêmes
            val lampe = lampsOn && fc.mat == null && fc.color == LAMP_COLOR
            val vitre = lampsOn && fc.mat == null && (fc.color == GLASS_DAY || fc.color == GLASS_MODERN)
            if (real) {
                val away = if (inside) {
                    var gx = 0f; var gy = 0f; var gz = 0f
                    for (v in fc.v) { gx += v[0]; gy += v[1]; gz += v[2] }
                    val nv = fc.v.size.toFloat()
                    nx * (gx / nv - eX) + ny * (gy / nv - eY) + nz * (gz / nv - eyeZ) > 0f
                } else nx * vfx + ny * vfy + nz * vfz > 0f
                if (away) { nx = -nx; ny = -ny; nz = -nz }
                lightInto(lt, nx, ny, nz)
                // dans une pièce, la lumière se réfléchit sur les murs et le sol : le plafond reste clair (de jour)
                if (inside && !night && nz < -0.5f) { lt[0] = max(lt[0], 0.80f); lt[1] = max(lt[1], 0.79f); lt[2] = max(lt[2], 0.76f) }
                // le verre et les voiles ne prennent que la moitié de l'ombrage
                val soft = fc.mat == null && Color.alpha(fc.color) < 255
                shR = if (soft) 0.5f + 0.5f * lt[0] else lt[0]; shG = if (soft) 0.5f + 0.5f * lt[1] else lt[1]; shB = if (soft) 0.5f + 0.5f * lt[2] else lt[2]
            } else {
                val sh0 = 0.6f + 0.4f * abs((nx * lx + ny * ly + nz * lz) / ll)
                shR = sh0; shG = sh0; shB = sh0
            }
            val path = polyPath(pts)
            if (fc.holes.isNotEmpty()) {
                path.fillType = Path.FillType.EVEN_ODD
                for (hl in fc.holes) {
                    val hp = outline(hl) ?: continue
                    path.moveTo(hp[0][0], hp[0][1]); for (k in 1 until hp.size) path.lineTo(hp[k][0], hp[k][1]); path.close()
                }
            }
            val cp = clipFor(fc)
            if (cp != null) { c.save(); c.clipPath(cp) }
            val m = fc.mat; val uv = fc.uv
            val opaque = m != null || Color.alpha(fc.color) == 255
            var drawn = false
            if (m != null && uv != null && !fc.solid && !draft && (inside && texSrc[i] != null || !inside && ref.size <= 4 && uv.size >= 2 * ref.size)) {
                val src: FloatArray; val dst: FloatArray; val n: Int
                if (inside) { src = texSrc[i]!!; dst = texDst[i]!!; n = 4 }
                else {
                    n = ref.size
                    val k = Textures.S / m.tileM
                    src = FloatArray(2 * n) { uv[it] * k }
                    dst = FloatArray(2 * n) { ref[it / 2][it % 2] }
                }
                val mx = Matrix()
                if (mx.setPolyToPoly(src, 0, dst, 0, n)) {
                    val shader = BitmapShader(Textures.get(m), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    shader.setLocalMatrix(mx)
                    val tpnt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.shader = shader; isFilterBitmap = true
                        colorFilter = LightingColorFilter(Color.rgb(
                            (Color.red(fc.tint) * shR).toInt().coerceIn(0, 255),
                            (Color.green(fc.tint) * shG).toInt().coerceIn(0, 255),
                            (Color.blue(fc.tint) * shB).toInt().coerceIn(0, 255)), 0)
                        // le léger contour de même teinte referme les jointures entre morceaux voisins
                        style = Paint.Style.FILL_AND_STROKE; strokeWidth = 0.8f; strokeJoin = Paint.Join.ROUND
                    }
                    c.drawPath(path, tpnt); drawn = true
                }
            }
            if (!drawn) {
                val base = if (m != null) m.base else if (vitre) GLASS_LIT else fc.color
                val tn = if (m != null) fc.tint else -1
                val qr = if (lampe || vitre) 1f else shR; val qg = if (lampe || vitre) 1f else shG; val qb = if (lampe || vitre) 1f else shB
                val col = Color.argb(
                    if (m != null) 255 else Color.alpha(base),
                    (Color.red(base) * qr * Color.red(tn) / 255f).toInt().coerceIn(0, 255),
                    (Color.green(base) * qg * Color.green(tn) / 255f).toInt().coerceIn(0, 255),
                    (Color.blue(base) * qb * Color.blue(tn) / 255f).toInt().coerceIn(0, 255))
                val pt = paint(col, if (opaque) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL, 0.8f)
                pt.strokeJoin = Paint.Join.ROUND
                c.drawPath(path, pt)
            }
            if (!fc.noEdge) c.drawPath(path, edge)
            if (cp != null) c.restore()
            if (real && !ortho && !inside && i == groundIdx) {
                // sur le sol : ombres portées, puis (en perspective) brume qui fond l'herbe dans l'horizon (le sol percé du sous-sol reste percé)
                c.save(); c.clipPath(path)
                c.drawPath(contactPath, paint(0x30101C34, Paint.Style.FILL))
                shadowPath?.let { c.drawPath(it, paint(0x55101C34, Paint.Style.FILL)) }
                if (!axo) {
                    val yF = pts[2][1]
                    val y1 = yF + max(90f, (h - yF) * 0.28f)
                    if (yF < h) c.drawRect(0f, 0f, w, y1, Paint().apply { shader = LinearGradient(0f, yF, 0f, y1, FOG_GROUND, FOG_GROUND and 0x00FFFFFF, Shader.TileMode.CLAMP) })
                }
                c.restore()
            }
        }
        // textes, piquets, axes : en projection parallèle on les dessine avec une perspective très lointaine (échelle constante)
        val fx = if (axo) s0 * 1e6f else f; val dx = if (axo) 1e6f else dist
        if (texts && !ortho && !inside && p.texts.isNotEmpty()) {
            drawTexts3d(c, p, w, h, faces, tp, hidden, fx, dx, { pts -> polyPath(pts) }) { v -> tr(v) }
        }
        if (pegs && !ortho && !inside && p.pegs.isNotEmpty()) {
            drawPegs3d(c, p, w, h, fx, dx) { v -> tr(v) }
        }
        if (pegs && !ortho && !inside && p.axes.isNotEmpty()) {
            drawAxes3d(c, p, w, h, fx, dx) { v -> tr(v) }
        }
        if (dims > 0 && !inside && vis.isNotEmpty()) drawDims3d(c, p, vis, dims, w, h, zBot, zTop) { v -> tr(v) }
    }

    /** Axes en 3D : une ligne d'axe tracée au sol, avec une perche et une bulle lettrée à chaque bout. */
    private fun drawAxes3d(c: Canvas, p: Project, w: Float, h: Float, f: Float, dist: Float, tr: (FloatArray) -> FloatArray) {
        val red = 0xFFC62828.toInt()
        val line = paint(red, Paint.Style.STROKE, 2f).apply { pathEffect = DashPathEffect(floatArrayOf(14f, 6f, 3f, 6f), 0f) }
        for (a in p.axes) {
            val l = hypot(a.x2 - a.x1, a.y2 - a.y1).coerceAtLeast(1e-4f)
            val dx = (a.x2 - a.x1) / l; val dy = (a.y2 - a.y1) / l
            val ends = listOf((a.x1 - dx * 0.8f) to (a.y1 - dy * 0.8f), (a.x2 + dx * 0.8f) to (a.y2 + dy * 0.8f))
            val s0 = tr(W(ends[0].first, ends[0].second, 0.03f)); val s1 = tr(W(ends[1].first, ends[1].second, 0.03f))
            c.drawLine(s0[0], s0[1], s1[0], s1[1], line)
            for (e in ends) {
                val base = tr(W(e.first, e.second, 0.03f)); val top = tr(W(e.first, e.second, 1.3f))
                val k = f / (dist + base[2])
                if (top[0] < -40f || top[0] > w + 40f || top[1] < -40f || top[1] > h + 40f) continue
                c.drawLine(base[0], base[1], top[0], top[1], paint(red, Paint.Style.STROKE, max(1.5f, 0.03f * k)))
                val r = (0.2f * k).coerceIn(9f, 22f)
                val cy = top[1] - r
                val tp = paint(0xFF263238.toInt()).apply { textSize = r * (if (a.name.length > 2) 0.85f else 1.15f); textAlign = Paint.Align.CENTER; isFakeBoldText = true }
                val hw = max(r, tp.measureText(a.name) / 2 + 4f)
                val rc = RectF(top[0] - hw, cy - r, top[0] + hw, cy + r)
                c.drawRoundRect(rc, r, r, paint(Color.WHITE))
                c.drawRoundRect(rc, r, r, paint(red, Paint.Style.STROKE, 2f))
                c.drawText(a.name, top[0], cy + tp.textSize * 0.35f, tp)
            }
        }
    }

    /** Piquets en 3D : un petit pieu de bois planté au sol, sa pastille lettrée au-dessus, et le cordeau tendu entre les piquets qui se suivent. */
    private fun drawPegs3d(c: Canvas, p: Project, w: Float, h: Float, f: Float, dist: Float, tr: (FloatArray) -> FloatArray) {
        val fh = p.floorH
        val list = p.pegs.filter { it.lv <= p.viewTo }
        if (list.isEmpty()) return
        val orange = 0xFFE65100.toInt()
        if (p.pegLines) {
            for (lv in list.map { it.lv }.distinct()) {
                val l = list.filter { it.lv == lv }
                if (l.size < 2) continue
                val z = lv * fh + 0.45f
                val cord = paint(0xFFE65100.toInt(), Paint.Style.STROKE, 2.2f)
                for (i in 0 until (if (l.size >= 3) l.size else 1)) {
                    val a = tr(W(l[i].x, l[i].y, z)); val b = tr(W(l[(i + 1) % l.size].x, l[(i + 1) % l.size].y, z))
                    c.drawLine(a[0], a[1], b[0], b[1], cord)
                }
            }
        }
        for (g in list) {
            val z0 = g.lv * fh
            val base = tr(W(g.x, g.y, z0)); val top = tr(W(g.x, g.y, z0 + 0.6f))
            val k = f / (dist + base[2])
            if (top[0] < -40f || top[0] > w + 40f || top[1] < -40f || top[1] > h + 40f) continue
            c.drawLine(base[0], base[1], top[0], top[1], paint(0xFFA1662F.toInt(), Paint.Style.STROKE, max(2.5f, 0.07f * k)).apply { strokeCap = Paint.Cap.ROUND })
            c.drawCircle(top[0], top[1], max(3f, 0.06f * k), paint(orange))
            val r = (0.2f * k).coerceIn(9f, 22f)
            val cy = top[1] - r - 4f
            val tp = paint(Color.WHITE).apply { textSize = r * (if (g.name.length > 2) 0.95f else 1.25f); textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            val hw = max(r, tp.measureText(g.name) / 2 + 4f)
            val rc = RectF(top[0] - hw, cy - r, top[0] + hw, cy + r)
            c.drawRoundRect(rc, r, r, paint(orange))
            c.drawRoundRect(rc, r, r, paint(Color.WHITE, Paint.Style.STROKE, 2f))
            c.drawText(g.name, top[0], cy + tp.textSize * 0.35f, tp)
        }
    }

    /**
     * Textes dans la vue 3D : debout face à l'écran, ou posés à plat. Ils sont cachés par les murs, toits et objets qui passent devant
     * (le sol et ce qui est plus bas que le texte ne le cachent jamais).
     */
    private fun drawTexts3d(
        c: Canvas, p: Project, w: Float, h: Float, faces: List<Face>, tp: List<List<FloatArray>>, hidden: BooleanArray,
        f: Float, dist: Float, polyPath: (List<FloatArray>) -> Path, tr: (FloatArray) -> FloatArray
    ) {
        val fh = p.floorH
        val flatPx = 64f
        for (tx in p.texts) {
            if (tx.show == 1 || tx.lv > p.viewTo || tx.text.isEmpty()) continue
            val z = tx.lv * fh + tx.h3
            val o = tr(W(tx.x, tx.y, z))
            val k = f / (dist + o[2])
            if (tx.size * k < 6f) continue                       // trop petit pour être lu : il réapparaît en zoomant
            val bx = textBox(tx)
            var mat: Matrix? = null
            val rc: RectF
            if (tx.flat) {
                val r = Math.toRadians(tx.rot.toDouble()); val ux = cos(r).toFloat(); val uy = sin(r).toFloat()
                val a = tr(W(tx.x + ux, tx.y + uy, z)); val b = tr(W(tx.x - uy, tx.y + ux, z))
                var ex = a[0] - o[0]; var ey = a[1] - o[1]; var fx = b[0] - o[0]; var fy = b[1] - o[1]
                if (fy < 0f) { ex = -ex; ey = -ey; fx = -fx; fy = -fy }       // jamais à l'envers
                val m = tx.size / flatPx
                mat = Matrix().apply { setValues(floatArrayOf(ex * m, fx * m, o[0], ey * m, fy * m, o[1], 0f, 0f, 1f)) }
                val hw = bx[0] / 2; val hh = bx[1] / 2
                val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
                for (sa in floatArrayOf(-1f, 1f)) for (sb in floatArrayOf(-1f, 1f)) {
                    xs.add(o[0] + ex * hw * sa + fx * hh * sb); ys.add(o[1] + ey * hw * sa + fy * hh * sb)
                }
                rc = RectF(xs.min(), ys.min(), xs.max(), ys.max())
            } else {
                rc = RectF(o[0] - bx[0] * k / 2, o[1] - bx[1] * k / 2, o[0] + bx[0] * k / 2, o[1] + bx[1] * k / 2)
            }
            if (rc.right < 0f || rc.left > w || rc.bottom < 0f || rc.top > h) continue
            val front = ArrayList<List<FloatArray>>()
            for (i in faces.indices) {
                if (hidden[i]) continue
                val pts = tp[i]
                var zmax = -1e9f
                for (v in faces[i].v) zmax = max(zmax, v[2])
                if (zmax <= z + 0.03f) continue                  // sol, dalles, gazon : jamais devant le texte
                var dsum = 0f; var mnx = Float.MAX_VALUE; var mxx = -Float.MAX_VALUE; var mny = Float.MAX_VALUE; var mxy = -Float.MAX_VALUE
                for (q in pts) { dsum += q[2]; mnx = min(mnx, q[0]); mxx = max(mxx, q[0]); mny = min(mny, q[1]); mxy = max(mxy, q[1]) }
                if (dsum / pts.size >= o[2] - 0.02f) continue    // plus loin que le texte
                if (mxx < rc.left || mnx > rc.right || mxy < rc.top || mny > rc.bottom) continue
                front.add(pts)
            }
            // Là où un mur le cache, le texte reste lisible mais estompé (on sait où il est, sans qu'il flotte devant le mur).
            if (front.isNotEmpty()) {
                c.save()
                if (mat != null) { c.concat(mat); drawTextBlock(c, tx, flatPx, 80) }
                else { c.translate(o[0], o[1]); drawTextBlock(c, tx, tx.size * k, 80) }
                c.restore()
            }
            c.save()
            for (pts in front) c.clipOutPath(polyPath(pts))
            if (mat != null) { c.concat(mat); drawTextBlock(c, tx, flatPx) }
            else { c.translate(o[0], o[1]); drawTextBlock(c, tx, tx.size * k) }
            c.restore()
        }
    }
}
