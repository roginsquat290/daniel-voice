package com.daniel.voice

import android.content.Context
import android.content.SharedPreferences

/** Réglages de l'application, stockés en privé sur le téléphone. */
class Prefs(context: Context) : Tutorial.SeenStore {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("daniel", Context.MODE_PRIVATE)

    var wakeWordEnabled: Boolean
        get() = sp.getBoolean("wake_enabled", true)
        set(v) = sp.edit().putBoolean("wake_enabled", v).apply()

    var wakeWord: String
        get() = sp.getString("wake_word", "Daniel") ?: "Daniel"
        set(v) = sp.edit().putString("wake_word", v.trim().ifEmpty { "Daniel" }).apply()

    var language: String
        get() = sp.getString("language", "fr-FR") ?: "fr-FR"
        set(v) = sp.edit().putString("language", v).apply()

    var speakReplies: Boolean
        get() = sp.getBoolean("speak", true)
        set(v) = sp.edit().putBoolean("speak", v).apply()

    var showBubble: Boolean
        get() = sp.getBoolean("bubble", true)
        set(v) = sp.edit().putBoolean("bubble", v).apply()

    /** Anti-arnaque : Daniel prévient à voix haute quand un message reçu ressemble à une arnaque. */
    var scamGuard: Boolean
        get() = sp.getBoolean("scam_guard", true)
        set(v) = sp.edit().putBoolean("scam_guard", v).apply()

    /** Accords donnés dans [ConsentActivity] (édition Google Play) : contrôle de l'écran, écoute en continu. */
    var accessConsent: Boolean
        get() = sp.getBoolean("consent_access", false)
        set(v) = sp.edit().putBoolean("consent_access", v).apply()

    var micConsent: Boolean
        get() = sp.getBoolean("consent_mic", false)
        set(v) = sp.edit().putBoolean("consent_mic", v).apply()

    var startOnBoot: Boolean
        get() = sp.getBoolean("boot", false)
        set(v) = sp.edit().putBoolean("boot", v).apply()

    var muteBeeps: Boolean
        get() = sp.getBoolean("mute_beeps", true)
        set(v) = sp.edit().putBoolean("mute_beeps", v).apply()

    /** Clé gratuite Google AI Studio (Gemini). */
    var apiKey: String
        get() = sp.getString("api_key", "") ?: ""
        set(v) = sp.edit().putString("api_key", v.trim()).apply()

    var aiEnabled: Boolean
        get() = sp.getBoolean("ai_enabled", true)
        set(v) = sp.edit().putBoolean("ai_enabled", v).apply()

    /** Modèle Gemini utilisé (offre gratuite de Google AI Studio). */
    var aiModel: String
        get() = sp.getString("ai_model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("ai_model", v.trim().ifEmpty { DEFAULT_MODEL }).apply()

    var aiUseScreenshots: Boolean
        get() = sp.getBoolean("ai_screens", true)
        set(v) = sp.edit().putBoolean("ai_screens", v).apply()

    /** Modèle local installé (id du catalogue). */
    var localModelId: String
        get() = sp.getString("local_model", "") ?: ""
        set(v) = sp.edit().putString("local_model", v).apply()

    var pendingDownloadId: Long
        get() = sp.getLong("dl_id", -1)
        set(v) = sp.edit().putLong("dl_id", v).apply()

    var pendingModelId: String
        get() = sp.getString("dl_model", "") ?: ""
        set(v) = sp.edit().putString("dl_model", v).apply()

    /** true = utiliser Gemini en ligne même si une IA du téléphone est installée. */
    var preferGemini: Boolean
        get() = sp.getBoolean("prefer_gemini", false)
        set(v) = sp.edit().putBoolean("prefer_gemini", v).apply()

    var lastVersionCode: Int
        get() = sp.getInt("last_version", 0)
        set(v) = sp.edit().putInt("last_version", v).apply()

    /** Daniel écoutait (pour le relancer tout seul après une mise à jour). */
    var wasRunning: Boolean
        get() = sp.getBoolean("was_running", false)
        set(v) = sp.edit().putBoolean("was_running", v).apply()

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding_done", false)
        set(v) = sp.edit().putBoolean("onboarding_done", v).apply()

    var lastUpdateCheck: Long
        get() = sp.getLong("upd_check", 0)
        set(v) = sp.edit().putLong("upd_check", v).apply()

    var updateDownloadId: Long
        get() = sp.getLong("upd_dl", -1)
        set(v) = sp.edit().putLong("upd_dl", v).apply()

    val geminiReady: Boolean get() = apiKey.isNotBlank()

    /**
     * Mode d'IA : "auto" (mixte : local pour le sensible, Gemini pour le reste, payant en renfort),
     * "local", "gemini" ou "paid" (IA payante d'abord). Les anciennes installations qui préféraient
     * Gemini gardent un comportement équivalent en mode automatique.
     */
    var aiMode: String
        get() = sp.getString("ai_mode", "auto") ?: "auto"
        set(v) = sp.edit().putString("ai_mode", v).apply()

    /**
     * Mode d'IA pour un usage précis : "tasks" (actions sur l'écran), "vision" (caméra, décrire, lire),
     * "pdf" (scan vers PDF), "chat" (questions et réponses). "default" = suivre le mode général.
     */
    fun aiModeFor(usage: String): String =
        (sp.getString("ai_mode_$usage", "default") ?: "default").let { if (it == "default") aiMode else it }
    fun aiModeRaw(usage: String): String = sp.getString("ai_mode_$usage", "default") ?: "default"
    fun setAiModeFor(usage: String, v: String) = sp.edit().putString("ai_mode_$usage", v).apply()

    /** Garder sur le téléphone (IA du téléphone) tout ce qui touche à la banque, la santé, les mots de passe… */
    var protectSensitive: Boolean
        get() = sp.getBoolean("protect_sensitive", true)
        set(v) = sp.edit().putBoolean("protect_sensitive", v).apply()

    /** Mots ajoutés par l'utilisateur : applications ou sujets à traiter comme sensibles (séparés par des virgules). */
    var sensitiveExtra: String
        get() = sp.getString("sensitive_extra", "") ?: ""
        set(v) = sp.edit().putString("sensitive_extra", v.trim()).apply()

    /** IA payante choisie : "claude", "openai" ou "mistral". */
    var paidProvider: String
        get() = sp.getString("paid_provider", "claude") ?: "claude"
        set(v) = sp.edit().putString("paid_provider", v).apply()

    fun paidKey(provider: String = paidProvider): String = sp.getString("paid_key_$provider", "") ?: ""
    fun setPaidKey(provider: String, v: String) = sp.edit().putString("paid_key_$provider", v.trim()).apply()

    fun paidModel(provider: String = paidProvider): String =
        (sp.getString("paid_model_$provider", "") ?: "").ifBlank { CloudAi.defaultModel(provider) }
    fun setPaidModel(provider: String, v: String) = sp.edit().putString("paid_model_$provider", v.trim()).apply()

    val paidReady: Boolean get() = paidKey().isNotBlank()

    /** Ancien choix simple, gardé pour la compatibilité : true si au moins une IA est utilisable. */
    fun aiProvider(localInstalled: Boolean): String? =
        if (!aiEnabled) null else if (geminiReady || paidReady || localInstalled) "mixte" else null

    /** « 1,2 s, trajet connu d'avance » : le temps mis par le dernier guidage pour donner sa première consigne, et ce qui l'a donnée. */
    var lastGuide: String
        get() = sp.getString("last_guide", "") ?: ""
        set(v) = sp.edit().putString("last_guide", v).apply()

    /** Mémoire sélective : Daniel retient tout seul les tâches réussies pour les refaire sans IA. */
    var learnTasks: Boolean
        get() = sp.getBoolean("learn_tasks", true)
        set(v) = sp.edit().putBoolean("learn_tasks", v).apply()

    /** Garder les trajets déjà montrés (« montre-moi comment »), pour les remontrer sans IA. */
    var keepRoutes: Boolean
        get() = sp.getBoolean("keep_routes", true)
        set(v) = sp.edit().putBoolean("keep_routes", v).apply()

    /** Oubli automatique des éléments non gardés, inutilisés depuis ce nombre de jours (0 = jamais). */
    var memoryForgetDays: Int
        get() = sp.getInt("memory_forget_days", 0)
        set(v) = sp.edit().putInt("memory_forget_days", v).apply()

    /** Voix de Daniel (nom de voix du moteur de synthèse) ; "" = choix automatique d'une voix masculine. */
    var voiceName: String
        get() = sp.getString("voice_name", "") ?: ""
        set(v) = sp.edit().putString("voice_name", v).apply()

    /** « Daniel, stop » pendant qu'il lit un long texte ([BargeIn]). */
    var bargeIn: Boolean
        get() = sp.getBoolean("barge_in", true)
        set(v) = sp.edit().putBoolean("barge_in", v).apply()

    /** Vitesse de parole de Daniel (1.0 = normale). */
    var speechRate: Float
        get() = sp.getFloat("speech_rate", DEFAULT_RATE)
        set(v) = sp.edit().putFloat("speech_rate", v.coerceIn(0.6f, 2f)).apply()

    // ---- bulles d'aide : une clé par visite guidée déjà vue
    override fun isTourSeen(key: String) = sp.getBoolean(TOUR_PREFIX + key, false)
    override fun setTourSeen(key: String, seen: Boolean) = sp.edit().putBoolean(TOUR_PREFIX + key, seen).apply()
    override fun resetTours() {
        val e = sp.edit()
        sp.all.keys.filter { it.startsWith(TOUR_PREFIX) }.forEach { e.remove(it) }
        e.apply()
    }

    companion object {
        private const val TOUR_PREFIX = "tour_seen_"
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_RATE = 1.12f
    }
}
