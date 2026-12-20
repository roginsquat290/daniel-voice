package com.daniel.voice

import android.content.Context
import android.content.SharedPreferences

/** Réglages de l'application, stockés en privé sur le téléphone. */
class Prefs(context: Context) {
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

    /** Commande par les yeux et la tête (clignements, clins d'œil, clavier discret). Désactivée par défaut. */
    var eyeControl: Boolean
        get() = sp.getBoolean("eye_control", false)
        set(v) = sp.edit().putBoolean("eye_control", v).apply()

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

    /** true = utiliser Gemini en ligne même si une IA locale est installée. */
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

    /** Quel moteur d'IA utiliser : "gemini", "local" ou null (aucun). */
    fun aiProvider(localInstalled: Boolean): String? = when {
        !aiEnabled -> null
        geminiReady && (preferGemini || !localInstalled) -> "gemini"
        localInstalled -> "local"
        else -> null
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
    }
}
