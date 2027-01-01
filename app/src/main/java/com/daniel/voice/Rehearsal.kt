package com.daniel.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/**
 * S'entraîner avant un réglage d'Android : un dessin des écrans qui vont s'ouvrir, avec une bulle et l'anneau corail. La personne touche
 * ce qui est entouré, et le dessin passe à la suite. Rien ne change sur le téléphone. Sur ces écrans-là, Guidoigt ne peut pas encore poser
 * ses bulles : Android ne le permet qu'une fois le réglage fait.
 */
@SuppressLint("ViewConstructor", "UseSwitchCompatOrMaterialCode")
class Rehearsal(ctx: Context, private val scenes: List<Scene>, private val onSay: (String) -> Unit, private val onDone: () -> Unit) : LinearLayout(ctx) {

    /** Un écran dessiné. [say] : la bulle. */
    class Scene(val title: String, val say: String, val lines: List<Line>)
    class Line(val text: String, val kind: Kind = Kind.ROW, val hit: Boolean = false)
    enum class Kind { ROW, SWITCH, BUTTON, DOTS, TEXT }

    companion object {
        private const val NAME = "Guidoigt"

        /** Activer le contrôle de l'écran. Certaines marques rangent Guidoigt dans une liste de plus. */
        fun access(brand: String = android.os.Build.MANUFACTURER): List<Scene> {
            val b = brand.lowercase()
            val folder = when {
                b.contains("samsung") -> tr("Applications installées")
                b.contains("xiaomi") || b.contains("redmi") || b.contains("poco") -> tr("Applications téléchargées")
                else -> ""
            }
            val out = mutableListOf<Scene>()
            if (folder.isNotEmpty()) out += Scene(tr("Accessibilité"), tr("Touche « {0} ».", folder), listOf(Line(tr("Affichage")), Line(tr("Audition")), Line(folder, hit = true)))
            out += Scene(folder.ifEmpty { tr("Accessibilité") }, tr("Touche « {0} ».", NAME), listOf(Line(NAME, hit = true), Line(tr("Une autre appli"))))
            out += Scene(NAME, tr("Touche l'interrupteur."), listOf(Line(tr("Utiliser {0}", NAME), Kind.SWITCH, hit = true), Line(tr("Raccourci"))))
            out += Scene(tr("Autoriser {0} à contrôler ton téléphone ?", NAME), tr("Touche « Autoriser »."), listOf(Line(tr("Autoriser"), Kind.BUTTON, hit = true), Line(tr("Refuser"), Kind.BUTTON)))
            return out
        }

        /** Android 13 et plus récent refuse d'abord ce réglage à une appli qui ne vient pas du Play Store : le lui permettre. */
        fun unlock(): List<Scene> = listOf(
            Scene(tr("Infos sur l'appli"), tr("Touche les trois points, en haut à droite."), listOf(Line("", Kind.DOTS, hit = true), Line(NAME, Kind.TEXT), Line(tr("Notifications")), Line(tr("Autorisations")))),
            Scene(tr("Infos sur l'appli"), tr("Touche « Autoriser les paramètres restreints »."), listOf(Line(tr("Autoriser les paramètres restreints"), hit = true), Line(tr("Notifications")), Line(tr("Autorisations"))))
        )
    }

    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private fun box(color: Int, radius: Int, width: Int = 0, stroke: Int = 0) = GradientDrawable().apply { setColor(color); cornerRadius = radius * d; if (width > 0) setStroke(dp(width), stroke) }

    private val bubble = TextView(ctx).apply {
        textSize = 20f; setTextColor(0xFFFFFFFF.toInt()); setTypeface(typeface, Typeface.BOLD); setLineSpacing(0f, 1.1f); tag = "essai:bulle"
        setPadding(dp(18), dp(14), dp(18), dp(14)); background = box(AppScreen.NIGHT, 20, 2, AppScreen.CORAL)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    /** La pointe de la bulle, tournée vers ce qu'il faut toucher. */
    private val tip = object : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AppScreen.CORAL }
        private val path = Path()
        var right = false
        override fun onDraw(canvas: Canvas) {
            val x = if (right) width - 58 * d else width / 2f
            path.rewind(); path.moveTo(x - 13 * d, 0f); path.lineTo(x + 13 * d, 0f); path.lineTo(x, height.toFloat()); path.close()
            canvas.drawPath(path, paint)
        }
    }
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
        addView(tip, LayoutParams(LayoutParams.MATCH_PARENT, dp(14)).apply { topMargin = -dp(2) })
        addView(screen, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4); marginStart = dp(18); marginEnd = dp(18) })
        addView(TextView(ctx).apply {
            text = tr("C'est un dessin pour t'entraîner. Rien ne change sur ton téléphone."); textSize = 15f; setTextColor(AppScreen.SOFT); gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        draw(say = false)
    }

    /** Ce que dit la bulle maintenant. */
    val said: String get() = bubble.text.toString()

    private fun draw(say: Boolean) {
        screen.removeAllViews()
        val s = scenes.getOrNull(at)
        tip.visibility = if (s == null) View.INVISIBLE else View.VISIBLE
        tip.right = s?.lines?.any { it.kind == Kind.DOTS } == true
        tip.invalidate()
        if (s == null) {
            bubble.text = tr("Bravo ! Tu as tout compris. Maintenant, fais la même chose pour de vrai.")
            screen.addView(ImageView(context).apply { setImageResource(R.drawable.ic_check); imageTintList = ColorStateList.valueOf(AppScreen.GREEN); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(dp(72), dp(72)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        } else {
            bubble.text = if (scenes.size > 1) tr("{0} sur {1}. {2}", at + 1, scenes.size, s.say) else s.say
            val title = TextView(context).apply { text = s.title; textSize = 19f; setTypeface(typeface, Typeface.BOLD); setTextColor(AppScreen.INK); setPadding(dp(6), dp(4), dp(6), dp(8)) }
            val dots = s.lines.firstOrNull { it.kind == Kind.DOTS }
            if (dots == null) screen.addView(title)
            else screen.addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)); addView(line(dots), LayoutParams(dp(52), dp(52))) })
            s.lines.filter { it.kind != Kind.DOTS }.forEach { l -> screen.addView(line(l), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }) }
        }
        if (say) onSay(said)
    }

    private fun line(l: Line): View {
        val v: TextView = if (l.kind == Kind.SWITCH) Switch(context) else TextView(context)
        v.text = if (l.kind == Kind.DOTS) "⋮" else l.text
        if (l.kind == Kind.DOTS) v.contentDescription = tr("Trois points")
        v.textSize = if (l.kind == Kind.DOTS) 24f else 17f
        v.minHeight = dp(52); v.setPadding(dp(12), dp(10), dp(12), dp(10))
        v.gravity = if (l.kind == Kind.BUTTON || l.kind == Kind.DOTS) Gravity.CENTER else Gravity.CENTER_VERTICAL
        // Ce qui n'est pas à toucher s'efface un peu : l'œil va droit à l'anneau
        v.setTextColor(if (l.hit || l.kind == Kind.TEXT) AppScreen.INK else AppScreen.SOFT)
        if (l.kind == Kind.BUTTON || l.hit) v.setTypeface(v.typeface, Typeface.BOLD)
        v.background = if (l.hit) RippleDrawable(ColorStateList.valueOf(0x33FF7A45), box(AppScreen.PAPER, 16, 4, AppScreen.CORAL), null) else box(AppScreen.FIELD, 16)
        v.tag = if (l.hit) "essai:toucher" else null
        // Touché à côté : la consigne est redite. Un simple texte, lui, ne se touche pas
        if (l.hit) v.setOnClickListener { if (v is Switch) v.isChecked = true; next() } else if (l.kind != Kind.TEXT) v.setOnClickListener { onSay(said) }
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
