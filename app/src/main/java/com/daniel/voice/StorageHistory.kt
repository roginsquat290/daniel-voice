package com.daniel.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Le journal des rangements : chaque action exécutée par « Ranger mes fichiers » ou par l'explorateur de fichiers
 * (date, demande, chaque fichier avec son ancien et son nouveau dossier, résultat). Stocké en privé sur le téléphone
 * (fichier JSON dans le dossier de l'application). Il permet d'annuler un rangement et de restaurer une suppression
 * passée par la corbeille d'Android ou par la « Corbeille de Daniel » (30 jours).
 */
object StorageHistory {

    const val OK = "ok"
    const val FAILED = "failed"
    const val TRASHED = "trashed"
    const val DELETED = "deleted"
    const val RESTORED = "restored"
    const val UNDONE = "undone"
    const val UNDO_FAILED = "undo_failed"

    /** [FileRecord.uri] d'un fichier mis dans la « Corbeille de Daniel » : ce préfixe, puis son identifiant dans [DanielTrash]. */
    private const val BIN = "corbeille:"

    /** Identifiant dans la « Corbeille de Daniel » ; null si le fichier est dans celle d'Android. */
    fun binId(f: FileRecord): String? = f.uri?.takeIf { it.startsWith(BIN) }?.removePrefix(BIN)

    /** Durée pendant laquelle Android garde un fichier dans la corbeille. */
    const val TRASH_DAYS = 30
    private const val MAX_ENTRIES = 300
    private const val FILE_NAME = "storage_history.json"

    /**
     * Un fichier touché. [fromRel] : dossier d'origine (« DCIM/Screenshots/ »), [toRel] : dossier d'arrivée (null pour une
     * suppression), [newName] : nom final si Android a dû le changer (doublon).
     */
    data class FileRecord(
        val uri: String?, val name: String, val fromRel: String, val toRel: String?, val newName: String?,
        val size: Long, val mime: String, val media: Boolean, val result: String
    ) {
        /** Le fichier est-il actuellement à sa place d'arrivée ? */
        val atDestination get() = toRel != null && (result == OK || result == UNDO_FAILED)
        val currentRel get() = if (atDestination) toRel!! else fromRel
        val currentName get() = if (atDestination) newName ?: name else name
    }

    /** [op] : move (rangement) ou delete (suppression). */
    data class Entry(
        val id: String, val time: Long, val request: String, val title: String, val op: String,
        val files: List<FileRecord>, val undoneAt: Long = 0, val restoredAt: Long = 0
    ) {
        val moved get() = files.count { it.toRel != null && it.result != FAILED }
        val failed get() = files.count { it.result == FAILED }
        val trashed get() = files.count { it.result == TRASHED }
        val deleted get() = files.count { it.result == DELETED }
        val destinations get() = files.filter { it.atDestination }.mapNotNull { it.toRel?.trimEnd('/') }.distinct().sorted()
    }

    /** Un retour en arrière : remettre [name] de [from] vers son dossier d'origine [to]. */
    data class UndoStep(val index: Int, val uri: String?, val name: String, val from: String, val to: String, val media: Boolean)

    // ------------------------------------------------------------------ logique pure (testée)

    /** Fichiers d'un rangement qu'on peut remettre à leur place d'origine. */
    fun undoPlan(e: Entry): List<UndoStep> = e.files.withIndex()
        .filter { (_, f) -> f.result == OK && f.toRel != null && f.fromRel.isNotBlank() && !f.fromRel.trimEnd('/').equals(f.toRel.trimEnd('/'), true) }
        .map { (i, f) -> UndoStep(i, f.uri, f.currentName, f.toRel!!, f.fromRel, f.media) }

    /** Fichiers d'une suppression encore dans une corbeille (moins de 30 jours). */
    fun restorePlan(e: Entry, now: Long = System.currentTimeMillis()): List<Int> =
        if (now - e.time >= TRASH_DAYS * 86_400_000L) emptyList()
        else e.files.withIndex().filter { (_, f) -> f.result == TRASHED && f.uri != null }.map { it.index }

    /** Enregistre le résultat d'une annulation : [results] index du fichier -> réussi. */
    fun applyUndo(e: Entry, results: Map<Int, Boolean>, now: Long = System.currentTimeMillis()): Entry {
        if (results.isEmpty()) return e
        val files = e.files.mapIndexed { i, f -> results[i]?.let { ok -> f.copy(result = if (ok) UNDONE else UNDO_FAILED) } ?: f }
        return e.copy(files = files, undoneAt = if (results.values.any { it }) now else e.undoneAt)
    }

    /** Enregistre une restauration depuis la corbeille. */
    fun applyRestore(e: Entry, indexes: List<Int>, ok: Boolean, now: Long = System.currentTimeMillis()): Entry {
        if (!ok || indexes.isEmpty()) return e
        val set = indexes.toSet()
        return e.copy(files = e.files.mapIndexed { i, f -> if (i in set) f.copy(result = RESTORED) else f }, restoredAt = now)
    }

    /** Clés « dossier/nom » (en minuscules) des fichiers actuellement à la place où Daniel les a mis -> entrée du journal. */
    fun touchedIndex(entries: List<Entry>): Map<String, String> {
        val out = HashMap<String, String>()
        // du plus ancien au plus récent : le dernier rangement l'emporte
        entries.sortedBy { it.time }.forEach { e ->
            e.files.filter { it.atDestination }.forEach { f -> out[key(f.currentRel, f.currentName)] = e.id }
        }
        return out
    }

    fun key(relPath: String, name: String) = (relPath.trimEnd('/') + "/" + name).lowercase()

    fun toJson(entries: List<Entry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            val files = JSONArray()
            e.files.forEach { f ->
                files.put(JSONObject().apply {
                    put("uri", f.uri ?: JSONObject.NULL); put("name", f.name); put("from", f.fromRel)
                    put("to", f.toRel ?: JSONObject.NULL); put("newName", f.newName ?: JSONObject.NULL)
                    put("size", f.size); put("mime", f.mime); put("media", f.media); put("result", f.result)
                })
            }
            arr.put(JSONObject().apply {
                put("id", e.id); put("time", e.time); put("request", e.request); put("title", e.title); put("op", e.op)
                put("undoneAt", e.undoneAt); put("restoredAt", e.restoredAt); put("files", files)
            })
        }
        return JSONObject().put("version", 1).put("entries", arr).toString()
    }

    fun fromJson(raw: String?): List<Entry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONObject(raw).optJSONArray("entries") ?: return emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                fun JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) optString(k) else null
                val fa = o.optJSONArray("files") ?: JSONArray()
                val files = (0 until fa.length()).mapNotNull { j ->
                    val f = fa.optJSONObject(j) ?: return@mapNotNull null
                    FileRecord(
                        f.str("uri"), f.optString("name"), f.optString("from"), f.str("to"), f.str("newName"),
                        f.optLong("size"), f.optString("mime"), f.optBoolean("media"), f.optString("result", FAILED)
                    )
                }
                Entry(
                    o.optString("id").ifBlank { "e$i" }, o.optLong("time"), o.optString("request"), o.optString("title"),
                    o.optString("op", "move"), files, o.optLong("undoneAt"), o.optLong("restoredAt")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ------------------------------------------------------------------ stockage privé

    private val lock = Any()

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, FILE_NAME)

    /** Toutes les entrées, de la plus récente à la plus ancienne. */
    fun load(ctx: Context): List<Entry> = synchronized(lock) {
        val f = file(ctx)
        fromJson(if (f.exists()) try { f.readText() } catch (_: Exception) { null } else null).sortedByDescending { it.time }
    }

    private fun save(ctx: Context, entries: List<Entry>) = synchronized(lock) {
        try {
            val f = file(ctx)
            val tmp = File(f.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(toJson(entries.sortedByDescending { it.time }.take(MAX_ENTRIES)))
            if (!tmp.renameTo(f)) { f.writeText(tmp.readText()); tmp.delete() }
        } catch (_: Exception) {
        }
    }

    fun add(ctx: Context, e: Entry) = synchronized(lock) { save(ctx, listOf(e) + load(ctx).filter { it.id != e.id }) }

    fun update(ctx: Context, e: Entry) = synchronized(lock) { save(ctx, load(ctx).map { if (it.id == e.id) e else it }) }

    fun find(ctx: Context, id: String): Entry? = load(ctx).firstOrNull { it.id == id }

    fun clear(ctx: Context) = synchronized(lock) { file(ctx).delete() }

    fun newId(now: Long = System.currentTimeMillis()) = "op" + now.toString(36) + (Math.random() * 1296).toInt().toString(36)

    /** Entrée d'un rangement à partir des résultats de StorageAssistant.move. */
    fun fromMoves(request: String, title: String, results: List<StorageAssistant.MoveResult>, now: Long = System.currentTimeMillis()) = Entry(
        newId(now), now, request, title, "move",
        results.map { r ->
            val f = r.step.item
            FileRecord(
                (r.newUri ?: f.uri).toString(), f.name, f.relPath, r.step.destRelPath,
                r.newName.takeIf { n -> n != f.name }, f.size, f.mime, f.isMedia, if (r.ok) OK else FAILED
            )
        }
    )

    /** Entrée d'une suppression, avec de quoi retrouver chaque fichier dans la bonne corbeille. */
    fun fromDeletes(request: String, title: String, results: List<StorageAssistant.DeleteResult>, now: Long = System.currentTimeMillis()) = Entry(
        newId(now), now, request, title, "delete",
        results.map { r ->
            val f = r.item
            FileRecord(r.binId?.let { BIN + it } ?: f.uri.toString(), f.name, f.relPath, null, null, f.size, f.mime, f.isMedia, r.result)
        }
    )
}
