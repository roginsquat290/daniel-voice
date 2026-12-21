package com.daniel.voice

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * L'assistant de rangement du stockage. Il ne range et ne supprime JAMAIS rien de lui-même :
 * 1. il comprend la demande (« range mes captures d'écran par mois ») par des règles, sinon avec l'IA ;
 * 2. il construit un plan précis (chaque fichier, sa destination ou sa suppression, la place gagnée) ;
 * 3. l'écran de santé montre le plan et n'exécute qu'après confirmation explicite.
 * L'IA ne voit jamais les noms des fichiers : elle traduit seulement la demande en critères.
 */
object StorageAssistant {

    // ------------------------------------------------------------------ index des fichiers

    data class FileItem(
        val id: Long, val uri: Uri, val name: String, val path: String?, val relPath: String,
        val size: Long, val mime: String, val mediaType: Int, val modified: Long
    ) {
        val isImage get() = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        val isVideo get() = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
        val isAudio get() = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO
        val isMedia get() = isImage || isVideo || isAudio
        private val lowerPath get() = relPath.lowercase()
        val isScreenshot get() = isImage && (lowerPath.contains("screenshot") || lowerPath.contains("capture") || name.lowercase().startsWith("screenshot"))
        val isApk get() = name.lowercase().endsWith(".apk") || name.lowercase().endsWith(".xapk") || mime == "application/vnd.android.package-archive"
        val isDownload get() = lowerPath.startsWith("download")
        val isMessaging get() = Regex("whatsapp|telegram|signal|messenger|snapchat").containsMatchIn(lowerPath)
        val isDocument get() = !isMedia && (mime.startsWith("text/") || mime.contains("pdf") || mime.contains("document") || mime.contains("msword") ||
            mime.contains("sheet") || mime.contains("excel") || mime.contains("presentation") || mime.contains("powerpoint") ||
            Regex("\\.(pdf|docx?|xlsx?|pptx?|odt|ods|odp|txt|rtf|csv|epub)$").containsMatchIn(name.lowercase()))
    }

    class FileIndex(val items: List<FileItem>, val complete: Boolean, val time: Long = System.currentTimeMillis()) {
        val images by lazy { items.filter { it.isImage } }
        val videos by lazy { items.filter { it.isVideo } }
        val audio by lazy { items.filter { it.isAudio } }
        val screenshots by lazy { items.filter { it.isScreenshot } }
        val apks by lazy { items.filter { it.isApk } }
        val downloads by lazy { items.filter { it.isDownload } }
        val documents by lazy { items.filter { it.isDocument } }
        val messaging by lazy { items.filter { it.isMessaging } }
        val large by lazy { items.filter { it.size >= 100L * 1024 * 1024 }.sortedByDescending { it.size } }
        val duplicates by lazy { duplicateGroups(items) }
        val duplicateWaste by lazy { duplicates.sumOf { g -> g.drop(1).sumOf { it.size } } }
    }

    fun mediaPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 33)
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
    else if (Build.VERSION.SDK_INT >= 30) arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    fun hasMediaAccess(ctx: Context): Boolean =
        hasAllFiles(ctx) || mediaPermissions().take(if (Build.VERSION.SDK_INT >= 33) 3 else 1)
            .any { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Accès à tous les fichiers (Android 11+), nécessaire pour voir les APK et documents des autres applis. */
    fun hasAllFiles(ctx: Context): Boolean = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Liste tous les fichiers visibles du stockage partagé. Hors du fil principal. */
    @Suppress("DEPRECATION")
    fun scan(ctx: Context): FileIndex? {
        if (!hasMediaAccess(ctx)) return null
        val out = ArrayList<FileItem>()
        val filesUri = MediaStore.Files.getContentUri("external")
        val cols = ArrayList(
            listOf(
                MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.MIME_TYPE, MediaStore.Files.FileColumns.MEDIA_TYPE,
                MediaStore.Files.FileColumns.DATE_MODIFIED, MediaStore.Files.FileColumns.DATA
            )
        )
        if (Build.VERSION.SDK_INT >= 29) cols.add(MediaStore.Files.FileColumns.RELATIVE_PATH)
        val root = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
        try {
            ctx.contentResolver.query(filesUri, cols.toTypedArray(), "${MediaStore.Files.FileColumns.SIZE} > 0", null, null)?.use { c ->
                val iId = c.getColumnIndex(cols[0]); val iName = c.getColumnIndex(cols[1]); val iSize = c.getColumnIndex(cols[2])
                val iMime = c.getColumnIndex(cols[3]); val iType = c.getColumnIndex(cols[4]); val iDate = c.getColumnIndex(cols[5])
                val iData = c.getColumnIndex(cols[6]); val iRel = if (cols.size > 7) c.getColumnIndex(cols[7]) else -1
                while (c.moveToNext() && out.size < 200_000) {
                    val id = c.getLong(iId)
                    val data = if (iData >= 0) c.getString(iData) else null
                    var name = if (iName >= 0) c.getString(iName) else null
                    if (name.isNullOrBlank()) name = data?.substringAfterLast('/') ?: continue
                    val rel = (if (iRel >= 0) c.getString(iRel) else null)
                        ?: data?.takeIf { it.startsWith(root) }?.removePrefix(root)?.substringBeforeLast('/', "")?.let { if (it.isEmpty()) "" else "$it/" }
                        ?: ""
                    val type = if (iType >= 0) c.getInt(iType) else 0
                    if (type == 0 && data != null && (if (iMime >= 0) c.getString(iMime) else null).isNullOrEmpty() && File(data).isDirectory) continue
                    val uri = when (type) {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                        MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        else -> ContentUris.withAppendedId(filesUri, id)
                    }
                    out.add(
                        FileItem(
                            id, uri, name, data, rel, c.getLong(iSize), (if (iMime >= 0) c.getString(iMime) else null).orEmpty(),
                            type, (if (iDate >= 0) c.getLong(iDate) else 0L) * 1000
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return FileIndex(out, hasAllFiles(ctx))
    }

    /** Doublons : même taille et même nom (sans « (1) », « -copie »…). Le plus ancien est gardé en premier. */
    fun duplicateGroups(items: List<FileItem>): List<List<FileItem>> {
        fun base(n: String) = n.lowercase()
            .replace(Regex("\\s*\\(\\d+\\)(?=\\.[^.]+$)"), "")
            .replace(Regex("[ _-]?(copie|copy|copier)( ?\\d+)?(?=\\.[^.]+$)"), "")
            .replace(Regex("~\\d+(?=\\.[^.]+$)"), "")
        return items.filter { it.size > 10 * 1024 }
            .groupBy { it.size.toString() + "|" + base(it.name) }
            .values.filter { it.size > 1 }
            .map { g -> g.sortedWith(compareBy<FileItem>({ if (it.relPath.startsWith("DCIM")) 0 else 1 }, { it.modified })) }
            .sortedByDescending { g -> g.drop(1).sumOf { it.size } }
    }

    // ------------------------------------------------------------------ compréhension de la demande

    /**
     * Critères du plan. op : move (ranger), delete (supprimer), list (montrer).
     * target : screenshots, images, videos, audio, downloads, documents, apk, large, duplicates, messaging, all.
     * groupBy : month, year, type, none.
     */
    data class Spec(
        val op: String, val target: String, val olderThanDays: Int? = null, val minSizeMb: Int? = null,
        val groupBy: String = "none", val destination: String? = null, val nameContains: String? = null, val year: Int? = null
    )

    private val targetLabels = mapOf(
        "screenshots" to "captures d'écran", "images" to "photos", "videos" to "vidéos", "audio" to "fichiers audio",
        "downloads" to "téléchargements", "documents" to "documents", "apk" to "fichiers d'installation APK",
        "large" to "gros fichiers", "duplicates" to "doublons", "messaging" to "médias de messageries", "all" to "fichiers"
    )

    fun label(target: String) = targetLabels[target] ?: "fichiers"

    /** Règles locales, instantanées. null si la demande n'est pas comprise. */
    fun parseRules(request: String): Spec? {
        val n = TextUtil.norm(request).replace("'", " ")
        fun has(p: String) = Regex(p).containsMatchIn(n)
        val target = when {
            has("doublon|en double|identique|copies") -> "duplicates"
            has("capture") -> "screenshots"
            has("\\bapk\\b|installeur|fichiers? d installation") -> "apk"
            has("gros fichiers?|fichiers? (volumineux|lourds?|enormes?)|plus gros|prend(s|nent)? (le plus de|beaucoup de) place") -> "large"
            has("whatsapp|telegram|messagerie|signal|snapchat") -> "messaging"
            has("telechargement|download") -> "downloads"
            has("document|\\bpdf\\b|fichiers? texte") -> "documents"
            has("video|film") -> "videos"
            has("musique|audio|chanson|\\bmp3\\b|vocaux|enregistrement") -> "audio"
            has("photo|image|selfie") -> "images"
            has("stockage|fichiers?|telephone|memoire|espace|place") -> "all"
            else -> return null
        }
        val op = when {
            has("supprim|efface|vire|jette|nettoi|libere|debarrass|enleve|retire|elimine") -> "delete"
            has("range|organis|trie|class|deplac|regroup|mets? |met |dossier|par mois|par annee|par type") -> "move"
            else -> "list"
        }
        val groupBy = when {
            has("par mois") -> "month"
            has("par an|par annee") -> "year"
            has("par type|par categorie|par extension") -> "type"
            op == "move" && target != "documents" && target != "downloads" -> "month"
            op == "move" -> "type"
            else -> "none"
        }
        var older: Int? = null
        Regex("(?:plus de|de plus de|depuis plus de|vieux de|ages? de) (\\d+) (jours?|semaines?|mois|ans?|annees?)").find(TextUtil.wordsToDigits(n))?.let {
            val v = it.groupValues[1].toInt()
            val u = it.groupValues[2]
            older = when {
                u.startsWith("jour") -> v
                u.startsWith("semaine") -> v * 7
                u.startsWith("mois") -> v * 30
                else -> v * 365
            }
        }
        if (older == null && has("\\b(vieux|vieilles|anciens?|anciennes?|vieille)\\b")) older = 90
        var minMb: Int? = null
        Regex("(?:plus de|de plus de|au dessus de|superieur a) (\\d+) ?(mo|go|mega|giga)").find(TextUtil.wordsToDigits(n))?.let {
            val v = it.groupValues[1].toInt()
            minMb = if (it.groupValues[2].startsWith("g")) v * 1024 else v
        }
        val year = Regex("\\b(?:de|en|du) (20\\d\\d|19\\d\\d)\\b").find(n)?.groupValues?.get(1)?.toIntOrNull()
        // « dans un dossier Vacances » : on reprend la casse d'origine
        val dest = Regex("(?:dans|vers)\\s+(?:un |le |mon )?(?:dossier\\s+)?[«\"]?([\\p{L}0-9 _-]{2,40}?)[»\"]?\\s*$", RegexOption.IGNORE_CASE)
            .find(request.trim().trimEnd('.', '!'))?.groupValues?.get(1)?.trim()
            ?.takeIf { !Regex("^(le |la |les |mes |mon )?(stockage|telephone|téléphone|galerie|ordre)$", RegexOption.IGNORE_CASE).matches(it) }
        return Spec(op, target, older, minMb, groupBy, if (op == "move") dest else null, null, year)
    }

    /** Avec l'IA : transforme une demande libre en critères JSON. Bloquant (hors fil principal). */
    fun parseAi(ctx: Context, request: String, index: FileIndex?): Spec? {
        val system = """
Tu aides Daniel, l'assistant d'un téléphone Android, à ranger le stockage. Transforme la demande en critères JSON, sans rien d'autre.
Schéma : {"op":"move|delete|list","target":"screenshots|images|videos|audio|downloads|documents|apk|large|duplicates|messaging|all","olderThanDays":nombre ou null,"minSizeMb":nombre ou null,"groupBy":"month|year|type|none","destination":"nom de dossier ou null","nameContains":"texte ou null","year":nombre ou null}
op : move = ranger/organiser, delete = supprimer/nettoyer, list = trouver/montrer. Si la demande est floue, choisis list.
""".trim()
        val summary = index?.let {
            "Contenu : ${it.images.size} photos, ${it.videos.size} vidéos, ${it.audio.size} audios, ${it.screenshots.size} captures, " +
                "${it.downloads.size} téléchargements, ${it.apks.size} APK, ${it.large.size} gros fichiers, ${it.duplicates.size} groupes de doublons."
        } ?: ""
        return try {
            val raw = AiText.ask(ctx, system, "Demande : « $request »\n$summary", usage = "chat", json = true)
            val start = raw.indexOf('{'); val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val j = JSONObject(raw.substring(start, end + 1))
            fun optInt(k: String) = if (j.has(k) && !j.isNull(k)) j.optInt(k, -1).takeIf { it > 0 } else null
            fun optStr(k: String) = if (j.has(k) && !j.isNull(k)) j.optString(k).trim().takeIf { it.isNotBlank() && it != "null" } else null
            val op = optStr("op")?.takeIf { it in setOf("move", "delete", "list") } ?: "list"
            val target = optStr("target")?.takeIf { it in targetLabels.keys } ?: "all"
            Spec(
                op, target, optInt("olderThanDays"), optInt("minSizeMb"),
                optStr("groupBy")?.takeIf { it in setOf("month", "year", "type", "none") } ?: if (op == "move") "month" else "none",
                optStr("destination")?.replace(Regex("[^\\p{L}0-9 _-]"), "")?.take(40), optStr("nameContains"), optInt("year")
            )
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------ plan

    data class Step(val item: FileItem, val delete: Boolean, val destRelPath: String?)

    class Plan(val spec: Spec, val title: String, val explanation: String, val steps: List<Step>, val note: String = "") {
        val totalSize get() = steps.sumOf { it.item.size }
    }

    private val monthFmt = SimpleDateFormat("yyyy-MM", Locale.FRANCE)
    private val yearFmt = SimpleDateFormat("yyyy", Locale.FRANCE)

    private fun typeFolder(f: FileItem): String = when {
        f.isApk -> "APK"
        f.name.lowercase().endsWith(".pdf") -> "PDF"
        Regex("\\.(docx?|odt|rtf|txt)$").containsMatchIn(f.name.lowercase()) -> "Textes"
        Regex("\\.(xlsx?|ods|csv)$").containsMatchIn(f.name.lowercase()) -> "Tableurs"
        Regex("\\.(pptx?|odp)$").containsMatchIn(f.name.lowercase()) -> "Présentations"
        Regex("\\.(zip|rar|7z|tar|gz)$").containsMatchIn(f.name.lowercase()) -> "Archives"
        f.isImage -> "Images"
        f.isVideo -> "Vidéos"
        f.isAudio -> "Audio"
        else -> "Autres"
    }

    /** Dossier racine autorisé par Android pour ce type de fichier (MediaStore refuse les autres). */
    fun rootFor(f: FileItem): String = when {
        f.isImage -> "Pictures"
        f.isVideo -> "Movies"
        f.isAudio -> "Music"
        else -> "Documents"
    }

    /** Nom lisible de la famille du fichier, utilisé comme nom d'album dans la Galerie. */
    fun kindLabel(f: FileItem): String = when {
        f.isScreenshot -> "Captures"
        f.isImage -> "Photos"
        f.isVideo -> "Vidéos"
        f.isAudio -> "Audio"
        else -> "Documents"
    }

    /**
     * Destination d'un rangement, toujours au même endroit et lisible dans la Galerie et le Gestionnaire de fichiers :
     * « Pictures/Rangé par Daniel/Captures 2026-12/ », « Movies/Rangé par Daniel/Vidéos 2026/ »,
     * « Documents/Rangé par Daniel/PDF/ », « Pictures/Rangé par Daniel/Vacances 2023-07/ ».
     * Un seul niveau sous « Rangé par Daniel » : la Galerie affiche le dernier dossier comme nom d'album.
     */
    fun destinationFor(root: String, kind: String, groupBy: String, group: String?, destination: String?): String {
        val leaf = when {
            destination != null && group != null -> "${destination.trim()} $group"
            destination != null -> destination.trim()
            groupBy == "type" && group != null -> group
            group != null -> "$kind $group"
            else -> kind
        }.replace('/', '-')
        return "$root/$DANIEL_FOLDER/$leaf/"
    }

    private fun destFor(f: FileItem, spec: Spec): String? {
        val group = when (spec.groupBy) {
            "month" -> monthFmt.format(Date(f.modified))
            "year" -> yearFmt.format(Date(f.modified))
            "type" -> typeFolder(f)
            else -> null
        }
        val dest = destinationFor(rootFor(f), kindLabel(f), spec.groupBy, group, spec.destination)
        return if (dest.trimEnd('/').equals(f.relPath.trimEnd('/'), ignoreCase = true)) null else dest
    }

    /** Dossier commun où Daniel range tout. */
    const val DANIEL_FOLDER = "Rangé par Daniel"

    private val legacyTypeFolders = setOf("PDF", "APK", "Textes", "Tableurs", "Présentations", "Archives", "Images", "Vidéos", "Audio", "Autres")

    /**
     * Fichier rangé par Daniel : dans un dossier « Rangé par Daniel », ou par une version précédente
     * (« DCIM/Screenshots/2026-12/ », « Download/PDF/ »).
     */
    fun isSortedByDaniel(relPath: String): Boolean {
        val parts = relPath.trimEnd('/').split('/')
        if (parts.any { it.equals(DANIEL_FOLDER, ignoreCase = true) }) return true
        if (parts.size >= 2 && Regex("^\\d{4}(-\\d{2})?$").matches(parts.last())) return true
        return parts.size == 2 && parts[0] == "Download" && parts[1] in legacyTypeFolders
    }

    fun build(request: Spec, index: FileIndex): Plan {
        val now = System.currentTimeMillis()
        val noFilter = request.olderThanDays == null && request.minSizeMb == null && request.year == null && request.nameContains == null
        // « supprime tout » n'a pas de sens : on montre plutôt les plus gros fichiers, rien de coché
        val spec = if (request.target == "all" && request.op == "delete" && noFilter) request.copy(op = "list") else request
        // « range mon stockage » : rangement prudent (captures par mois, téléchargements par type), les photos de l'appareil restent en place
        if (spec.target == "all" && spec.op == "move" && spec.destination == null && noFilter) {
            val shots = build(Spec("move", "screenshots", groupBy = "month"), index).steps
            val dls = build(Spec("move", "downloads", groupBy = "type"), index).steps.filter { it.item.relPath.trimEnd('/') == "Download" }
            val steps = shots + dls
            return Plan(
                spec, "Ranger mon stockage",
                if (steps.isEmpty()) "Ton stockage est déjà bien rangé : captures classées et téléchargements triés."
                else "${shots.size} capture${s(shots.size)} rangée${s(shots.size)} par mois (${shots.firstOrNull()?.destRelPath?.trimEnd('/') ?: "Pictures/$DANIEL_FOLDER"}…) et " +
                    "${dls.size} téléchargement${s(dls.size)} trié${s(dls.size)} par type (Documents/$DANIEL_FOLDER/PDF, APK, Archives…). " +
                    "Les photos de l'appareil photo ne bougent pas. Rien n'est supprimé.",
                steps
            )
        }
        val base: List<FileItem> = when (spec.target) {
            "screenshots" -> index.screenshots
            "images" -> index.images.filter { !it.isScreenshot || spec.op == "list" }
            "videos" -> index.videos
            "audio" -> index.audio
            "downloads" -> index.downloads
            "documents" -> index.documents
            "apk" -> index.apks
            "large" -> index.large
            "messaging" -> index.messaging
            "duplicates" -> index.duplicates.flatMap { it.drop(1) }
            else -> if (spec.op == "list") index.items.sortedByDescending { it.size } else index.items
        }
        var sel = base.asSequence()
        spec.olderThanDays?.let { d -> sel = sel.filter { it.modified in 1 until now - d * 86_400_000L } }
        spec.minSizeMb?.let { mb -> sel = sel.filter { it.size >= mb * 1024L * 1024 } }
        spec.year?.let { y -> sel = sel.filter { yearFmt.format(Date(it.modified)) == y.toString() } }
        spec.nameContains?.let { q -> val qq = TextUtil.norm(q); sel = sel.filter { TextUtil.norm(it.name + " " + it.relPath).contains(qq) } }
        // On ne déplace jamais les fichiers internes des applis (Android/…)
        sel = sel.filter { !it.relPath.startsWith("Android/") || spec.op != "move" }
        var items = sel.toList()
        if (spec.op == "list" && spec.target == "all") items = items.take(300)
        var note = ""
        if (items.size > 2000) {
            note = "Pour rester sûr, le plan est limité aux 2000 plus gros fichiers. Relance-le ensuite pour la suite."
            items = items.sortedByDescending { it.size }.take(2000)
        }
        val what = label(spec.target)
        val filters = buildList {
            spec.olderThanDays?.let { add("de plus de ${if (it % 365 == 0) "${it / 365} an${if (it >= 730) "s" else ""}" else if (it % 30 == 0) "${it / 30} mois" else "$it jours"}") }
            spec.minSizeMb?.let { add("de plus de ${if (it >= 1024 && it % 1024 == 0) "${it / 1024} Go" else "$it Mo"}") }
            spec.year?.let { add("de $it") }
            spec.nameContains?.let { add("contenant « $it »") }
        }.joinToString(", ").let { if (it.isEmpty()) "" else " $it" }
        return when (spec.op) {
            "move" -> {
                val steps = items.mapNotNull { f -> destFor(f, spec)?.let { Step(f, false, it) } }
                val folders = steps.map { it.destRelPath }.distinct()
                val how = when {
                    spec.destination != null && spec.groupBy != "none" -> "dans le dossier « ${spec.destination} », ${groupText(spec.groupBy)}"
                    spec.destination != null -> "dans le dossier « ${spec.destination} »"
                    else -> groupText(spec.groupBy)
                }
                Plan(
                    spec, "Ranger les $what$filters",
                    if (steps.isEmpty()) "Rien à ranger : ces fichiers sont déjà à leur place, ou je n'en trouve aucun."
                    else "${steps.size} fichier${s(steps.size)} (${DeviceInfo.size(steps.sumOf { it.item.size })}) rangé${s(steps.size)} $how, " +
                        "dans ${folders.size} dossier${s(folders.size)} réunis sous « $DANIEL_FOLDER » : " +
                        folders(folders).take(3).joinToString(", ") { it } + (if (folders.size > 3) "…" else "") + ". Rien n'est supprimé.",
                    steps, note
                )
            }
            "delete" -> {
                val steps = items.map { Step(it, true, null) }
                val extra = if (spec.target == "duplicates") " Pour chaque doublon, l'original le plus ancien est gardé." else ""
                Plan(
                    spec, "Supprimer les $what$filters",
                    if (steps.isEmpty()) "Je n'en trouve aucun, il n'y a rien à supprimer."
                    else "${steps.size} fichier${s(steps.size)} à supprimer, ${DeviceInfo.size(steps.sumOf { it.item.size })} libérés.$extra " +
                        "Décoche ce que tu veux garder.",
                    steps, note
                )
            }
            else -> {
                val steps = items.map { Step(it, true, null) }
                Plan(
                    spec, "Les $what$filters",
                    if (steps.isEmpty()) "Je n'en trouve aucun."
                    else "${steps.size} fichier${s(steps.size)}, ${DeviceInfo.size(steps.sumOf { it.item.size })} au total. " +
                        "Rien n'est coché : coche ce que tu veux supprimer, si tu le souhaites.",
                    steps, note
                )
            }
        }
    }

    private fun groupText(g: String) = when (g) {
        "month" -> "dans un dossier par mois"
        "year" -> "dans un dossier par année"
        "type" -> "dans un dossier par type"
        else -> "à leur nouvelle place"
    }

    private fun s(n: Int) = if (n > 1) "s" else ""

    // ------------------------------------------------------------------ exécution (après confirmation)

    /** Déplacements possibles sans demander d'autorisation système supplémentaire. */
    fun needsWriteRequest(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()

    /** Résultat d'un déplacement, fichier par fichier, pour le journal. */
    data class MoveResult(val step: Step, val ok: Boolean, val newRelPath: String?, val newName: String, val newUri: Uri?)

    /** Déplace les fichiers et renvoie le résultat de chacun. Hors du fil principal. */
    fun move(ctx: Context, steps: List<Step>): List<MoveResult> =
        steps.mapNotNull { st -> st.destRelPath?.let { relocate(ctx, st.item.uri, st.item.path, st.item.name, it) }?.let { (ok, name, uri) -> MoveResult(st, ok, if (ok) st.destRelPath else null, name, uri) } }

    /**
     * Change le dossier d'un fichier : MediaStore (RELATIVE_PATH), sinon renommage direct avec l'accès à tous les fichiers.
     * Renvoie (réussi, nom final, nouvel URI si le fichier a changé d'identifiant). Sert aussi à annuler un rangement.
     */
    @Suppress("DEPRECATION")
    fun relocate(ctx: Context, uri: Uri?, path: String?, name: String, dest: String): Triple<Boolean, String, Uri?> {
        if (uri != null && (Build.VERSION.SDK_INT >= 30 || (Build.VERSION.SDK_INT == 29 && path == null))) {
            try {
                val v = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, dest) }
                if (ctx.contentResolver.update(uri, v, null, null) > 0) {
                    // MediaStore peut renommer en cas de doublon : on relit le nom final
                    var finalName = name
                    try {
                        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(0)?.let { finalName = it }
                        }
                    } catch (_: Exception) {
                    }
                    return Triple(true, finalName, null)
                }
            } catch (_: Exception) {
            }
        }
        if (path != null && (Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager())) {
            try {
                val root = Environment.getExternalStorageDirectory()
                val src = File(path)
                if (!src.exists()) return Triple(false, name, null)
                val dir = File(root, dest).apply { mkdirs() }
                var target = File(dir, src.name)
                var k = 1
                while (target.exists()) target = File(dir, src.nameWithoutExtension + " ($k)." + src.extension).also { k++ }
                if (src.renameTo(target)) {
                    try {
                        MediaScannerConnection.scanFile(ctx, arrayOf(src.absolutePath, target.absolutePath), null, null)
                    } catch (_: Exception) {
                    }
                    return Triple(true, target.name, null)
                }
            } catch (_: Exception) {
            }
        }
        return Triple(false, name, null)
    }

    /** Dossiers d'arrivée d'un rangement, lisibles (« Pictures/Rangé par Daniel/Captures 2026-12 »). */
    fun folders(dests: List<String?>): List<String> = dests.filterNotNull().map { it.trimEnd('/') }.distinct().sorted()

    /** Phrase qui dit où retrouver les fichiers rangés. */
    fun whereText(dests: List<String?>): String {
        val f = folders(dests)
        if (f.isEmpty()) return ""
        val albums = f.map { it.substringAfterLast('/') }
        val roots = f.map { it.substringBefore('/') }.distinct()
        return "Où les retrouver :\n" + f.take(8).joinToString("\n") { "• Stockage interne > " + it.replace("/", " > ") } +
            (if (f.size > 8) "\n• … et ${f.size - 8} autres dossiers" else "") +
            (if (roots.any { it == "Pictures" || it == "Movies" }) "\nDans la Galerie : album" + (if (albums.size > 1) "s " else " ") +
                albums.take(4).joinToString(", ") { "« $it »" } + (if (albums.size > 4) "…" else "") + "." else "") +
            "\nOu dans Daniel : « Explorer mes fichiers » > « Rangés par Daniel »."
    }

    /**
     * Suppression directe (accès à tous les fichiers, ou Android 10 et moins). Sur Android 11+ sans cet accès,
     * l'écran passe par MediaStore.createDeleteRequest (fenêtre de confirmation du système).
     */
    fun deleteDirect(ctx: Context, items: List<FileItem>): Pair<Int, Int> =
        deleteEach(ctx, items).let { r -> r.count { it.second } to r.count { !it.second } }

    /** Suppression définitive, fichier par fichier (pour le journal). */
    @Suppress("DEPRECATION")
    fun deleteEach(ctx: Context, items: List<FileItem>): List<Pair<FileItem, Boolean>> {
        val out = ArrayList<Pair<FileItem, Boolean>>()
        val scan = ArrayList<String>()
        for (f in items) {
            var done = false
            try {
                done = ctx.contentResolver.delete(f.uri, null, null) > 0
            } catch (_: Exception) {
            }
            if (f.path != null) try {
                val file = File(f.path)
                if (file.exists()) {
                    if (file.delete()) { done = true; scan.add(file.absolutePath) } else done = false
                }
            } catch (_: Exception) {
            }
            out.add(f to done)
        }
        if (scan.isNotEmpty()) try {
            MediaScannerConnection.scanFile(ctx, scan.toTypedArray(), null, null)
        } catch (_: Exception) {
        }
        return out
    }

    fun canDeleteDirect(ctx: Context): Boolean = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
}
