package com.daniel.voice

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/**
 * Choix de la voix de Daniel : liste des voix françaises installées (avec des noms lisibles),
 * écoute d'un exemple, vitesse de parole, et accès à l'installation de nouvelles voix.
 * « Automatique » = la meilleure voix masculine disponible.
 */
object VoicePicker {

    private const val SAMPLE = "Bonjour, je suis Daniel. Dis-moi ce que je peux faire pour toi."

    fun show(activity: Activity) {
        val prefs = Prefs(activity)
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        var selected = prefs.voiceName
        var rate = prefs.speechRate
        var voices: List<Voice> = emptyList()
        var preview: TextToSpeech? = null

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val info = TextView(activity).apply {
            textSize = 14f
            text = "Recherche des voix installées…"
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(info)

        // Une ligne par voix : bouton de sélection + bouton « Écouter » pour comparer.
        val group = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val radios = mutableListOf<RadioButton>()
        val scroll = ScrollView(activity).apply { addView(group) }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(230)))

        val rateLabel = TextView(activity).apply {
            textSize = 14f
            setPadding(0, dp(12), 0, 0)
        }
        fun showRate() {
            rateLabel.text = String.format(Locale.FRANCE, "Vitesse de parole : %.2f x", rate)
        }
        showRate()
        root.addView(rateLabel)
        // 0,80 à 1,60 par pas de 0,05
        val seek = SeekBar(activity).apply {
            max = 16
            progress = ((rate - 0.8f) / 0.05f).toInt().coerceIn(0, 16)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    rate = 0.8f + p * 0.05f; showRate()
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(seek)

        val buttons = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        val install = Button(activity).apply { text = "Installer des voix"; isAllCaps = false }
        buttons.addView(install, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(buttons)

        /** Lit l'exemple avec la voix [name] ("" = automatique) à la vitesse choisie. */
        fun play(name: String) {
            val t = preview ?: return
            try {
                t.stop()
                t.language = Locale.forLanguageTag(prefs.language)
                val all = t.voices ?: emptySet()
                val v = Speaker.chooseVoice(all, name, prefs.language, netOk = true)
                if (v != null) t.voice = v
                val male = v != null && Speaker.genderOf(v.name, v.features ?: emptySet()) == Speaker.MALE
                t.setSpeechRate(rate)
                t.setPitch(if (male) 0.94f else if (name.isEmpty()) 0.82f else 1f)
                t.speak(SAMPLE, TextToSpeech.QUEUE_FLUSH, Bundle(), "preview")
            } catch (_: Exception) {
            }
        }

        fun select(rb: RadioButton) {
            radios.forEach { if (it !== rb) it.isChecked = false }
            rb.isChecked = true
            selected = rb.tag as? String ?: ""
        }

        fun addRow(name: String, label: String) {
            val rb = RadioButton(activity).apply {
                id = View.generateViewId()
                tag = name
                text = label
                isChecked = name == selected
                setOnClickListener { select(this); play(name) }
            }
            radios.add(rb)
            val ear = ImageButton(activity).apply {
                setImageResource(R.drawable.ic_play)
                setColorFilter(Color.rgb(60, 130, 230)) // visible sur fond clair comme sombre
                setBackgroundColor(Color.TRANSPARENT)
                contentDescription = "Écouter : $label"
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setOnClickListener { play(name) }
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(rb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(ear, LinearLayout.LayoutParams(dp(48), dp(48)))
            }
            group.addView(row)
        }

        fun fill(tts: TextToSpeech) {
            val all = try {
                tts.voices ?: emptySet()
            } catch (_: Exception) {
                emptySet<Voice>()
            }
            voices = Speaker.frenchVoices(all, prefs.language)
            group.removeAllViews()
            radios.clear()
            val auto = Speaker.chooseVoice(all, "", prefs.language, netOk = true)
            addRow("", "Automatique : meilleure voix masculine" + (auto?.let { " (${labelOf(it, voices)})" } ?: ""))
            voices.forEach { v -> addRow(v.name, labelOf(v, voices)) }
            if (radios.none { it.isChecked } && radios.isNotEmpty()) select(radios[0])
            val hasMale = voices.any { Speaker.genderOf(it.name, it.features ?: emptySet()) == Speaker.MALE }
            info.text = when {
                voices.isEmpty() -> "Aucune voix française n'est installée. Touche « Installer des voix », puis télécharge le français."
                !hasMale -> "Aucune voix d'homme n'est installée : Daniel utilise une voix rendue plus grave. " +
                    "Pour une vraie voix masculine, touche « Installer des voix » et télécharge « Français (France) ». " +
                    "De retour ici, touche le bouton lecture à droite de chaque voix pour les comparer."
                else -> "Touche le bouton lecture à droite d'une voix pour l'écouter, puis sélectionne celle que tu préfères. " +
                    "Les voix hors ligne répondent le plus vite."
            }
            info.setTextColor(if (!hasMale) Color.rgb(220, 120, 40) else info.currentTextColor)
        }

        preview = TextToSpeech(activity.applicationContext) { status ->
            activity.runOnUiThread {
                val t = preview
                if (status == TextToSpeech.SUCCESS && t != null) fill(t)
                else info.text = "Le moteur de synthèse vocale ne répond pas. Touche « Installer des voix »."
            }
        }

        install.setOnClickListener { openVoiceInstall(activity) }

        AlertDialog.Builder(activity)
            .setTitle("Voix de Daniel")
            .setView(root)
            .setPositiveButton("Enregistrer") { _, _ ->
                prefs.voiceName = selected
                prefs.speechRate = rate
                Speaker.refreshAll()
                Toast.makeText(activity, "Voix enregistrée", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Annuler", null)
            .setOnDismissListener {
                try {
                    preview?.stop(); preview?.shutdown()
                } catch (_: Exception) {
                }
                preview = null
            }
            .show()
    }

    /** « Voix masculine 1 (hors ligne, haute qualité) » */
    fun labelOf(v: Voice, list: List<Voice>): String {
        val g = Speaker.genderOf(v.name, v.features ?: emptySet())
        val same = list.filter { Speaker.genderOf(it.name, it.features ?: emptySet()) == g }
        val n = same.indexOfFirst { it.name == v.name }.let { if (it < 0) same.size + 1 else it + 1 }
        val kind = when (g) {
            Speaker.MALE -> "Voix masculine"
            Speaker.FEMALE -> "Voix féminine"
            else -> "Voix"
        }
        val details = mutableListOf<String>()
        when (v.locale.country.uppercase(Locale.ROOT)) {
            "CA" -> details.add("Canada")
            "BE" -> details.add("Belgique")
            "CH" -> details.add("Suisse")
        }
        details.add(if (v.isNetworkConnectionRequired) "en ligne" else "hors ligne")
        details.add(
            when {
                v.quality >= Voice.QUALITY_VERY_HIGH -> "très haute qualité"
                v.quality >= Voice.QUALITY_HIGH -> "haute qualité"
                v.quality >= Voice.QUALITY_NORMAL -> "qualité normale"
                else -> "qualité basique"
            }
        )
        return "$kind $n (${details.joinToString(", ")})"
    }

    /** Ouvre l'installation de voix du moteur (Google), sinon les réglages de synthèse vocale, sinon le Play Store. */
    fun openVoiceInstall(activity: Activity) {
        val attempts = listOf(
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage("com.google.android.tts"),
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.tts")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.tts")),
            Intent(android.provider.Settings.ACTION_SETTINGS)
        )
        for (i in attempts) {
            try {
                activity.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(activity, "Impossible d'ouvrir les réglages de voix", Toast.LENGTH_SHORT).show()
    }
}
