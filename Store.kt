package com.archiplan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

/** Un projet = un dossier : projets/<nom>/plan.json (+ plan2d.png, l'aperçu du plan 2D). */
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
}
