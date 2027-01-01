package com.daniel.voice

import android.content.Context
import android.content.SharedPreferences

/** Réglages de l'application, stockés en privé sur le téléphone. Le fichier garde son nom d'avant la 2.0 : la clé Gemini est conservée. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.applicationContext.getSharedPreferences("daniel", Context.MODE_PRIVATE)

    private fun bool(key: String, default: Boolean) = sp.getBoolean(key, default)
    private fun text(key: String, default: String = "") = sp.getString(key, default) ?: default

    /** Les consignes et les réponses sont aussi dites à voix haute. */
    var speakReplies: Boolean
        get() = bool("speak", true)
        set(v) = sp.edit().putBoolean("speak", v).apply()

    /** Accord donné dans [ConsentActivity] (édition Google Play) : contrôle de l'écran. */
    var accessConsent: Boolean
        get() = bool("consent_access", false)
        set(v) = sp.edit().putBoolean("consent_access", v).apply()

    /** Clé gratuite Google AI Studio (Gemini). */
    var apiKey: String
        get() = text("api_key")
        set(v) = sp.edit().putString("api_key", v.trim()).apply()
    val geminiReady: Boolean get() = apiKey.isNotBlank()

    var aiEnabled: Boolean
        get() = bool("ai_enabled", true)
        set(v) = sp.edit().putBoolean("ai_enabled", v).apply()

    /** Modèle Gemini utilisé (offre gratuite de Google AI Studio). */
    val aiModel: String get() = text("ai_model", DEFAULT_MODEL).ifEmpty { DEFAULT_MODEL }

    /** Une image de l'écran aide l'IA quand les boutons n'ont pas de nom. */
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

    /** Voix (nom de voix du moteur de synthèse) ; "" = choix automatique d'une voix masculine. */
    var voiceName: String
        get() = text("voice_name")
        set(v) = sp.edit().putString("voice_name", v).apply()
    val language: String get() = "fr-FR"

    /** Vitesse de parole (1.0 = normale). */
    var speechRate: Float
        get() = sp.getFloat("speech_rate", DEFAULT_RATE)
        set(v) = sp.edit().putFloat("speech_rate", v.coerceIn(0.6f, 2f)).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_RATE = 1.12f
    }
}
