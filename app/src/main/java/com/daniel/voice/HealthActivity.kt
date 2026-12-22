package com.daniel.voice

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.daniel.voice.HealthAnalyzer.Action
import com.daniel.voice.HealthColors.BAD
import com.daniel.voice.HealthColors.CARD
import com.daniel.voice.HealthColors.CARD2
import com.daniel.voice.HealthColors.CYAN
import com.daniel.voice.HealthColors.DIM
import com.daniel.voice.HealthColors.GOOD
import com.daniel.voice.HealthColors.INDIGO
import com.daniel.voice.HealthColors.LILAC
import com.daniel.voice.HealthColors.NAVY
import com.daniel.voice.HealthColors.STROKE
import com.daniel.voice.HealthColors.WARN
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Le tableau de bord santé : score global, sous-scores, optimisations proposées, assistant de rangement
 * et fiche détaillée (stockage, mémoire, processeur, GPU, batterie, système, applis, écran, réseau).
 * Rien n'est supprimé, déplacé ou désinstallé sans que l'utilisateur ait vu la liste exacte et confirmé.
 */
class HealthActivity : Activity() {

    companion object {
        const val EXTRA_REQUEST = "storage_request"
        const val EXTRA_SECTION = "section"
        const val SECTION_OPTIMIZE = "optimize"
        private const val REQ_MEDIA = 41
        private const val REQ_WRITE = 42
        private const val REQ_DELETE = 43
        private const val REQ_SPEECH = 44
        private const val REQ_LEGACY_WRITE = 45

        /** Ouvre le tableau de bord. [request] : demande de rangement à préparer (jamais exécutée sans confirmation). */
        fun open(ctx: Context, request: String? = null, section: String? = null) {
            try {
                val i = Intent(ctx, HealthActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (!request.isNullOrBlank()) i.putExtra(EXTRA_REQUEST, request)
                if (!section.isNullOrBlank()) i.putExtra(EXTRA_SECTION, section)
                if (!PhoneActions(ctx).start(i)) ctx.startActivity(i)
            } catch (_: Exception) {
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private var report: HealthAnalyzer.Report? = null
    private var analyzing = false
    private var refreshOnResume = false

    // assistant de rangement
    private lateinit var assistantCard: LinearLayout
    private lateinit var requestField: EditText
    private lateinit var planBox: LinearLayout
    private var plan: StorageAssistant.Plan? = null
    private var checked = BooleanArray(0)
    private var planFromAi = false
    /** Demande complexe : les étapes suivantes (supprimer après avoir rangé…), chacune confirmée à part. */
    private var nextSteps: List<List<StorageAssistant.Spec>> = emptyList()
    /** Étape à préparer dès que l'analyse des fichiers est à jour. */
    private var pendingSpecs: List<StorageAssistant.Spec>? = null
    /** Reformulation de la demande par l'IA. */
    private var understood = ""
    private var pendingRequest: String? = null
    private var pendingSteps: List<StorageAssistant.Step> = emptyList()
    private var assistantMessage: String? = null
    private var lastRequest = ""
    private var pendingTitle = ""
    private var pendingTrash = false
    private var pendingMediaDeletes: List<StorageAssistant.FileItem> = emptyList()
    private var awaitingUpdateAnswer = false

    // optimisation du système et du matériel
    private var optSnapshot: OptimizerLogic.Snapshot? = null
    private var optItems: List<OptimizerLogic.Item>? = null
    private var optExpanded = false
    private var optShowAll = false
    private var optAnchor: View? = null
    private var optScrollPending = false
    private var optRecheck: OptimizerLogic.Item? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val landscape get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(NAVY))
        window.statusBarColor = NAVY
        window.navigationBarColor = NAVY

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        scroll = ScrollView(this).apply {
            setBackgroundColor(NAVY)
            isFillViewport = true
            addView(content)
        }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        buildAssistant()
        setContentView(scroll)
        report = HealthAnalyzer.cached(30_000)
        handleIntent(intent)
        render()
        if (report == null) analyze(fresh = false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i?.getStringExtra(EXTRA_SECTION) == SECTION_OPTIMIZE) {
            i.removeExtra(EXTRA_SECTION)
            optExpanded = true
            if (optItems != null) { render(); main.postDelayed({ optAnchor?.let { scrollTo(it) } }, 300) } else optScrollPending = true
        }
        val req = i?.getStringExtra(EXTRA_REQUEST)?.trim()?.takeIf { Edition.ALL_FILES }
        if (!req.isNullOrBlank()) {
            i.removeExtra(EXTRA_REQUEST)
            requestField.setText(req)
            if (report != null) propose(req) else pendingRequest = req
            main.postDelayed({ scrollTo(assistantCard) }, 400)
        }
    }

    override fun onResume() {
        super.onResume()
        if (awaitingUpdateAnswer) {
            awaitingUpdateAnswer = false
            main.postDelayed({ if (!isFinishing && !isDestroyed) askUpdateResult() }, 300)
        }
        if (refreshOnResume && !analyzing) {
            refreshOnResume = false
            analyze()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
        worker.shutdown()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        render()
    }

    private fun analyze(fresh: Boolean = true) {
        if (analyzing || worker.isShutdown) return
        analyzing = true
        render()
        worker.execute {
            val r = try { HealthAnalyzer.analyze(this, if (fresh) 0 else 5_000) } catch (_: Exception) { null }
            val snap = r?.let { try { SystemOptimizer.snapshot(this, it) } catch (_: Exception) { null } }
            main.post {
                analyzing = false
                if (isFinishing || isDestroyed) return@post
                if (r != null) report = r
                if (snap != null) { optSnapshot = snap; optItems = OptimizerLogic.evaluate(snap) }
                optRecheck?.let { before ->
                    optRecheck = null
                    OptimizerLogic.recheckMessage(before, optItems?.firstOrNull { it.key == before.key })?.let { toast(it) }
                }
                render()
                if (optScrollPending && optItems != null) { optScrollPending = false; main.postDelayed({ optAnchor?.let { scrollTo(it) } }, 300) }
                pendingRequest?.let { pendingRequest = null; propose(it) }
                // un plan affiché reste valable : on le reconstruit sur les fichiers à jour
                plan?.let { p -> r?.files?.let { f -> showPlan(StorageAssistant.buildAll(p.specs, f), planFromAi) } }
                pendingSpecs?.let { sp -> r?.files?.let { f -> pendingSpecs = null; showPlan(StorageAssistant.buildAll(sp, f), planFromAi) } }
            }
        }
    }

    // ================================================================ rendu

    private fun render() {
        val y = scroll.scrollY
        content.removeAllViews()
        content.addView(header())
        val r = report
        content.addView(hero(r), lp(top = dp(14)))
        if (r != null) {
            content.addView(sectionTitle("Optimisations proposées", "Classées par importance. Chaque action te montre d'abord ce qu'elle va faire."), lp(top = dp(20)))
            if (r.proposals.isEmpty()) content.addView(emptyCard("Rien à optimiser : ton téléphone est en pleine forme."), lp(top = dp(8)))
            r.proposals.forEach { content.addView(proposalCard(it), lp(top = dp(10))) }
        }
        optimizerSection()
        if (Edition.ALL_FILES) tidySection()
        else {
            // Édition play : pas d'accès aux fichiers, l'écran de stockage d'Android fait ce travail
            content.addView(sectionTitle("Libérer de la place", "Android te montre ce qui prend de la place : applis, photos, vidéos, fichiers. C'est toi qui choisis quoi supprimer."), lp(top = dp(22)))
            content.addView(button("Voir le stockage", true) { openStorage() }.apply { tag = "sante_stockage" }, lp(top = dp(8)))
        }
        if (r != null) {
            content.addView(sectionTitle("Fiche détaillée", "Tout ce que Daniel lit de ton téléphone."), lp(top = dp(22)))
            grid(
                listOf(storageCard(r), ramCard(r), cpuCard(r), batteryCard(r), systemCard(r), appsCard(r), screenCard(r)),
                if (landscape) 2 else 1
            )
        }
        content.addView(TextView(this).apply {
            text = if (Edition.ALL_FILES) "Toute l'analyse se fait sur le téléphone. Daniel ne supprime, ne déplace et ne désinstalle rien sans ta confirmation."
            else "Toute l'analyse se fait sur le téléphone. Daniel ne supprime et ne désinstalle rien : il te montre où le faire."
            setTextColor(DIM); textSize = 12f; gravity = Gravity.CENTER
            setPadding(dp(8), dp(22), dp(8), dp(4))
        })
        scroll.post { scroll.scrollTo(0, y) }
    }

    /** Ranger les fichiers : la demande, le plan à vérifier, l'historique et l'explorateur. */
    private fun tidySection() {
        (assistantCard.parent as? ViewGroup)?.removeView(assistantCard)
        content.addView(sectionTitle("Ranger mon stockage", "Dis ou écris ce que tu veux : je prépare un plan que tu vérifies, rien ne bouge sans ton accord, " +
            "et si une IA m'aide, elle ne reçoit que ta phrase, jamais le nom de tes fichiers."), lp(top = dp(22)))
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(button("Historique", false) { FileManagerActivity.openHistory(this@HealthActivity) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
            addView(button("Explorer mes fichiers", false) { FileManagerActivity.open(this@HealthActivity) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f))
        }, lp(top = dp(8)))
        content.addView(assistantCard, lp(top = dp(8)))
    }

    private fun header(): View {
        val band = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(12), dp(16))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(INDIGO, CYAN)).apply { cornerRadius = dp(18).toFloat() }
        }
        band.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_health)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x33FFFFFF) }
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(14) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = "Santé du téléphone"
            setTextColor(Color.WHITE); textSize = 21f; setTypeface(typeface, Typeface.BOLD)
        })
        texts.addView(TextView(this).apply {
            text = "Daniel ausculte ton téléphone et propose mieux que les réglages d'origine."
            setTextColor(0xFFEFF1FF.toInt()); textSize = 13.5f
            setPadding(0, dp(4), 0, 0)
        })
        band.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        band.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_refresh)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            contentDescription = "Relancer l'analyse"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x26FFFFFF) }
            alpha = if (analyzing) 0.4f else 1f
            setOnClickListener { if (!analyzing) analyze() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        return band
    }

    private fun hero(r: HealthAnalyzer.Report?): View {
        val card = cardBase()
        val wrap = LinearLayout(this).apply {
            orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val gauge = ScoreGaugeView(this)
        gauge.setScore(if (analyzing && r == null) null else r?.score)
        if (analyzing && r == null) gauge.setScore(null)
        wrap.addView(gauge, LinearLayout.LayoutParams(if (landscape) dp(210) else dp(230), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })

        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        right.addView(TextView(this).apply {
            text = when {
                r == null -> "Analyse du stockage, des applis, du système, de la mémoire, du processeur et de la batterie…"
                else -> {
                    val gain = r.proposals.sumOf { it.gain }
                    val n = r.proposals.count { it.action !in setOf(Action.GRANT_MEDIA, Action.GRANT_USAGE, Action.GRANT_ALL_FILES) }
                    buildString {
                        append(if (n == 0) "Aucune optimisation nécessaire." else "$n optimisation${if (n > 1) "s" else ""} proposée${if (n > 1) "s" else ""}")
                        if (gain > 0) append(", jusqu'à ${DeviceInfo.size(gain)} libérables")
                        if (n > 0) append(".")
                        if (analyzing) append("\nMise à jour en cours…")
                        else append("\nAnalysé à ${SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(r.time))}.")
                    }
                }
            }
            setTextColor(LILAC); textSize = 14f
            gravity = if (landscape) Gravity.START else Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), dp(10))
        })
        if (r != null) {
            val cols = 3
            r.subs.chunked(cols).forEach { row ->
                val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.forEach { s -> line.addView(subCell(s), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
                repeat(cols - row.size) { line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
                right.addView(line, lp(top = dp(6)))
            }
        }
        wrap.addView(right, if (landscape) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12) }
        else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(wrap)
        return card
    }

    private fun subCell(s: HealthAnalyzer.Sub): View {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        val ring = MiniRingView(this)
        ring.setScore(s.score)
        cell.addView(ring)
        cell.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(ImageView(this@HealthActivity).apply {
                setImageResource(s.icon)
                imageTintList = ColorStateList.valueOf(CYAN)
            }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { rightMargin = dp(4) })
            addView(TextView(this@HealthActivity).apply {
                text = s.label
                setTextColor(Color.WHITE); textSize = 12.5f; setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
            })
        }, lp(top = dp(4)))
        cell.addView(TextView(this).apply {
            text = s.detail
            setTextColor(DIM); textSize = 11f; gravity = Gravity.CENTER
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        return cell
    }

    private fun proposalCard(p: HealthAnalyzer.Proposal): View {
        val accent = when (p.severity) { 2 -> BAD; 1 -> WARN; else -> CYAN }
        val card = cardBase()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(iconBadge(p.icon, accent), LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(12) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(TextView(this).apply {
            text = p.title
            setTextColor(Color.WHITE); textSize = 15.5f; setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(titleRow)
        col.addView(TextView(this).apply {
            text = p.text
            setTextColor(LILAC); textSize = 13.5f
            setPadding(0, dp(4), 0, 0)
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        actions.addView(chip(when (p.severity) { 2 -> "Important"; 1 -> "Conseillé"; else -> "Bonus" }, accent))
        if (p.gain > 0) actions.addView(chip("${DeviceInfo.size(p.gain)}", CYAN), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
        actions.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        actions.addView(button(p.button, true) { onAction(p.action) })
        col.addView(actions, lp(top = dp(10)))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row)
        return card
    }

    // ================================================================ optimiser le système et le matériel

    private fun optimizerSection() {
        val title = sectionTitle("Optimiser le système et le matériel",
            "Chaque point est mesuré quand Android le permet, expliqué en une ligne et corrigé par toi en un geste. " +
                "Daniel ouvre le bon écran : il ne change aucun réglage et ne ferme aucune appli à ta place.")
        optAnchor = title
        content.addView(title, lp(top = dp(22)))
        val items = optItems
        if (items == null) {
            content.addView(emptyCard(if (analyzing) "Mesure en cours…" else "Lance l'analyse pour mesurer ton téléphone."), lp(top = dp(8)))
            return
        }
        val marks = SystemOptimizer.marks(this)
        val now = System.currentTimeMillis()
        val sum = OptimizerLogic.summary(items, marks, now)
        val card = cardBase()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val ring = MiniRingView(this); ring.setScore(sum.index)
        head.addView(ring, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(12) })
        head.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@HealthActivity).apply {
                text = "Indice d'optimisation : ${sum.index} sur 100"
                setTextColor(Color.WHITE); textSize = 15.5f; setTypeface(typeface, Typeface.BOLD)
            })
            addView(TextView(this@HealthActivity).apply {
                text = "${sum.good} bon${pl(sum.good)} · ${sum.improve} à améliorer · ${sum.unknown} non mesurable${pl(sum.unknown)}" +
                    (if (sum.checkedByUser > 0) " (dont ${sum.checkedByUser} vérifié${pl(sum.checkedByUser)} par toi)" else "") +
                    (if (sum.potential > 0) ".\nEn corrigeant les points à améliorer : jusqu'à +${sum.potential} points." else ".\nTout ce qui se mesure est déjà bon.")
                setTextColor(LILAC); textSize = 13f; setPadding(0, dp(2), 0, 0)
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(head)
        val prio = OptimizerLogic.priorities(items).take(3)
        if (prio.isNotEmpty()) {
            card.addView(divider())
            small(card, "À faire d'abord")
            prio.forEach { kv(card, it.title, "gain ${it.gain.label} · ${it.safety.lowercase(Locale.FRANCE)}", if (it.advanced) WARN else GOOD) }
        }
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(button(if (analyzing) "Mesure…" else "Tout vérifier", true) {
            if (!analyzing) { optExpanded = true; analyze(); toast("Je remesure chaque point.") }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        buttons.addView(button(if (optExpanded) "Masquer la liste" else "Voir les points à corriger", false) {
            optExpanded = !optExpanded; render()
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(buttons, lp(top = dp(12)))
        content.addView(card, lp(top = dp(8)))
        if (!optExpanded) return
        content.addView(TextView(this).apply {
            text = "Classés par gain estimé. « Sans risque » : un réglage ordinaire, réversible à tout moment. " +
                "« Avancé » : passe par les options pour les développeurs, à réserver si tu es à l'aise."
            setTextColor(DIM); textSize = 12.5f; setPadding(dp(4), 0, dp(4), 0)
        }, lp(top = dp(12)))
        // L'essentiel d'abord : les points à améliorer qui rapportent le plus (8 au maximum)
        val essentials = OptimizerLogic.essentials(items)
        content.addView(TextView(this).apply {
            text = if (essentials.isEmpty()) "L'essentiel est déjà bon" else "L'essentiel"
            setTextColor(CYAN); textSize = 14f; setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(4), 0, dp(4), 0)
        }, lp(top = dp(16)))
        essentials.forEach { content.addView(optItemCard(it, marks[it.key], now), lp(top = dp(8))) }
        content.addView(button(if (optShowAll) "Masquer les autres points" else "Voir tous les points (${items.size})", false) {
            optShowAll = !optShowAll; render()
        }, lp(top = dp(12)))
        if (!optShowAll) return
        val essentialKeys = essentials.map { it.key }.toSet()
        OptimizerLogic.byGain(items.filter { it.key !in essentialKeys }).groupBy { it.group }.forEach { (g, list) ->
            content.addView(TextView(this).apply {
                text = g.label
                setTextColor(CYAN); textSize = 14f; setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(4), 0, dp(4), 0)
            }, lp(top = dp(16)))
            list.forEach { content.addView(optItemCard(it, marks[it.key], now), lp(top = dp(8))) }
        }
    }

    private fun optItemCard(it: OptimizerLogic.Item, doneAt: Long?, now: Long): View {
        val marked = OptimizerLogic.markValid(it, doneAt, now)
        val color = when {
            it.status == OptimizerLogic.Status.GOOD || marked -> GOOD
            it.status == OptimizerLogic.Status.IMPROVE -> WARN
            else -> DIM
        }
        val card = cardBase()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(iconBadge(optIcon(it), color), LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(12) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = it.title; setTextColor(Color.WHITE); textSize = 15f; setTypeface(typeface, Typeface.BOLD) })
        col.addView(TextView(this).apply { text = it.explain; setTextColor(LILAC); textSize = 13f; setPadding(0, dp(3), 0, 0) })
        col.addView(TextView(this).apply {
            text = "Mesure : ${it.measure}" + if (marked) " · vérifié par toi le ${SimpleDateFormat("dd/MM", Locale.FRANCE).format(Date(doneAt ?: 0))}" else ""
            setTextColor(DIM); textSize = 12f; setPadding(0, dp(3), 0, 0)
        })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        chips.addView(chip(if (marked) "Vérifié" else it.status.label, color))
        chips.addView(chip("Gain ${it.gain.label}", CYAN), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
        chips.addView(chip(it.safety, if (it.advanced) WARN else GOOD), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) })
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, lp(top = dp(8)))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        if (!it.measurable) actions.addView(button(if (marked) "À revoir" else "C'est fait", false) {
            SystemOptimizer.setMark(this, it.key, !marked); render()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        actions.addView(button(it.button, it.status == OptimizerLogic.Status.IMPROVE || (!it.measurable && !marked)) { optAction(it) })
        col.addView(actions, lp(top = dp(8)))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row)
        return card
    }

    private fun optIcon(it: OptimizerLogic.Item) = when (it.group) {
        OptimizerLogic.Group.BATTERY -> if (it.key in setOf("screen_timeout", "brightness_auto", "refresh_rate", "dark_mode", "always_on")) R.drawable.ic_screen else R.drawable.ic_battery
        OptimizerLogic.Group.PERFORMANCE -> if (it.key == "ram") R.drawable.ic_memory else R.drawable.ic_bolt
        OptimizerLogic.Group.STORAGE -> R.drawable.ic_storage
        OptimizerLogic.Group.THERMAL -> R.drawable.ic_thermo
        OptimizerLogic.Group.RADIOS -> R.drawable.ic_network
        OptimizerLogic.Group.NOTIFS -> R.drawable.ic_notifications
        OptimizerLogic.Group.MAKER -> R.drawable.ic_settings
        OptimizerLogic.Group.UPDATES -> R.drawable.ic_refresh
    }

    private fun comp(pkg: String, cls: String) = Intent().setComponent(android.content.ComponentName(pkg, cls))
    private fun launchOf(pkg: String) = try { packageManager.getLaunchIntentForPackage(pkg) } catch (_: Exception) { null }

    /** Ouvre le premier écran disponible ; [hint] dit quoi chercher. Toujours une ouverture, jamais un changement de réglage. */
    private fun openFirst(hint: String?, vararg intents: Intent?): Boolean {
        for (i in intents) if (i != null && start(i)) { hint?.let { toast(it) }; return true }
        toast("Je n'ai pas trouvé cet écran sur ton téléphone. Cherche-le dans les Paramètres.")
        start(Intent(Settings.ACTION_SETTINGS))
        return false
    }

    private fun optAction(it: OptimizerLogic.Item) {
        val r = report ?: return
        // Point mesurable : au retour, Daniel remesure au lieu de croire le geste.
        if (it.measurable) optRecheck = it
        refreshOnResume = true
        val battery = Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
        val saver = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        val display = Intent(Settings.ACTION_DISPLAY_SETTINGS)
        val location = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        val usage = r.apps.usageAccess || !Edition.APP_USAGE
        when (it.key) {
            "adaptive_battery" -> openFirst("Cherche « Batterie adaptative » (parfois dans « Préférences adaptatives »).", battery, saver)
            "saver_schedule" -> openFirst("Choisis « Définir un planning » ou « Activer automatiquement », par exemple à 20 %.", saver, battery)
            "battery_apps" -> onAction(Action.BATTERY_EXEMPT)
            "top_consumers" -> if (!usage) onAction(Action.GRANT_USAGE) else openFirst("Touche une appli gourmande puis choisis « Optimisée » ou « Restreinte » si elle n'a pas besoin de tourner.", battery, saver)
            "screen_timeout" -> openFirst("Touche « Mise en veille de l'écran » et choisis 30 secondes ou 1 minute.", display)
            "brightness_auto" -> openFirst("Active « Luminosité adaptative » ou « Luminosité automatique ».", display)
            "refresh_rate" -> openFirst("Cherche « Fréquence d'actualisation » ou « Fluidité des animations » et choisis selon ta préférence.", display)
            "dark_mode" -> openFirst("Active « Thème sombre » ou « Mode sombre ».", Intent("android.settings.DARK_THEME_SETTINGS"), display)
            "always_on" -> openFirst("Cherche « Écran toujours allumé » (dans Affichage ou Écran de verrouillage).", Intent("android.settings.LOCK_SCREEN_SETTINGS"), display)
            "haptics" -> openFirst("Cherche « Vibreur et retour haptique » ou « Retour tactile ».", Intent(Settings.ACTION_SOUND_SETTINGS))
            "animations" -> animationsGuide()
            "bg_limit" -> dialog().setTitle("Limite des processus en arrière-plan")
                .setMessage("Ce réglage des options pour les développeurs doit rester sur « Limite standard ». Le réduire ne fait pas gagner de batterie : " +
                    "les applis redémarrent sans cesse, les notifications arrivent en retard et le téléphone paraît plus lent.\n\n" +
                    "Si tu l'as modifié un jour, remets « Limite standard ». Sinon, il n'y a rien à faire.")
                .setPositiveButton("Vérifier dans les options") { _, _ ->
                    if (!devOptionsOn() || !start(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))) toast("Les options pour les développeurs sont inactives : le réglage est donc resté standard.")
                    else toast("Descends jusqu'à « Limite des processus en arrière-plan » : elle doit afficher « Limite standard ».")
                }.setNegativeButton("Fermer", null).show()
            "bg_apps" -> if (!usage) onAction(Action.GRANT_USAGE) else {
                val pk = optSnapshot?.bgServiceApps?.map { a -> a.pkg }?.toSet() ?: emptySet()
                appList("Actives en arrière-plan (24 h)",
                    "Ouvre une appli puis « Batterie » et choisis « Optimisée » ou « Restreinte » si elle n'a pas besoin de tourner en permanence. Daniel ne ferme jamais une appli de force.",
                    r.apps.all.filter { a -> a.pkg in pk }, { a -> if (a.batteryExempt) "Sans économie de batterie" else "Service en arrière-plan" }, "Ouvrir"
                ) { a -> openAppDetails(a.pkg) }
            }
            "ram", "thermal" -> onAction(Action.MEMORY_TIPS)
            "restart" -> onAction(Action.RESTART)
            "storage_free" -> onAction(Action.STORAGE_SETTINGS)
            "app_cache" -> if (!usage) onAction(Action.GRANT_USAGE) else onAction(Action.APP_CACHE)
            "trash" -> openFirst("Ouvre « Corbeille » ou « Récemment supprimés » et vide-la si rien ne doit être récupéré.",
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                launchOf("com.google.android.apps.photos"))
            "large_files" -> FileManagerActivity.open(this)
            "charge_heat" -> onAction(Action.BATTERY_SETTINGS)
            "optimized_charging" -> openFirst("Cherche « Charge adaptative », « Charge optimisée » ou « Protéger la batterie » (limite à 80 %).", battery, saver)
            "wifi_scan" -> openFirst("Dans « Services de localisation », coupe « Recherche Wi-Fi » si tu n'en as pas besoin.", location)
            "bt_scan" -> openFirst("Dans « Services de localisation », coupe « Recherche Bluetooth » si tu n'en as pas besoin.", location)
            "nfc" -> openFirst(null, Intent(Settings.ACTION_NFC_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            "location" -> openFirst("Regarde « Autorisations des applis » pour la position, et « Précision de la localisation Google » si elle t'est utile.", location)
            "notifications" -> openFirst("Coupe les notifications des applis qui t'en envoient trop, ou seulement leurs catégories publicitaires.",
                Intent("android.settings.ALL_APPS_NOTIFICATION_SETTINGS"), Intent("android.settings.NOTIFICATION_SETTINGS"))
            "miui_cleaner" -> openFirst("Touche « Nettoyer » : l'outil te montre ce qu'il va supprimer avant de le faire.",
                comp("com.miui.cleanmaster", "com.miui.optimizecenter.main.MainActivity"),
                comp("com.miui.securitycenter", "com.miui.optimizecenter.main.MainActivity"), launchOf("com.miui.securitycenter"))
            "miui_autostart" -> openFirst("Laisse activés Daniel, tes messageries et ton réveil ; coupe le reste.",
                comp("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"), launchOf("com.miui.securitycenter"))
            "miui_battery" -> openFirst("Choisis « Économie de batterie » pour les applis qui n'ont pas besoin de tourner en arrière-plan.",
                comp("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"), launchOf("com.miui.securitycenter"), battery)
            "samsung_care" -> openFirst("Touche « Optimiser maintenant » : Samsung ne ferme que les applis en arrière-plan.",
                launchOf("com.samsung.android.lool"), comp("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"), battery)
            "oem_manager" -> openFirst(null, launchOf("com.huawei.systemmanager"), launchOf("com.coloros.safecenter"), launchOf("com.oplus.safecenter"),
                launchOf("com.vivo.permissionmanager"), battery)
            "system_update" -> securityUpdate()
            "play_system" -> if (!SecurityAdvisor.open(this, "play_system")) toast("Paramètres > Sécurité > Mise à jour du système Google Play.")
            "play_autoupdate" -> openFirst("Touche ton profil > Paramètres > Préférences réseau > Mise à jour automatique des applis.", launchOf("com.android.vending"))
            "sync" -> openFirst("Retire seulement les comptes que tu n'utilises plus ; garde la synchronisation de tes contacts et photos.",
                Intent(Settings.ACTION_SYNC_SETTINGS))
            else -> toast("Action indisponible.")
        }
    }

    private fun devOptionsOn() = try { Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 } catch (_: Exception) { false }

    /** Les animations se règlent dans les options pour les développeurs : Daniel explique chaque étape avant d'ouvrir. */
    private fun animationsGuide() {
        if (devOptionsOn()) { onAction(Action.ANIMATIONS); return }
        dialog().setTitle("Animations à 0,5x : pas à pas")
            .setMessage("Ce réglage est rangé dans les « Options pour les développeurs », cachées par défaut. Elles sont sans danger si tu ne touches qu'aux animations.\n\n" +
                "1. Je t'ouvre « À propos du téléphone ».\n" +
                "2. Touche 7 fois « Numéro de build » (sur Xiaomi : « Version de MIUI » ou « Version de HyperOS »). Ton code peut être demandé.\n" +
                "3. Reviens dans Paramètres > Système > Options pour les développeurs.\n" +
                "4. Mets « Échelle d'animation des fenêtres », « Échelle d'animation des transitions » et « Échelle de durée d'animation » sur 0,5x.\n\n" +
                "Pour revenir en arrière : remets les trois sur 1x. Ne change rien d'autre dans ce menu.")
            .setPositiveButton("Ouvrir « À propos »") { _, _ -> onAction(Action.ANIMATIONS) }
            .setNegativeButton("Plus tard", null).show()
    }

    // ================================================================ fiches détaillées

    private fun storageCard(r: HealthAnalyzer.Report): View {
        val card = detailCard(R.drawable.ic_storage, "Stockage")
        val s = r.storage
        card.addView(bigLine("${DeviceInfo.size(s.free)} libres", "sur ${DeviceInfo.size(s.total)} · ${s.usedPct} % utilisé"))
        val palette = intArrayOf(INDIGO, CYAN, 0xFFA78BFA.toInt(), 0xFF34D399.toInt(), 0xFFFBBF24.toInt(), 0xFF475091.toInt())
        val parts: List<Pair<String, Long>> = r.split?.let {
            listOf("Photos" to it.images, "Vidéos" to it.videos, "Audio" to it.audio, "Applis et données" to it.apps, "Autres" to it.other)
        } ?: r.files?.let { f ->
            val img = f.images.sumOf { it.size }; val vid = f.videos.sumOf { it.size }; val aud = f.audio.sumOf { it.size }
            val doc = f.documents.sumOf { it.size }
            listOf("Photos" to img, "Vidéos" to vid, "Audio" to aud, "Documents" to doc, "Système, applis et autres" to (s.used - img - vid - aud - doc).coerceAtLeast(0))
        } ?: listOf("Utilisé" to s.used)
        val bar = SegmentBarView(this)
        bar.setSegments(parts.mapIndexed { i, p -> SegmentBarView.Seg(p.second, palette[i % palette.size]) }, s.total)
        card.addView(bar, lp(top = dp(10)))
        parts.forEachIndexed { i, p -> card.addView(legend(palette[i % palette.size], p.first, DeviceInfo.size(p.second))) }
        r.files?.let { f ->
            card.addView(divider())
            kv(card, "Captures d'écran", "${f.screenshots.size} · ${DeviceInfo.size(f.screenshots.sumOf { it.size })}")
            kv(card, "Fichiers APK", "${f.apks.size} · ${DeviceInfo.size(f.apks.sumOf { it.size })}")
            kv(card, "Doublons", "${f.duplicates.size} · ${DeviceInfo.size(f.duplicateWaste)} en trop")
            kv(card, "Gros fichiers (100 Mo et +)", "${f.large.size} · ${DeviceInfo.size(f.large.sumOf { it.size })}")
            kv(card, "Messageries", DeviceInfo.size(f.messaging.sumOf { it.size }))
            if (!f.complete) note(card, "Analyse limitée aux médias : autorise l'accès à tous les fichiers pour voir aussi APK et documents.")
        } ?: if (Edition.ALL_FILES) note(card, "Autorise l'accès aux photos et fichiers pour le détail (doublons, gros fichiers, captures).") else Unit
        return card
    }

    private fun ramCard(r: HealthAnalyzer.Report): View {
        val card = detailCard(R.drawable.ic_memory, "Mémoire vive (RAM)")
        val m = r.ram
        card.addView(bigLine("${DeviceInfo.size(m.avail)} libres", "sur ${DeviceInfo.size(m.total)} · ${m.usedPct} % occupé"))
        val bar = SegmentBarView(this); bar.setFraction(m.usedPct / 100f)
        card.addView(bar, lp(top = dp(10)))
        kv(card, "État", if (m.low) "Saturée : Android ferme des applis" else if (m.availPct < 20) "Juste" else "Confortable")
        kv(card, "Seuil critique Android", DeviceInfo.size(m.threshold))
        return card
    }

    private fun cpuCard(r: HealthAnalyzer.Report): View {
        val card = detailCard(R.drawable.ic_cpu, "Processeur et GPU")
        val c = r.cpu
        card.addView(bigLine(c.soc, "${c.cores} cœurs" + if (c.maxMhz > 0) " · jusqu'à ${DeviceInfo.ghz(c.maxMhz)}" else ""))
        if (c.clusters.size > 1) kv(card, "Grappes", c.clusters.reversed().joinToString(" + ") { "${it.first} × ${DeviceInfo.ghz(it.second)}" })
        if (c.curMhz.isNotEmpty()) kv(card, "Fréquence actuelle (moy.)", DeviceInfo.ghz(c.curMhz.average().toInt()))
        kv(card, "Architecture", c.abi)
        c.tempC?.let { kv(card, "Température processeur", String.format(Locale.FRANCE, "%.0f °C", it)) }
        if (c.thermalStatus >= 0) kv(card, "État thermique", when (c.thermalStatus) {
            0 -> "Normal"; 1 -> "Léger échauffement"; 2 -> "Modéré"; 3 -> "Élevé : puissance réduite"; else -> "Critique"
        })
        c.headroom?.let { kv(card, "Marge thermique", "${(100 - it * 100).toInt().coerceIn(0, 100)} %") }
        card.addView(divider())
        val g = r.gpu
        if (g != null) {
            kv(card, "GPU", g.renderer)
            kv(card, "Fabricant", g.vendor)
            kv(card, "OpenGL ES", g.version.removePrefix("OpenGL ES ").substringBefore(' '))
        } else kv(card, "GPU", "Illisible")
        return card
    }

    private fun batteryCard(r: HealthAnalyzer.Report): View {
        val card = detailCard(R.drawable.ic_battery, "Batterie")
        val b = r.battery
        if (b == null) { note(card, "Batterie illisible."); return card }
        card.addView(bigLine("${b.level} %", if (b.charging) "En charge${if (b.plug.isNotEmpty()) " (${b.plug})" else ""}" else "Sur batterie"))
        val bar = SegmentBarView(this); bar.setFraction(b.level / 100f)
        card.addView(bar, lp(top = dp(10)))
        kv(card, "État", b.healthText, if (b.healthText == "Bonne") GOOD else WARN)
        kv(card, "Température", String.format(Locale.FRANCE, "%.1f °C", b.tempC), if (b.tempC >= 40) BAD else null)
        if (b.voltageMv > 0) kv(card, "Tension", String.format(Locale.FRANCE, "%.2f V", b.voltageMv / 1000f))
        b.cycles?.let { kv(card, "Cycles de charge", it.toString()) }
        if (b.technology.isNotBlank()) kv(card, "Technologie", b.technology)
        return card
    }

    private fun systemCard(r: HealthAnalyzer.Report): View {
        val card = detailCard(R.drawable.ic_shield, "Système et sécurité")
        val o = r.os
        card.addView(bigLine("Android ${o.release}", "${o.manufacturer} ${o.model}"))
        o.skin?.let { kv(card, "Surcouche", it) }
        kv(card, "Niveau d'API", o.sdk.toString())
        if (o.patch.isNotBlank()) kv(card, "Correctif de sécurité", o.patch + if (o.patchAgeMonths >= 0) " (${o.patchAgeMonths} mois)" else "",
            if (o.patchAgeMonths > 12) BAD else if (o.patchAgeMonths > 6) WARN else GOOD)
        val days = o.uptimeMs / 86_400_000
        val hours = (o.uptimeMs / 3_600_000) % 24
        kv(card, "Allumé depuis", if (days > 0) "$days j $hours h" else "$hours h")
        return card
    }

    private fun appsCard(r: HealthAnalyzer.Report): View {
        val card = detailCard(R.drawable.ic_apps, "Applications")
        val a = r.apps
        card.addView(bigLine("${a.total} applis", "${a.user} installées par toi · ${a.total - a.user} du système"))
        if (a.usageAccess) {
            kv(card, "Pas ouvertes depuis 30 jours", a.unused.size.toString(), if (a.unused.size > 5) WARN else null)
            kv(card, "Cache total", DeviceInfo.size(a.totalCache))
            a.all.filter { it.totalBytes > 0 }.sortedByDescending { it.totalBytes }.take(5).let { top ->
                if (top.isNotEmpty()) {
                    card.addView(divider())
                    small(card, "Les plus lourdes")
                    top.forEach { kv(card, it.label, DeviceInfo.size(it.totalBytes)) }
                }
            }
        } else if (Edition.APP_USAGE) note(card, "Accès aux données d'utilisation requis pour les tailles et les applis inutilisées.")
        kv(card, "Sans économie de batterie", a.exempt.size.toString())
        kv(card, "Position en arrière-plan", a.bgLocation.size.toString())
        return card
    }

    private fun screenCard(r: HealthAnalyzer.Report): View {
        val card = detailCard(R.drawable.ic_screen, "Écran et réseau")
        r.screen?.let { s ->
            card.addView(bigLine("${s.width} × ${s.height}", "${s.dpi} ppp · ${s.refresh.toInt()} Hz"))
            if (s.maxRefresh > s.refresh + 1) kv(card, "Fréquence maximale", "${s.maxRefresh.toInt()} Hz", WARN)
            else kv(card, "Fréquence maximale", "${s.maxRefresh.toInt()} Hz")
            kv(card, "HDR", if (s.hdr) "Oui" else "Non")
        }
        card.addView(divider())
        val n = r.network
        kv(card, "Connexion", n.type)
        if (n.downKbps > 0) kv(card, "Débit estimé", "${n.downKbps / 1000} Mb/s ↓ · ${n.upKbps / 1000} Mb/s ↑")
        kv(card, "Facturée à l'usage", if (n.metered) "Oui" else "Non")
        if (n.vpn) kv(card, "VPN", "Actif")
        return card
    }

    // ================================================================ actions des propositions

    private fun onAction(a: Action) {
        val r = report ?: return
        when (a) {
            Action.PLAN_APK -> planFor(StorageAssistant.Spec("delete", "apk"))
            Action.PLAN_LARGE -> planFor(StorageAssistant.Spec("list", "large"))
            Action.PLAN_DUPLICATES -> planFor(StorageAssistant.Spec("delete", "duplicates"))
            Action.PLAN_MESSAGING -> planFor(StorageAssistant.Spec("list", "messaging", olderThanDays = 180))
            Action.PLAN_DOWNLOADS -> planFor(StorageAssistant.Spec("list", "downloads", olderThanDays = 180))
            Action.PLAN_SCREENSHOTS -> dialog()
                .setTitle("Captures de plus de 3 mois")
                .setItems(arrayOf("Préparer leur suppression", "Les ranger par mois", "Les voir d'abord")) { _, w ->
                    planFor(
                        when (w) {
                            0 -> StorageAssistant.Spec("delete", "screenshots", olderThanDays = 90)
                            1 -> StorageAssistant.Spec("move", "screenshots", olderThanDays = 90, groupBy = "month")
                            else -> StorageAssistant.Spec("list", "screenshots", olderThanDays = 90)
                        }
                    )
                }.show()
            Action.UNUSED_APPS -> appList(
                "Applis pas ouvertes depuis 30 jours", "Touche « Désinstaller » : Android te demandera confirmation pour chacune.",
                r.apps.unused, { app -> (if (app.totalBytes > 0) DeviceInfo.size(app.totalBytes) + " · " else "") + lastUsedText(app.lastUsed) }, "Désinstaller"
            ) { app ->
                refreshOnResume = true
                start(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}")))
            }
            Action.APP_CACHE -> appList(
                "Les plus gros caches", "Ouvre l'appli, puis « Stockage » > « Vider le cache ». Tes données restent intactes.",
                r.apps.all.filter { it.cacheBytes > 20L shl 20 }.sortedByDescending { it.cacheBytes }.take(25),
                { DeviceInfo.size(it.cacheBytes) + " de cache" }, "Ouvrir"
            ) { app -> openAppDetails(app.pkg) }
            Action.BATTERY_EXEMPT -> appList(
                "Sans économie de batterie", "Ouvre une appli puis « Batterie » et choisis « Optimisée » si elle n'a pas besoin de tourner en permanence.",
                r.apps.exempt, { "Peut tourner sans limite" }, "Ouvrir"
            ) { app -> openAppDetails(app.pkg) }
            Action.BG_LOCATION -> appList(
                "Position en arrière-plan", "Ouvre une appli puis « Autorisations » > « Position » et choisis « Seulement si l'appli est en cours d'utilisation ».",
                r.apps.bgLocation, { "Position : toujours" }, "Ouvrir"
            ) { app -> openAppDetails(app.pkg) }
            Action.SECURITY_UPDATE -> securityUpdate()
            Action.SECURITY_PROTECT -> securityPlan()
            Action.STORAGE_SETTINGS -> openStorage()
            Action.RESTART -> {
                val acc = ControlService.instance
                if (acc == null || !acc.powerDialog()) toast("Appuie longuement sur le bouton marche, puis « Redémarrer ».")
            }
            Action.ANIMATIONS -> {
                val dev = try { Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 } catch (_: Exception) { false }
                if (dev && start(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))) {
                    toast("Descends jusqu'à « Échelle d'animation » et mets les trois sur 0,5x.")
                } else {
                    start(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
                    toast("Touche 7 fois « Numéro de build » pour activer les options pour les développeurs.")
                }
            }
            Action.BATTERY_SETTINGS -> if (!start(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))) start(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            Action.MEMORY_TIPS -> {
                val acc = ControlService.instance
                if (acc == null || !acc.recents()) toast("Ouvre les applis récentes et ferme celles que tu n'utilises plus.")
            }
            Action.GRANT_USAGE -> dialog()
                .setTitle("Accès aux données d'utilisation")
                .setMessage("Android va ouvrir la liste des applis : choisis Daniel et active l'accès. Il me sert uniquement à savoir quelles applis tu n'ouvres plus et combien elles pèsent. Rien ne quitte le téléphone.")
                .setPositiveButton("Ouvrir les réglages") { _, _ ->
                    refreshOnResume = true
                    if (!start(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))) start(Intent(Settings.ACTION_SETTINGS))
                }
                .setNegativeButton("Plus tard", null).show()
            Action.GRANT_MEDIA -> requestPermissions(StorageAssistant.mediaPermissions(), REQ_MEDIA)
            Action.GRANT_ALL_FILES -> if (Build.VERSION.SDK_INT >= 30) {
                refreshOnResume = true
                if (!start(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))))
                    start(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    // ================================================================ sécurité d'un téléphone plus mis à jour

    private fun securityUpdate() {
        awaitingUpdateAnswer = true
        if (!SecurityAdvisor.openSystemUpdate(this)) {
            awaitingUpdateAnswer = false
            askUpdateResult()
        }
    }

    /** Au retour de la recherche de mise à jour : Daniel ne peut pas lire le résultat, il le demande. */
    private fun askUpdateResult() {
        val patch = report?.os?.patch ?: DeviceInfo.os().patch
        dialog()
            .setTitle("As-tu trouvé une mise à jour ?")
            .setMessage("Je ne peux pas lire l'écran de mise à jour. Dis-moi ce qu'il affichait.")
            .setPositiveButton("Oui, je l'installe") { _, _ -> toast("Parfait. Après le redémarrage, je referai le bilan.") }
            .setNegativeButton("Non, aucune") { _, _ ->
                SecurityAdvisor.setNoUpdate(this, patch, true)
                analyze()
                securityPlan()
            }
            .setNeutralButton("Plus tard", null)
            .show()
    }

    /** Liste des protections possibles quand le fabricant ne met plus le téléphone à jour, chacune avec son bouton. */
    private fun securityPlan() {
        val os = report?.os ?: DeviceInfo.os()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(6), dp(18), dp(6)) }
        val dlg = dialog().setTitle("Protéger mon téléphone").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Fermer", null).create()
        box.addView(TextView(this).apply {
            text = "${os.manufacturer} ne publie plus de correctif de sécurité pour ce ${os.model} (dernier : ${os.patch}). " +
                "Personne ne peut l'installer à sa place, ni toi ni Daniel. Ces gestes ferment quand même la plupart des portes d'entrée :"
            setTextColor(LILAC); textSize = 13.5f; setPadding(0, 0, 0, dp(8))
        })
        val loading = TextView(this).apply { text = "Je vérifie…"; setTextColor(DIM); textSize = 13f }
        box.addView(loading)
        worker.execute {
            val st = try { SecurityAdvisor.state(this, os) } catch (_: Exception) { null }
            main.post {
                if (isFinishing || isDestroyed) return@post
                box.removeView(loading)
                st?.steps?.forEach { step ->
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
                    row.addView(iconBadge(if (step.done) R.drawable.ic_check else R.drawable.ic_warning, if (step.done) GOOD else WARN),
                        LinearLayout.LayoutParams(dp(32), dp(32)).apply { rightMargin = dp(10) })
                    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(TextView(this).apply { text = step.title + if (step.done) " : fait" else ""; setTextColor(Color.WHITE); textSize = 14.5f; setTypeface(typeface, Typeface.BOLD) })
                    col.addView(TextView(this).apply { text = step.text; setTextColor(DIM); textSize = 12.5f })
                    row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(button(step.button, !step.done) {
                        refreshOnResume = true
                        if (SecurityAdvisor.open(this, step.key)) dlg.dismiss()
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
                    box.addView(row)
                }
                val more = TextView(this).apply {
                    text = "En savoir plus : installer un autre système ?"; setTextColor(CYAN); textSize = 13.5f; setPadding(0, dp(10), 0, dp(4))
                }
                val moreText = TextView(this).apply { text = SecurityAdvisor.CUSTOM_ROM_TEXT; setTextColor(DIM); textSize = 12.5f; visibility = View.GONE }
                more.setOnClickListener { moreText.visibility = if (moreText.visibility == View.GONE) View.VISIBLE else View.GONE }
                box.addView(more); box.addView(moreText)
                box.addView(TextView(this).apply {
                    text = "Une mise à jour est finalement arrivée ? Touche ici pour la chercher à nouveau."
                    setTextColor(CYAN); textSize = 12.5f; setPadding(0, dp(10), 0, dp(4))
                    setOnClickListener { SecurityAdvisor.setNoUpdate(this@HealthActivity, os.patch, false); dlg.dismiss(); securityUpdate() }
                })
            }
        }
        dlg.show()
    }

    private fun lastUsedText(t: Long): String {
        if (t <= 0) return "jamais ouverte récemment"
        val days = (System.currentTimeMillis() - t) / 86_400_000
        return "ouverte il y a $days jours"
    }

    /** L'écran de stockage d'Android. */
    private fun openStorage() {
        if (!start(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))) start(Intent(Settings.ACTION_SETTINGS))
    }

    private fun openAppDetails(pkg: String) {
        refreshOnResume = true
        start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    }

    private fun start(i: Intent): Boolean = try {
        startActivity(i); true
    } catch (_: Exception) {
        false
    }

    private fun appList(
        title: String, hint: String, apps: List<DeviceInfo.AppInfo>, detail: (DeviceInfo.AppInfo) -> String,
        actionLabel: String, action: (DeviceInfo.AppInfo) -> Unit
    ) {
        if (apps.isEmpty()) { toast("Aucune appli concernée."); return }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(6), dp(18), dp(6)) }
        box.addView(TextView(this).apply { text = hint; setTextColor(LILAC); textSize = 13.5f; setPadding(0, 0, 0, dp(8)) })
        val pm = packageManager
        apps.forEach { app ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
            row.addView(ImageView(this).apply {
                try { setImageDrawable(pm.getApplicationIcon(app.pkg)) } catch (_: Exception) { setImageResource(R.drawable.ic_apps) }
            }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(10) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this).apply { text = app.label; setTextColor(Color.WHITE); textSize = 15f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            col.addView(TextView(this).apply { text = detail(app); setTextColor(DIM); textSize = 12f })
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(button(actionLabel, false) { action(app) })
            box.addView(row)
        }
        dialog().setTitle(title).setView(ScrollView(this).apply { addView(box) }).setPositiveButton("Fermer", null).show()
    }

    // ================================================================ assistant de rangement

    private fun buildAssistant() {
        assistantCard = cardBase()
        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        requestField = EditText(this).apply {
            hint = "Ex. : range mes captures d'écran par mois"
            setHintTextColor(DIM); setTextColor(Color.WHITE); textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_GO
            isSingleLine = true
            background = round(CARD2, dp(14), STROKE)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnEditorActionListener { _, id, ev ->
                if (id == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER) { submit(); true } else false
            }
        }
        inputRow.addView(requestField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        inputRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_mic)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(INDIGO, CYAN)).apply { shape = GradientDrawable.OVAL }
            contentDescription = "Dicter la demande"
            setOnClickListener { dictate() }
        }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { leftMargin = dp(8) })
        assistantCard.addView(inputRow)

        val examples = listOf(
            "Range mes captures d'écran par mois", "Trouve les gros fichiers", "Supprime les doublons de photos",
            "Supprime les vieux APK", "Range mes documents par type", "Montre les vidéos de plus de 500 Mo"
        )
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        examples.forEach { ex ->
            chips.addView(TextView(this).apply {
                text = ex
                setTextColor(LILAC); textSize = 12.5f
                background = round(0x00000000, dp(14), STROKE)
                setPadding(dp(12), dp(7), dp(12), dp(7))
                setOnClickListener { requestField.setText(ex); submit() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
        assistantCard.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }, lp(top = dp(10)))
        val go = button("Préparer le plan", true) { submit() }
        assistantCard.addView(go, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        planBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        assistantCard.addView(planBox, lp(top = dp(6)))
    }

    private fun submit() {
        val t = requestField.text.toString().trim()
        if (t.isEmpty()) { toast("Dis-moi ce que tu veux ranger."); return }
        try {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(requestField.windowToken, 0)
        } catch (_: Exception) {
        }
        propose(t)
    }

    private fun dictate() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Que veux-tu ranger ?"), REQ_SPEECH
            )
        } catch (_: Exception) {
            toast("La dictée n'est pas disponible. Écris ta demande.")
        }
    }

    private fun assistantStatus(text: String, color: Int = LILAC) {
        assistantMessage = text
        planBox.removeAllViews()
        planBox.addView(TextView(this).apply { this.text = text; setTextColor(color); textSize = 14f; setPadding(0, dp(8), 0, dp(4)) })
    }

    private fun propose(request: String) {
        lastRequest = request
        val r = report
        if (r == null) {
            pendingRequest = request
            assistantStatus("J'attends la fin de l'analyse pour préparer ton plan…")
            return
        }
        if (r.files == null) {
            planBox.removeAllViews()
            assistantStatus("Pour ranger tes fichiers, j'ai d'abord besoin de voir la liste de tes photos et fichiers.")
            planBox.addView(button("Autoriser l'accès", true) {
                pendingRequest = request
                requestPermissions(StorageAssistant.mediaPermissions(), REQ_MEDIA)
            }, lp(top = dp(6)))
            return
        }
        assistantStatus("Je réfléchis à ta demande…")
        worker.execute {
            val aiOk = try { AiText.ready(this, "chat") } catch (_: Exception) { false }
            var steps: List<List<StorageAssistant.Spec>>? = null
            var question: String? = null
            var summary = ""
            var fromAi = false
            // L'IA analyse toute la demande, même complexe ; les règles locales servent sans IA ou si elle échoue
            if (aiOk) {
                main.post { if (!isFinishing) assistantStatus("J'analyse ta demande avec l'IA…") }
                StorageAssistant.analyzeAi(this, request, r.files)?.let { u ->
                    if (u.steps.isNotEmpty()) steps = u.steps
                    question = u.question
                    summary = u.summary
                    fromAi = true
                }
            }
            if (steps == null && question == null) StorageAssistant.parseRules(request)?.let { steps = listOf(listOf(it)) }
            val all = steps
            val p = all?.firstOrNull()?.let { StorageAssistant.buildAll(it, r.files) }
            main.post {
                if (isFinishing || isDestroyed) return@post
                val q = question
                when {
                    q != null -> assistantStatus(q, WARN)
                    all?.firstOrNull()?.any { it.target == "empty_folders" } == true -> {
                        understood = summary
                        nextSteps = all.drop(1)
                        emptyFolders(request, all.first().first().op == "delete")
                    }
                    p == null -> assistantStatus(
                        "Je n'ai pas compris ce qu'il faut ranger. Essaie par exemple : « range mes photos par mois », " +
                            "« supprime les captures de plus de 6 mois » ou « trouve les gros fichiers »." +
                            if (!aiOk) " (Avec une IA configurée, je comprends aussi les demandes complexes.)" else "", WARN
                    )
                    else -> {
                        nextSteps = all.drop(1)
                        understood = summary
                        showPlan(p, fromAi)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- dossiers vides

    /** Dossiers vides : ce sont des dossiers, pas des fichiers ; il faut l'accès à tous les fichiers pour les voir. */
    private fun emptyFolders(request: String, delete: Boolean) {
        val canWrite = if (Build.VERSION.SDK_INT >= 30) StorageAssistant.hasAllFiles(this)
        else checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        if (!canWrite) {
            assistantStatus("Pour trouver les dossiers vides, j'ai besoin de l'accès à tous les fichiers. Je ne regarde que les dossiers, rien n'est envoyé.")
            planBox.addView(button("Autoriser l'accès", true) {
                pendingRequest = request
                if (Build.VERSION.SDK_INT >= 30) onAction(Action.GRANT_ALL_FILES)
                else requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_LEGACY_WRITE)
            }, lp(top = dp(6)))
            return
        }
        assistantStatus("Je cherche les dossiers vides…")
        worker.execute {
            @Suppress("DEPRECATION")
            val root = android.os.Environment.getExternalStorageDirectory()
            val found = try { StorageAssistant.emptyFolders(root) } catch (_: Exception) { null }
            main.post {
                if (isFinishing || isDestroyed) return@post
                if (found == null) assistantStatus("Je n'ai pas pu parcourir le stockage. Vérifie l'accès à tous les fichiers, puis réessaie.", WARN)
                else showEmptyFolders(root, found, delete)
            }
        }
    }

    private fun showEmptyFolders(root: java.io.File, found: List<java.io.File>, delete: Boolean) {
        planBox.removeAllViews()
        val rel = { f: java.io.File -> f.path.removePrefix(root.path).trimStart('/') }
        planBox.addView(TextView(this).apply {
            text = "Dossiers vides"
            setTextColor(Color.WHITE); textSize = 16f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(12), 0, 0)
        })
        if (understood.isNotEmpty()) planBox.addView(TextView(this).apply {
            text = "J'ai compris : $understood"; setTextColor(Color.WHITE); textSize = 13.5f; setPadding(0, dp(6), 0, 0)
        })
        planBox.addView(TextView(this).apply {
            text = if (found.isEmpty()) "Aucun dossier vide : ton stockage est propre."
            else "${found.size} dossier${pl(found.size)} vide${pl(found.size)} (aucun fichier dedans, même dans les sous-dossiers). " +
                "Les dossiers d'Android (Android, DCIM, Download, Pictures…) et les dossiers cachés ne sont jamais touchés. " +
                "Aucun fichier n'est supprimé."
            setTextColor(LILAC); textSize = 13.5f; setPadding(0, dp(6), 0, dp(6))
        })
        if (found.isEmpty()) { showNextStep("Aucun dossier vide."); return }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        found.take(200).forEach { f ->
            list.addView(TextView(this).apply {
                text = rel(f); setTextColor(Color.WHITE); textSize = 13f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
                setPadding(dp(8), dp(4), dp(8), dp(4))
            })
        }
        if (found.size > 200) list.addView(TextView(this).apply {
            text = "… et ${found.size - 200} autres."; setTextColor(DIM); textSize = 12.5f; setPadding(dp(8), dp(4), 0, dp(4))
        })
        val frame = FrameLayout(this).apply { background = round(CARD2, dp(12), STROKE); setPadding(dp(4), dp(4), dp(4), dp(4)) }
        frame.addView(ScrollView(this).apply { addView(list); isNestedScrollingEnabled = true },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, if (found.size > 8) dp(260) else ViewGroup.LayoutParams.WRAP_CONTENT))
        planBox.addView(frame, lp(top = dp(4)))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(button("Annuler", false) { planBox.removeAllViews() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        actions.addView(button("Supprimer (${found.size})", true) {
            dialog().setTitle("Supprimer les dossiers vides")
                .setMessage("Ces ${found.size} dossiers vides seront supprimés. Ils ne contiennent aucun fichier.\n\n" +
                    found.take(60).joinToString("\n") { "• " + rel(it) } + if (found.size > 60) "\n…" else "")
                .setPositiveButton("Supprimer") { _, _ ->
                    assistantStatus("Suppression des dossiers vides…")
                    worker.execute {
                        val ok = found.count { StorageAssistant.deleteEmptyFolder(it) }
                        main.post {
                            if (isFinishing || isDestroyed) return@post
                            val ko = found.size - ok
                            val msg = "C'est fait : $ok dossier${pl(ok)} vide${pl(ok)} supprimé${pl(ok)}" +
                                (if (ko > 0) ", $ko non supprimé${pl(ko)} (un fichier y est apparu, ou Android le protège)." else ".")
                            planBox.removeAllViews()
                            assistantStatus(msg, GOOD)
                            showNextStep(msg)
                        }
                    }
                }
                .setNegativeButton("Annuler", null).show()
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
        if (delete) planBox.addView(actions, lp(top = dp(8)))
        else planBox.addView(button("Les supprimer", true) { showEmptyFolders(root, found, true) }, lp(top = dp(8)))
    }

    private fun planFor(spec: StorageAssistant.Spec) {
        lastRequest = ""
        nextSteps = emptyList(); understood = ""
        val f = report?.files
        if (f == null) { onAction(Action.GRANT_MEDIA); return }
        showPlan(StorageAssistant.build(spec, f), false)
        main.postDelayed({ scrollTo(assistantCard) }, 150)
    }

    private fun showPlan(p: StorageAssistant.Plan, fromAi: Boolean) {
        plan = p
        planFromAi = fromAi
        checked = BooleanArray(p.steps.size) { p.spec.op != "list" }
        assistantMessage = null
        renderPlan()
    }

    private fun renderPlan() {
        val p = plan ?: return
        planBox.removeAllViews()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(iconBadge(if (p.spec.op == "move") R.drawable.ic_folder else if (p.spec.op == "delete") R.drawable.ic_delete else R.drawable.ic_search, CYAN),
            LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
        head.addView(TextView(this).apply {
            text = p.title.replaceFirstChar { it.uppercase() }
            setTextColor(Color.WHITE); textSize = 16f; setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (planFromAi) head.addView(chip("Compris par l'IA", INDIGO))
        planBox.addView(head, lp(top = dp(12)))
        if (understood.isNotEmpty()) planBox.addView(TextView(this).apply {
            text = "J'ai compris : $understood"
            setTextColor(Color.WHITE); textSize = 13.5f; setPadding(0, dp(6), 0, 0)
        })
        if (nextSteps.isNotEmpty()) planBox.addView(TextView(this).apply {
            text = "Étape 1 sur ${nextSteps.size + 1}. Ensuite, je te proposerai : " +
                nextSteps.joinToString(" ; ") { st -> st.joinToString(", ") { StorageAssistant.describe(it) } } + ". Chaque étape est confirmée à part."
            setTextColor(DIM); textSize = 12.5f; setPadding(0, dp(4), 0, 0)
        })
        planBox.addView(TextView(this).apply {
            text = p.explanation + if (p.note.isNotEmpty()) "\n" + p.note else ""
            setTextColor(LILAC); textSize = 13.5f; setPadding(0, dp(6), 0, dp(6))
        })
        if (p.steps.isEmpty()) return

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val countView = TextView(this)
        val confirm = button("", true) { confirmPlan() }
        fun refreshCount() {
            val n = checked.count { it }
            val size = p.steps.indices.filter { checked[it] }.sumOf { p.steps[it].item.size }
            countView.text = "$n sélectionné${if (n > 1) "s" else ""} · ${DeviceInfo.size(size)}"
            confirm.text = when (p.spec.op) {
                "move" -> "Ranger ($n)"
                else -> "Supprimer ($n)"
            }
            confirm.isEnabled = n > 0
            confirm.alpha = if (n > 0) 1f else 0.45f
        }
        val shown = minOf(p.steps.size, 150)
        for (i in 0 until shown) {
            val st = p.steps[i]
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(3)) }
            val cb = CheckBox(this).apply {
                isChecked = checked[i]
                buttonTintList = ColorStateList.valueOf(CYAN)
                setOnCheckedChangeListener { _, c -> checked[i] = c; refreshCount() }
            }
            row.addView(cb)
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this).apply {
                text = st.item.name
                setTextColor(Color.WHITE); textSize = 13.5f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
            })
            col.addView(TextView(this).apply {
                text = (st.item.relPath.ifEmpty { "/" }) + (st.destRelPath?.let { "  →  $it" } ?: "") +
                    "  ·  " + SimpleDateFormat("d MMM yyyy", Locale.FRANCE).format(Date(st.item.modified))
                setTextColor(DIM); textSize = 11.5f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
            })
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply { text = DeviceInfo.size(st.item.size); setTextColor(LILAC); textSize = 12.5f; setPadding(dp(6), 0, 0, 0) })
            list.addView(row)
        }
        if (p.steps.size > shown) list.addView(TextView(this).apply {
            text = "… et ${p.steps.size - shown} autres fichiers, " + if (p.spec.op == "list") "non cochés." else "inclus. Ils seront tous listés avant confirmation."
            setTextColor(DIM); textSize = 12.5f; setPadding(dp(8), dp(6), 0, dp(6))
        })
        val listFrame = FrameLayout(this).apply {
            background = round(CARD2, dp(12), STROKE)
            setPadding(dp(4), dp(4), dp(8), dp(4))
        }
        val inner = ScrollView(this).apply { addView(list); isNestedScrollingEnabled = true }
        listFrame.addView(inner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, if (shown > 6) dp(300) else ViewGroup.LayoutParams.WRAP_CONTENT))
        planBox.addView(listFrame, lp(top = dp(4)))

        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        countView.setTextColor(LILAC); countView.textSize = 13f
        tools.addView(countView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tools.addView(TextView(this).apply {
            text = "Tout"; setTextColor(CYAN); textSize = 13.5f; setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { checked.fill(true); renderPlan() }
        })
        tools.addView(TextView(this).apply {
            text = "Rien"; setTextColor(CYAN); textSize = 13.5f; setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { checked.fill(false); renderPlan() }
        })
        planBox.addView(tools, lp(top = dp(4)))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(button("Annuler", false) { plan = null; nextSteps = emptyList(); understood = ""; planBox.removeAllViews() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        actions.addView(confirm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
        planBox.addView(actions, lp(top = dp(6)))
        refreshCount()
    }

    /** Montre la liste EXACTE de ce qui va être fait, puis exécute seulement si l'utilisateur confirme. */
    private fun confirmPlan() {
        val p = plan ?: return
        val steps = p.steps.indices.filter { checked[it] }.map { p.steps[it] }
        if (steps.isEmpty()) return
        val deleting = steps.any { it.delete }
        val size = DeviceInfo.size(steps.sumOf { it.item.size })
        val lines = steps.joinToString("\n") { st ->
            "• " + st.item.name + "  (" + st.item.relPath.ifEmpty { "/" } + ", " + DeviceInfo.size(st.item.size) + ")" +
                (st.destRelPath?.let { "\n    →  $it" } ?: "")
        }
        val trashNote = if (Build.VERSION.SDK_INT >= 30 && steps.any { it.delete && it.item.isMedia })
            "Les photos, vidéos et audios vont dans la corbeille d'Android : tu pourras les restaurer pendant 30 jours depuis « Historique ». " +
                (if (steps.any { it.delete && !it.item.isMedia }) "Les autres fichiers (documents, APK…) seront supprimés définitivement.\n\n" else "\n\n")
        else "Ces fichiers seront supprimés définitivement, sans retour possible.\n\n"
        val msg = if (deleting) "Ces ${steps.size} fichiers ($size) seront supprimés.\n$trashNote$lines"
        else "Ces ${steps.size} fichiers ($size) seront déplacés. Aucun ne sera supprimé :\n\n$lines"
        dialog()
            .setTitle(if (deleting) "Confirmer la suppression" else "Confirmer le rangement")
            .setMessage(msg)
            .setPositiveButton(if (deleting) "Supprimer" else "Ranger") { _, _ -> execute(steps) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun execute(steps: List<StorageAssistant.Step>) {
        pendingSteps = steps
        pendingTitle = plan?.title?.replaceFirstChar { it.uppercase() } ?: "Rangement"
        // Android 10 et moins : l'autorisation d'écrire est demandée seulement maintenant
        if (Build.VERSION.SDK_INT < 30 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_LEGACY_WRITE)
            return
        }
        val deletes = steps.filter { it.delete }
        val moves = steps.filter { !it.delete }
        if (moves.isNotEmpty()) {
            val media = moves.filter { it.item.isMedia }.map { it.item.uri }
            if (StorageAssistant.needsWriteRequest(this) && media.isNotEmpty() && Build.VERSION.SDK_INT >= 30) {
                try {
                    val pi = MediaStore.createWriteRequest(contentResolver, media)
                    @Suppress("DEPRECATION")
                    startIntentSenderForResult(pi.intentSender, REQ_WRITE, null, 0, 0, 0)
                    return
                } catch (_: Exception) {
                }
            }
            runMoves(moves)
        } else if (deletes.isNotEmpty()) {
            val media = if (Build.VERSION.SDK_INT >= 30) deletes.filter { it.item.isMedia }.map { it.item } else emptyList()
            val others = deletes.map { it.item } - media.toSet()
            if (media.isEmpty()) {
                assistantStatus("Suppression en cours…")
                worker.execute {
                    val res = StorageAssistant.deleteEach(this, others)
                    main.post { finishDeletes(res.map { it.first to if (it.second) StorageHistory.DELETED else StorageHistory.FAILED }) }
                }
                return
            }
            pendingMediaDeletes = media
            // Les non-médias sont supprimés pendant que la fenêtre système s'affiche ; leur résultat
            // réel est ajouté au message une fois la suppression des médias confirmée.
            othersResults = if (others.isNotEmpty()) worker.submit<List<Pair<StorageAssistant.FileItem, Boolean>>> { StorageAssistant.deleteEach(this, others) } else null
            // Android 11+ : les médias vont dans la corbeille (restaurables 30 jours), avec la fenêtre de confirmation du système
            pendingTrash = true
            val pi = try { MediaStore.createTrashRequest(contentResolver, media.map { it.uri }, true) } catch (_: Exception) {
                pendingTrash = false
                try { MediaStore.createDeleteRequest(contentResolver, media.map { it.uri }) } catch (_: Exception) { null }
            }
            if (pi == null) { assistantStatus("Android a refusé la suppression.", BAD); return }
            try {
                @Suppress("DEPRECATION")
                startIntentSenderForResult(pi.intentSender, REQ_DELETE, null, 0, 0, 0)
            } catch (_: Exception) {
                assistantStatus("Android a refusé la suppression.", BAD)
            }
        }
    }

    private var othersResults: java.util.concurrent.Future<List<Pair<StorageAssistant.FileItem, Boolean>>>? = null

    private fun requestText() = lastRequest.ifBlank { pendingTitle }

    /** Termine une suppression : journal, message. */
    private fun finishDeletes(results: List<Pair<StorageAssistant.FileItem, String>>) {
        if (results.isEmpty()) { assistantStatus("Suppression annulée. Rien n'a été supprimé.", WARN); return }
        val entry = StorageHistory.fromDeletes(requestText(), pendingTitle, results)
        worker.execute { StorageHistory.add(this, entry) }
        val trashed = results.count { it.second == StorageHistory.TRASHED }
        val deleted = results.count { it.second == StorageHistory.DELETED }
        val failed = results.count { it.second == StorageHistory.FAILED }
        val msg = buildString {
            append("C'est fait : ")
            val parts = ArrayList<String>()
            if (trashed > 0) parts.add("$trashed fichier${pl(trashed)} mis à la corbeille (restaurable${pl(trashed)} 30 jours depuis « Historique »)")
            if (deleted > 0) parts.add("$deleted fichier${pl(deleted)} supprimé${pl(deleted)} définitivement")
            if (parts.isEmpty()) append("rien n'a pu être supprimé") else append(parts.joinToString(", "))
            if (failed > 0) append(", $failed impossible${pl(failed)} à supprimer (Android les protège)")
            append(".")
        }
        done(msg, entry.id)
    }

    private fun pl(n: Int) = if (n > 1) "s" else ""

    private fun runMoves(moves: List<StorageAssistant.Step>) {
        assistantStatus("Rangement en cours…")
        worker.execute {
            val results = StorageAssistant.move(this, moves)
            val entry = StorageHistory.fromMoves(requestText(), pendingTitle, results)
            StorageHistory.add(this, entry)
            val ok = results.count { it.ok }
            val ko = results.size - ok
            main.post {
                if (isDestroyed) return@post
                done("C'est fait : $ok fichier${pl(ok)} rangé${pl(ok)}" +
                    (if (ko > 0) ", $ko n'ont pas pu être déplacés (Android les protège)." else ".") +
                    (if (ok > 0) "\n\n" + StorageAssistant.whereText(results.filter { it.ok }.map { it.newRelPath }) else ""),
                    entry.id, entry.destinations.firstOrNull())
            }
        }
    }

    private fun done(msg: String, entryId: String? = null, folder: String? = null) {
        plan = null
        pendingSteps = emptyList()
        assistantStatus(msg, GOOD)
        if (entryId != null) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            if (folder != null) row.addView(button("Voir les fichiers", true) { FileManagerActivity.open(this, folder) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
            row.addView(button(if (folder != null) "Historique et annulation" else "Historique", false) { FileManagerActivity.openHistory(this, entryId) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            planBox.addView(row, lp(top = dp(6)))
        }
        showNextStep(msg)
        main.postDelayed({ if (!isFinishing && !isDestroyed) analyze() }, 600)
    }

    /** Plan en plusieurs étapes : propose la suivante, confirmée à part. */
    private fun showNextStep(msg: String) {
        val next = nextSteps.firstOrNull()
        if (next != null) {
            val rest = nextSteps.drop(1)
            planBox.addView(button("Étape suivante : " + next.joinToString(", ") { StorageAssistant.describe(it) }, true) {
                nextSteps = rest
                understood = ""
                assistantStatus("Je prépare l'étape suivante…")
                // On relit les fichiers d'abord : ceux de l'étape précédente ont pu changer de place
                pendingSpecs = next
                if (!analyzing) analyze()
            }, lp(top = dp(8)))
            planBox.addView(button("Arrêter là", false) { nextSteps = emptyList(); assistantStatus(msg, GOOD) }, lp(top = dp(6)))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_SPEECH -> if (resultCode == RESULT_OK) {
                data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
                    requestField.setText(it); propose(it)
                }
            }
            REQ_WRITE -> if (resultCode == RESULT_OK) runMoves(pendingSteps.filter { !it.delete })
            else assistantStatus("Rangement annulé. Rien n'a bougé.", WARN)
            REQ_DELETE -> {
                val others = othersResults
                othersResults = null
                val mediaRes = if (resultCode == RESULT_OK)
                    pendingMediaDeletes.map { it to if (pendingTrash) StorageHistory.TRASHED else StorageHistory.DELETED } else emptyList()
                pendingMediaDeletes = emptyList()
                if (others == null) finishDeletes(mediaRes)
                else if (!worker.isShutdown) {
                    assistantStatus("Suppression en cours…")
                    worker.execute {
                        val o = try { others.get() } catch (_: Exception) { emptyList() }
                        main.post {
                            if (isDestroyed) return@post
                            finishDeletes(mediaRes + o.map { it.first to if (it.second) StorageHistory.DELETED else StorageHistory.FAILED })
                        }
                    }
                }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.any { it == PackageManager.PERMISSION_GRANTED }
        when (requestCode) {
            REQ_MEDIA -> if (granted) analyze() else toast("Sans cet accès, je ne peux pas analyser tes fichiers.")
            REQ_LEGACY_WRITE -> if (granted && pendingSteps.isEmpty() && pendingRequest != null) pendingRequest?.let { pendingRequest = null; propose(it) } else if (granted) execute(pendingSteps) else assistantStatus("Sans autorisation d'écriture, je ne peux rien modifier.", WARN)
        }
    }

    // ================================================================ petits outils d'interface

    private fun dialog() = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun scrollTo(v: View) {
        scroll.post { scroll.smoothScrollTo(0, (v.top - dp(60)).coerceAtLeast(0)) }
    }

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = top }

    private fun round(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius.toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun cardBase() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(CARD2, CARD)).apply {
            cornerRadius = dp(18).toFloat(); setStroke(dp(1), STROKE)
        }
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun emptyCard(t: String) = cardBase().apply {
        addView(LinearLayout(this@HealthActivity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(iconBadge(R.drawable.ic_check, GOOD), LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(12) })
            addView(TextView(this@HealthActivity).apply { text = t; setTextColor(Color.WHITE); textSize = 14.5f })
        })
    }

    private fun sectionTitle(title: String, sub: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), 0, dp(4), 0)
        addView(TextView(this@HealthActivity).apply {
            text = title.uppercase(Locale.FRANCE)
            setTextColor(CYAN); textSize = 13f; letterSpacing = 0.12f; setTypeface(typeface, Typeface.BOLD)
        })
        addView(TextView(this@HealthActivity).apply { text = sub; setTextColor(DIM); textSize = 12.5f; setPadding(0, dp(2), 0, 0) })
    }

    private fun iconBadge(icon: Int, color: Int) = ImageView(this).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(color)
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor((color and 0x00FFFFFF) or 0x24000000)
        }
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }

    private fun chip(t: String, color: Int) = TextView(this).apply {
        text = t
        setTextColor(color); textSize = 11.5f; setTypeface(typeface, Typeface.BOLD)
        background = round((color and 0x00FFFFFF) or 0x22000000, dp(10))
        setPadding(dp(8), dp(3), dp(8), dp(3))
    }

    private fun button(t: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = t
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE); textSize = 14f; setTypeface(typeface, Typeface.BOLD)
        background = if (primary) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(INDIGO, CYAN)).apply { cornerRadius = dp(14).toFloat() }
        else round(0x00000000, dp(14), STROKE)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun detailCard(icon: Int, title: String) = cardBase().apply {
        addView(LinearLayout(this@HealthActivity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(iconBadge(icon, CYAN), LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
            addView(TextView(this@HealthActivity).apply {
                text = title; setTextColor(Color.WHITE); textSize = 16f; setTypeface(typeface, Typeface.BOLD)
            })
        })
    }

    private fun bigLine(main: String, sub: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(10), 0, 0)
        addView(TextView(this@HealthActivity).apply {
            text = main; setTextColor(Color.WHITE); textSize = 22f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        })
        addView(TextView(this@HealthActivity).apply { text = sub; setTextColor(DIM); textSize = 12.5f })
    }

    private fun kv(card: LinearLayout, k: String, v: String, color: Int? = null) {
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(5), 0, dp(1))
            addView(TextView(this@HealthActivity).apply { text = k; setTextColor(DIM); textSize = 13f },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@HealthActivity).apply {
                text = v; setTextColor(color ?: Color.WHITE); textSize = 13f; gravity = Gravity.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f))
        })
    }

    private fun legend(color: Int, label: String, value: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(6), 0, 0)
        addView(View(this@HealthActivity).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        }, LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(8) })
        addView(TextView(this@HealthActivity).apply { text = label; setTextColor(LILAC); textSize = 13f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(this@HealthActivity).apply { text = value; setTextColor(Color.WHITE); textSize = 13f })
    }

    private fun note(card: LinearLayout, t: String) {
        card.addView(TextView(this).apply { text = t; setTextColor(WARN); textSize = 12.5f; setPadding(0, dp(8), 0, 0) })
    }

    private fun small(card: LinearLayout, t: String) {
        card.addView(TextView(this).apply { text = t.uppercase(Locale.FRANCE); setTextColor(CYAN); textSize = 11f; letterSpacing = 0.1f; setPadding(0, dp(2), 0, dp(2)) })
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(STROKE)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(10); bottomMargin = dp(4) }
    }

    private fun grid(cards: List<View>, cols: Int) {
        if (cols <= 1) {
            cards.forEach { content.addView(it, lp(top = dp(10))) }
            return
        }
        cards.chunked(cols).forEach { row ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEachIndexed { i, v ->
                line.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dp(10) })
            }
            repeat(cols - row.size) { line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(10) }) }
            content.addView(line, lp(top = dp(10)))
        }
    }
}
