package com.pasapasdev.guidage

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Base commune des écrans : les couleurs (papier, sapin et corail), de quoi construire l'interface (titres, cartes, boutons, champs…),
 * et la porte d'entrée de « Pas à pas » et des réflexes, que plusieurs écrans partagent.
 */
abstract class AppScreen : Activity() {

    companion object {
        const val PAPER = 0xFFFBF6EC.toInt()
        const val CARD = 0xFFFFFFFF.toInt()
        const val FIELD = 0xFFF4EDDF.toInt()
        const val STROKE = 0xFFE2D8C4.toInt()
        /** Le texte. */
        const val INK = 0xFF12332B.toInt()
        /** Le texte secondaire : contraste de 4,5 ou plus sur le papier, les cartes et les champs (PaletteTest). */
        const val SOFT = 0xFF4A6159.toInt()
        /** Les boutons principaux, texte blanc dessus. */
        const val GREEN = 0xFF1B6B50.toInt()
        /** Le doigt et l'anneau : un dessin, jamais un texte. */
        const val CORAL = 0xFFFF7A45.toInt()
        /** La même couleur, assez foncée pour un texte ou une petite icône. */
        const val RUST = 0xFFB23F14.toInt()
        /** Ce qui se pose par-dessus les autres applis : sombre, pour se voir sur une appli claire comme sombre. */
        const val NIGHT = 0xFF12332B.toInt()
        const val NIGHT_FIELD = 0xFF22493E.toInt()
        const val NIGHT_STROKE = 0xFF3E6A5D.toInt()
        const val NIGHT_SOFT = 0xFFD5E5DC.toInt()
        /** Le corail des textes sur fond sombre. */
        const val PEACH = 0xFFFFA27C.toInt()
        private const val RIPPLE = 0x22125F47
        private const val DICTATE = 4200
        private const val DICTATING = "micro"

        /** Les boutons de Guidâge. [primary] : ce que la page propose d'abord. */
        internal fun style(b: Button, primary: Boolean) {
            val d = b.resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()
            b.isAllCaps = false
            b.textSize = 15f
            b.setTextColor(if (primary) Color.WHITE else INK)
            b.stateListAnimator = null
            b.minHeight = dp(48); b.minimumHeight = dp(48)
            b.setPadding(dp(16), dp(10), dp(16), dp(10))
            b.background = RippleDrawable(
                ColorStateList.valueOf(if (primary) 0x40FFFFFF else RIPPLE),
                GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(if (primary) GREEN else FIELD); if (!primary) setStroke(dp(1), STROKE) },
                null
            )
        }
    }

    protected lateinit var prefs: Prefs
    /** Colonne racine de l'écran (dans le défilement). */
    protected lateinit var page: LinearLayout
    /** Conteneur courant où les helpers ajoutent leurs vues (une carte, une section repliable…). */
    protected lateinit var container: LinearLayout
    protected val refreshers = mutableListOf<() -> Unit>()
    protected val ui = Handler(Looper.getMainLooper())

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Letters.override(base)?.let { applyOverrideConfiguration(it) }
    }

    /** La langue dans laquelle cet écran est écrit. */
    private val written = Lang.now

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        dictating = savedInstanceState?.getString(DICTATING)
    }

    override fun onResume() {
        super.onResume()
        // La personne revient d'un autre écran, où elle a changé de langue
        if (Lang.now !== written) { recreate(); return }
        refreshAll()
        wanted?.let { w -> wanted = null; if (w.settled()) w.go() }
        tour()?.let { Bubbles.first(this, it) }
        Say.warm(this)
    }

    /** Les bulles d'aide de cet écran, tel qu'il est maintenant. */
    protected open fun tour(): Tour? = null

    /** Le point d'interrogation : revoir les bulles de cet écran. */
    protected fun helpButton(again: () -> Tour? = ::tour) = iconButton(R.drawable.ic_help, tr("Revoir les explications de cet écran")) { again()?.let { Bubbles.show(this, it) } }.apply { tag = "aide" }

    /** L'accueil, sans en ouvrir un second s'il est déjà dessous. */
    protected fun goHome() { open(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish() }

    protected fun clipboardText(): String = try {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
    } catch (_: Exception) { "" }

    // ---------------------------------------------------------------- à la voix

    /** Ce que fait chaque micro de l'écran, d'après son nom : l'écran peut être recréé pendant que la personne parle. */
    private val mics = HashMap<String, (String) -> Unit>()
    private var dictating: String? = null
    protected val canDictate by lazy { Dictation.ready(this) }

    /** Ouvre la dictée du téléphone ; [heard] reçoit le texte. */
    private fun dictate(tag: String, hint: String) {
        Say.hush()
        dictating = tag
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Dictation.intent(this, hint), DICTATE)
        } catch (_: Exception) {
            toast(tr("La dictée ne s'ouvre pas sur ce téléphone. Écris ta demande."), true)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(DICTATING, dictating)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != DICTATE) return
        val heard = mics[dictating.orEmpty()]
        dictating = null
        if (resultCode == RESULT_OK) Dictation.text(data)?.let { heard?.invoke(it) }
    }

    /** Un grand bouton pour parler au lieu d'écrire. Absent si le téléphone n'a pas de dictée. */
    protected fun micButton(label: String, hint: String, tag: String, heard: (String) -> Unit) {
        if (!canDictate) return
        mics[tag] = heard
        button(label, primary = true) { dictate(tag, hint) }.icon(R.drawable.ic_mic).apply {
            this.tag = tag; big()
        }
    }

    protected fun refreshAll() = refreshers.toList().forEach { it() }

    /** Sous une réponse d'IA : qui l'a écrite, et de quoi la signaler. */
    protected fun reportLink(label: String, answer: String) = TextView(this).steady().apply {
        text = label; textSize = 13f; setTextColor(SOFT); gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(40); isClickable = true; isFocusable = true
        paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        setOnClickListener { AiReportActivity.open(this@AppScreen, answer) }
    }

    // ---------------------------------------------------------------- « Pas à pas »

    /** Montre comment faire ce que l'utilisateur vient d'écrire, ou dit ce qu'il manque pour le montrer. */
    protected fun askHow(input: String) {
        val asked = input.trim()
        val goal = Phrases.goal(asked)
        if (goal == null) { toast(tr("Écris d'abord ce que tu veux faire.")); return }
        when (val w = Hand.way(this, asked, goal)) {
            is Hand.Way.Setting -> if (!Hand.open(this, w.entry)) toast(tr("Impossible d'ouvrir cet écran sur ce téléphone"), true)
            Hand.Way.Read -> open(AnswerActivity.intent(this, asked))
            Hand.Way.Steps -> open(AnswerActivity.how(this, goal))
            Hand.Way.NeedsScreen -> askForScreen(tr("Pour te montrer où toucher")) { askHow(asked) }
            Hand.Way.NeedsAi -> askForAi(tr("Ce chemin-là, je ne le connais pas par cœur. Gemini peut le trouver."), asked)
            Hand.Way.Private -> say(tr("Je ne peux pas t'aider ici"), AiRouter.BLOCKED)
            Hand.Way.Show -> Hand.show(this, goal)
        }
    }

    protected fun say(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton(tr("D'accord"), null).show()
    }

    /** Ce que la personne voulait, et ce qui manquait : à son retour, si c'est réglé, sa demande repart toute seule. */
    private class Wanted(val settled: () -> Boolean, val go: () -> Unit)
    private var wanted: Wanted? = null

    /** [why] : « Pour te montrer où toucher ». [then] : ce qui reprend ensuite. */
    protected fun askForScreen(why: String, then: (() -> Unit)? = null) {
        AlertDialog.Builder(this)
            .setTitle(tr("Il me faut le contrôle de l'écran"))
            .setMessage(tr("{0}, je dois lire l'écran. C'est un réglage d'Android, à activer une seule fois.", why))
            .setPositiveButton(tr("Ouvrir le réglage")) { _, _ -> openAccessibility(then) }
            .setNegativeButton(tr("Plus tard"), null)
            .show()
    }

    /** L'IA n'est pas prête : dire ce qu'il faut et y mener, au lieu de laisser la personne chercher dans les paramètres. */
    private fun askForAi(why: String, asked: String) {
        AlertDialog.Builder(this)
            .setTitle(tr("Il me faut une IA pour ça"))
            .setMessage(why + " " + IncludedAi.needs)
            .setPositiveButton(IncludedAi.add) { _, _ -> wanted = Wanted({ AiRouter.ready(this) }) { askHow(asked) }; open(AiSetupActivity.intent(this)) }
            .setNegativeButton(tr("Plus tard"), null)
            .show()
    }

    // ---------------------------------------------------------------- réflexes

    /** Crée un réflexe à partir d'une phrase. Faux, et dit pourquoi, si elle n'est pas comprise : le texte reste en place. */
    protected fun addReflex(text: String, sure: Boolean = false): Boolean {
        val phrase = text.trim()
        val rule = Automations.read(phrase)
        if (rule == null) {
            say(tr("Je n'ai pas compris"), tr("Écris une condition, puis une action, comme :") + "\n\n" + Automations.EXAMPLES.joinToString("\n") { "• $it" })
            return false
        }
        val action = if (rule.act == Automations.Act.COMMAND) RuleActions.parse(this, rule.command) else null
        if (rule.act == Automations.Act.COMMAND && action == null) {
            say(tr("Je ne sais pas faire cela tout seul"), tr("J'ai compris la condition, pas l'action « {0} ».", rule.shown) + "\n\n" + tr("Voici ce que je sais faire :") + "\n" + RuleActions.KNOWN.joinToString("\n") { "• $it" })
            return false
        }
        // « Quand ma fille m'écrit » : ses messages arrivent sous le nom qu'elle a dans le téléphone, et c'est lui que le réflexe attend
        if (!sure && Automations.unnamed(rule)) {
            AlertDialog.Builder(this)
                .setTitle(tr("Quel est son nom dans ton téléphone ?"))
                .setMessage(tr("Ses messages arrivent avec le nom que tu lui as donné dans tes contacts. Est-ce bien « {0} » ?", Lang.cap(rule.param)))
                .setPositiveButton(tr("Oui, c'est ce nom")) { _, _ -> if (addReflex(phrase, sure = true)) { page.findViewWithTag<EditText>("reflexe:champ")?.setText(""); refreshAll() } }
                .setNegativeButton(tr("Non, je change le nom"), null)
                .show()
            return false
        }
        Automations.add(this, rule)
        when {
            action != null && RuleActions.needsQuietAccess(this, action) -> AlertDialog.Builder(this)
                .setTitle(tr("Encore un réglage"))
                .setMessage(tr("Pour changer la sonnerie ou « {0} », Android demande ton accord. Active Guidâge dans la liste qui s'ouvre.", sys("Ne pas déranger")))
                .setPositiveButton(tr("Ouvrir la liste")) { _, _ -> open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                .setNegativeButton(tr("Plus tard"), null).show()
            !accessibilityEnabled() -> askForScreen(tr("Ton réflexe est enregistré. Pour qu'il se déclenche"))
            else -> toast(if (Lang.french) "C'est noté : " + Automations.describe(rule).replaceFirstChar { it.lowercaseChar() } else tr("C'est noté.") + " " + Automations.describe(rule), true)
        }
        return true
    }

    /**
     * Champ + bouton « envoyer » sur une ligne. [tag] identifie la ligne (le champ porte « tag:champ », le bouton « tag:envoyer »).
     * [submit] : ce qu'on fait du texte ; s'il rend vrai, le champ se vide. [mic] : le nom d'un grand bouton, au-dessus, pour le dire à voix haute ; sinon le champ a un petit micro.
     */
    protected fun sendRow(hint: String, sendLabel: String, tag: String, mic: String = "", submit: (String) -> Boolean): EditText {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            this.tag = tag
        }
        val f = newField(hint, "").apply {
            wrapLines()
            this.tag = "$tag:champ"
            contentDescription = hint
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        }
        val send = {
            val phrase = f.text.toString().trim()
            if (phrase.isEmpty()) toast(tr("Écris d'abord quelques mots."))
            else {
                getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0)
                if (submit(phrase)) f.setText("")
            }
        }
        f.setOnEditorActionListener { _, _, _ -> send(); true }
        row.addView(f, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun key(res: Int, label: String, name: String, primary: Boolean, onClick: () -> Unit) = row.addView(ImageView(this).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(if (primary) Color.WHITE else RUST)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = label
            this.tag = "$tag:$name"
            background = RippleDrawable(ColorStateList.valueOf(if (primary) 0x40FFFFFF else RIPPLE), if (primary) round(GREEN, dp(24)) else round(FIELD, dp(24), STROKE), null)
            isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) })
        val heard = { said: String -> f.setText(said); f.setSelection(f.length()); send() }
        if (mic.isNotEmpty()) micButton(mic, hint, "$tag:micro", heard)
        else if (canDictate) { mics["$tag:micro"] = heard; key(R.drawable.ic_mic, tr("Le dire à voix haute"), "micro", false) { dictate("$tag:micro", hint) } }
        key(R.drawable.ic_send, sendLabel, "envoyer", true) { send() }
        container.addView(row, lpFull(dp(6)))
        return f
    }

    // ---------------------------------------------------------------- structure

    protected fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Fond papier, défilement, marges hors des barres système. */
    @Suppress("DEPRECATION")
    protected fun setupScreen() {
        actionBar?.hide()
        window.setBackgroundDrawable(ColorDrawable(PAPER))
        window.statusBarColor = PAPER
        // Avant Android 8.1, les icônes de la barre de navigation sont toujours blanches
        window.navigationBarColor = if (Build.VERSION.SDK_INT >= 27) PAPER else INK
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(40))
        }
        val root = ScrollView(this).apply {
            setBackgroundColor(PAPER)
            isFillViewport = true
            addView(page)
        }
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        container = page
        setContentView(root)
    }

    /** Barre du haut des pages secondaires : retour + titre. */
    protected fun topBar(t: String, subtitle: String? = null, help: Boolean = false) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        row.addView(iconButton(R.drawable.ic_arrow_back, tr("Retour")) { finish() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPaddingRelative(dp(8), 0, 0, 0) }
        col.addView(TextView(this).steady().apply {
            text = t; textSize = 24f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK)
        })
        if (subtitle != null) col.addView(TextView(this).steady().apply { text = subtitle; textSize = 14f; setTextColor(SOFT) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (help) row.addView(helpButton(), LinearLayout.LayoutParams(dp(48), dp(48)))
        page.addView(row)
    }

    protected fun iconButton(res: Int, description: String, tint: Int = INK, onClick: () -> Unit) = ImageView(this).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        background = RippleDrawable(ColorStateList.valueOf(RIPPLE), null, round(Color.WHITE, dp(22)))
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    fun round(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        cornerRadius = radius.toFloat()
        setColor(color)
        if (stroke != null) setStroke(dp(1), stroke)
    }

    protected fun lpFull(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = top
    }

    /** Carte blanche arrondie. */
    protected fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = round(CARD, dp(18), STROKE)
        layoutParams = lpFull(dp(12))
    }

    /**
     * Section : titre (avec icône) puis une carte dans laquelle [body] ajoute ses vues.
     * [ill] : dessin à droite du titre, posé sur le bord de la carte. Il redit le titre : il est décoratif.
     */
    protected fun section(t: String, iconRes: Int = 0, ill: Int = 0, body: () -> Unit): LinearLayout {
        val parent = container
        val head = TextView(this).steady().apply {
            text = t; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK)
            setPaddingRelative(dp(4), dp(22), 0, 0)
        }.icon(iconRes, RUST)
        val c = card()
        if (ill == 0) parent.addView(head)
        else {
            head.setPaddingRelative(dp(4), dp(22), dp(8), dp(12))
            parent.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM
                addView(head, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(illustration(ill, 60).apply { (layoutParams as LinearLayout.LayoutParams).apply { topMargin = dp(10); marginEnd = dp(20) } })
            }, lpFull())
            (c.layoutParams as LinearLayout.LayoutParams).topMargin = 0
        }
        parent.addView(c)
        container = c
        try {
            body()
        } finally {
            container = parent
        }
        return c
    }

    /** Bloc repliable (réglages avancés). */
    protected fun collapsible(label: String, tag: String? = null, body: () -> Unit) {
        val parent = container
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val head = TextView(this).steady().apply {
            text = label; textSize = 15f; setTextColor(RUST); setTypeface(typeface, Typeface.BOLD); this.tag = tag
            setPadding(0, dp(12), 0, dp(12))
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, getDrawable(R.drawable.ic_expand), null)
            compoundDrawableTintList = ColorStateList.valueOf(RUST)
            isClickable = true
            setOnClickListener {
                val show = box.visibility != View.VISIBLE
                box.visibility = if (show) View.VISIBLE else View.GONE
                // Flèche vers le haut quand c'est ouvert
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                    getDrawable(R.drawable.ic_expand)?.let { d -> if (show) android.graphics.drawable.RotateDrawable().apply {
                        drawable = d; fromDegrees = 180f; toDegrees = 180f; level = 10000 } else d }, null)
            }
        }
        parent.addView(head, lpFull())
        parent.addView(box, lpFull())
        container = box
        try {
            body()
        } finally {
            container = parent
        }
    }

    /** Bloc montré seulement quand [visible] est vrai (revu à chaque retour sur l'écran) : un choix n'apparaît que s'il y a un choix. */
    protected fun onlyIf(visible: () -> Boolean, body: () -> Unit) {
        val parent = container
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(box, lpFull())
        container = box
        try { body() } finally { container = parent }
        refreshers.add { box.visibility = if (visible()) View.VISIBLE else View.GONE }
    }

    protected fun title(t: String) = TextView(this).steady().apply {
        text = t; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(INK)
        setPadding(0, dp(14), 0, dp(4))
    }.also { container.addView(it) }

    protected fun para(t: String, size: Float = 14f) = TextView(this).steady().apply {
        text = t; textSize = size; setTextColor(SOFT)
        setPadding(0, dp(2), 0, dp(6)); setLineSpacing(0f, 1.1f)
    }.also { container.addView(it) }

    /**
     * Illustration (res/drawable/ill_*), haute de [heightDp] et large selon ses proportions.
     * [description] : ce qu'elle montre, pour les lecteurs d'écran ; null si le texte voisin le dit déjà (décorative).
     */
    protected fun illustration(res: Int, heightDp: Int, description: String? = null) = ImageView(this).apply {
        val d = getDrawable(res)!!
        setImageDrawable(d)
        contentDescription = description
        importantForAccessibility = if (description == null) View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES
        layoutParams = LinearLayout.LayoutParams(dp(heightDp) * d.intrinsicWidth / d.intrinsicHeight, dp(heightDp))
    }

    /** Rien à montrer pour l'instant : un dessin de ce qui viendra ici, et une phrase, au centre. */
    protected fun emptyState(ill: Int, heightDp: Int, t: String, into: LinearLayout = container) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(8), dp(28), dp(8), dp(16))
        addView(illustration(ill, heightDp))
        addView(TextView(this@AppScreen).steady().apply {
            text = t; textSize = 15f; setTextColor(SOFT); gravity = Gravity.CENTER; setLineSpacing(0f, 1.1f)
            setPadding(0, dp(16), 0, 0)
        }, lpFull())
    }.also { into.addView(it, lpFull()) }

    protected fun styleButton(b: Button, primary: Boolean) = style(b, primary)

    /** Un bouton qui se voit de loin : l'action principale de la page. */
    protected fun Button.big() { textSize = 18f; minHeight = dp(60); minimumHeight = dp(60) }

    protected fun newButton(t: String, primary: Boolean = false) = Button(this).apply {
        text = t; styleButton(this, primary); steady()
    }

    protected fun button(t: String, primary: Boolean = false, onClick: () -> Unit) = newButton(t, primary).apply {
        setOnClickListener { onClick() }
    }.also { container.addView(it, lpFull(dp(6))) }

    /** Icône vectorielle devant le texte, teintée (par défaut de la couleur du texte). 0 = aucune icône. */
    protected fun <T : TextView> T.icon(res: Int, tint: Int? = null): T {
        setCompoundDrawablesRelativeWithIntrinsicBounds(if (res != 0) this@AppScreen.getDrawable(res) else null, null, null, null)
        compoundDrawablePadding = dp(10)
        compoundDrawableTintList = ColorStateList.valueOf(tint ?: currentTextColor)
        return this
    }

    protected fun styleSwitch(s: CompoundButton) {
        s.setTextColor(INK)
        s.textSize = 15f
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        if (s is Switch) {
            s.thumbTintList = ColorStateList(states, intArrayOf(GREEN, 0xFF8C9A93.toInt()))
            s.trackTintList = ColorStateList(states, intArrayOf(0x801B6B50.toInt(), 0x408C9A93))
        } else s.buttonTintList = ColorStateList(states, intArrayOf(GREEN, SOFT))
    }

    @Suppress("DEPRECATION")
    protected fun switch(t: String, initial: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = t; isChecked = initial
        styleSwitch(this)
        setPadding(0, dp(10), 0, dp(10))
        switchPadding = dp(12)
        setOnCheckedChangeListener { _: CompoundButton, v: Boolean -> onChange(v) }
    }.also { container.addView(it, lpFull()) }

    protected fun newField(hint: String, value: String, password: Boolean = false) = EditText(this).apply {
        this.hint = hint; setText(value); isSingleLine = true
        setTextColor(INK); setHintTextColor(SOFT); textSize = 15f
        background = round(FIELD, dp(12), STROKE)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
    }

    protected fun field(hint: String, value: String, password: Boolean = false) =
        newField(hint, value, password).also {
            if (!password) it.wrapLines()
            container.addView(it, lpFull(dp(4)))
        }

    /**
     * Laisse l'indication (et le texte) passer à la ligne au lieu d'être coupée, en grands caractères aussi.
     * Le champ reste « une seule ligne » pour le clavier : la touche Entrée garde son action (Envoyer).
     */
    private fun EditText.wrapLines() {
        setHorizontallyScrolling(false)
        maxLines = 3
    }

    /** Choix unique parmi [options] (id to libellé). */
    protected fun radios(options: List<Pair<String, String>>, selected: String, onChange: (String) -> Unit): RadioGroup {
        val g = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        options.forEachIndexed { i, (id, label) ->
            g.addView(RadioButton(this).apply {
                this.id = 1000 + i; text = label; styleSwitch(this); isSaveEnabled = false; minHeight = dp(48)
                setPaddingRelative(dp(6), dp(8), 0, dp(8))
                isChecked = id == selected
            }, lpFull())
        }
        g.setOnCheckedChangeListener { _, checked ->
            options.getOrNull(checked - 1000)?.let { onChange(it.first) }
        }
        container.addView(g, lpFull())
        return g
    }

    protected fun toast(t: String, long: Boolean = false) =
        Toast.makeText(this, t, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    // ---------------------------------------------------------------- autorisations et réglages Android

    protected fun accessibilityEnabled(): Boolean = Permissions.accessibilityState(this) != Permissions.AccState.OFF

    protected fun ignoringBattery(): Boolean =
        (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)

    /** Mène à la page qui accompagne ce réglage ([ScreenSetupActivity]). Au retour, s'il est fait, [then] part tout seul. */
    protected fun openAccessibility(then: (() -> Unit)? = null) {
        wanted = then?.let { Wanted({ ControlService.isRunning }, it) }
        open(ScreenSetupActivity.intent(this))
    }

    /**
     * Ouvre le réglage d'Android, en essayant plusieurs écrans selon le téléphone (Xiaomi compris). Une fois le réglage fait, Guidâge ramène
     * la personne à l'écran [back] ([ControlService]) : elle n'a pas à retrouver son chemin.
     */
    protected fun openSetting(back: Class<*>?) {
        if (back != null) prefs.comeBack(back.name)
        if (!ConsentActivity.given(this)) { ConsentActivity.open(this); return }
        if (Permissions.openFirst(this, Permissions.accessibilityIntents(this))) Say.tell(this, Permissions.turnOn())
        else toast(tr("Ouvre à la main : {0}", Permissions.accessibilityPath()), true)
    }

    /** Ce qu'il faut savoir avant un accord. Le début de chaque phrase, jusqu'aux deux-points, se repère d'un coup d'œil. */
    protected fun facts(lines: List<String>, size: Float = 16f) = lines.forEach { line ->
        para(line, size).text = SpannableString(line).apply {
            val end = line.indexOf(':').takeIf { it in 1..40 } ?: return@apply
            setSpan(StyleSpan(Typeface.BOLD), 0, end, 0); setSpan(ForegroundColorSpan(INK), 0, end, 0)
        }
    }

    /** La politique de confidentialité, à portée de main partout où un accord est demandé. */
    protected fun policyButton() = button(tr("Politique de confidentialité")) { open(Intent(Intent.ACTION_VIEW, Uri.parse(ConsentActivity.PRIVACY_URL))) }.icon(R.drawable.ic_web).apply { tag = "politique" }

    protected fun open(i: Intent) {
        try {
            startActivity(i)
        } catch (_: Exception) {
            toast(tr("Impossible d'ouvrir cet écran sur ce téléphone"), true)
        }
    }

    /** Une ligne à toucher : une question, un exemple. */
    protected fun row(icon: Int, t: String, tag: String, into: LinearLayout = container, onClick: () -> Unit) = TextView(this).steady().apply {
        text = t; textSize = 15f; setTextColor(INK)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(48)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = RippleDrawable(ColorStateList.valueOf(RIPPLE), round(CARD, dp(14), STROKE), null)
        icon(icon, RUST)
        isClickable = true; isFocusable = true
        this.tag = tag
        setOnClickListener { onClick() }
    }.also { into.addView(it, lpFull(dp(6))) }
}
