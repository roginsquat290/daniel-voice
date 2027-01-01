package com.pasapasdev.guidage

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/**
 * S'entraîner avant un réglage d'Android : un dessin des écrans qui vont s'ouvrir, avec une bulle et l'anneau corail. La personne touche
 * ce qui est entouré, et le dessin passe à la suite. Rien ne change sur le téléphone. Sur ces écrans-là, Guidâge ne peut pas encore poser
 * ses bulles : Android ne le permet qu'une fois le réglage fait.
 */
@SuppressLint("ViewConstructor", "UseSwitchCompatOrMaterialCode")
class Rehearsal(ctx: Context, private val scenes: List<Scene>, private val onSay: (String) -> Unit, private val onDone: () -> Unit) : LinearLayout(ctx) {

    /** Un écran dessiné. [say] : la bulle. */
    class Scene(val title: String, val say: String, val lines: List<Line>)
    class Line(val text: String, val kind: Kind = Kind.ROW, val hit: Boolean = false)
    /** [CHECK] : une case ; celle qui n'est pas à toucher est déjà cochée. */
    enum class Kind { ROW, SWITCH, BUTTON, DOTS, TEXT, CHECK }

    companion object {
        private const val NAME = "Guidâge"

        /** Activer le contrôle de l'écran. Les noms sont ceux qu'écrit Android, dans la langue du téléphone ([sys]). */
        fun access(brand: String = android.os.Build.MANUFACTURER): List<Scene> {
            val folder = Permissions.accessibilityFolder(brand)
            val out = mutableListOf<Scene>()
            if (folder.isNotEmpty()) out += Scene(sys("Accessibilité"), tr("Touche « {0} ».", folder), listOf(Line(sys("Affichage")), Line(sys("Audition")), Line(folder, hit = true)))
            out += Scene(folder.ifEmpty { sys("Accessibilité") }, tr("Touche « {0} ».", NAME), listOf(Line(NAME, hit = true), Line(sys("Une autre appli"))))
            out += Scene(NAME, tr("Touche l'interrupteur."), listOf(Line(sys("Utiliser {0}", NAME), Kind.SWITCH, hit = true), Line(sys("Raccourci"))))
            if (ReadyAnswers.Brand.of(brand) == ReadyAnswers.Brand.XIAOMI) {
                // À la place de la question d'Android, Xiaomi affiche une page entière
                fun danger(say: String, box: Boolean) = Scene(sys("Danger"), say, listOf(
                    Line(sys("« Accessibilité » est une permission très sensible."), Kind.TEXT), Line(sys("Je suis conscient des risques possibles et j'assume volontairement toutes les conséquences possibles."), Kind.CHECK, hit = box),
                    Line(sys("Annuler"), Kind.BUTTON), Line("OK", Kind.BUTTON, hit = !box)
                ))
                out += danger(tr("Pas de panique : ton téléphone le dit pour toutes les applis qui voient l'écran. Touche la petite case."), box = true)
                out += danger(tr("Attends la fin du compte à rebours, puis touche « {0} ».", "OK"), box = false)
            } else out += Scene(sys("Autoriser {0} à contrôler ton téléphone ?", NAME), tr("Touche « {0} ».", sys("Autoriser")), listOf(Line(sys("Autoriser"), Kind.BUTTON, hit = true), Line(sys("Refuser"), Kind.BUTTON)))
            return out
        }

        /** Android 13 et plus récent refuse d'abord ce réglage à une appli qui ne vient pas du Play Store : le lui permettre. */
        fun unlock(): List<Scene> = listOf(
            Scene(sys("Paramètre restreint"), tr("Ce message n'est pas grave : Android demande une étape de plus. Touche « {0} ».", "OK"), listOf(Line(sys("Pour votre sécurité, ce paramètre est actuellement indisponible."), Kind.TEXT), Line("OK", Kind.BUTTON, hit = true))),
            Scene(sys("Infos sur l'appli"), tr("Touche les trois points, en haut à droite."), listOf(Line("", Kind.DOTS, hit = true), Line(NAME, Kind.TEXT), Line(sys("Notifications")), Line(sys("Autorisations")))),
            Scene(sys("Infos sur l'appli"), tr("Touche « {0} ».", sys(RESTRICTED)), listOf(Line(sys(RESTRICTED), hit = true), Line(sys("Notifications")), Line(sys("Autorisations"))))
        )
        const val RESTRICTED = "Autoriser les paramètres restreints"
    }

    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private fun box(color: Int, radius: Int, width: Int = 0, stroke: Int = 0) = GradientDrawable().apply { setColor(color); cornerRadius = radius * d; if (width > 0) setStroke(dp(width), stroke) }

    private val bubble = SpeechBubble(ctx, "essai:bulle")
    private val screen = LinearLayout(ctx).apply {
        orientation = VERTICAL; setPadding(dp(14), dp(16), dp(14), dp(18)); background = box(0xFFFFFFFF.toInt(), 26, 3, AppScreen.NIGHT)
    }
    /** La scène affichée ; égale au nombre de scènes quand tout est fait. */
    var at = 0
        private set
    val done: Boolean get() = at >= scenes.size

    init {
        orientation = VERTICAL
        addView(bubble, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(screen, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4); marginStart = dp(18); marginEnd = dp(18) })
        addView(TextView(ctx).steady().apply {
            text = tr("C'est un dessin pour t'entraîner. Rien ne change sur ton téléphone."); textSize = 15f; setTextColor(AppScreen.SOFT); gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        draw(say = false)
    }

    /** Ce que dit la bulle maintenant. */
    val said: String get() = bubble.said

    private fun draw(say: Boolean) {
        screen.removeAllViews()
        val s = scenes.getOrNull(at)
        bubble.points = s != null
        bubble.end = s?.lines?.any { it.kind == Kind.DOTS } == true
        if (s == null) {
            bubble.said = tr("Bravo ! Tu as tout compris. Maintenant, fais la même chose pour de vrai.")
            screen.addView(ImageView(context).apply { setImageResource(R.drawable.ic_check); imageTintList = ColorStateList.valueOf(AppScreen.GREEN); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(dp(72), dp(72)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        } else {
            bubble.said = if (scenes.size > 1) tr("{0} sur {1}. {2}", at + 1, scenes.size, s.say) else s.say
            val title = TextView(context).steady().apply { text = s.title; textSize = 19f; setTypeface(typeface, Typeface.BOLD); setTextColor(AppScreen.INK); setPadding(dp(6), dp(4), dp(6), dp(8)) }
            val dots = s.lines.firstOrNull { it.kind == Kind.DOTS }
            if (dots == null) screen.addView(title)
            else screen.addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)); addView(line(dots), LayoutParams(dp(52), dp(52))) })
            s.lines.filter { it.kind != Kind.DOTS }.forEach { l -> screen.addView(line(l), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }) }
        }
        if (say) onSay(said)
    }

    private fun line(l: Line): View {
        val v: TextView = when (l.kind) {
            Kind.SWITCH -> Switch(context)
            Kind.CHECK -> CheckBox(context).apply { isChecked = !l.hit; buttonTintList = ColorStateList.valueOf(AppScreen.GREEN) }
            else -> TextView(context)
        }
        v.steady().text = if (l.kind == Kind.DOTS) "⋮" else l.text
        if (l.kind == Kind.DOTS) v.contentDescription = tr("Trois points")
        v.textSize = when (l.kind) { Kind.DOTS -> 24f; Kind.CHECK -> 15f; else -> 17f }
        v.minHeight = dp(52); v.setPadding(dp(12), dp(10), dp(12), dp(10))
        v.gravity = if (l.kind == Kind.BUTTON || l.kind == Kind.DOTS) Gravity.CENTER else Gravity.CENTER_VERTICAL
        // Ce qui n'est pas à toucher s'efface un peu : l'œil va droit à l'anneau
        v.setTextColor(if (l.hit || l.kind == Kind.TEXT) AppScreen.INK else AppScreen.SOFT)
        if (l.kind == Kind.BUTTON || l.hit && l.kind != Kind.CHECK) v.setTypeface(v.typeface, Typeface.BOLD)
        v.background = if (l.hit) RippleDrawable(ColorStateList.valueOf(0x33FF7A45), box(AppScreen.PAPER, 16, 4, AppScreen.CORAL), null) else box(AppScreen.FIELD, 16)
        v.tag = if (l.hit) "essai:toucher" else null
        // Touché à côté : la consigne est redite. Un simple texte, lui, ne se touche pas
        if (l.hit) v.setOnClickListener { if (v is CompoundButton) v.isChecked = true; next() } else if (l.kind != Kind.TEXT) v.setOnClickListener { if (v is CheckBox) v.isChecked = true; onSay(said) }
        return v
    }

    private fun next() {
        if (done) return
        at++
        draw(say = true)
        if (done) onDone()
    }

    /** Reprend où l'on en était, après une rotation. */
    fun restore(scene: Int) { at = scene.coerceIn(0, scenes.size); draw(say = false) }
}
