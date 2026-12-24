package com.archiplan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** Projet actuellement ouvert (enregistrement automatique : régulier, et quand l'application passe en arrière-plan). */
object Session {
    var name: String? = null
    var project: Project? = null
    private var lastHash = 0

    /** À appeler à l'ouverture d'un projet : ce qui est déjà sur le disque n'a pas besoin d'être réécrit. */
    fun opened(nm: String, p: Project) { name = nm; project = p; lastHash = p.toJson().hashCode() }
    fun closed() { name = null; project = null; lastHash = 0 }

    /** Enregistrement complet (plan + aperçu) : à la sortie de l'application ou du projet. */
    fun saveNow(ctx: Context) {
        val n = name; val p = project
        if (n != null && p != null) { Store.save(ctx, n, p); lastHash = p.toJson().hashCode() }
    }

    /** Enregistrement régulier et discret : seulement si le plan a changé depuis le dernier enregistrement. */
    fun autosave(ctx: Context): Boolean {
        val n = name; val p = project ?: return false
        if (n == null) return false
        val h = p.toJson().hashCode()
        if (h == lastHash) return false
        Store.save(ctx, n, p, withThumb = false)
        lastHash = h
        return true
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

    private fun libFile(ctx: Context): File = File(ctx.filesDir, "bibliotheque.json")

    /** Charge « Mes objets » (la bibliothèque personnelle, commune à tous les projets). Un fichier absent ou abîmé donne une bibliothèque vide. */
    fun loadLibrary(ctx: Context) {
        try {
            val f = libFile(ctx)
            if (f.exists()) Library.fromJson(f.readText()) else Library.items.clear()
        } catch (e: Exception) { Library.items.clear() }
    }

    /** Enregistre « Mes objets » sans jamais abîmer la version précédente. */
    fun saveLibrary(ctx: Context) {
        try { ecrireSur(libFile(ctx), Library.toJson()) } catch (e: Exception) { }
    }

    /** Message à montrer à la personne après l'ouverture d'un projet (null = tout s'est bien passé). */
    var note: String? = null

    private const val SAFE_DELAY = 2 * 60 * 1000L     // la copie de secours est renouvelée au plus toutes les 2 minutes

    private fun lisible(txt: String): Boolean = try { JSONObject(txt); true } catch (e: Exception) { false }

    /** Écriture « tout ou rien » : le plan est écrit dans un fichier voisin, puis mis à la place de l'ancien d'un seul coup.
     *  Si le téléphone s'éteint en plein enregistrement, l'ancien plan reste intact. */
    private fun ecrireSur(f: File, txt: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        FileOutputStream(tmp).use { os ->
            os.write(txt.toByteArray(Charsets.UTF_8)); os.flush()
            try { os.fd.sync() } catch (e: Exception) { }
        }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) { f.writeText(txt); tmp.delete() } }
    }

    /** Garde l'ancienne version du plan comme copie de secours, mais seulement si elle est lisible. */
    private fun garderCopie(d: File) {
        val f = File(d, "plan.json"); val b = File(d, "plan.bak")
        if (!f.exists()) return
        if (b.exists() && System.currentTimeMillis() - b.lastModified() < SAFE_DELAY) return
        try {
            val old = f.readText()
            if (lisible(old)) ecrireSur(b, old)
        } catch (e: Exception) { }
    }

    fun save(ctx: Context, name: String, p: Project, withThumb: Boolean = true) {
        val d = dir(ctx, name); d.mkdirs()
        val txt = p.toJson()
        garderCopie(d)
        ecrireSur(File(d, "plan.json"), txt)
        if (!withThumb) return
        try {
            File(d, "plan2d.png").outputStream().use { Export.planBitmap(p).compress(Bitmap.CompressFormat.PNG, 90, it) }
        } catch (e: Exception) { }
    }

    private fun lire(f: File): Project? {
        if (!f.exists()) return null
        return try { val p = Project(); p.fromJson(f.readText()); p } catch (e: Exception) { null }
    }

    /** Garde un exemplaire du fichier abîmé pour qu'il ne soit jamais écrasé par un plan vide. */
    private fun garderAbime(d: File) {
        val f = File(d, "plan.json")
        if (!f.exists() || f.length() == 0L) return
        var n = 1
        var dest = File(d, "plan_abime.json")
        while (dest.exists()) { n++; dest = File(d, "plan_abime_$n.json") }
        try { f.copyTo(dest) } catch (e: Exception) { }
    }

    fun load(ctx: Context, name: String): Project {
        note = null
        val d = dir(ctx, name)
        File(d, "plan.json.tmp").delete()
        val f = File(d, "plan.json"); val b = File(d, "plan.bak")
        if (!f.exists() && !b.exists()) return Project()
        lire(f)?.let { return it }
        // le plan est illisible : on essaie la copie de secours
        val back = lire(b)
        garderAbime(d)
        if (back != null) {
            note = "Le plan n'a pas pu être relu : la dernière copie de secours a été restaurée."
            return back
        }
        note = "Le plan n'a pas pu être relu. Le fichier a été conservé dans le dossier du projet."
        return Project()
    }

    /** Renomme un projet. Retourne le nouveau nom, ou null si le nom est vide ou déjà pris. */
    fun rename(ctx: Context, old: String, raw: String): String? {
        val nn = clean(raw)
        if (nn.isEmpty()) return null
        if (nn == old) return old
        val dest = dir(ctx, nn)
        if (dest.exists()) return null
        return if (dir(ctx, old).renameTo(dest)) nn else null
    }

    /** Fait une copie complète d'un projet (plan, aperçu, images) sous le nom « X (copie) ». Retourne le nom de la copie, ou null. */
    fun duplicate(ctx: Context, name: String): String? {
        val src = dir(ctx, name)
        if (!src.exists()) return null
        val base = clean(name).take(30) + " (copie"
        var nn = "$base)"; var i = 2
        while (dir(ctx, nn).exists()) { nn = "$base $i)"; i++ }
        return try {
            src.copyRecursively(dir(ctx, nn), overwrite = false)
            File(dir(ctx, nn), "plan.json").setLastModified(System.currentTimeMillis())
            nn
        } catch (e: Exception) { dir(ctx, nn).deleteRecursively(); null }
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
