package com.pasapasdev.guidage

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Typeface
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * Les premiers pas, au tout premier lancement : une seule chose par écran, de grands boutons, et « Écouter » partout. La taille des
 * lettres, la voix, le contrôle de l'écran ([ScreenSetupActivity]), l'IA ([AiSetupActivity]). Chaque étape peut être remise à plus tard.
 */
class WelcomeActivity : AppScreen() {

    companion object {
        private const val STEP = "etape"
        private const val NEW = "neuf"

        fun intent(ctx: Context): Intent = Intent(ctx, WelcomeActivity::class.java)

        /** Guidâge vient d'être installé : un proche a peut-être préparé un lien. */
        fun first(ctx: Context): Intent = intent(ctx).putExtra(NEW, true)

        /** Après le lien d'un proche, les lettres et la voix sont déjà choisies. Remplace les premiers pas déjà ouverts. */
        fun screen(ctx: Context): Intent = intent(ctx).putExtra(STEP, Step.SCREEN.ordinal).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    internal enum class Step { LETTERS, VOICE, SCREEN, AI, READY }

    internal var step = Step.LETTERS
        private set
    private var spoken = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs.welcomed = true
        step = Step.entries[savedInstanceState?.getInt(STEP) ?: intent.getIntExtra(STEP, 0).coerceIn(0, Step.entries.size - 1)]
        render()
        // Le téléphone est dans une langue que Guidâge n'a pas : choisir la sienne, avant d'avoir quoi que ce soit à lire
        if (savedInstanceState == null && prefs.tongue.isEmpty() && Lang.unsure()) open(LanguageActivity.intent(this))
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putInt(STEP, step.ordinal) }

    /** La page qui a installé Guidâge a copié le lien du proche : le retrouver, une seule fois. Il n'est lisible qu'une fois l'écran au premier plan. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !intent.getBooleanExtra(NEW, false)) return
        intent.removeExtra(NEW)
        val link = HelpLink.inside(clipboardText()) ?: return
        // Il contient peut-être une clé : il ne reste pas dans le presse-papiers. Avant Android 9, un texte vide prend sa place
        try {
            getSystemService(ClipboardManager::class.java).let { if (Build.VERSION.SDK_INT >= 28) it.clearPrimaryClip() else it.setPrimaryClip(ClipData.newPlainText("", "")) }
        } catch (_: Exception) {
        }
        open(RelativeActivity.intent(this, link))
    }

    /** De retour d'un réglage : s'il est fait, on passe à la suite. */
    override fun onResume() {
        super.onResume()
        if (step == Step.SCREEN && ControlService.isRunning || step == Step.AI && aiSettled) next()
    }

    /** Il n'y a plus rien à demander au sujet de l'IA. */
    private val aiSettled: Boolean get() = AiRouter.ready(this) && prefs.lentKey == null

    /** L'étape d'avant, tant qu'il y en a une. */
    private val earlier: Step? get() = if (step.ordinal <= intent.getIntExtra(STEP, 0)) null else Step.entries[step.ordinal - 1]

    /** Jusqu'à Android 15. Ensuite, le geste de retour passe par [followBack]. */
    @Deprecated("Deprecated in Java")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() { earlier?.let { go(it) } ?: @Suppress("DEPRECATION") super.onBackPressed() }

    private var releaseBack: (() -> Unit)? = null
    /** Tests : le geste de retour revient d'une étape, au lieu de fermer la page. */
    internal val followsBack: Boolean get() = releaseBack != null

    /** Android 16 n'appelle plus [onBackPressed] : il faut s'inscrire. Sans étape avant, c'est lui qui ferme la page. */
    private fun followBack() {
        releaseBack?.invoke(); releaseBack = null
        if (Build.VERSION.SDK_INT < 33 || earlier == null) return
        val back = OnBackInvokedCallback { earlier?.let { go(it) } }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back)
        releaseBack = { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back) }
    }

    private fun next() {
        var to = Step.entries[step.ordinal + 1]
        if (to == Step.SCREEN && ControlService.isRunning) to = Step.AI
        if (to == Step.AI && aiSettled) to = Step.READY
        go(to)
    }

    private fun go(to: Step) {
        step = to
        render()
        // La voix n'est utilisée qu'une fois choisie
        if (to.ordinal > Step.VOICE.ordinal) Say.aloud(this, spoken)
    }

    private fun render() {
        refreshers.clear()
        setupScreen()
        top()
        when (step) {
            Step.LETTERS -> letters()
            Step.VOICE -> voice()
            Step.SCREEN -> screen()
            Step.AI -> ai()
            Step.READY -> ready()
        }
        followBack()
    }

    /** Où l'on en est, et de quoi tout écouter. */
    private fun top() {
        val n = step.ordinal + 1
        val all = Step.entries.size
        page.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@WelcomeActivity).apply { text = tr("{0} sur {1}", n, all); textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(RUST); contentDescription = tr("Étape {0} sur {1}", n, all) })
            addView(LinearLayout(this@WelcomeActivity).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(12), 0); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                for (i in 1..all) addView(View(this@WelcomeActivity).apply { background = round(if (i <= n) CORAL else STROKE, dp(5)) }, LinearLayout.LayoutParams(dp(if (i == n) 26 else 10), dp(10)).apply { marginEnd = dp(6) })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(newButton(tr("Écouter")).icon(R.drawable.ic_volume).apply { tag = "pas1:ecouter"; setOnClickListener { Say.read(this@WelcomeActivity, spoken) {} } })
        }, lpFull())
    }

    private fun headline(title: String, text: String, ill: Int = 0) {
        spoken = "$title $text"
        if (ill != 0) page.addView(illustration(ill, 110).apply { (layoutParams as LinearLayout.LayoutParams).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(18) } })
        page.addView(TextView(this).steady().apply {
            this.text = title; textSize = 27f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK); setPadding(0, dp(18), 0, dp(6)); tag = "pas1:titre"
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        para(text, 19f).apply { setTextColor(INK); setPadding(0, dp(2), 0, dp(14)) }
    }

    private fun choice(label: String, icon: Int, tag: String, primary: Boolean, onClick: () -> Unit): Button =
        button(label, primary) { onClick() }.icon(icon).apply { big(); this.tag = tag; (layoutParams as LinearLayout.LayoutParams).topMargin = dp(12) }

    private fun letters() {
        page.addView(ImageView(this).apply { setImageResource(R.drawable.ic_emblem); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(dp(84), dp(84)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(18) })
        headline(tr("Bonjour !"), tr("Je suis Guidâge. Je te montre où toucher sur ton téléphone, un geste après l'autre. Pour commencer, quelles lettres lis-tu le mieux ?"))
        // Chaque choix est écrit à sa vraie taille, quel que soit le choix actuel
        val normal = 20 * resources.displayMetrics.density * applicationContext.resources.configuration.fontScale
        fun pick(big: Boolean) { val changed = prefs.bigLetters != big; prefs.bigLetters = big; step = Step.VOICE; if (changed) recreate() else render() }
        choice(tr("Lettres normales"), R.drawable.ic_text, "pas1:normales", false) { pick(false) }.setTextSize(TypedValue.COMPLEX_UNIT_PX, normal)
        choice(tr("Grandes lettres"), R.drawable.ic_text, "pas1:grandes", false) { pick(true) }.setTextSize(TypedValue.COMPLEX_UNIT_PX, normal * Letters.BIG)
        button(tr("Langue : {0}", Lang.now.name)) { open(LanguageActivity.intent(this)) }.icon(R.drawable.ic_web).apply { textSize = 17f; tag = "pas1:langue"; (layoutParams as LinearLayout.LayoutParams).topMargin = dp(24) }
    }

    private fun voice() {
        headline(tr("Veux-tu que je lise à voix haute ?"), tr("Je peux te dire chaque consigne, en plus de l'écrire. Tu pourras changer d'avis dans les paramètres."))
        choice(tr("Oui, à voix haute"), R.drawable.ic_volume, "pas1:voix_oui", true) { prefs.speakReplies = true; next(); loud() }
        choice(tr("Non, seulement écrit"), R.drawable.ic_text, "pas1:voix_non", false) { prefs.speakReplies = false; Say.hush(); next() }
    }

    /** La voix est choisie, mais le son du téléphone est coupé. */
    private fun loud() {
        if (getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
            say(tr("Le son est coupé"), tr("Monte le son avec les boutons sur le côté de ton téléphone, pour m'entendre."))
    }

    private fun screen() {
        headline(tr("Me laisser voir ton écran"), tr("Pour entourer les boutons à toucher, je dois voir ton écran. C'est un réglage d'Android, à faire une seule fois. Je t'accompagne."), R.drawable.ill_pas_a_pas)
        choice(tr("Faire ce réglage"), R.drawable.ic_accessibility, "pas1:ecran", true) { openAccessibility() }
        choice(tr("Plus tard"), R.drawable.ic_close, "pas1:plus_tard", false) { next() }
    }

    private fun ai() {
        prefs.lentKey?.let { (from, key) -> lent(from, key); return }
        headline(tr("Répondre à toutes tes questions"), tr("Je connais déjà les gestes les plus courants. Avec Gemini, l'IA de Google, je réponds à tout le reste.") + " " + IncludedAi.needs)
        if (IncludedAi.available) {
            read(IncludedAi.PRIVACY)
            choice(tr("Oui, ajouter l'IA"), R.drawable.ic_ai, "pas1:ia", true) { IncludedAi.accept(prefs); next() }
        } else choice(tr("Ajouter Gemini"), R.drawable.ic_ai, "pas1:ia", true) { open(AiSetupActivity.intent(this)) }
        choice(tr("Plus tard"), R.drawable.ic_close, "pas1:plus_tard", false) { next() }
        if (IncludedAi.available) policyButton()
    }

    /** Ce qu'il faut savoir avant de dire oui : écrit, et lu avec le reste de la page. */
    private fun read(lines: List<String>) { facts(lines, 17f); spoken += lines.joinToString("") { " $it" } }

    /** Un proche prête sa clé Gemini. Sans « oui », elle n'est pas gardée. */
    private fun lent(from: String, key: String) {
        val who = from.ifEmpty { tr("Ton proche") }
        headline(tr("Répondre à toutes tes questions"), tr("{0} te prête sa clé pour Gemini, l'IA de Google. Tes questions passeront par son compte : cette personne pourra les voir. C'est gratuit. Il faut avoir 18 ans ou plus.", who))
        read((if (prefs.geminiReady) listOf(tr("Elle remplacera la clé que tu as déjà.")) else emptyList()) + GeminiKey.EXCHANGES)
        choice(tr("Oui, ajouter l'IA"), R.drawable.ic_ai, "pas1:ia", true) { prefs.apiKey = key; prefs.aiEnabled = true; prefs.lentKey = null; next() }
        choice(tr("Non merci"), R.drawable.ic_close, "pas1:plus_tard", false) { prefs.lentKey = null; next() }
        policyButton()
    }

    private fun ready() {
        headline(tr("C'est prêt !"), if (canDictate) tr("Touche le grand bouton avec le micro, et dis ce que tu veux faire. Tu peux aussi l'écrire.") else tr("Écris ce que tu veux faire, ou touche un exemple."), R.drawable.ill_pas_a_pas)
        prefs.pendingAsk?.let { (from, goal) ->
            val c = card().also { page.addView(it) }
            container = c
            para(if (from.isEmpty()) tr("Ton proche veut te montrer : « {0} ».", goal) else tr("{0} veut te montrer : « {1} ».", from, goal), 18f).setTextColor(INK)
            button(tr("Montre-moi"), primary = true) { prefs.pendingAsk = null; finish(); askHow(goal) }.icon(R.drawable.ic_hand).apply { big(); tag = "pas1:montrer" }
            container = page
        }
        choice(tr("Commencer"), R.drawable.ic_check, "pas1:commencer", prefs.pendingAsk == null) { prefs.pendingAsk = null; goHome() }
    }
}
