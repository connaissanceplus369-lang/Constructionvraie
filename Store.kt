package com.archiplan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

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

    // ---- sauvegarde complète et ouverture d'un projet enregistré ----

    /** Résultat de l'ouverture d'une sauvegarde : les projets ajoutés, ou la raison pour laquelle rien n'a pu l'être. */
    class Imported(val names: List<String>, val error: String? = null)

    private fun nomLibre(ctx: Context, raw: String): String {
        var base = clean(raw)
        if (base.isEmpty()) base = "Projet"
        var name = base; var i = 2
        while (dir(ctx, name).exists()) { name = "$base ($i)"; i++ }
        return name
    }

    /** Nom d'un projet d'après le nom du fichier : « Maison_plan_1735000000000.json » devient « Maison ». */
    fun nomDepuisFichier(file: String?): String {
        var s = (file ?: "").trim()
        val dot = s.lastIndexOf('.')
        if (dot > 0 && s.length - dot <= 6) s = s.substring(0, dot)
        s = s.replace(Regex("_plan_\\d{8,}$"), "")
        return clean(s)
    }

    private fun planLisible(txt: String): Project? = try {
        val t = txt.removePrefix("\uFEFF")
        val j = JSONObject(t)
        if (!j.has("walls")) null else Project().also { it.fromJson(t) }
    } catch (e: Exception) { null }

    private const val MAX_IMPORT = 400L * 1024 * 1024
    private val IMG_OK = Regex("^[A-Za-z0-9_.-]{1,60}\\.jpg$", RegexOption.IGNORE_CASE)

    /**
     * Ouvre une sauvegarde : le plan d'un projet (copie de sauvegarde du plan) ou une sauvegarde complète (plans et images).
     * Rien n'est jamais écrasé : si le nom est déjà pris, le projet ajouté prend « (2) », « (3) »…
     */
    fun importer(ctx: Context, input: InputStream, fichier: String?): Imported {
        val inp = BufferedInputStream(input)
        return try {
            inp.mark(8)
            val b0 = inp.read(); val b1 = inp.read()
            inp.reset()
            if (b0 == 'P'.code && b1 == 'K'.code) importerArchive(ctx, inp, fichier) else importerPlan(ctx, inp, fichier)
        } catch (e: Exception) {
            Imported(emptyList(), "Ce fichier n'a pas pu être ouvert. Choisissez un projet enregistré avec Conception de Plan.")
        }
    }

    private fun importerPlan(ctx: Context, inp: InputStream, fichier: String?): Imported {
        val txt = String(inp.readBytes(), Charsets.UTF_8)
        val p = planLisible(txt) ?: return Imported(emptyList(), "Ce fichier n'est pas un projet de Conception de Plan.")
        val nm = nomLibre(ctx, nomDepuisFichier(fichier))
        dir(ctx, nm).mkdirs()
        save(ctx, nm, p)
        return Imported(listOf(nm))
    }

    private fun importerArchive(ctx: Context, inp: InputStream, fichier: String?): Imported {
        val stage = File(ctx.filesDir, "ouverture_en_cours")
        stage.deleteRecursively(); stage.mkdirs()
        try {
            val dossiers = LinkedHashMap<String, File>()          // nom du projet dans l'archive -> dossier temporaire
            var total = 0L
            ZipInputStream(inp).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    if (e.isDirectory) continue
                    val parts = e.name.replace('\\', '/').split('/').filter { it.isNotEmpty() }
                    if (parts.any { it == ".." || it == "." }) continue
                    val proj: String; val rest: List<String>
                    when {
                        parts.size >= 2 && parts[0] != "images" -> { proj = parts[0]; rest = parts.drop(1) }
                        else -> { proj = ""; rest = parts }
                    }
                    val cible: File = when {
                        rest.size == 1 && rest[0] == "plan.json" -> File(dossiers.getOrPut(proj) { File(stage, "p${dossiers.size}").apply { mkdirs() } }, "plan.json")
                        rest.size == 2 && rest[0] == "images" && IMG_OK.matches(rest[1]) ->
                            File(File(dossiers.getOrPut(proj) { File(stage, "p${dossiers.size}").apply { mkdirs() } }, "images").apply { mkdirs() }, rest[1])
                        else -> continue
                    }
                    FileOutputStream(cible).use { os ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = zin.read(buf); if (n < 0) break
                            total += n
                            if (total > MAX_IMPORT) throw IllegalStateException("trop gros")
                            os.write(buf, 0, n)
                        }
                    }
                }
            }
            val ajoutes = ArrayList<String>()
            for ((proj, d) in dossiers) {
                val f = File(d, "plan.json")
                val p = if (f.exists()) planLisible(f.readText(Charsets.UTF_8)) else null
                if (p == null) continue
                val nm = nomLibre(ctx, if (proj.isNotEmpty()) proj else nomDepuisFichier(fichier))
                val dest = dir(ctx, nm); dest.mkdirs()
                File(d, "images").takeIf { it.isDirectory }?.copyRecursively(File(dest, "images"), overwrite = false)
                save(ctx, nm, p)
                ajoutes.add(nm)
            }
            return if (ajoutes.isEmpty()) Imported(emptyList(), "Cette sauvegarde ne contient aucun projet lisible.") else Imported(ajoutes)
        } finally {
            stage.deleteRecursively()
        }
    }

    /** Écrit une sauvegarde complète (plans et images) des projets demandés, ou de tous. Retourne le nombre de projets écrits. */
    fun sauvegarder(ctx: Context, noms: List<String>?, out: OutputStream): Int {
        val zos = ZipOutputStream(out)
        zos.setLevel(1)
        var n = 0
        for (nm in noms ?: list(ctx).map { it.first }) {
            val d = dir(ctx, nm)
            if (!d.isDirectory) continue
            val p = load(ctx, nm)
            zos.putNextEntry(ZipEntry("$nm/plan.json")); zos.write(p.toJson().toByteArray(Charsets.UTF_8)); zos.closeEntry()
            for (img in images(ctx, nm)) {
                val f = File(File(d, "images"), img)
                if (!f.isFile) continue
                zos.putNextEntry(ZipEntry("$nm/images/$img")); f.inputStream().use { it.copyTo(zos) }; zos.closeEntry()
            }
            n++
        }
        zos.finish(); zos.flush()
        return n
    }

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
