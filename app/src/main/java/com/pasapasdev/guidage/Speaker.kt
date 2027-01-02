package com.pasapasdev.guidage

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.UUID

/**
 * Guidâge parle à voix haute :
 *  - avec une voix naturelle, si la personne en a installé une ([NaturalVoice]) ;
 *  - sinon avec le téléphone : la meilleure voix dans la langue de Guidâge, masculine en français, ou celle choisie dans [VoiceActivity] ;
 *  - un peu plus vite que la normale, sans changer le ton : une voix déformée est une voix terne ;
 *  - découpe les longues réponses en phrases : la première commence à être dite tout de suite.
 */
class Speaker(context: Context, private val prefs: Prefs) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var ready = false

    /** Pas de synthèse vocale sur ce téléphone : tout reste écrit. */
    private var mute = false
    private val pending = mutableListOf<Pair<String, (() -> Unit)?>>()
    private val callbacks = mutableMapOf<String, () -> Unit>()

    /** Identifiant du dernier morceau de la phrase en cours (null = silence). */
    @Volatile
    private var lastId: String? = null

    @Volatile
    var speaking = false
        private set

    /** Voix utilisée en ce moment (pour l'affichage). */
    var currentVoice: Voice? = null
        private set

    /** Attendent de connaître les voix du téléphone. */
    private val curious = mutableListOf<(Collection<Voice>) -> Unit>()

    private val tts: TextToSpeech = TextToSpeech(app) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            applyVoice()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}

                override fun onDone(id: String?) = finished(id)

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = finished(id)

                override fun onError(id: String?, errorCode: Int) = finished(id)
            })
            // Tout ce qui a été demandé avant que la voix soit prête, d'un seul tenant : une parole coupe la précédente
            val waiting = pending.toList()
            pending.clear()
            if (waiting.isNotEmpty()) speak(waiting.joinToString(" ") { it.first }, asked = true) { waiting.forEach { it.second?.invoke() } }
        } else {
            mute = true
            dropPending()
        }
        main.post { curious.forEach { it(installed()) }; curious.clear() }
    }

    init {
        synchronized(all) {
            all.removeAll { it.get() == null }
            all.add(WeakReference(this))
        }
    }

    /** Les voix du téléphone, dès qu'il les a dites. Aucune si sa synthèse vocale ne répond pas. */
    fun voices(then: (Collection<Voice>) -> Unit) { if (ready || mute) then(installed()) else curious += then }
    private fun installed(): Collection<Voice> = try { if (ready) tts.voices.orEmpty() else emptySet() } catch (_: Exception) { emptySet() }

    /** Applique la voix et la vitesse (à rappeler après un changement dans [VoiceActivity]). */
    fun applyVoice() {
        if (!ready) return
        val loc = Locale.forLanguageTag(prefs.language)
        val r = try {
            tts.setLanguage(loc)
        } catch (_: Exception) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            try {
                tts.setLanguage(Locale.forLanguageTag(loc.language))
            } catch (_: Exception) {
            }
        }
        val v = try {
            chooseVoice(tts.voices ?: emptySet(), prefs.voiceName, prefs.language, netOk = true)
        } catch (_: Exception) {
            null
        }
        if (v != null) {
            try {
                tts.voice = v
            } catch (_: Exception) {
            }
        }
        currentVoice = v
        tts.setSpeechRate(prefs.speechRate)
        tts.setPitch(1f)
    }

    private fun finished(id: String?) {
        if (id == null) return
        val cb = synchronized(callbacks) { callbacks.remove(id) }
        if (id == lastId) {
            lastId = null
            speaking = false
        }
        if (cb != null) main.post(cb)
    }

    /** Dit le texte puis appelle [onDone] (sur le fil principal). [asked] : l'utilisateur vient de toucher « Écouter », même si la voix est coupée. */
    fun speak(text: String, asked: Boolean = false, onDone: (() -> Unit)? = null) {
        if (text.isBlank() || !(asked || prefs.speakReplies)) {
            onDone?.let { main.post(it) }
            return
        }
        VoicePack.reader(app, prefs)?.let { natural(it, text, onDone); return }
        phone(text, onDone)
    }

    /** Avec la voix du téléphone. */
    private fun phone(text: String, onDone: (() -> Unit)?) {
        NaturalVoice.stop()
        if (mute) { lastId = null; speaking = false; onDone?.let { main.post(it) }; return }
        if (!ready) {
            pending.add(text to onDone)
            // Une synthèse qui ne démarre pas ne bloque rien : le texte reste écrit
            if (pending.size == 1) main.postDelayed({ if (!ready) dropPending() }, START_MS)
            return
        }
        val parts = chunks(text.replace('\u00A0', ' '))   // l'espace insécable ne sert qu'à l'affichage
        val ids = parts.map { UUID.randomUUID().toString() }
        val last = ids.last()
        synchronized(callbacks) {
            // Les phrases interrompues ne rappelleront pas : on garde seulement la nouvelle
            callbacks.clear()
            if (onDone != null) callbacks[last] = onDone
        }
        lastId = last
        speaking = true
        parts.forEachIndexed { i, p ->
            val r = tts.speak(p, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), ids[i])
            if (r == TextToSpeech.ERROR && i == parts.lastIndex) finished(last)
        }
    }

    private fun natural(reader: Reader, text: String, onDone: (() -> Unit)?) {
        val id = UUID.randomUUID().toString()
        synchronized(callbacks) { callbacks.clear(); if (onDone != null) callbacks[id] = onDone }
        if (ready) tts.stop()
        lastId = id
        speaking = true
        val parts = NaturalVoice.parts(text)
        NaturalVoice.say(app, parts, reader, Lang.now.code, prefs.speechRate) { left -> main.post {
            if (left < 0 || lastId != id) finished(id)
            // Elle n'a pas pu : la voix du téléphone dit le reste
            else { val cb = synchronized(callbacks) { callbacks.remove(id) }; phone(parts.drop(left).joinToString(" "), cb) }
        } }
    }

    /** Ce qui sera sans doute dit ensuite : la voix naturelle le prépare. */
    fun prepare(text: String) { if (prefs.speakReplies && text.isNotBlank()) VoicePack.reader(app, prefs)?.let { NaturalVoice.prepare(app, NaturalVoice.parts(text), it, Lang.now.code, prefs.speechRate) } }

    fun stop() {
        NaturalVoice.stop()
        pending.clear()
        lastId = null
        tts.stop()
        speaking = false
    }

    /** Se tait, et rend la main comme à la fin du texte. */
    fun hush() {
        dropPending()
        val id = lastId ?: return
        stop()
        finished(id)
    }

    /** Oublie ce qui attendait que la voix soit prête. */
    private fun dropPending() {
        val waiting = pending.toList()
        pending.clear()
        waiting.forEach { w -> w.second?.let { main.post(it) } }
    }

    fun shutdown() {
        synchronized(all) { all.removeAll { it.get() == null || it.get() === this } }
        tts.stop()
        tts.shutdown()
    }

    companion object {
        const val MALE = 1
        const val FEMALE = -1
        const val UNKNOWN = 0

        /** Le temps laissé à la synthèse vocale du téléphone pour démarrer. */
        private const val START_MS = 8_000L

        private val all = mutableListOf<WeakReference<Speaker>>()

        private fun open() = synchronized(all) { all.mapNotNull { it.get() } }

        /** Réapplique la voix sur toutes les synthèses ouvertes (après un réglage). */
        fun refreshAll() = open().forEach { s -> s.main.post { s.applyVoice() } }

        /** Guidâge parle en ce moment. */
        val talking: Boolean get() = open().any { it.speaking || it.pending.isNotEmpty() }

        /** Le fait taire partout. */
        fun hushAll() = open().forEach { it.hush() }

        // Voix connues du moteur Google : fr-FR a/c/e et la voix par défaut « vlf » sont féminines, b/d masculines.
        private val GOOGLE_MALE = Regex("(^|[^a-z])(fr-fr-x-fr[bd]|fr-ca-x-ca[bd]|fr-be-x-be[bd]|fr-ch-x-ch[bd])($|[^a-z])")
        private val GOOGLE_FEMALE = Regex("(^|[^a-z])(fr-fr-x-fr[ace]|fr-fr-x-vlf|fr-ca-x-ca[ace]|fr-be-x-be[ace]|fr-ch-x-ch[ace])($|[^a-z])")

        /** Devine si une voix est masculine d'après son nom et ses caractéristiques (moteurs Google, Samsung, autres). */
        fun genderOf(name: String, features: Set<String>): Int {
            val n = name.lowercase(Locale.ROOT)
            val f = features.joinToString(" ").lowercase(Locale.ROOT)
            if (Regex("\\bfemale\\b|gender=f|feminin|femme|woman").containsMatchIn(f)) return FEMALE
            if (Regex("\\bmale\\b|gender=m|masculin|homme|\\bman\\b").containsMatchIn(f)) return MALE
            if (GOOGLE_MALE.containsMatchIn(n)) return MALE
            if (GOOGLE_FEMALE.containsMatchIn(n)) return FEMALE
            // Samsung : « fr-FR-SMTm00 » (homme) / « fr-FR-SMTf00 » (femme)
            if (Regex("smtm\\d").containsMatchIn(n)) return MALE
            if (Regex("smtf\\d").containsMatchIn(n)) return FEMALE
            if (Regex("female|femme|feminin|woman|girl").containsMatchIn(n)) return FEMALE
            if (Regex("(^|[^a-z])(male|homme|masculin|man)($|[^a-z])").containsMatchIn(n)) return MALE
            // Autres moteurs : prénoms courants
            if (Regex("thomas|nicolas|mathieu|paul|antoine|olivier|henri|jacques|remy|sebastien").containsMatchIn(n)) return MALE
            if (Regex("amelie|audrey|aurelie|marie|julie|celine|chantal|lea|virginie|sophie|claire").containsMatchIn(n)) return FEMALE
            return UNKNOWN
        }

        fun notInstalled(v: Voice) = (v.features ?: emptySet()).contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)

        /** En français, Guidâge cherche une voix d'homme. Ailleurs, les noms des voix ne disent pas qui parle : il prend la meilleure. */
        internal val deep: Boolean get() = Lang.french

        /** Voix utilisables dans la langue [language], de la meilleure à la moins bonne pour Guidâge. */
        fun voices(voices: Collection<Voice>, language: String): List<Voice> {
            val want = Locale.forLanguageTag(language)
            return voices.filter { it.locale.language == want.language && !notInstalled(it) }
                .sortedByDescending { score(it, want) }
        }

        private fun score(v: Voice, want: Locale): Int {
            var s = 0
            if (deep) s += when (genderOf(v.name, v.features ?: emptySet())) {
                MALE -> 1000; FEMALE -> 0; else -> 400
            }
            if (v.locale.country.equals(want.country, true)) s += 60 else if (v.locale.country.equals(Lang.home(want.language), true)) s += 40
            s += v.quality / 10                     // 500 (très haute) → +50
            s -= v.latency / 20                     // latence faible = réponse plus rapide
            if (v.isNetworkConnectionRequired) s -= 45 // une voix en ligne démarre moins vite, et envoie la phrase
            return s
        }

        /** [preferred] = nom choisi par l'utilisateur ("" = automatique). */
        fun chooseVoice(voices: Collection<Voice>, preferred: String, language: String, netOk: Boolean): Voice? {
            if (preferred.isNotEmpty()) voices.firstOrNull { it.name == preferred && !notInstalled(it) }?.let { return it }
            val list = voices(voices, language).filter { netOk || !it.isNetworkConnectionRequired }
            return list.firstOrNull()
        }

        /**
         * Découpe une réponse en morceaux courts : le premier (une phrase, ou les premiers mots) est
         * synthétisé tout de suite, les suivants pendant qu'il est dit.
         */
        fun chunks(text: String): List<String> {
            val t = text.trim()
            if (t.length <= 140) return listOf(t)
            val sentences = Regex("(?<=[.!?;:…])\\s+").split(t).map { it.trim() }.filter { it.isNotEmpty() }
            val out = mutableListOf<String>()
            for (s in sentences) {
                if (s.length <= 220) {
                    out.add(s); continue
                }
                // Phrase très longue : on coupe aux virgules
                var cur = StringBuilder()
                for (piece in s.split(Regex("(?<=,)\\s+"))) {
                    if (cur.isNotEmpty() && cur.length + piece.length > 200) {
                        out.add(cur.toString()); cur = StringBuilder()
                    }
                    if (cur.isNotEmpty()) cur.append(' ')
                    cur.append(piece)
                }
                if (cur.isNotEmpty()) out.add(cur.toString())
            }
            // Premier morceau très court pour démarrer vite
            if (out.isNotEmpty() && out[0].length > 120) {
                val first = out[0]
                val cut = first.indexOf(',', 25).takeIf { it in 25..110 }
                if (cut != null) {
                    out[0] = first.substring(cut + 1).trim()
                    out.add(0, first.substring(0, cut + 1))
                }
            }
            return out.ifEmpty { listOf(t) }
        }
    }
}
