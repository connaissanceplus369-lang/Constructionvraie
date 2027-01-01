package com.archiplan

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Pictogrammes de l'application, dessinés en code (aucune image à ajouter). */
enum class Ico {
    SELECT, MOVE, PAN, ERASE, WALL, COLUMN, SLAB, DOOR, WINDOW, STAIR, ENTRY, SURFACE, DECO, TEXT, PEG,
    IMAGE, UNDO, TRASH, SAVE, EXPORT, FOLDER, PLAN2D, CUBE, FACADE, ROOF,
    ZOOM_IN, ZOOM_OUT, FIT, PLUS, MINUS, CHECK, SCAN, FLIP, COPY, CLOSE, LEVELS, RULER, REDO, MORE, FULL, ARROW, CHEV,
    EDIT, TRANSFORM, DRAW, TRIM, GRID, BEAM, RAIL, BALCONY, TERRACE, CEILING, SHAPES, DOC, CALQUES, LOCK, SUN, FOUND, TERRAIN, SECTION, CORDEAU, UNLOCK, ZONE
}

object Icons {
    /** Dessine l'icône dans le carré (x, y) – (x+size, y+size). Grille de dessin : 24 × 24. */
    fun draw(c: Canvas, ico: Ico, x: Float, y: Float, size: Float, color: Int) {
        val k = size / 24f
        fun px(v: Float) = x + v * k
        fun py(v: Float) = y + v * k
        val st = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; style = Paint.Style.STROKE; strokeWidth = 1.8f * k
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val fl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(70, Color.red(color), Color.green(color), Color.blue(color)); style = Paint.Style.FILL
        }
        val sf = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }

        fun line(x0: Float, y0: Float, x1: Float, y1: Float) = c.drawLine(px(x0), py(y0), px(x1), py(y1), st)
        fun poly(closed: Boolean, filled: Boolean, vararg p: Float) {
            val path = Path()
            for (i in 0 until p.size / 2) {
                if (i == 0) path.moveTo(px(p[0]), py(p[1])) else path.lineTo(px(p[2 * i]), py(p[2 * i + 1]))
            }
            if (closed) path.close()
            if (filled) c.drawPath(path, fl)
            c.drawPath(path, st)
        }
        fun rect(l: Float, t: Float, r: Float, b: Float, filled: Boolean = false, rad: Float = 0f) {
            val rf = RectF(px(l), py(t), px(r), py(b))
            if (rad > 0f) {
                if (filled) c.drawRoundRect(rf, rad * k, rad * k, fl)
                c.drawRoundRect(rf, rad * k, rad * k, st)
            } else {
                if (filled) c.drawRect(rf, fl)
                c.drawRect(rf, st)
            }
        }
        fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) {
            if (filled) c.drawCircle(px(cx), py(cy), r * k, fl)
            c.drawCircle(px(cx), py(cy), r * k, st)
        }
        fun dot(cx: Float, cy: Float, r: Float) = c.drawCircle(px(cx), py(cy), r * k, sf)
        fun curve(vararg p: Float) {   // M x y, puis courbes cubiques (6 valeurs chacune)
            val path = Path()
            path.moveTo(px(p[0]), py(p[1]))
            var i = 2
            while (i + 5 < p.size) {
                path.cubicTo(px(p[i]), py(p[i + 1]), px(p[i + 2]), py(p[i + 3]), px(p[i + 4]), py(p[i + 5])); i += 6
            }
            c.drawPath(path, st)
        }

        when (ico) {
            Ico.SELECT -> poly(true, true, 6f, 3f, 6f, 19f, 10.2f, 15.2f, 13.2f, 21f, 15.8f, 19.7f, 12.8f, 14f, 18.5f, 14f)
            Ico.MOVE -> {
                line(12f, 3f, 12f, 21f); line(3f, 12f, 21f, 12f)
                poly(false, false, 9f, 6f, 12f, 3f, 15f, 6f); poly(false, false, 9f, 18f, 12f, 21f, 15f, 18f)
                poly(false, false, 6f, 9f, 3f, 12f, 6f, 15f); poly(false, false, 18f, 9f, 21f, 12f, 18f, 15f)
            }
            Ico.PAN -> {
                rect(6.2f, 5.5f, 8.8f, 14f, true, 1.3f); rect(9.2f, 3.5f, 11.8f, 14f, true, 1.3f)
                rect(12.2f, 4.2f, 14.8f, 14f, true, 1.3f); rect(15.2f, 6f, 17.8f, 14f, true, 1.3f)
                poly(true, true, 6.2f, 12f, 6.2f, 15f, 8.5f, 20.5f, 15.5f, 20.5f, 17.8f, 15f, 17.8f, 12f)
                poly(false, false, 6.2f, 13.5f, 3.8f, 10.8f)
            }
            Ico.ERASE -> {
                poly(true, true, 4f, 15.5f, 13.5f, 6f, 20f, 12.5f, 11f, 21f, 7.5f, 21f)
                line(8.8f, 10.7f, 15.3f, 17.2f); line(11f, 21f, 21f, 21f)
            }
            Ico.WALL -> {
                rect(3f, 5f, 21f, 19f, true)
                line(3f, 9.7f, 21f, 9.7f); line(3f, 14.3f, 21f, 14.3f)
                line(10f, 5f, 10f, 9.7f); line(16f, 9.7f, 16f, 14.3f); line(7f, 9.7f, 7f, 14.3f); line(10f, 14.3f, 10f, 19f)
            }
            Ico.COLUMN -> {
                rect(6f, 3f, 18f, 6.2f, true, 0.8f); rect(9f, 6.2f, 15f, 17.8f, true); rect(6f, 17.8f, 18f, 21f, true, 0.8f)
            }
            Ico.SLAB -> {
                poly(true, true, 3f, 10f, 12f, 5f, 21f, 10f, 12f, 15f)
                poly(false, false, 3f, 10f, 3f, 14f, 12f, 19f, 21f, 14f, 21f, 10f); line(12f, 15f, 12f, 19f)
            }
            Ico.DOOR -> {
                rect(6.5f, 3f, 17.5f, 21f, true); rect(8.7f, 5.5f, 15.3f, 10f); rect(8.7f, 12f, 15.3f, 18.5f)
                dot(15f, 12.3f, 1.0f); line(3f, 21f, 21f, 21f)
            }
            Ico.WINDOW -> {
                rect(4f, 4f, 20f, 20f, true, 1f); line(12f, 4f, 12f, 20f); line(4f, 12f, 20f, 12f)
            }
            Ico.STAIR -> poly(true, true, 3f, 20f, 3f, 16f, 8f, 16f, 8f, 12f, 13f, 12f, 13f, 8f, 18f, 8f, 18f, 4f, 21f, 4f, 21f, 20f)
            Ico.ENTRY -> {
                poly(true, true, 2.5f, 20f, 2.5f, 17f, 7f, 17f, 7f, 14f, 11.5f, 14f, 11.5f, 20f)
                rect(14f, 4.5f, 21f, 20f, true); dot(19f, 12.5f, 0.9f); line(2f, 20f, 22f, 20f)
            }
            Ico.SURFACE -> {
                line(3f, 20f, 21f, 20f)
                curve(6f, 20f, 6f, 17f, 4.5f, 15f, 4.5f, 12f); curve(9.5f, 20f, 9.5f, 15f, 9.5f, 12f, 9f, 8f)
                curve(13f, 20f, 13f, 16f, 13.5f, 13f, 14.5f, 10f); curve(17f, 20f, 17f, 17f, 18f, 15f, 19f, 13f)
            }
            Ico.DECO -> {
                rect(5.5f, 7.5f, 18.5f, 13f, true, 2f); rect(3f, 11.5f, 21f, 17f, true, 2f)
                line(6f, 17f, 6f, 19.5f); line(18f, 17f, 18f, 19.5f)
            }
            Ico.TEXT -> {
                line(5.5f, 6f, 18.5f, 6f); line(12f, 6f, 12f, 16.5f); line(8f, 20f, 16f, 20f)
            }
            Ico.PEG -> {
                // piquet planté en terre, avec son cordeau tendu
                poly(true, false, 9f, 3.5f, 15f, 3.5f, 15f, 14.5f, 12f, 20.5f, 9f, 14.5f)
                line(3f, 8.5f, 9f, 8.5f); line(15f, 8.5f, 21f, 8.5f)
            }
            Ico.IMAGE -> {
                rect(3f, 4f, 21f, 20f, true, 1.5f); circle(8.5f, 9f, 1.9f)
                poly(false, false, 3.5f, 17f, 9f, 12f, 13f, 16f, 16f, 13f, 20.5f, 17.5f)
            }
            Ico.UNDO -> {
                poly(false, false, 8.5f, 4.5f, 4f, 9f, 8.5f, 13.5f)
                curve(4f, 9f, 13f, 9f, 13f, 9f, 14.5f, 9f); curve(14.5f, 9f, 18.5f, 9f, 20.5f, 11.5f, 20.5f, 15f)
                curve(20.5f, 15f, 20.5f, 18.5f, 18f, 20f, 14.5f, 20f); line(14.5f, 20f, 10f, 20f)
            }
            Ico.REDO -> {
                poly(false, false, 15.5f, 4.5f, 20f, 9f, 15.5f, 13.5f)
                curve(20f, 9f, 11f, 9f, 11f, 9f, 9.5f, 9f); curve(9.5f, 9f, 5.5f, 9f, 3.5f, 11.5f, 3.5f, 15f)
                curve(3.5f, 15f, 3.5f, 18.5f, 6f, 20f, 9.5f, 20f); line(9.5f, 20f, 14f, 20f)
            }
            Ico.MORE -> { dot(12f, 5f, 2f); dot(12f, 12f, 2f); dot(12f, 19f, 2f) }
            Ico.FULL -> {
                poly(false, false, 4f, 9f, 4f, 4f, 9f, 4f); poly(false, false, 15f, 4f, 20f, 4f, 20f, 9f)
                poly(false, false, 20f, 15f, 20f, 20f, 15f, 20f); poly(false, false, 9f, 20f, 4f, 20f, 4f, 15f)
            }
            Ico.ARROW -> { line(12f, 20f, 12f, 5f); poly(false, false, 6f, 11f, 12f, 5f, 18f, 11f) }
            Ico.CHEV -> poly(false, false, 6f, 9f, 12f, 15f, 18f, 9f)
            Ico.TRASH -> {
                line(4f, 7f, 20f, 7f); poly(false, false, 9f, 7f, 9f, 4.5f, 15f, 4.5f, 15f, 7f)
                poly(true, true, 6f, 7f, 7.2f, 20.5f, 16.8f, 20.5f, 18f, 7f)
                line(10f, 10.5f, 10f, 17f); line(14f, 10.5f, 14f, 17f)
            }
            Ico.SAVE -> {
                poly(true, true, 4f, 4f, 17f, 4f, 20f, 7f, 20f, 20f, 4f, 20f)
                rect(7.5f, 4f, 15f, 9f); rect(7f, 13f, 17f, 20f)
            }
            Ico.EXPORT -> {
                poly(false, false, 4f, 14f, 4f, 20f, 20f, 20f, 20f, 14f)
                line(12f, 15.5f, 12f, 4f); poly(false, false, 7.5f, 8.5f, 12f, 4f, 16.5f, 8.5f)
            }
            Ico.FOLDER -> poly(true, true, 3f, 6.5f, 9.5f, 6.5f, 11.5f, 9f, 21f, 9f, 21f, 19.5f, 3f, 19.5f)
            Ico.PLAN2D -> {
                rect(3f, 3f, 21f, 21f, true); line(12f, 3f, 12f, 12f); line(3f, 13f, 15f, 13f); line(15f, 13f, 15f, 21f)
            }
            Ico.CUBE -> {
                poly(true, true, 12f, 3f, 20f, 7.5f, 20f, 16.5f, 12f, 21f, 4f, 16.5f, 4f, 7.5f)
                line(12f, 12f, 12f, 21f); line(12f, 12f, 4f, 7.5f); line(12f, 12f, 20f, 7.5f)
            }
            Ico.FACADE -> {
                rect(4f, 4.5f, 20f, 21f, true); rect(6.8f, 7.5f, 10.8f, 11.5f); rect(13.2f, 7.5f, 17.2f, 11.5f)
                rect(10.2f, 14.5f, 13.8f, 21f); line(2.5f, 21f, 21.5f, 21f)
            }
            Ico.ROOF -> {
                poly(true, true, 2f, 16f, 12f, 6f, 22f, 16f, 18.5f, 16f, 12f, 9.5f, 5.5f, 16f)
                rect(16f, 5f, 19f, 10f); line(2f, 20f, 22f, 20f)
            }
            Ico.ZOOM_IN -> {
                circle(10f, 10f, 6.5f, true); line(15f, 15f, 20.5f, 20.5f); line(10f, 7f, 10f, 13f); line(7f, 10f, 13f, 10f)
            }
            Ico.ZOOM_OUT -> {
                circle(10f, 10f, 6.5f, true); line(15f, 15f, 20.5f, 20.5f); line(7f, 10f, 13f, 10f)
            }
            Ico.FIT -> {
                poly(false, false, 4f, 9f, 4f, 4f, 9f, 4f); poly(false, false, 15f, 4f, 20f, 4f, 20f, 9f)
                poly(false, false, 20f, 15f, 20f, 20f, 15f, 20f); poly(false, false, 9f, 20f, 4f, 20f, 4f, 15f)
                circle(12f, 12f, 2.6f, true)
            }
            Ico.PLUS -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            Ico.MINUS -> line(5f, 12f, 19f, 12f)
            Ico.CHECK -> poly(false, false, 4.5f, 12.5f, 9.5f, 17.5f, 19.5f, 6.5f)
            Ico.SCAN -> {
                poly(true, true, 10f, 4f, 12f, 10f, 18f, 12f, 12f, 14f, 10f, 20f, 8f, 14f, 2f, 12f, 8f, 10f)
                poly(true, true, 18.5f, 3.5f, 19.4f, 6f, 22f, 6.9f, 19.4f, 7.8f, 18.5f, 10.3f, 17.6f, 7.8f, 15f, 6.9f, 17.6f, 6f)
            }
            Ico.FLIP -> {
                line(4f, 12f, 20f, 12f); poly(false, false, 8f, 8f, 4f, 12f, 8f, 16f); poly(false, false, 16f, 8f, 20f, 12f, 16f, 16f)
            }
            Ico.COPY -> { rect(8f, 8f, 20f, 20f, true, 1.5f); poly(false, false, 16f, 8f, 16f, 4f, 4f, 4f, 4f, 16f, 8f, 16f) }
            Ico.CLOSE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
            Ico.LEVELS -> {
                poly(true, true, 12f, 3f, 21f, 7.5f, 12f, 12f, 3f, 7.5f)
                poly(false, false, 3f, 12f, 12f, 16.5f, 21f, 12f); poly(false, false, 3f, 16.5f, 12f, 21f, 21f, 16.5f)
            }
            Ico.EDIT -> {
                poly(true, true, 4f, 20f, 5f, 15f, 16f, 4f, 20f, 8f, 9f, 19f)
                line(13.5f, 6.5f, 17.5f, 10.5f); line(5f, 15f, 9f, 19f)
            }
            Ico.TRANSFORM -> {
                // un carré qui tourne, avec sa flèche de rotation
                poly(true, true, 12f, 8.5f, 17.5f, 14f, 12f, 19.5f, 6.5f, 14f)
                curve(4f, 10f, 5f, 5.5f, 9f, 3f, 13f, 3.2f); curve(13f, 3.2f, 16.5f, 3.4f, 19f, 5.3f, 20f, 8f)
                poly(false, false, 16.5f, 8f, 20f, 8f, 20.3f, 4.2f)
            }
            Ico.DRAW -> {
                // une ligne brisée avec ses points
                poly(false, false, 3f, 17f, 9f, 8f, 14f, 15f, 21f, 6f)
                dot(3f, 17f, 1.8f); dot(9f, 8f, 1.8f); dot(14f, 15f, 1.8f); dot(21f, 6f, 1.8f)
            }
            Ico.TRIM -> {
                // un coin refermé, avec ses deux bouts marqués
                poly(false, false, 6f, 4f, 6f, 18f, 20f, 18f)
                line(3f, 4f, 9f, 4f); line(20f, 15f, 20f, 21f)
                line(6f, 18f, 3f, 21f)
            }
            Ico.BEAM -> {
                // une poutre posée sur deux appuis
                rect(3f, 7f, 21f, 13f, true); line(6f, 13f, 6f, 20f); line(18f, 13f, 18f, 20f); line(3f, 20f, 9f, 20f); line(15f, 20f, 21f, 20f)
            }
            Ico.RAIL -> {
                // main courante, poteaux et barreaux
                line(3f, 7f, 21f, 7f); line(3f, 19f, 21f, 19f)
                line(4.5f, 7f, 4.5f, 19f); line(19.5f, 7f, 19.5f, 19f)
                line(9f, 9f, 9f, 17f); line(12f, 9f, 12f, 17f); line(15f, 9f, 15f, 17f)
            }
            Ico.BALCONY -> {
                // une dalle en saillie avec son garde-corps
                poly(true, true, 3f, 16f, 21f, 16f, 21f, 19.5f, 3f, 19.5f)
                line(3f, 8f, 21f, 8f); line(3f, 8f, 3f, 16f); line(21f, 8f, 21f, 16f); line(9f, 10f, 9f, 16f); line(15f, 10f, 15f, 16f)
            }
            Ico.TERRACE -> {
                // un soleil au-dessus d'un sol dallé
                circle(17.5f, 6.5f, 2.6f, true)
                poly(true, true, 3f, 16f, 12f, 11f, 21f, 16f, 12f, 21f)
                line(7.5f, 13.5f, 16.5f, 18.5f); line(16.5f, 13.5f, 7.5f, 18.5f)
            }
            Ico.CEILING -> {
                // le plafond, une lampe qui en descend, le sol en dessous
                line(3f, 5f, 21f, 5f); line(12f, 5f, 12f, 9f)
                poly(true, true, 8.5f, 14f, 10.5f, 9f, 13.5f, 9f, 15.5f, 14f)
                line(3f, 20f, 21f, 20f)
            }
            Ico.SHAPES -> {
                // un cube et une sphère
                rect(3f, 10f, 13f, 20f, true); poly(false, false, 3f, 10f, 6.5f, 6.5f, 16.5f, 6.5f, 13f, 10f); line(13f, 20f, 16.5f, 16.5f); line(16.5f, 6.5f, 16.5f, 16.5f)
                circle(18f, 17.5f, 3.4f, true)
            }
            Ico.DOC -> {
                // une feuille avec son tableau
                poly(true, true, 6f, 3f, 14f, 3f, 19f, 8f, 19f, 21f, 6f, 21f)
                poly(false, false, 14f, 3f, 14f, 8f, 19f, 8f)
                line(9f, 12f, 16f, 12f); line(9f, 15f, 16f, 15f); line(9f, 18f, 13f, 18f)
            }
            Ico.CALQUES -> {
                // trois feuilles superposées
                poly(true, true, 12f, 3.5f, 21f, 8f, 12f, 12.5f, 3f, 8f)
                poly(false, false, 3f, 12f, 12f, 16.5f, 21f, 12f); poly(false, false, 3f, 16f, 12f, 20.5f, 21f, 16f)
            }
            Ico.SUN -> {
                // un soleil : disque et huit rayons
                circle(12f, 12f, 4.2f, true)
                for (k in 0 until 8) {
                    val a = k * Math.PI / 4
                    val ca = Math.cos(a).toFloat(); val sa = Math.sin(a).toFloat()
                    line(12f + ca * 7f, 12f + sa * 7f, 12f + ca * 10f, 12f + sa * 10f)
                }
            }
            Ico.FOUND -> {
                // un mur posé sur sa semelle, dans la terre
                rect(8.5f, 3f, 15.5f, 12f, true)
                rect(4f, 12f, 20f, 17f, true)
                line(7f, 19.5f, 5.5f, 21.5f); line(12f, 19.5f, 10.5f, 21.5f); line(17f, 19.5f, 15.5f, 21.5f)
            }
            Ico.TERRAIN -> {
                // une colline et ses courbes de niveau
                curve(2f, 19f, 6f, 19f, 8f, 6f, 12f, 6f, 16f, 6f, 18f, 19f, 22f, 19f)
                curve(6.5f, 19f, 8.5f, 19f, 9.5f, 11.5f, 12f, 11.5f, 14.5f, 11.5f, 15.5f, 19f, 17.5f, 19f)
                line(2f, 19f, 22f, 19f)
            }
            Ico.SECTION -> {
                // un trait de coupe : ligne en traits-points, bouts épaissis, flèches qui montrent le côté regardé
                line(2.5f, 17f, 8f, 17f); dot(11f, 17f, 1.1f); line(14f, 17f, 21.5f, 17f)
                line(3.5f, 17f, 3.5f, 6.5f); poly(true, true, 3.5f, 3.5f, 1.3f, 8f, 5.7f, 8f)
                line(20.5f, 17f, 20.5f, 6.5f); poly(true, true, 20.5f, 3.5f, 18.3f, 8f, 22.7f, 8f)
            }
            Ico.LOCK -> {
                // un cadenas
                rect(5.5f, 11f, 18.5f, 21f, true, 1.5f)
                poly(false, false, 8.5f, 11f, 8.5f, 7.5f, 10f, 4.8f, 12f, 3.8f, 14f, 4.8f, 15.5f, 7.5f, 15.5f, 11f)
                dot(12f, 16f, 1.6f)
            }
            Ico.GRID -> {
                rect(4f, 4f, 20f, 20f)
                line(4f, 9.3f, 20f, 9.3f); line(4f, 14.7f, 20f, 14.7f); line(9.3f, 4f, 9.3f, 20f); line(14.7f, 4f, 14.7f, 20f)
            }
            Ico.CORDEAU -> {
                // le cordeau : un repère ancien (en haut à gauche), le nouvel élément (en bas à droite) et le trait tendu qui les aligne
                rect(2.5f, 3.5f, 9f, 9.5f)
                rect(14.5f, 15f, 21f, 21f, true)
                line(11.2f, 6.5f, 12.8f, 6.5f); line(14.5f, 6.5f, 16f, 6.5f); dot(17.8f, 6.5f, 1.1f)
                line(17.8f, 8.8f, 17.8f, 10.2f); line(17.8f, 12.2f, 17.8f, 13.4f)
            }
            Ico.UNLOCK -> {
                // un cadenas ouvert
                rect(5.5f, 11f, 18.5f, 21f, true, 1.5f)
                poly(false, false, 8.5f, 11f, 8.5f, 7.5f, 10f, 4.8f, 12f, 3.8f, 14f, 4.8f, 15f, 6.2f)
                dot(12f, 16f, 1.6f)
            }
            Ico.ZONE -> {
                // un rectangle en pointillés avec un curseur : sélection par zone
                line(3f, 4f, 6.5f, 4f); line(9.5f, 4f, 13f, 4f); line(16f, 4f, 20f, 4f)
                line(3f, 4f, 3f, 7.5f); line(3f, 10.5f, 3f, 14f); line(3f, 17f, 3f, 20f)
                line(20f, 4f, 20f, 7.5f); line(20f, 10.5f, 20f, 12f)
                line(3f, 20f, 8f, 20f); line(11f, 20f, 13f, 20f)
                poly(true, true, 12f, 11f, 12f, 21f, 14.6f, 18.4f, 17f, 22f, 18.8f, 21f, 16.4f, 17.6f, 20f, 17.2f)
            }
            Ico.RULER -> {
                poly(true, true, 3f, 15f, 15f, 3f, 21f, 9f, 9f, 21f)
                line(6f, 12f, 7.8f, 13.8f); line(9f, 9f, 10.8f, 10.8f); line(12f, 6f, 13.8f, 7.8f)
                line(6f, 18f, 7.8f, 16.2f); line(10f, 18f, 11.4f, 16.6f)
            }
        }
    }
}
