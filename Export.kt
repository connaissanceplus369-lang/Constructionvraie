package com.archiplan

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Environment
import android.provider.MediaStore

object Export {
    private const val W = 1800
    private const val H = 1300

    private fun bmp(draw: (Canvas, Float, Float) -> Unit, title: String): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        draw(c, W.toFloat(), H.toFloat())
        c.drawText(title, 40f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF263238.toInt(); textSize = 44f; isFakeBoldText = true })
        return b
    }

    /** Niveaux qui contiennent quelque chose (au moins le niveau affiché). */
    fun usedLevels(p: Project): List<Int> {
        val l = (p.lvMin..p.lvMax).filter { p.levelCount(it) > 0 }
        return if (l.isEmpty()) listOf(p.level) else l
    }

    /** Dessine le plan d'un niveau, puis remet le niveau affiché comme avant. */
    private fun drawLevel(p: Project, k: Int, c: Canvas, w: Float, h: Float) {
        val old = p.level; val oldEdit = p.terrainEdit
        p.level = k; p.terrainEdit = false                       // l'image exportée ne montre jamais le maillage de retouche du terrain
        try { val (s, ox, oy) = Render.fitPlan(p, w, h); Render.plan(c, p, w, h, s, ox, oy) } finally { p.level = old; p.terrainEdit = oldEdit }
    }

    fun planBitmap(p: Project, level: Int = p.level, named: Boolean = false) =
        bmp({ c, w, h -> drawLevel(p, level, c, w, h) }, if (named) "Plan 2D – " + levelName(level) else "Plan 2D")
    /** Page « Piquetage » d'un niveau : plan avec les piquets et fiche des distances à reporter sur le terrain. */
    private fun drawPegSheet(p: Project, k: Int, c: Canvas, w: Float, h: Float) {
        val old = p.level
        p.level = k
        try { Render.pegSheet(c, p, w, h) } finally { p.level = old }
    }

    fun view3dBitmap(p: Project, cam: Cam3D, dims: Int = 0, texts: Boolean = true, pegs: Boolean = true) = bmp({ c, w, h -> Render.view3d(c, p, w, h, cam, dims, texts, pegs) }, "Vue 3D")
    fun facadeBitmap(p: Project, name: String, yaw: Float) = bmp({ c, w, h -> Render.view3d(c, p, w, h, yaw, 0f, 1f, true) }, "Façade $name")

    /** Coupe (A–A…) ou élévation : le dessin technique en image. */
    fun coupeBitmap(p: Project, k: Coupe) = bmp({ c, w, h -> CoupesDessin.coupe(c, p, k, w, h) }, "")
    fun elevationBitmap(p: Project, cote: Int) = bmp({ c, w, h -> CoupesDessin.elevation(c, p, cote, w, h) }, "")

    fun savePng(ctx: Context, b: Bitmap, name: String, folder: String): Boolean {
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${folder}_${name}_${System.currentTimeMillis()}.png")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ConceptionDePlan/" + folder)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return true
    }

    fun savePdf(ctx: Context, p: Project, cam: Cam3D, folder: String, only2D: Boolean = false): Boolean {
        val pw = 842; val ph = 595
        val pages = mutableListOf<Pair<String, (Canvas, Float, Float) -> Unit>>()
        val lvs = usedLevels(p)
        for (k in lvs) pages += (if (lvs.size > 1) "Plan 2D – " + levelName(k) else "Plan 2D") to { c: Canvas, w: Float, h: Float -> drawLevel(p, k, c, w, h) }
        // une page « Piquetage » par niveau qui a des piquets ; les axes (valables pour tout le bâtiment) en ont une seule s'il n'y a aucun piquet
        val pegLevels = lvs.filter { k -> p.pegs.any { it.lv == k } }.ifEmpty { if (p.axes.isNotEmpty()) listOf(lvs.first()) else emptyList() }
        for (k in pegLevels) pages += ("Piquetage" + (if (pegLevels.size > 1) " – " + levelName(k) else "")) to { c: Canvas, w: Float, h: Float -> drawPegSheet(p, k, c, w, h) }
        if (!only2D) pages += "Vue 3D" to { c: Canvas, w: Float, h: Float -> Render.view3d(c, p, w, h, cam) }
        if (!only2D) for ((n, a) in FACADES) pages += "Façade $n" to { c: Canvas, w: Float, h: Float -> Render.view3d(c, p, w, h, a, 0f, 1f, true) }
        if (!only2D) for (k in p.coupes.toList()) pages += Coupes.titreCoupe(k) to { c: Canvas, w: Float, h: Float -> CoupesDessin.coupe(c, p, k, w, h) }
        val doc = PdfDocument()
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF263238.toInt(); textSize = 22f; isFakeBoldText = true }
        pages.forEachIndexed { i, (title, draw) ->
            val pg = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
            val c = pg.canvas
            c.drawColor(Color.WHITE)
            c.drawText("Conception de Plan – $title", 30f, 34f, tp)
            c.save(); c.translate(0f, 50f); c.clipRect(0f, 0f, pw.toFloat(), ph - 50f)
            draw(c, pw.toFloat(), ph - 50f)
            c.restore()
            doc.finishPage(pg)
        }
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${folder}_${if (only2D) "plan2D" else "projet"}_${System.currentTimeMillis()}.pdf")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ConceptionDePlan/" + folder)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) }
        doc.close()
        return true
    }

    /** Date du jour, écrite dans le cartouche : « 26/12/2026 ». */
    fun dateDuJour(): String = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE).format(java.util.Date())

    /** Aperçu d'une feuille du dossier (numéro à partir de 0), à l'écran. */
    fun dossierBitmap(p: Project, nom: String, o: DossierOpt, index: Int, largeur: Int = 1400): Bitmap? {
        val fs = Dossier.feuilles(p, nom, o)
        if (index !in fs.indices) return null
        val (pw, ph) = Dossier.taille(o.papier)
        val k = largeur.toFloat() / pw
        val b = Bitmap.createBitmap(largeur, (ph * k).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(k, k)
        fs[index].trace(c, index + 1, fs.size)
        return b
    }

    /** Dossier du plan : une feuille par niveau à l'échelle, tableaux, cartouche. PDF en A4 ou A3 dans Téléchargements/ConceptionDePlan/<projet>. */
    fun saveDossier(ctx: Context, p: Project, nom: String, o: DossierOpt, folder: String): Boolean {
        val (pw, ph) = Dossier.taille(o.papier)
        val fs = Dossier.feuilles(p, nom, o)
        if (fs.isEmpty()) return false
        val doc = PdfDocument()
        try {
            fs.forEachIndexed { i, f ->
                val pg = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                f.trace(pg.canvas, i + 1, fs.size)
                doc.finishPage(pg)
            }
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${folder}_dossier_${System.currentTimeMillis()}.pdf")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ConceptionDePlan/" + folder)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return false
            ctx.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) }
            return true
        } finally {
            doc.close()
        }
    }

    /** Copie de sauvegarde du plan (fichier .json) dans Téléchargements/ConceptionDePlan/<projet>. */
    fun saveJson(ctx: Context, p: Project, folder: String): Boolean {
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${folder}_plan_${System.currentTimeMillis()}.json")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ConceptionDePlan/" + folder)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(p.toJson().toByteArray()) }
        return true
    }
}
