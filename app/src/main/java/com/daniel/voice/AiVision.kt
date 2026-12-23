package com.daniel.voice

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Questions sur une image (caméra, page scannée) avec l'aiguillage mixte :
 * IA du téléphone pour le sensible, Gemini pour le reste, IA payante en renfort.
 */
object AiVision {

    private const val SYSTEM = "Tu es Daniel, l'assistant vocal d'un téléphone. Tu regardes à travers la caméra arrière. " +
        "Réponds en français, en une à trois phrases courtes et naturelles, faites pour être lues à voix haute. " +
        "Ne décris jamais de détails sensibles sur des personnes (identité, santé, origine)."

    /** Premier moteur qui sera utilisé ("local", "gemini", "claude"…), ou null si aucune IA ne peut voir. */
    fun provider(ctx: Context, usage: String = "vision", sensitive: Boolean = false): String? =
        AiRouter.order(ctx, sensitive, needVision = true, usage = usage).firstOrNull()?.id

    fun unavailableMessage(ctx: Context): String =
        if (LocalAi.installed(ctx) != null)
            "Pour décrire une image, il me faut Gemini, gratuit, ou l'IA complète du téléphone (Gemma 4). L'IA légère ne voit pas les images. Je peux déjà lire et traduire un texte."
        else "Pour décrire une image, il me faut une IA : Gemini est gratuit. Sans elle, je peux déjà lire et traduire un texte."

    /**
     * Appel bloquant. Essaie les IA dans l'ordre et passe à la suivante en cas d'échec.
     * [system] remplace la consigne par défaut (par exemple pour le scan vers PDF).
     */
    fun ask(
        ctx: Context, jpeg: ByteArray, question: String,
        usage: String = "vision", system: String = SYSTEM, sensitiveHint: String = ""
    ): String {
        val sensitive = AiRouter.isSensitive(ctx, question + "\n" + sensitiveHint)
        val engines = AiRouter.order(ctx, sensitive, needVision = true, usage = usage)
        if (engines.isEmpty()) throw IllegalStateException(
            if (sensitive && AiRouter.order(ctx, false, true, usage).isNotEmpty()) AiRouter.sensitiveBlockedMessage(ctx)
            else unavailableMessage(ctx)
        )
        val prefs = Prefs(ctx)
        var last: Exception? = null
        for (e in engines) {
            try {
                return (if (e.local) LocalAi.generate(ctx, system, question, jpeg)
                else CloudAi.ask(prefs, e.id, system, question, jpeg, json = false)).trim()
            } catch (ex: Exception) {
                last = ex
            }
        }
        throw last ?: IllegalStateException(unavailableMessage(ctx))
    }

    // ------------------------------------------------------------------ description en deux temps

    /** Résultat de l'identification approfondie. */
    data class DeepResult(
        /** L'essentiel en deux ou trois phrases, pour la voix. */
        val speech: String,
        /** Lignes « Type : valeur » (marque, modèle, titre, espèce, texte lu…), pour l'écran. */
        val details: List<String>,
        /** Sources web (au plus 3). */
        val sources: List<CloudAi.Source>,
        /** L'IA dit avoir trouvé une référence exacte. */
        val exact: Boolean,
        /** Vrai quand cela apporte une référence que la réponse rapide n'avait pas : à dire « Précision : … ». */
        val addsReference: Boolean,
        val engine: String
    ) {
        /** Référence vérifiée : l'IA la dit exacte et une source web l'appuie. Sinon elle n'est que probable. */
        val verified: Boolean get() = exact && sources.isNotEmpty()

        /** « vérifiée » ou « probable », pour l'écran et la voix. */
        val confidence: String get() = if (verified) "vérifiée" else "probable"

        /** Texte pour l'écran : références (vérifiées ou probables) puis sources. */
        fun screenText(): String = buildString {
            if (details.isNotEmpty()) {
                append(if (verified) "Référence vérifiée (source web)" else "Référence probable (sans source web)")
                append("\n")
                append("Références :")
                details.forEach { append("\n- ").append(it) }
            }
            if (sources.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("Sources :")
                sources.forEach { s ->
                    append("\n- ").append(s.title)
                    val host = hostOf(s.url)
                    if (host.isNotBlank() && !host.contains("vertexaisearch") && !s.title.contains(host)) append(" (").append(host).append(")")
                }
            }
        }
    }

    private const val QUICK_PROMPT = "Dis en une ou deux phrases courtes ce que tu vois, en commençant par l'essentiel. " +
        "Si tu reconnais une marque, un produit, un titre, une œuvre, une espèce ou un lieu, nomme-le."

    internal const val DEEP_SYSTEM = "Tu es Daniel, l'assistant vocal d'un téléphone, expert en identification visuelle. " +
        "Tu regardes à travers la caméra arrière. Réponds en français. " +
        "N'identifie jamais une personne d'après son visage et ne décris aucun détail sensible sur des personnes (identité, santé, origine)."

    internal const val DEEP_PROMPT = "Analyse cette image en profondeur pour identifier précisément ce qu'elle montre : " +
        "marque, nom exact du produit, modèle ou référence, titre et auteur d'un livre, d'un film ou d'un disque, " +
        "œuvre d'art et artiste, espèce de plante ou d'animal (nom commun et nom latin), monument et lieu, " +
        "textes lisibles sur les étiquettes, codes-barres, numéros de série ou de modèle. " +
        "Si tu peux chercher sur internet, vérifie la référence exacte. Ne devine pas : un élément incertain est précédé de « probablement » ou omis.\n" +
        "Réponds exactement dans ce format, sans markdown :\n" +
        "RESUME: l'essentiel en deux ou trois phrases courtes, faites pour être lues à voix haute, en commençant par la référence exacte.\n" +
        "EXACT: OUI si tu as identifié une référence précise (marque et modèle, titre, espèce, œuvre, lieu), sinon NON.\n" +
        "REFERENCES:\n" +
        "- Type : valeur\n" +
        "(une ligne par élément identifié, au plus 8)"

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Où part l'image pour « Décris ce que tu vois » : moteurs dans l'ordre, et refus éventuel. */
    internal data class DeepPlan(val sensitive: Boolean, val engines: List<AiRouter.Engine>, val blockedMessage: String?)

    /**
     * Choisit les moteurs d'après le texte lu sur l'image par l'OCR du téléphone ([sensitiveHint]) :
     * sensible (IBAN, carte, santé…) -> IA du téléphone seulement ; sans IA du téléphone capable de voir, rien ne part.
     */
    internal fun deepPlan(ctx: Context, sensitiveHint: String): DeepPlan {
        val sensitive = sensitiveHint.isNotBlank() && AiRouter.isSensitive(ctx, "", screenText = sensitiveHint)
        val engines = AiRouter.order(ctx, sensitive, needVision = true, usage = "vision")
        val blocked = when {
            engines.isNotEmpty() -> null
            sensitive && AiRouter.order(ctx, false, true, "vision").isNotEmpty() -> SENSITIVE_IMAGE_MESSAGE
            else -> unavailableMessage(ctx)
        }
        return DeepPlan(sensitive, engines, blocked)
    }

    internal const val SENSITIVE_IMAGE_MESSAGE = "Cette image semble contenir des données sensibles, comme une carte, un RIB " +
        "ou une ordonnance. Je ne l'envoie pas sur internet. Installe l'IA complète du téléphone (Gemma 4) pour que je l'analyse ici."

    /** Phrase courte qui dit où part l'image (« Analyse sur le téléphone », « Analyse en ligne avec Gemini et recherche web »). */
    internal fun routeLabel(plan: DeepPlan): String {
        val first = plan.engines.firstOrNull() ?: return ""
        if (first.local) return if (plan.sensitive) "Analyse sur le téléphone (image sensible, rien n'est envoyé)" else "Analyse sur le téléphone"
        val name = when (first.id) {
            "gemini" -> "Gemini"
            "claude" -> "Claude"
            "openai" -> "ChatGPT"
            "mistral" -> "Mistral"
            else -> first.id
        }
        return if (first.id == "gemini" || first.id == "claude") "Analyse en ligne avec $name et recherche web"
        else "Analyse en ligne avec $name"
    }

    /**
     * Décrit l'image en deux temps, sans bloquer :
     *  1. réponse rapide (petite image [jpegSmall], consigne courte, réflexion minimale) -> [onQuick] ;
     *  2. en parallèle, identification approfondie avec recherche web quand le moteur en ligne la propose
     *     (image plus grande [jpegLarge]) -> [onDeep].
     * Sensible ([sensitiveHint] : texte lu sur l'image par l'OCR du téléphone, règles d'AiRouter) : IA du téléphone seulement,
     * rien ne part sur internet. [onRoute] reçoit d'abord une phrase courte qui dit où part l'image.
     * IA du téléphone en premier : une seule passe, consigne approfondie, sans internet.
     * Tous les rappels arrivent sur le fil principal ; [onFinished] est toujours appelé en dernier.
     */
    fun describeDeep(
        ctx: Context, jpegSmall: ByteArray, jpegLarge: ByteArray,
        onQuick: (String) -> Unit, onDeep: (DeepResult) -> Unit, onError: (String) -> Unit,
        onFinished: () -> Unit = {}, sensitiveHint: String = "", onRoute: (String) -> Unit = {}
    ) {
        val app = ctx.applicationContext ?: ctx
        val plan = deepPlan(app, sensitiveHint)
        val engines = plan.engines
        if (engines.isEmpty()) {
            val msg = plan.blockedMessage ?: unavailableMessage(app)
            main.post { onError(msg); onFinished() }
            return
        }
        val route = routeLabel(plan)
        main.post { onRoute(route) }
        val prefs = Prefs(app)
        val cloud = engines.filter { !it.local }

        // IA du téléphone d'abord (sensible, ou mode local) : une seule passe approfondie, l'appareil ne tient pas deux calculs.
        if (engines.first().local) {
            Thread {
                try {
                    val r = parseDeep(LocalAi.generate(app, DEEP_SYSTEM, DEEP_PROMPT, jpegLarge), "", emptyList(), "local")
                    main.post {
                        onQuick(r.speech.ifBlank { "Je ne sais pas trop ce que je vois." })
                        if (r.details.isNotEmpty()) onDeep(r.copy(addsReference = false))
                        onFinished()
                    }
                } catch (e: Exception) {
                    main.post { onError(e.message ?: "erreur inconnue"); onFinished() }
                }
            }.start()
            return
        }

        val lock = Object()
        var quickText: String? = null      // réponse rapide déjà donnée
        var quickFailed: String? = null
        var deepDone = false
        var deepResult: DeepResult? = null
        var pending = 2

        fun finishOne() {
            pending--
            if (pending == 0) main.post(onFinished)
        }

        Thread {
            var text: String? = null
            var err: String? = null
            for (e in engines) {
                try {
                    text = (if (e.local) LocalAi.generate(app, SYSTEM, QUICK_PROMPT, jpegSmall)
                    else CloudAi.ask(prefs, e.id, SYSTEM, QUICK_PROMPT, jpegSmall, json = false, fast = true)).trim()
                    if (text.isNotBlank()) break
                } catch (ex: Exception) {
                    err = ex.message
                }
            }
            synchronized(lock) {
                val t = text
                if (deepDone && deepResult != null) {
                    // L'analyse approfondie est arrivée la première : elle a déjà tout dit.
                } else if (!t.isNullOrBlank()) {
                    quickText = t
                    main.post { onQuick(t) }
                } else {
                    quickFailed = err ?: "erreur inconnue"
                    if (deepDone) main.post { onError(quickFailed ?: "erreur inconnue") }
                }
                finishOne()
            }
        }.start()

        Thread {
            var result: DeepResult? = null
            for (e in cloud) {
                try {
                    val g = CloudAi.askGrounded(prefs, e.id, DEEP_SYSTEM, DEEP_PROMPT, jpegLarge)
                    result = parseDeep(g.text, "", g.sources, e.id)
                    if (result.speech.isNotBlank() || result.details.isNotEmpty()) break
                } catch (_: Exception) {
                }
            }
            synchronized(lock) {
                deepDone = true
                val r = result
                val q = quickText
                when {
                    r == null -> if (quickFailed != null) main.post { onError(quickFailed ?: "erreur inconnue") }
                    q != null -> {
                        val final = r.copy(addsReference = addsReference(q, r))
                        main.post { onDeep(final) }
                    }
                    else -> {
                        // Pas encore (ou pas du tout) de réponse rapide : l'analyse approfondie la remplace.
                        deepResult = r
                        main.post {
                            onQuick(r.speech.ifBlank { "Je ne sais pas trop ce que je vois." })
                            onDeep(r.copy(addsReference = false))
                        }
                    }
                }
                finishOne()
            }
        }.start()
    }

    /** Lit le format RESUME / EXACT / REFERENCES ; sinon garde le texte tel quel. */
    internal fun parseDeep(raw: String, quick: String, sources: List<CloudAi.Source>, engine: String): DeepResult {
        val text = raw.replace("**", "").replace("__", "").trim()
        val speech = StringBuilder()
        val details = ArrayList<String>()
        var exact = false
        var section = ""
        var sawMarker = false
        for (line0 in text.lines()) {
            val line = line0.trim()
            if (line.isEmpty()) continue
            val up = line.uppercase()
            when {
                up.startsWith("RESUME") || up.startsWith("RÉSUMÉ") -> {
                    section = "r"; sawMarker = true
                    speech.append(line.substringAfter(':', "").trim())
                }
                up.startsWith("EXACT") -> {
                    section = "e"; sawMarker = true
                    exact = line.substringAfter(':', "").trim().uppercase().startsWith("OUI")
                }
                up.startsWith("REFERENCES") || up.startsWith("RÉFÉRENCES") -> {
                    section = "d"; sawMarker = true
                    line.substringAfter(':', "").trim().takeIf { it.isNotEmpty() }?.let { details.add(it) }
                }
                section == "d" -> {
                    val d = line.trimStart('-', '*', '•', ' ').trim()
                    if (d.isNotEmpty() && !d.startsWith("(") && details.size < 8) details.add(d)
                }
                section == "r" -> speech.append(' ').append(line)
            }
        }
        val sp = if (sawMarker) speech.toString().trim() else text
        val r = DeepResult(sp, details, sources.take(CloudAi.MAX_SOURCES), exact, false, engine)
        return if (quick.isBlank()) r else r.copy(addsReference = addsReference(quick, r))
    }

    /** La réponse approfondie nomme-t-elle une référence exacte absente de la réponse rapide ? */
    internal fun addsReference(quick: String, deep: DeepResult): Boolean {
        if (!deep.exact || deep.details.isEmpty() || deep.speech.isBlank()) return false
        val q = norm(quick)
        return deep.details.any { d ->
            val value = d.substringAfter(':', d)
            val words = norm(value).split(' ').filter { it.length >= 3 }
            words.isNotEmpty() && words.any { !q.contains(it) }
        }
    }

    private fun norm(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ").trim()

    internal fun hostOf(url: String): String =
        Regex("^https?://([^/]+)").find(url)?.groupValues?.get(1)?.removePrefix("www.") ?: ""
}
