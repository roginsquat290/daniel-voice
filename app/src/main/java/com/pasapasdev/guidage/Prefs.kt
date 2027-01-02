package com.pasapasdev.guidage

import android.content.Context
import android.content.SharedPreferences

/** Réglages de l'application, stockés en privé sur le téléphone. */
class Prefs(context: Context) : Tour.Memory {
    private val sp: SharedPreferences = context.applicationContext.getSharedPreferences("guidage", Context.MODE_PRIVATE)

    private fun bool(key: String, default: Boolean) = sp.getBoolean(key, default)
    private fun text(key: String, default: String = "") = sp.getString(key, default) ?: default

    /** Les consignes et les réponses sont aussi dites à voix haute. */
    var speakReplies: Boolean
        get() = bool("speak", true)
        set(v) = sp.edit().putBoolean("speak", v).apply()

    /** De grandes lettres dans tout Guidâge ([Letters]). */
    var bigLetters: Boolean
        get() = bool("big_letters", false)
        set(v) = sp.edit().putBoolean("big_letters", v).apply()

    /** Un proche peut proposer un pas à pas par message ([Helper]). */
    var remoteHelp: Boolean
        get() = bool("remote_help", false)
        set(v) = sp.edit().putBoolean("remote_help", v).apply()

    /** Les personnes que l'utilisateur a dit connaître : leur nom, tel que le téléphone l'affiche. */
    var relatives: Set<String>
        get() = sp.getStringSet("relatives", null)?.toSet().orEmpty()
        set(v) = sp.edit().putStringSet("relatives", v).apply()

    /** Ce qu'un proche propose de montrer, et son prénom, en attendant la fin des premiers pas ([RelativeActivity]). */
    var pendingAsk: Pair<String, String>?
        get() = text("ask_goal").takeIf { it.isNotEmpty() }?.let { text("ask_from") to it }
        set(v) = sp.edit().putString("ask_from", v?.first).putString("ask_goal", v?.second).apply()

    /** Le prénom d'un proche et la clé Gemini qu'il prête, en attendant que la personne dise oui à l'IA ([WelcomeActivity]). */
    var lentKey: Pair<String, String>?
        get() = text("lent_key").takeIf { it.isNotEmpty() }?.let { text("lent_from") to it }
        set(v) = sp.edit().putString("lent_from", v?.first).putString("lent_key", v?.second).putLong("lent_at", System.currentTimeMillis()).apply()
    /** Laissée sans réponse, une clé prêtée ne reste pas sur le téléphone : une semaine, puis elle est effacée. */
    fun forgetLentKey(now: Long = System.currentTimeMillis()) { if (lentKey != null && now - sp.getLong("lent_at", now) > 7 * 86_400_000L) lentKey = null }

    /** L'écran d'où la personne est partie activer le contrôle de l'écran : [ControlService] l'y ramène. */
    /** L'appli choisie la dernière fois pour ce genre de demande (« mails »). */
    fun usualApp(family: String): String = text("usual_$family")
    fun usualApp(family: String, pkg: String) = sp.edit().putString("usual_$family", pkg).apply()
    fun forgetUsualApps() = sp.edit().apply { sp.all.keys.filter { it.startsWith("usual_") }.forEach { remove(it) } }.apply()

    fun comeBack(screen: String) = sp.edit().putString("back_to", screen).putLong("back_at", System.currentTimeMillis()).apply()
    fun takeComeBack(): String? {
        val to = text("back_to").takeIf { it.isNotEmpty() && System.currentTimeMillis() - sp.getLong("back_at", 0) in 0..BACK_MS }
        sp.edit().remove("back_to").remove("back_at").apply()
        return to
    }

    /** Les bulles d'aide déjà vues ([Tour]). */
    override fun seen(tour: String) = seenAt(tour) > 0
    override fun setSeen(tour: String, seen: Boolean) = sp.edit().putLong("bulles_$tour", if (seen) System.currentTimeMillis() else 0).apply()
    /** Quand, ou 0. */
    fun seenAt(tour: String): Long = sp.getLong("bulles_$tour", 0)

    /** Les premiers pas ([WelcomeActivity]) ont été montrés. */
    var welcomed: Boolean
        get() = bool("welcomed", false)
        set(v) = sp.edit().putBoolean("welcomed", v).apply()

    /** Accord donné dans [ConsentActivity] (édition Google Play) : contrôle de l'écran. */
    var accessConsent: Boolean
        get() = bool("consent_access", false)
        set(v) = sp.edit().putBoolean("consent_access", v).apply()

    /** Clé gratuite Google AI Studio (Gemini). */
    var apiKey: String
        get() = text("api_key")
        set(v) = sp.edit().putString("api_key", v.trim()).apply()
    val geminiReady: Boolean get() = apiKey.isNotBlank()

    /** L'IA incluse, sans clé ([IncludedAi]) : la personne a dit oui. */
    var includedAi: Boolean
        get() = bool("included_ai", false)
        set(v) = sp.edit().putBoolean("included_ai", v).apply()
    /** Une IA peut répondre : celle de la personne, ou celle qui est incluse. */
    val aiReady: Boolean get() = geminiReady || includedAi && IncludedAi.available

    /** Un numéro tiré au hasard, qui change chaque jour : le relais compte avec lui les demandes du jour, et ne peut rien en apprendre d'autre. */
    val relayId: String get() = synchronized(Prefs) {
        val day = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString()
        text("relay_id").let { if (it.startsWith("$day ")) return@synchronized it.substringAfter(' ') }
        java.util.UUID.randomUUID().toString().also { sp.edit().putString("relay_id", "$day $it").apply() }
    }

    var aiEnabled: Boolean
        get() = bool("ai_enabled", true)
        set(v) = sp.edit().putBoolean("ai_enabled", v).apply()

    /** L'IA peut lire la phrase d'un réflexe que Guidâge ne comprend pas seul : la personne a dit oui la première fois ([ReflexActivity]). */
    var reflexAi: Boolean
        get() = bool("reflex_ai", false)
        set(v) = sp.edit().putBoolean("reflex_ai", v).apply()

    /** Modèle Gemini utilisé. */
    val aiModel: String get() = text("ai_model", DEFAULT_MODEL).ifEmpty { DEFAULT_MODEL }

    /** Une image de l'écran aide l'IA quand il manque le nom d'un bouton ([GuideAi]). */
    var aiUseScreenshots: Boolean
        get() = bool("ai_screens", true)
        set(v) = sp.edit().putBoolean("ai_screens", v).apply()

    /** Mots ajoutés par l'utilisateur : applications ou sujets à ne jamais montrer à une IA (séparés par des virgules). */
    var sensitiveExtra: String
        get() = text("sensitive_extra")
        set(v) = sp.edit().putString("sensitive_extra", v.trim()).apply()

    var lastVersionCode: Int
        get() = sp.getInt("last_version", 0)
        set(v) = sp.edit().putInt("last_version", v).apply()

    var lastUpdateCheck: Long
        get() = sp.getLong("upd_check", 0)
        set(v) = sp.edit().putLong("upd_check", v).apply()

    var updateDownloadId: Long
        get() = sp.getLong("upd_dl", -1)
        set(v) = sp.edit().putLong("upd_dl", v).apply()

    /** La langue choisie ([Lang.Tongue.code]) ; "" = celle du téléphone. */
    var tongue: String
        get() = text("langue")
        set(v) = sp.edit().putString("langue", v).apply()

    /** Voix (nom de voix du moteur de synthèse) ; "" = choix automatique. Chaque langue a la sienne. */
    var voiceName: String
        get() = text(voiceKey)
        set(v) = sp.edit().putString(voiceKey, v).apply()
    private val voiceKey get() = if (Lang.french) "voice_name" else "voice_name_" + Lang.now.code
    /** Pour la voix et la dictée du téléphone. */
    val language: String get() = Lang.locale.toLanguageTag()

    /** Vitesse de parole (1.0 = normale). */
    var speechRate: Float
        get() = sp.getFloat("speech_rate", DEFAULT_RATE)
        set(v) = sp.edit().putFloat("speech_rate", v.coerceIn(0.6f, 2f)).apply()

    /** La voix naturelle choisie ([Reader]) ; "" = une voix du téléphone. */
    var reader: String
        get() = text("lecteur")
        set(v) = sp.edit().putString("lecteur", v).apply()
    /** Les téléchargements en cours des voix naturelles. */
    var voiceDownloads: List<Long>
        get() = text("voix_dl").split(',').mapNotNull { it.toLongOrNull() }
        set(v) = sp.edit().putString("voix_dl", v.joinToString(",")).apply()
    /** Essais de suite qui n'ont rien donné. Écrit tout de suite : la suite peut arrêter Guidâge. */
    var voiceTries: Int
        get() = sp.getInt("voix_essais", 0)
        set(v) { sp.edit().putInt("voix_essais", v).commit() }
    /** Secondes de calcul pour une seconde de voix, mesurées sur ce téléphone ; 0 = pas encore. */
    var voicePace: Float
        get() = sp.getFloat("voix_allure", 0f)
        set(v) = sp.edit().putFloat("voix_allure", v).apply()
    /** La personne a repris une voix naturelle en sachant qu'elle est lente. */
    var voiceKept: Boolean
        get() = bool("voix_gardee", false)
        set(v) = sp.edit().putBoolean("voix_gardee", v).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_RATE = 1.12f
        /** Au-delà, la personne est passée à autre chose. */
        private const val BACK_MS = 10 * 60_000L
    }
}
