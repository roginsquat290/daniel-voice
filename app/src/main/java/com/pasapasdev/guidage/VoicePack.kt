package com.pasapasdev.guidage

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/**
 * Le paquet des voix naturelles : téléchargé une fois, quand la personne le demande, puis gardé dans la mémoire privée de Guidâge.
 * Chaque fichier est comparé à son empreinte, écrite ici : un paquet modifié ou abîmé n'est jamais utilisé.
 */
internal object VoicePack {
    /** En deux morceaux : GitHub refuse les fichiers de plus de 100 Mo. */
    val URLS = listOf("a", "b").map { "https://raw.githubusercontent.com/${Updater.REPO}/voix/voix-1-$it.zip" }
    const val MB = 124
    private const val FOLDER = "voix-1"
    /** Le paquet, puis les fichiers qui en sortent, le temps de vérifier. */
    private const val ROOM = 320_000_000L
    private const val MEMORY = 2_700_000_000L

    class Item(val size: Long, val sha256: String)
    var files = mapOf(
        "duration_predictor.onnx" to Item(3_700_147, "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"),
        "text_encoder.onnx" to Item(36_416_150, "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"),
        "vector_estimator.onnx" to Item(78_400_833, "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"),
        "vocoder.onnx" to Item(25_991_073, "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152"),
        "unicode_indexer.bin" to Item(262_144, "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30"),
        "voice.bin" to Item(517_168, "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8")
    )

    /** Un processeur de 64 bits et 3 Go de mémoire : sans eux, chaque phrase se ferait trop attendre. */
    var fits: (Context) -> Boolean = { ctx ->
        Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" &&
            ActivityManager.MemoryInfo().also { (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }.totalMem >= MEMORY
    }

    fun dir(ctx: Context) = File(ctx.noBackupFilesDir, FOLDER)
    fun ready(ctx: Context) = dir(ctx).isDirectory

    /** Celui qui parle. Null : la voix du téléphone. */
    fun reader(ctx: Context, prefs: Prefs): Reader? = Reader.of(prefs.reader)?.takeIf { ready(ctx) && prefs.voiceTries < TRIES }

    // ------------------------------------------------------------------ télécharger

    enum class State { NONE, WAITING, LOADING, CHECKING, READY, NO_ROOM, FAILED }
    class Progress(val state: State, val percent: Int = 0)

    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var checking = false
    @Volatile private var problem: State? = null

    private fun manager(ctx: Context) = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private fun zips(ctx: Context) = (ctx.getExternalFilesDir("voix") ?: ctx.cacheDir).let { d -> URLS.map { File(d, it.substringAfterLast('/')) } }

    /** La connexion du moment se paie au volume : le forfait du téléphone, le plus souvent. */
    fun costs(ctx: Context) = (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).let { it.activeNetwork != null && it.isActiveNetworkMetered }

    /** [anyNetwork] : même sans Wi-Fi, parce que la personne l'a demandé. */
    fun download(ctx: Context, anyNetwork: Boolean) {
        cancel(ctx)
        val to = zips(ctx)
        if (minOf(ctx.noBackupFilesDir.usableSpace, to[0].parentFile!!.usableSpace) < ROOM) { problem = State.NO_ROOM; return }
        try {
            Prefs(ctx).voiceDownloads = URLS.zip(to).map { (url, f) -> manager(ctx).enqueue(
                DownloadManager.Request(Uri.parse(url)).setTitle(tr("Les voix de Guidâge")).setAllowedOverMetered(anyNetwork).setAllowedOverRoaming(false)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE).setDestinationUri(Uri.fromFile(f))
            ) }
        } catch (_: Exception) { problem = State.FAILED }
    }

    fun cancel(ctx: Context) {
        val prefs = Prefs(ctx)
        problem = null
        val ids = prefs.voiceDownloads
        if (ids.isNotEmpty()) try { manager(ctx).remove(*ids.toLongArray()) } catch (_: Exception) { }
        prefs.voiceDownloads = emptyList()
        zips(ctx).forEach { it.delete() }
    }

    fun delete(ctx: Context) { NaturalVoice.stop(); NaturalVoice.sleep(); cancel(ctx); dir(ctx).deleteRecursively() }

    /** Où il en est. Une fois le paquet arrivé, le vérifie et l'installe, sans bloquer l'écran. */
    fun progress(ctx: Context): Progress {
        if (ready(ctx)) return Progress(State.READY)
        problem?.let { return Progress(it) }
        if (checking) return Progress(State.CHECKING)
        val ids = Prefs(ctx).voiceDownloads
        if (ids.isEmpty()) return Progress(State.NONE)
        val states = ArrayList<Int>()
        var got = 0L
        try {
            manager(ctx).query(DownloadManager.Query().setFilterById(*ids.toLongArray()))?.use { c ->
                while (c.moveToNext()) {
                    states += c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    got += c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                }
            }
        } catch (_: Exception) { return Progress(State.FAILED) }
        val percent = (got / 10_000 / MB).toInt().coerceIn(0, 99)
        return when {
            // La personne l'a arrêté depuis les notifications
            states.size < ids.size -> { cancel(ctx); Progress(State.NONE) }
            states.any { it == DownloadManager.STATUS_FAILED } -> { cancel(ctx); problem = State.FAILED; Progress(State.FAILED) }
            states.all { it == DownloadManager.STATUS_SUCCESSFUL } -> { install(ctx.applicationContext); Progress(State.CHECKING) }
            states.any { it == DownloadManager.STATUS_RUNNING } -> Progress(State.LOADING, percent)
            else -> Progress(State.WAITING, percent)
        }
    }

    private fun install(ctx: Context) {
        checking = true
        worker.execute {
            val ok = try { unpack(zips(ctx), dir(ctx)) } catch (_: Exception) { false }
            cancel(ctx)
            if (ok) Prefs(ctx).apply { voiceTries = 0; voicePace = 0f; voiceKept = false } else problem = State.FAILED
            checking = false
        }
    }

    /** Sort du paquet les fichiers attendus, et eux seuls. Faux, et rien de gardé, si l'un d'eux manque ou n'a pas la bonne empreinte. */
    fun unpack(from: List<File>, to: File): Boolean {
        val draft = File(to.path + ".essai").apply { deleteRecursively(); mkdirs() }
        try {
            val seen = HashSet<String>()
            for (f in from) ZipInputStream(f.inputStream().buffered(1 shl 16)).use { zip ->
                while (true) {
                    val name = (zip.nextEntry ?: break).name
                    val want = files[name] ?: continue
                    val sum = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    File(draft, name).outputStream().use { o ->
                        val b = ByteArray(1 shl 16)
                        while (true) {
                            val n = zip.read(b); if (n < 0) break
                            size += n; if (size > want.size) return false
                            sum.update(b, 0, n); o.write(b, 0, n)
                        }
                    }
                    if (size != want.size || sum.digest().joinToString("") { "%02x".format(it) } != want.sha256) return false
                    seen += name
                }
            }
            to.deleteRecursively()
            return seen == files.keys && draft.renameTo(to)
        } finally { draft.deleteRecursively() }
    }

    // ------------------------------------------------------------------ ce que vaut ce téléphone

    /** Le paquet est peut-être arrivé pendant que la personne était ailleurs. */
    fun resume(ctx: Context) { if (Prefs(ctx).voiceDownloads.isNotEmpty()) progress(ctx) }

    /** Une voix qui arrête Guidâge deux fois de suite n'est plus utilisée, jusqu'à ce que la personne la choisisse à nouveau. */
    private const val TRIES = 2
    fun trying(ctx: Context) { Prefs(ctx).run { voiceTries += 1 } }

    /**
     * Une phrase est prête. [pace] : secondes de calcul pour une seconde de voix. Trop lente dès la deuxième phrase, elle laisse la place à la
     * voix du téléphone.
     */
    fun worked(ctx: Context, pace: Float) = Prefs(ctx).run {
        if (voiceTries != 0) voiceTries = 0
        val known = voicePace != 0f
        voicePace = if (known) (voicePace + pace) / 2 else pace
        if (known && voicePace > SLOW && !voiceKept) reader = ""
    }
    /** Au-delà, la voix s'interrompt entre les phrases. */
    const val SLOW = 1f
}
