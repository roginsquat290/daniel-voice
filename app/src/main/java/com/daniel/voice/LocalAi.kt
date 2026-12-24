package com.daniel.voice

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * IA du téléphone : un modèle qui tourne dans le téléphone (LiteRT-LM de Google), sans clé ni internet.
 * Le catalogue est intégré à l'appli : une nouvelle version de l'appli peut proposer un meilleur modèle.
 */
object LocalAi {

    data class Model(
        val id: String,
        val name: String,
        val description: String,
        val url: String,
        val fileName: String,
        val sizeMb: Int,
        val minRamGb: Int,
        val vision: Boolean
    )

    /** Catalogue des modèles. À mettre à jour avec les versions de l'appli. */
    val CATALOG = listOf(
        Model(
            id = "qwen3-0.6b-int4-v1",
            name = "IA légère (Qwen3 0.6B)",
            description = "≈ 330 Mo. Fonctionne sur la plupart des téléphones. Comprend les demandes simples, ne voit pas l'écran en image.",
            url = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            fileName = "qwen3-0.6b-int4.litertlm",
            sizeMb = 330,
            minRamGb = 3,
            vision = false
        ),
        Model(
            id = "gemma4-e2b-v1",
            name = "IA complète (Gemma 4 E2B)",
            description = "≈ 2,6 Go. Pour les téléphones récents (8 Go de mémoire). Voit l'écran et gère les tâches en plusieurs étapes.",
            url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            fileName = "gemma-4-e2b-it.litertlm",
            sizeMb = 2600,
            minRamGb = 7,
            vision = true
        )
    )

    /** L'IA du téléphone demande un processeur 64 bits. */
    val supported: Boolean
        get() = android.os.Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "x86_64" }

    fun totalRamGb(ctx: Context): Double {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.totalMem / (1024.0 * 1024.0 * 1024.0)
    }

    /** Le meilleur modèle que ce téléphone peut faire tourner. */
    fun recommended(ctx: Context): Model {
        val ram = totalRamGb(ctx) + 0.5 // la RAM annoncée est un peu inférieure à la RAM réelle
        return CATALOG.filter { ram >= it.minRamGb }.maxByOrNull { it.minRamGb } ?: CATALOG.first()
    }

    private fun dir(ctx: Context): File =
        File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "models").apply { mkdirs() }

    fun file(ctx: Context, m: Model) = File(dir(ctx), m.fileName)

    fun installed(ctx: Context): Model? {
        if (!supported) return null
        val id = Prefs(ctx).localModelId
        val m = CATALOG.firstOrNull { it.id == id } ?: return null
        return if (file(ctx, m).let { it.exists() && it.length() > 1_000_000 }) m else null
    }

    /** Une mise à jour de l'appli propose un modèle plus récent que celui installé. */
    fun updateAvailable(ctx: Context): Model? {
        val cur = installed(ctx) ?: return null
        val rec = recommended(ctx)
        // Même famille (même taille) mais version différente → mise à jour
        val sameTier = CATALOG.filter { it.minRamGb == cur.minRamGb }.lastOrNull()
        return when {
            sameTier != null && sameTier.id != cur.id -> sameTier
            rec.minRamGb > cur.minRamGb -> null // l'utilisateur a choisi le léger exprès
            else -> null
        }
    }

    // ------------------------------------------------------------- téléchargement

    /** Lance le téléchargement via le gestionnaire d'Android (reprend tout seul, visible dans les notifications). */
    fun download(ctx: Context, m: Model): Long {
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val tmp = File(dir(ctx), m.fileName + ".part")
        tmp.delete()
        val req = DownloadManager.Request(Uri.parse(m.url))
            .setTitle("Daniel – ${m.name}")
            .setDescription("Téléchargement de l'IA du téléphone")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setDestinationUri(Uri.fromFile(tmp))
        val id = dm.enqueue(req)
        Prefs(ctx).apply {
            pendingDownloadId = id
            pendingModelId = m.id
        }
        return id
    }

    data class Progress(val percent: Int, val done: Boolean, val failed: Boolean, val text: String)

    /** État du téléchargement en cours ; finalise l'installation quand il est terminé. */
    fun progress(ctx: Context): Progress? {
        val prefs = Prefs(ctx)
        val id = prefs.pendingDownloadId
        if (id < 0) return null
        val m = CATALOG.firstOrNull { it.id == prefs.pendingModelId } ?: return null
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (c == null || !c.moveToFirst()) {
                prefs.pendingDownloadId = -1
                return Progress(0, false, true, "Téléchargement introuvable, réessaie.")
            }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val pct = if (total > 0) (got * 100 / total).toInt() else 0
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val tmp = File(dir(ctx), m.fileName + ".part")
                    val dest = file(ctx, m)
                    dest.delete()
                    tmp.renameTo(dest)
                    // Supprime les anciens modèles pour libérer de la place
                    dir(ctx).listFiles()?.forEach { if (it.name != dest.name && !it.name.endsWith(".part")) it.delete() }
                    prefs.localModelId = m.id
                    prefs.pendingDownloadId = -1
                    release()
                    Progress(100, true, false, "${m.name} installée.")
                }
                DownloadManager.STATUS_FAILED -> {
                    prefs.pendingDownloadId = -1
                    Progress(pct, false, true, "Échec du téléchargement. Vérifie la connexion et l'espace libre.")
                }
                DownloadManager.STATUS_PAUSED -> Progress(pct, false, false, "En pause (attente du réseau)… $pct %")
                else -> Progress(pct, false, false, "Téléchargement… $pct % (${got / 1_048_576} / ${total.coerceAtLeast(0) / 1_048_576} Mo)")
            }
        }
    }

    fun delete(ctx: Context) {
        release()
        dir(ctx).listFiles()?.forEach { it.delete() }
        Prefs(ctx).localModelId = ""
    }

    // ------------------------------------------------------------- moteur

    private var engine: Engine? = null
    private var engineModelId: String? = null

    @Synchronized
    private fun engineFor(ctx: Context, m: Model): Engine {
        engine?.let { if (engineModelId == m.id) return it }
        release()
        val path = file(ctx, m).absolutePath
        val cache = File(ctx.cacheDir, "litertlm").apply { mkdirs() }.absolutePath
        // GPU d'abord (rapide), CPU si le GPU n'est pas pris en charge
        val e = try {
            Engine(
                EngineConfig(
                    modelPath = path,
                    backend = Backend.GPU(),
                    visionBackend = if (m.vision) Backend.GPU() else null,
                    cacheDir = cache
                )
            ).also { it.initialize() }
        } catch (_: Throwable) {
            Engine(
                EngineConfig(
                    modelPath = path,
                    backend = Backend.CPU(),
                    visionBackend = if (m.vision) Backend.CPU() else null,
                    cacheDir = cache
                )
            ).also { it.initialize() }
        }
        engine = e
        engineModelId = m.id
        return e
    }

    @Synchronized
    fun release() {
        try {
            engine?.close()
        } catch (_: Throwable) {
        }
        engine = null
        engineModelId = null
    }

    /** Charge le modèle d'avance : la réponse qui suit n'attend plus que lui. Bloquant, sans erreur. */
    fun warm(ctx: Context) {
        try { installed(ctx)?.let { engineFor(ctx, it) } } catch (_: Throwable) {}
    }

    /** Génère une réponse (appel bloquant, à faire hors du thread principal). */
    fun generate(ctx: Context, system: String, prompt: String, jpeg: ByteArray?): String {
        val m = installed(ctx) ?: throw IllegalStateException("aucune IA du téléphone installée")
        val e = engineFor(ctx, m)
        val conv = e.createConversation(ConversationConfig(systemInstruction = Contents.of(system)))
        try {
            val contents = if (jpeg != null && m.vision)
                Contents.of(Content.ImageBytes(jpeg), Content.Text(prompt))
            else Contents.of(Content.Text(prompt))
            return conv.sendMessage(contents).toString()
        } finally {
            conv.close()
        }
    }

    /** Comme [generate], mais chaque morceau est donné à [onText] dès qu'il est écrit, et sans phase de réflexion. */
    fun stream(ctx: Context, system: String, prompt: String, jpeg: ByteArray?, call: CloudAi.Call, onText: (String) -> Unit) {
        val m = installed(ctx) ?: throw IllegalStateException("aucune IA du téléphone installée")
        val e = engineFor(ctx, m)
        val conv = try {
            e.createConversation(ConversationConfig(systemInstruction = Contents.of(system), thinkingConfig = ThinkingConfig(enableThinking = false, thinkingTokenBudget = 0)))
        } catch (_: Throwable) {
            e.createConversation(ConversationConfig(systemInstruction = Contents.of(system)))
        }
        try {
            val contents = if (jpeg != null && m.vision) Contents.of(Content.ImageBytes(jpeg), Content.Text(prompt)) else Contents.of(Content.Text(prompt))
            val over = CountDownLatch(1)
            var failure: Throwable? = null
            conv.sendMessageAsync(contents, object : MessageCallback {
                override fun onMessage(message: Message) { if (!call.cancelled) onText(message.toString()) }
                override fun onDone() = over.countDown()
                override fun onError(throwable: Throwable) { failure = throwable; over.countDown() }
            })
            while (!over.await(100, TimeUnit.MILLISECONDS)) if (call.cancelled) { conv.cancelProcess(); over.await(2, TimeUnit.SECONDS); return }
            failure?.let { if (!call.cancelled) throw it }
        } finally {
            conv.close()
        }
    }
}
