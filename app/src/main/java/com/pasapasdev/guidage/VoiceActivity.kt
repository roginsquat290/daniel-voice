package com.pasapasdev.guidage

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.widget.Button
import android.widget.LinearLayout
import java.util.Locale

/**
 * La voix de Guidâge : écouter chaque voix naturelle, même avant de l'installer, les installer toutes d'un seul bouton, régler la vitesse.
 * Les voix du téléphone restent là, pour qui les préfère. Tout choix compte aussitôt, et s'entend.
 */
class VoiceActivity : AppScreen() {

    companion object {
        fun intent(ctx: Context): Intent = Intent(ctx, VoiceActivity::class.java)

        /** « Voix masculine 1 (hors ligne, haute qualité) » */
        fun labelOf(v: Voice, list: List<Voice>): String {
            val g = Speaker.genderOf(v.name, v.features ?: emptySet())
            val same = list.filter { Speaker.genderOf(it.name, it.features ?: emptySet()) == g }
            val n = same.indexOfFirst { it.name == v.name }.let { if (it < 0) same.size + 1 else it + 1 }
            val kind = when (g) {
                Speaker.MALE -> tr("Voix masculine")
                Speaker.FEMALE -> tr("Voix féminine")
                else -> tr("Voix")
            }
            val details = mutableListOf<String>()
            // Le pays, quand ce n'est pas celui que l'on attend pour cette langue
            val home = Locale.forLanguageTag(Lang.now.tag).country
            v.locale.country.takeIf { it.isNotEmpty() && !it.equals(home, true) }?.let { details.add(v.locale.getDisplayCountry(Lang.locale)) }
            details.add(if (v.isNetworkConnectionRequired) tr("en ligne") else tr("hors ligne"))
            details.add(
                when {
                    v.quality >= Voice.QUALITY_VERY_HIGH -> tr("très haute qualité")
                    v.quality >= Voice.QUALITY_HIGH -> tr("haute qualité")
                    v.quality >= Voice.QUALITY_NORMAL -> tr("qualité normale")
                    else -> tr("qualité basique")
                }
            )
            return "$kind $n (${details.joinToString(", ")})"
        }

        /** L'enregistrement de chaque voix, fait avec le même calcul que dans le téléphone. */
        internal fun sample(ctx: Context, r: Reader) = ctx.resources.getIdentifier("voix_${r.name.lowercase()}_${Lang.now.code}", "raw", ctx.packageName)

        private const val CONDITIONS = "https://github.com/${Updater.REPO}/blob/main/docs/VOIX.md"
    }

    private var player: MediaPlayer? = null
    private val rows = HashMap<Reader, Button>()
    private var phoneVoices: Collection<Voice> = emptySet()
    /** Les voix viennent d'arriver sur cet écran : la première phrase dit si ce téléphone suit. */
    private var arriving = false

    override fun tour() = Tour.VOICE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar(tr("La voix de Guidâge"), help = true)
        natural(); speed(); phone()
    }

    override fun onResume() { super.onResume(); ui.removeCallbacks(watch); watch.run() }

    override fun onPause() { ui.removeCallbacks(watch); quiet(); super.onPause() }

    // ------------------------------------------------------------------ les voix naturelles

    private fun natural() {
        if (!VoicePack.fits(this)) return
        section(tr("Voix naturelles"), R.drawable.ic_volume) {
            para(tr("Touche un prénom pour l'entendre."), 17f)
            Reader.entries.take(4).forEach(::person)
            collapsible(tr("Écouter d'autres voix"), "voix:autres") { Reader.entries.drop(4).forEach(::person) }
            val state = para("", 16f).apply { tag = "voix:etat" }
            val install = button(tr("Installer ces voix ({0} Mo)", VoicePack.MB), primary = true) { askInstall() }.icon(R.drawable.ic_download).apply { big(); tag = "voix:installer" }
            val anyway = button(tr("Télécharger sans Wi-Fi")) { install(anyNetwork = true) }.icon(R.drawable.ic_network).apply { tag = "voix:sans_wifi" }
            val cancel = button(tr("Annuler")) { VoicePack.cancel(this); refreshAll() }.icon(R.drawable.ic_close).apply { tag = "voix:annuler" }
            val remove = button(tr("Supprimer les voix naturelles")) { VoicePack.delete(this); prefs.reader = ""; refreshAll() }.icon(R.drawable.ic_delete).apply { tag = "voix:supprimer" }
            para(tr("Ce sont des voix de synthèse. Elles parlent sans internet : ce qu'elles lisent ne quitte pas ton téléphone."), 15f)
            button(tr("Conditions d'utilisation des voix")) { open(Intent(Intent.ACTION_VIEW, Uri.parse(CONDITIONS))) }.icon(R.drawable.ic_web)
            refreshers.add {
                val p = VoicePack.progress(this)
                val busy = p.state == VoicePack.State.WAITING || p.state == VoicePack.State.LOADING
                state.text = when (p.state) {
                    VoicePack.State.NONE -> Reader.of(prefs.reader).let { if (it == null) "" else tr("Tu as choisi {0}.", it.label) + " " } + tr("Pour que Guidâge parle avec ces voix, installe-les une seule fois. Cela prend quelques minutes.")
                    VoicePack.State.WAITING -> tr("Le téléchargement attend le Wi-Fi.")
                    VoicePack.State.LOADING -> tr("Téléchargement : {0} %. Tu peux quitter cet écran.", p.percent)
                    VoicePack.State.CHECKING -> tr("Presque prêt : je vérifie les voix.")
                    VoicePack.State.NO_ROOM -> tr("Il n'y a pas assez de place dans ton téléphone. Supprime des photos ou des applis, puis réessaie.")
                    VoicePack.State.FAILED -> tr("Le téléchargement n'a pas marché. Vérifie ta connexion, puis réessaie.")
                    VoicePack.State.READY -> when {
                        prefs.reader.isEmpty() && prefs.voicePace > VoicePack.SLOW -> tr("Ce téléphone est trop lent pour ces voix : elles te feraient attendre. J'ai gardé celle du téléphone.")
                        prefs.reader.isNotEmpty() && prefs.voiceTries > 1 -> tr("Cette voix s'est arrêtée toute seule. J'ai repris celle du téléphone.")
                        else -> tr("Les voix sont installées.")
                    }
                }
                state.setTextColor(if (p.state == VoicePack.State.NO_ROOM || p.state == VoicePack.State.FAILED) RUST else INK)
                install.show(p.state == VoicePack.State.NONE || p.state == VoicePack.State.NO_ROOM || p.state == VoicePack.State.FAILED)
                anyway.show(p.state == VoicePack.State.WAITING)
                cancel.show(busy)
                remove.show(p.state == VoicePack.State.READY)
                if (p.state == VoicePack.State.CHECKING) arriving = true
                else if (p.state == VoicePack.State.READY && arriving) { arriving = false; hello() }
                for ((r, b) in rows) paint(b, r == VoicePack.reader(this, prefs))
            }
        }
    }

    private fun Button.show(on: Boolean) { visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE }

    private fun person(r: Reader) {
        rows[r] = button(if (r.man) tr("{0} : voix d'homme", r.label) else tr("{0} : voix de femme", r.label)) { choose(r) }.apply { tag = "voix:${r.name}" }
    }

    private fun paint(b: Button, mine: Boolean) { styleButton(b, mine); b.steady(); b.textSize = 17f; b.icon(if (mine) R.drawable.ic_check else R.drawable.ic_play) }

    private fun choose(r: Reader) {
        prefs.reader = r.name; prefs.voiceTries = 0; prefs.voiceKept = prefs.voicePace > VoicePack.SLOW
        refreshAll()
        if (VoicePack.ready(this)) read() else play(sample(this, r))
    }

    /** Sans Wi-Fi, elle choisit : maintenant, avec son forfait, ou plus tard. */
    private fun askInstall() {
        if (!VoicePack.costs(this)) { install(anyNetwork = false); return }
        AlertDialog.Builder(this).setTitle(tr("Tu n'es pas en Wi-Fi"))
            .setMessage(tr("Ces voix pèsent {0} Mo. Télécharger maintenant les prend sur ton forfait internet.", VoicePack.MB))
            .setPositiveButton(tr("Télécharger maintenant")) { _, _ -> install(anyNetwork = true) }
            .setNegativeButton(tr("Attendre le Wi-Fi")) { _, _ -> install(anyNetwork = false) }.show()
    }

    private fun install(anyNetwork: Boolean) {
        quiet()
        if (prefs.reader.isEmpty()) prefs.reader = Reader.PAUL.name
        VoicePack.download(this, anyNetwork)
        refreshAll(); ui.removeCallbacks(watch); watch.run()
    }

    /** Suit le téléchargement, tant que l'écran est ouvert. */
    private val watch = object : Runnable {
        override fun run() {
            val state = VoicePack.progress(this@VoiceActivity).state
            if (state == VoicePack.State.WAITING || state == VoicePack.State.LOADING || state == VoicePack.State.CHECKING || arriving) { refreshAll(); ui.postDelayed(this, 1000) }
        }
    }

    /** La première phrase d'une voix toute neuve. Elle dit aussi si ce téléphone suit ([VoicePack.worked]). */
    private fun hello() = Say.read(this, SAMPLE) { if (!isDestroyed) refreshAll() }

    // ------------------------------------------------------------------ la vitesse

    private fun speed() = section(tr("Vitesse"), R.drawable.ic_settings) {
        val now = para("", 17f).apply { tag = "voix:vitesse" }
        refreshers.add { now.text = tr("Vitesse de parole : {0}", String.format(Lang.locale, "%.1f", prefs.speechRate)) }
        fun change(by: Float) { prefs.speechRate = Math.round((prefs.speechRate + by) * 10) / 10f; prefs.speechRate = prefs.speechRate.coerceIn(0.7f, 1.6f); Speaker.refreshAll(); refreshAll(); read() }
        button(tr("Moins vite")) { change(-0.1f) }.apply { textSize = 17f; tag = "voix:moins_vite" }
        button(tr("Plus vite")) { change(0.1f) }.apply { textSize = 17f; tag = "voix:plus_vite" }
    }

    // ------------------------------------------------------------------ les voix du téléphone

    private fun phone() = section(tr("Voix du téléphone"), R.drawable.ic_smartphone) {
        val use = button(tr("Parler avec la voix du téléphone")) { prefs.reader = ""; refreshAll(); read() }.apply { tag = "voix:telephone" }
        refreshers.add { paint(use, VoicePack.reader(this, prefs) == null) }
        collapsible(tr("Choisir une voix du téléphone"), "voix:liste") {
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also { container.addView(it, lpFull()) }
            fun fill() {
                val before = container
                container = list
                list.removeAllViews()
                val all = Speaker.voices(phoneVoices, prefs.language)
                if (all.isEmpty()) para(tr("Ton téléphone n'a aucune voix dans cette langue : {0}.", Lang.now.name), 16f)
                else radios(listOf("" to tr("Automatique")) + all.map { it.name to labelOf(it, all) }, prefs.voiceName.takeIf { n -> all.any { it.name == n } } ?: "") {
                    prefs.voiceName = it; prefs.reader = ""; Speaker.refreshAll(); refreshAll(); read()
                }
                container = before
            }
            fill()
            Say.voices(this) { if (!isDestroyed) { phoneVoices = it; fill() } }
            button(tr("Réglages des voix du téléphone")) { openPhoneVoices() }.icon(R.drawable.ic_settings).tag = "voix:reglages"
        }
    }

    /** La page d'Android, d'où l'on va au moteur de voix ; sinon, celle où Google propose les siennes. */
    private fun openPhoneVoices() {
        val google = "com.google.android.tts"
        for (i in listOf(
            Intent("com.android.settings.TTS_SETTINGS"), Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(google), Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$google")), Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$google"))
        )) try { startActivity(i); return } catch (_: Exception) { }
        toast(tr("Impossible d'ouvrir cet écran sur ce téléphone"), true)
    }

    // ------------------------------------------------------------------ se faire entendre

    private val SAMPLE get() = tr("Bonjour, je suis Guidâge. Je te montre où toucher, pas à pas.")

    private fun read() { quiet(); Say.read(this, SAMPLE) {} }

    private fun quiet() { Say.hush(); try { player?.release() } catch (_: Exception) { }; player = null }

    private fun play(sound: Int) {
        quiet()
        if (sound != 0) player = try { MediaPlayer.create(this, sound)?.apply { start() } } catch (_: Exception) { null }
    }
}
