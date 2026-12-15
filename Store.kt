package com.archiplan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import java.io.File

/** Projet actuellement ouvert (pour l'enregistrement automatique quand l'application passe en arrière-plan). */
object Session {
    var name: String? = null
    var project: Project? = null
    fun saveNow(ctx: Context) {
        val n = name; val p = project
        if (n != null && p != null) Store.save(ctx, n, p)
    }
}

/** Un projet = un dossier : le plan, son aperçu, et les images ajoutées par l'utilisateur (plans, captures). */
object Store {
    private fun root(ctx: Context): File = File(ctx.filesDir, "projets").apply { mkdirs() }
    fun dir(ctx: Context, name: String): File = File(root(ctx), name)

    fun clean(raw: String): String {
        var s = raw.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (s.length > 40) s = s.take(40)
        return s
    }

    /** (nom, date de dernière modification), du plus récent au plus ancien. */
    fun list(ctx: Context): List<Pair<String, Long>> {
        val dirs = root(ctx).listFiles() ?: return emptyList()
        return dirs.filter { it.isDirectory }
            .map { d -> val j = File(d, "plan.json"); d.name to (if (j.exists()) j.lastModified() else d.lastModified()) }
            .sortedByDescending { it.second }
    }

    fun create(ctx: Context, raw: String): String {
        var base = clean(raw)
        if (base.isEmpty()) base = "Projet"
        var name = base; var i = 2
        while (dir(ctx, name).exists()) { name = "$base ($i)"; i++ }
        dir(ctx, name).mkdirs()
        save(ctx, name, Project())
        return name
    }

    fun save(ctx: Context, name: String, p: Project) {
        val d = dir(ctx, name); d.mkdirs()
        File(d, "plan.json").writeText(p.toJson())
        try {
            File(d, "plan2d.png").outputStream().use { Export.planBitmap(p).compress(Bitmap.CompressFormat.PNG, 90, it) }
        } catch (e: Exception) { }
    }

    fun load(ctx: Context, name: String): Project {
        val p = Project()
        val f = File(dir(ctx, name), "plan.json")
        if (f.exists()) { try { p.fromJson(f.readText()) } catch (e: Exception) { } }
        return p
    }

    fun delete(ctx: Context, name: String) { dir(ctx, name).deleteRecursively() }

    fun thumb(ctx: Context, name: String): Bitmap? {
        val f = File(dir(ctx, name), "plan2d.png")
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inSampleSize = 4 }
        return BitmapFactory.decodeFile(f.path, o)
    }

    // ---- images du projet (plans dessinés, captures d'écran…) ----
    private fun imagesDir(ctx: Context, name: String): File = File(dir(ctx, name), "images").apply { mkdirs() }

    /** Noms des images du projet, de la plus ancienne à la plus récente. */
    fun images(ctx: Context, name: String): List<String> {
        val l = imagesDir(ctx, name).listFiles() ?: return emptyList()
        return l.filter { it.isFile && it.name.endsWith(".jpg") }.sortedBy { it.lastModified() }.map { it.name }
    }

    /** Ajoute une image choisie par l'utilisateur (réduite si elle est très grande). Retourne son nom, ou null. */
    fun addImage(ctx: Context, name: String, uri: Uri): String? {
        return try {
            val cr = ctx.contentResolver
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var ss = 1
            val big = maxOf(o.outWidth, o.outHeight)
            while (big / ss > 2400) ss *= 2
            val o2 = BitmapFactory.Options().apply { inSampleSize = ss }
            val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) } ?: return null
            var rot = 0
            try {
                cr.openInputStream(uri)?.use {
                    val ex = android.media.ExifInterface(it)
                    rot = when (ex.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 }
                }
            } catch (e: Exception) { }
            val m = Matrix(); if (rot != 0) m.postRotate(rot.toFloat())
            val turned = if (rot != 0) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true) else bmp
            val flat = Bitmap.createBitmap(turned.width, turned.height, Bitmap.Config.ARGB_8888)
            val cv = Canvas(flat); cv.drawColor(Color.WHITE); cv.drawBitmap(turned, 0f, 0f, null)
            val d = imagesDir(ctx, name)
            var n = 1
            while (File(d, "image_$n.jpg").exists()) n++
            val f = File(d, "image_$n.jpg")
            f.outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            f.name
        } catch (e: Exception) { null }
    }

    fun loadImage(ctx: Context, name: String, file: String): Bitmap? =
        try { BitmapFactory.decodeFile(File(imagesDir(ctx, name), file).path) } catch (e: Exception) { null }

    fun thumbImage(ctx: Context, name: String, file: String): Bitmap? =
        try { BitmapFactory.decodeFile(File(imagesDir(ctx, name), file).path, BitmapFactory.Options().apply { inSampleSize = 4 }) } catch (e: Exception) { null }

    fun deleteImage(ctx: Context, name: String, file: String) { File(imagesDir(ctx, name), file).delete() }
}
