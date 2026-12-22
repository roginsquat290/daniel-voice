package com.daniel.voice

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * « Mes applications » : tout ce qui est installé, au doigt. Toucher une ligne ouvre l'appli, « Chercher dedans » y lance une recherche.
 * La liste et les icônes sont lues en arrière-plan, et seules les lignes visibles existent : l'écran reste fluide avec des centaines d'applis.
 */
class AppsActivity : DanielScreen() {

    companion object {
        private const val EXTRA_FAMILY = "family"
        private const val EXTRA_FILTER = "filter"

        /** [family] : une seule famille d'applis ([AppFamily.key]). [filter] : nom déjà écrit dans la recherche. */
        fun open(ctx: Context, family: String? = null, filter: String? = null) {
            PhoneActions(ctx).start(
                Intent(ctx, AppsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_FAMILY, family).putExtra(EXTRA_FILTER, filter)
            )
        }
    }

    private val worker = Executors.newSingleThreadExecutor()
    private val icons = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** null tant que la liste n'est pas lue. */
    private var apps: List<InstalledApp>? = null
    private var family: AppFamily? = null

    private lateinit var filter: EditText
    private lateinit var clear: View
    private lateinit var count: TextView
    private lateinit var everything: View
    private lateinit var list: ListView
    private val rows = Rows()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen()
        topBar("Mes applications", "Touche une appli pour l'ouvrir")
        buildFilter()
        count = para("Je lis la liste de tes applis…").apply {
            tag = "applis_nombre"
            setPadding(dp(4), dp(8), 0, dp(4))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        everything = button("Voir toutes mes applis") {
            intent.removeExtra(EXTRA_FAMILY)
            family = null
            render(); list.setSelection(0)
        }.icon(R.drawable.ic_apps).apply { tag = "applis_toutes"; visibility = View.GONE }
        buildList()
        read(intent)
        refreshers.add { reload() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdownNow()
    }

    private fun read(i: Intent) {
        family = i.getStringExtra(EXTRA_FAMILY)?.let { AppFamily.byKey(it) }
        filter.setText(i.getStringExtra(EXTRA_FILTER).orEmpty())
        filter.setSelection(filter.text.length)
    }

    // ---------------------------------------------------------------- construction

    private fun buildFilter() {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        filter = newField("Trouver une appli", "").icon(R.drawable.ic_search, DIM).apply {
            tag = "applis_filtre"
            contentDescription = "Trouver une appli par son nom"
            imeOptions = EditorInfo.IME_ACTION_DONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    render()
                    if (::list.isInitialized) list.setSelection(0)
                }
            })
        }
        row.addView(filter, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        clear = iconButton(R.drawable.ic_close, "Effacer le nom écrit") { filter.setText("") }.apply { tag = "applis_effacer"; visibility = View.GONE }
        row.addView(clear, LinearLayout.LayoutParams(dp(48), dp(48)))
        container.addView(row, lpFull(dp(4)))
    }

    /** L'en-tête reste en place et seule la liste défile : une liste recyclée ne peut pas vivre dans le défilement des autres écrans. */
    @Suppress("DEPRECATION")
    private fun buildList() {
        (page.parent as ViewGroup).removeView(page)
        page.setPadding(dp(16), dp(14), dp(16), dp(4))
        list = ListView(this).apply {
            tag = "applis_liste"
            divider = null; dividerHeight = dp(8)
            selector = ColorDrawable(Color.TRANSPARENT)
            itemsCanFocus = true
            clipToPadding = false
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY   // au bord de l'écran, pas sur les boutons
            setPadding(dp(16), dp(4), dp(16), dp(24))
            adapter = rows
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        root.addView(page, lpFull())
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        setContentView(root)
    }

    // ---------------------------------------------------------------- contenu

    private fun reload() {
        if (worker.isShutdown) return
        worker.execute {
            // Lecture impossible à cet instant : la liste déjà affichée reste
            val read = try { InstalledApps.of(this).all() } catch (_: Exception) { apps ?: emptyList() }
            read.forEach { it.searchBy }   // calculé ici plutôt que pendant le défilement
            ui.post { if (!isDestroyed && read != apps) { apps = read; render() } }
        }
    }

    private fun render() {
        val all = apps ?: return
        val f = family
        val typed = filter.text.toString().trim()
        rows.apps = AppNames.filter(typed, f?.of(all) ?: all)
        rows.notifyDataSetChanged()
        val n = rows.apps.distinctBy { it.pkg }.size
        count.text = when {
            n == 0 -> if (typed.isEmpty()) "Aucune appli trouvée." else "Aucune appli installée ne correspond à « $typed »."
            f != null -> if (n == 1) f.one.replaceFirstChar { it.uppercase() } else "$n ${f.many}"
            typed.isEmpty() -> if (n == 1) "1 appli installée" else "$n applis installées"
            else -> if (n == 1) "1 appli" else "$n applis"
        }
        everything.visibility = if (f != null) View.VISIBLE else View.GONE
        clear.visibility = if (typed.isEmpty()) View.GONE else View.VISIBLE
    }

    private inner class Rows : BaseAdapter() {
        var apps: List<InstalledApp> = emptyList()
        override fun getCount() = apps.size
        override fun getItem(position: Int) = apps[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            (convertView as? Row ?: Row()).apply { show(apps[position]) }
    }

    /** Une ligne, réutilisée d'une appli à l'autre pendant le défilement. */
    private inner class Row : LinearLayout(this@AppsActivity) {
        private val icon = ImageView(context)
        private val name = TextView(context)
        private val search = TextView(context)
        /** Appli affichée en ce moment : une icône lue trop tard n'est pas posée sur une autre. */
        @Volatile
        private var shown: String = ""

        init {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(64)
            setPadding(dp(12), dp(8), dp(8), dp(8))
            background = RippleDrawable(ColorStateList.valueOf(0x3322D3EE), round(NAVY, dp(16), STROKE), null)
            isFocusable = true
            icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(icon, LayoutParams(dp(40), dp(40)))
            name.apply {
                textSize = 16f; setTextColor(Color.WHITE); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(14), 0, dp(10), 0)
            }
            addView(name, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            search.apply {
                // Texte très agrandi : la loupe seule, pour laisser la place au nom de l'appli
                val wide = resources.configuration.fontScale <= 1.3f
                text = if (wide) "Chercher dedans" else ""
                textSize = 13.5f; setTextColor(LILAC)
                icon(R.drawable.ic_search, CYAN)
                compoundDrawablePadding = if (wide) dp(6) else 0
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                setPadding(dp(12), 0, dp(12), 0)
                background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), round(FIELD, dp(12), STROKE), null)
                isFocusable = true
            }
            addView(search, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        fun show(app: InstalledApp) {
            val key = app.pkg + "/" + app.activity
            shown = key
            tag = "appli:${app.pkg}"
            name.text = app.label
            contentDescription = "Ouvrir ${app.label}"
            setOnClickListener { launch(app) }
            search.visibility = if (app.searchBy == SearchBy.NONE) View.GONE else View.VISIBLE
            search.tag = "chercher:${app.pkg}"
            search.contentDescription = "Chercher dans ${app.label}"
            search.setOnClickListener { askWhat(app) }
            val ready = icons.get(key)
            icon.setImageBitmap(ready)
            if (ready != null || worker.isShutdown) return
            worker.execute {
                if (shown != key) return@execute   // la ligne a déjà défilé
                val b = draw(app) ?: return@execute
                icons.put(key, b)
                ui.post { if (shown == key) icon.setImageBitmap(b) }
            }
        }
    }

    /** L'icône à la taille affichée : l'originale (jusqu'à plusieurs centaines de points de côté) remplirait la mémoire. */
    private fun draw(app: InstalledApp): Bitmap? = try {
        val d = if (app.activity.isEmpty()) packageManager.getApplicationIcon(app.pkg)
        else packageManager.getActivityIcon(ComponentName(app.pkg, app.activity))
        val size = dp(40)
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, size, size); d.draw(Canvas(it)) }
    } catch (_: Exception) {
        null
    }

    // ---------------------------------------------------------------- actions

    private fun launch(app: InstalledApp) {
        if (AppLauncher(this).launch(app)) return
        toast("Je n'arrive pas à ouvrir ${app.label}.")
        reload()   // elle vient peut-être d'être supprimée
    }

    /** « Chercher dedans » : demande quoi, puis lance la recherche dans l'appli. */
    private fun askWhat(app: InstalledApp) {
        if (app.searchBy == SearchBy.MAGNIFIER && !ControlService.isRunning) { explainControl(app); return }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), 0) }
        val before = container
        container = box
        val f = field("Que veux-tu chercher ?", "").apply {
            tag = "chercher_champ"
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        para("Tu peux aussi le dire : « Daniel, cherche … sur ${app.label} ».", 13f)
        container = before
        val d = AlertDialog.Builder(this).setTitle("Chercher dans ${app.label}").setView(box)
            .setPositiveButton("Chercher", null).setNegativeButton("Annuler", null).create()
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        d.show()
        val go = {
            val q = f.text.toString().trim()
            if (q.isEmpty()) toast("Écris d'abord ce que tu cherches.") else { d.dismiss(); search(app, q) }
        }
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { go() }
        f.setOnEditorActionListener { _, _, _ -> go(); true }
        f.requestFocus()
    }

    private fun search(app: InstalledApp, q: String) {
        when {
            PhoneActions(this).searchInApp(app, q) -> {}
            // Pas de lien de recherche : Daniel ouvre l'appli et touche sa loupe
            ControlService.isRunning -> sendToDaniel("cherche $q sur l'appli ${app.label}", feedback = "Daniel cherche dans ${app.label}…")
            else -> explainControl(app)
        }
    }

    /** Cette appli n'a pas de lien de recherche : sans le contrôle de l'écran, Daniel ne peut que l'ouvrir. */
    private fun explainControl(app: InstalledApp) {
        AlertDialog.Builder(this).setTitle("Chercher dans ${app.label}")
            .setMessage("Ici, Daniel doit toucher la loupe et écrire à ta place. Il lui faut le contrôle de l'écran : active-le, puis reviens.")
            .setPositiveButton("Activer") { _, _ -> openAccessibility() }
            .setNeutralButton("Ouvrir l'appli") { _, _ -> launch(app) }
            .setNegativeButton("Annuler", null)
            .show()
    }
}
