package com.daniel.voice

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * « Corbeille de Daniel » : corbeille de l'appli pour les fichiers que la corbeille d'Android ne prend pas
 * (Android 9 et 10, ou documents et APK hors MediaStore). Un fichier supprimé y est déplacé, pas effacé ;
 * il se restaure à sa place d'origine pendant [KEEP_DAYS] jours, puis il est effacé pour de bon.
 * Un fichier `.nomedia` cache le dossier de la galerie. Tout reste sur le téléphone.
 * Les opérations travaillent sur un dossier [dir] donné : testables sur la JVM.
 */
object DanielTrash {

    const val FOLDER = "Corbeille de Daniel"
    const val KEEP_DAYS = 30
    const val KEEP_MS = KEEP_DAYS * 86_400_000L
    private const val INDEX = "corbeille.json"

    data class Item(
        val id: String, val name: String, val originalPath: String, val storedName: String,
        val size: Long, val trashedAt: Long
    ) {
        /** Date après laquelle le fichier est effacé pour de bon. */
        val expiresAt get() = trashedAt + KEEP_MS
        val originalFolder get() = originalPath.substringBeforeLast('/', "")
    }

    /** Dossier de la corbeille à la racine du stockage interne (null s'il ne peut pas être créé). */
    @Suppress("DEPRECATION")
    fun dir(ctx: Context): File? {
        val candidates = listOfNotNull(
            try { File(Environment.getExternalStorageDirectory(), FOLDER) } catch (_: Exception) { null },
            ctx.getExternalFilesDir(FOLDER),
        )
        return candidates.firstOrNull { d ->
            try {
                (d.isDirectory || d.mkdirs()) && d.canWrite() && File(d, ".nomedia").let { it.exists() || it.createNewFile() }
            } catch (_: Exception) {
                false
            }
        }
    }

    @Synchronized
    fun list(dir: File): List<Item> = load(dir).filter { File(dir, it.storedName).exists() }.sortedByDescending { it.trashedAt }

    /** Déplace [src] dans la corbeille. Renvoie l'élément, ou null si le fichier n'a pas pu être déplacé (il n'est alors pas touché). */
    @Synchronized
    fun moveToTrash(dir: File, src: File, now: Long = System.currentTimeMillis()): Item? {
        if (!src.isFile) return null
        if (src.absolutePath.startsWith(dir.absolutePath + "/")) return null
        val id = "t$now" + "_" + (0..9999).random()
        val stored = "$id-${src.name}"
        val dest = File(dir, stored)
        val size = src.length()
        val moved = try {
            src.renameTo(dest) || (copyVerified(src, dest) && (src.delete() || run { dest.delete(); false }))
        } catch (_: Exception) {
            dest.delete(); false
        }
        if (!moved) return null
        val item = Item(id, src.name, src.absolutePath, stored, size, now)
        save(dir, load(dir) + item)
        return item
    }

    /** Remet le fichier à sa place d'origine (avec « (restauré) » si un fichier du même nom y est revenu). Renvoie le chemin final. */
    @Synchronized
    fun restore(dir: File, id: String): File? {
        val all = load(dir)
        val item = all.firstOrNull { it.id == id } ?: return null
        val stored = File(dir, item.storedName)
        if (!stored.exists()) { save(dir, all - item); return null }
        val origin = File(item.originalPath)
        origin.parentFile?.mkdirs()
        var target = origin
        if (target.exists()) {
            val base = item.name.substringBeforeLast('.', item.name)
            val ext = item.name.substringAfterLast('.', "").let { if (it.isEmpty() || it == item.name) "" else ".$it" }
            var n = 1
            do {
                target = File(origin.parentFile, if (n == 1) "$base (restauré)$ext" else "$base (restauré $n)$ext")
                n++
            } while (target.exists())
        }
        val ok = try {
            stored.renameTo(target) || (copyVerified(stored, target) && stored.delete())
        } catch (_: Exception) {
            false
        }
        if (!ok) return null
        save(dir, all - item)
        return target
    }

    /** Efface définitivement un élément de la corbeille (à n'appeler qu'après confirmation de l'utilisateur). */
    @Synchronized
    fun deleteForever(dir: File, id: String): Boolean {
        val all = load(dir)
        val item = all.firstOrNull { it.id == id } ?: return false
        val f = File(dir, item.storedName)
        val ok = !f.exists() || f.delete()
        if (ok) save(dir, all - item)
        return ok
    }

    /** Efface ce qui a dépassé [KEEP_DAYS] jours. Renvoie le nombre de fichiers effacés. */
    @Synchronized
    fun purgeExpired(dir: File, now: Long = System.currentTimeMillis()): Int {
        val all = load(dir)
        val (old, keep) = all.partition { now >= it.expiresAt }
        val failed = ArrayList<Item>()
        for (it in old) {
            val f = File(dir, it.storedName)
            if (f.exists() && !f.delete()) failed += it
        }
        if (old.isNotEmpty()) save(dir, keep + failed)
        return old.size - failed.size
    }

    private fun copyVerified(src: File, dest: File): Boolean {
        src.inputStream().use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
        if (dest.length() == src.length()) return true
        dest.delete()
        return false
    }

    private fun load(dir: File): List<Item> = try {
        val f = File(dir, INDEX)
        if (!f.exists()) emptyList() else {
            val a = JSONArray(f.readText())
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val stored = o.optString("stored")
                if (stored.isBlank() || stored.contains('/') || stored.contains("..")) null
                else Item(o.optString("id"), o.optString("name"), o.optString("path"), stored, o.optLong("size"), o.optLong("at"))
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun save(dir: File, items: List<Item>) {
        val a = JSONArray()
        items.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("path", it.originalPath).put("stored", it.storedName)
                .put("size", it.size).put("at", it.trashedAt))
        }
        val tmp = File(dir, "$INDEX.tmp")
        tmp.writeText(a.toString())
        if (!tmp.renameTo(File(dir, INDEX))) { File(dir, INDEX).writeText(a.toString()); tmp.delete() }
    }
}
