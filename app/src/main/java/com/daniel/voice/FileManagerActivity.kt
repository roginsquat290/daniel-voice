package com.daniel.voice

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.MimeTypeMap
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Explorateur de fichiers de Daniel : catégories avec leur taille, navigation dans les dossiers du stockage,
 * recherche, tri, ouverture, partage, suppression (corbeille d'Android quand c'est possible), et l'historique
 * des rangements avec annulation. Les fichiers rangés par Daniel sont signalés et renvoient à leur entrée du journal.
 * Rien n'est supprimé ni déplacé sans confirmation.
 */
class FileManagerActivity : Activity() {

    companion object {
        const val TITLE = "Fichiers et espace libre"
        private const val EXTRA_PATH = "path"
        private const val EXTRA_HISTORY = "history"
        private const val EXTRA_ENTRY = "entry"
        private const val EXTRA_UNDO_LAST = "undo_last"
        private const val EXTRA_TRASH = "trash"
        private const val REQ_MEDIA = 51
        private const val REQ_WRITE_UNDO = 52
        private const val REQ_TRASH = 53
        private const val REQ_RESTORE = 54
        private const val REQ_TRASH_RESTORE = 55
        private const val REQ_DELETE_FOREVER = 56
        private const val PAGE = 200

        /** Ouvre l'explorateur, à la racine ou dans le dossier [path] (chemin relatif, ex. « Pictures/Rangé par Daniel »). */
        fun open(ctx: Context, path: String? = null) {
            start(ctx, Intent(ctx, FileManagerActivity::class.java).apply { if (!path.isNullOrBlank()) putExtra(EXTRA_PATH, path) })
        }

        /**
         * Ouvre l'historique des rangements. [entryId] : entrée à mettre en avant. [undoLast] : propose d'annuler
         * le dernier rangement (toujours avec confirmation, jamais en silence).
         */
        fun openHistory(ctx: Context, entryId: String? = null, undoLast: Boolean = false) {
            start(ctx, Intent(ctx, FileManagerActivity::class.java).putExtra(EXTRA_HISTORY, true).putExtra(EXTRA_UNDO_LAST, undoLast).apply {
                if (entryId != null) putExtra(EXTRA_ENTRY, entryId)
            })
        }

        /** Ouvre la corbeille : remettre un fichier en place, ou la vider pour libérer la place. */
        fun openTrash(ctx: Context) = start(ctx, Intent(ctx, FileManagerActivity::class.java).putExtra(EXTRA_TRASH, true))

        private fun start(ctx: Context, i: Intent) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (!PhoneActions(ctx).start(i)) ctx.startActivity(i)
            } catch (_: Exception) {
            }
        }
    }

    private enum class Mode { HOME, CATEGORY, FOLDER, SEARCH, HISTORY, TRASH }

    /** Un fichier dans la corbeille d'Android (Android 11 et plus). [expires] en millisecondes. */
    private class Trashed(val uri: Uri, val name: String, val rel: String, val size: Long, val expires: Long)

    /** Une ligne de liste : un dossier ou un fichier. */
    private class Row(
        val name: String, val isDir: Boolean, val rel: String, val size: Long, val modified: Long,
        val item: StorageAssistant.FileItem?, val file: File?, val count: Int = 0
    )

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val thumbs = Executors.newFixedThreadPool(2)
    private val thumbCache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private lateinit var tabs: LinearLayout
    private lateinit var toolbar: LinearLayout
    private lateinit var searchField: EditText
    private lateinit var sortRow: LinearLayout
    private lateinit var crumb: TextView
    private lateinit var scroll: ScrollView
    private lateinit var list: LinearLayout

    private var index: StorageAssistant.FileIndex? = null
    private var byPath: Map<String, StorageAssistant.FileItem> = emptyMap()
    private var entries: List<StorageHistory.Entry> = emptyList()
    private var touched: Map<String, String> = emptyMap()
    private var loading = false

    private var mode = Mode.HOME
    private var category = ""
    private var path = ""
    private var sort = "date"
    private var shown = PAGE
    private var highlight: String? = null
    private var pendingUndo: Pair<StorageHistory.Entry, List<StorageHistory.UndoStep>>? = null
    private var pendingRestore: Pair<StorageHistory.Entry, List<Int>>? = null
    private var pendingTrash: List<StorageAssistant.FileItem> = emptyList()
    private var undoLastAsked = false
    private var appTrash: List<DanielTrash.Item> = emptyList()
    private var androidTrash: List<Trashed> = emptyList()
    private var pendingTrashUris: List<Uri> = emptyList()
    private val dayFmt = SimpleDateFormat("d MMMM", Locale.FRANCE)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val root: File get() = Environment.getExternalStorageDirectory()
    private val dateFmt = SimpleDateFormat("d MMM yyyy", Locale.FRANCE)
    private val dateTimeFmt = SimpleDateFormat("d MMM yyyy 'à' HH:mm", Locale.FRANCE)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(NAVY))
        window.statusBarColor = NAVY
        window.navigationBarColor = NAVY

        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(NAVY) }
        page.addView(header(), lp().apply { setMargins(dp(14), dp(14), dp(14), 0) })
        tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        page.addView(tabs, lp().apply { setMargins(dp(14), dp(10), dp(14), 0) })
        toolbar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        searchField = EditText(this).apply {
            hint = "Rechercher un fichier"
            setHintTextColor(DIM); setTextColor(Color.WHITE); textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            background = round(CARD2, dp(14), STROKE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val q = s?.toString()?.trim().orEmpty()
                    if (q.isNotEmpty()) { mode = Mode.SEARCH; shown = PAGE; renderList() }
                    else if (mode == Mode.SEARCH) { mode = Mode.HOME; renderList() }
                }
            })
        }
        toolbar.addView(searchField, lp())
        sortRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        toolbar.addView(sortRow, lp().apply { topMargin = dp(8) })
        crumb = TextView(this).apply { setTextColor(LILAC); textSize = 13f; maxLines = 2; ellipsize = TextUtils.TruncateAt.START }
        toolbar.addView(crumb, lp().apply { topMargin = dp(6) })
        page.addView(toolbar, lp().apply { setMargins(dp(14), dp(10), dp(14), 0) })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(24)) }
        scroll = ScrollView(this).apply { addView(list) }
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        page.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        setContentView(page)
        // Android 16 n'appelle plus onBackPressed : le retour arrive ici. Android 13 à 15 ignore ce rappel et garde onBackPressed.
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
            if (!goBack()) finish()
        }
        handleIntent(intent)
        reload()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
        renderAll()
    }

    private fun handleIntent(i: Intent?) {
        i ?: return
        if (i.getBooleanExtra(EXTRA_HISTORY, false)) {
            mode = Mode.HISTORY
            highlight = i.getStringExtra(EXTRA_ENTRY)
            undoLastAsked = i.getBooleanExtra(EXTRA_UNDO_LAST, false)
            i.removeExtra(EXTRA_UNDO_LAST)
        } else if (i.getBooleanExtra(EXTRA_TRASH, false)) mode = Mode.TRASH
        else i.getStringExtra(EXTRA_PATH)?.let {
            mode = Mode.FOLDER
            path = norm(it)
        }
    }

    private var refreshOnResume = false

    override fun onResume() {
        super.onResume()
        if (refreshOnResume) { refreshOnResume = false; reload() }
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        thumbs.shutdownNow()
    }

    /** Remonte d'un cran dans l'explorateur ; false s'il est déjà à l'accueil (l'écran peut se fermer). */
    private fun goBack(): Boolean {
        when {
            mode == Mode.FOLDER && path.isNotEmpty() -> { path = path.substringBeforeLast('/', ""); shown = PAGE; renderAll() }
            mode == Mode.SEARCH -> searchField.setText("")
            mode != Mode.HOME -> { mode = Mode.HOME; shown = PAGE; renderAll() }
            else -> return false
        }
        return true
    }

    /** Jusqu'à Android 15 ; Android 16 passe par le rappel posé dans [onCreate]. */
    @Deprecated("Deprecated in Java")
    @android.annotation.SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (!goBack()) super.onBackPressed()
    }

    private fun norm(p: String) = p.trim().trim('/')

    // ================================================================ données

    private fun reload() {
        if (loading || worker.isShutdown) return
        loading = true
        renderAll()
        worker.execute {
            val idx = HealthAnalyzer.cached(15_000)?.files ?: try { StorageAssistant.scan(this) } catch (_: Exception) { null }
            val e = StorageHistory.load(this)
            val tDir = try { DanielTrash.dir(this) } catch (_: Exception) { null }
            val tItems = tDir?.let { d -> try { DanielTrash.purgeExpired(d); DanielTrash.list(d) } catch (_: Exception) { emptyList() } } ?: emptyList()
            val aItems = if (Build.VERSION.SDK_INT >= 30) try { androidTrashed() } catch (_: Exception) { emptyList() } else emptyList()
            main.post {
                if (isFinishing || isDestroyed) return@post
                loading = false
                index = idx
                byPath = idx?.items?.filter { it.path != null }?.associateBy { it.path!! } ?: emptyMap()
                entries = e
                appTrash = tItems
                androidTrash = aItems
                touched = StorageHistory.touchedIndex(e)
                renderAll()
                if (undoLastAsked) { undoLastAsked = false; askUndoLast() }
            }
        }
    }

    private fun fullAccess() = StorageAssistant.hasAllFiles(this)

    private fun entryFor(item: StorageAssistant.FileItem): String? = touched[StorageHistory.key(item.relPath, item.name)]

    private fun isDaniel(item: StorageAssistant.FileItem) = StorageAssistant.isSortedByDaniel(item.relPath) || entryFor(item) != null

    private val categories = listOf(
        Triple("images", "Images", R.drawable.ic_camera), Triple("videos", "Vidéos", R.drawable.ic_play),
        Triple("audio", "Audio", R.drawable.ic_music), Triple("documents", "Documents", R.drawable.ic_document),
        Triple("downloads", "Téléchargements", R.drawable.ic_download), Triple("apk", "Applis (APK)", R.drawable.ic_apps),
        Triple("daniel", "Rangés par Daniel", R.drawable.ic_folder)
    )

    private fun categoryItems(key: String): List<StorageAssistant.FileItem> {
        val idx = index ?: return emptyList()
        return when (key) {
            "images" -> idx.images; "videos" -> idx.videos; "audio" -> idx.audio; "documents" -> idx.documents
            "downloads" -> idx.downloads; "apk" -> idx.apks
            "daniel" -> idx.items.filter { isDaniel(it) }
            else -> emptyList()
        }
    }

    private fun rowOf(f: StorageAssistant.FileItem) = Row(f.name, false, f.relPath, f.size, f.modified, f, null)

    /** Contenu d'un dossier : vrai listing avec l'accès à tous les fichiers, sinon reconstruit depuis MediaStore. */
    private fun folderRows(rel: String): List<Row> {
        val p = norm(rel)
        if (fullAccess()) {
            val dir = if (p.isEmpty()) root else File(root, p)
            val files = try { dir.listFiles() } catch (_: Exception) { null }
            if (files != null) return files.filter { !it.name.startsWith(".") && !(p.isEmpty() && it.name == DanielTrash.FOLDER) }.map { f ->
                if (f.isDirectory) Row(f.name, true, if (p.isEmpty()) f.name else "$p/${f.name}", 0, f.lastModified(), null, f,
                    try { f.list()?.size ?: 0 } catch (_: Exception) { 0 })
                else byPath[f.absolutePath]?.let { rowOf(it) } ?: Row(f.name, false, if (p.isEmpty()) "" else "$p/", f.length(), f.lastModified(), null, f)
            }
        }
        val idx = index ?: return emptyList()
        val prefix = if (p.isEmpty()) "" else "$p/"
        val dirs = HashMap<String, Pair<Int, Long>>()
        val out = ArrayList<Row>()
        idx.items.forEach { f ->
            if (!f.relPath.startsWith(prefix, ignoreCase = true)) return@forEach
            val rest = f.relPath.substring(prefix.length).trimEnd('/')
            if (rest.isEmpty()) out.add(rowOf(f))
            else {
                val d = rest.substringBefore('/')
                val (n, s) = dirs[d] ?: (0 to 0L)
                dirs[d] = (n + 1) to (s + f.size)
            }
        }
        dirs.forEach { (d, ns) -> out.add(Row(d, true, prefix + d, ns.second, 0, null, null, ns.first)) }
        return out
    }

    private fun sorted(rows: List<Row>): List<Row> {
        val c: Comparator<Row> = when (sort) {
            "name" -> compareBy { it.name.lowercase(Locale.FRANCE) }
            "size" -> compareByDescending { it.size }
            else -> compareByDescending { it.modified }
        }
        return rows.sortedWith(compareByDescending<Row> { it.isDir }.then(c))
    }

    // ================================================================ rendu

    private fun renderAll() {
        renderTabs()
        renderList()
    }

    private fun renderTabs() {
        tabs.removeAllViews()
        fun tab(t: String, icon: Int, active: Boolean, onClick: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = if (active) PanelViews.accent(this@FileManagerActivity, 14) else round(0, dp(14), STROKE)
            setPadding(dp(10), dp(9), dp(10), dp(9))
            minimumHeight = dp(48)
            isSelected = active; isFocusable = true
            addView(ImageView(this@FileManagerActivity).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(Color.WHITE) },
                LinearLayout.LayoutParams(dp(18), dp(18)).apply { rightMargin = dp(6) })
            addView(TextView(this@FileManagerActivity).apply { text = t; setTextColor(Color.WHITE); textSize = 14f; setTypeface(typeface, Typeface.BOLD) })
            setOnClickListener { onClick() }
        }
        val history = mode == Mode.HISTORY
        val trashMode = mode == Mode.TRASH
        val files = !history && !trashMode
        tabs.addView(tab("Fichiers", R.drawable.ic_folder, files) { if (!files) { mode = Mode.HOME; renderAll() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        tabs.addView(tab("Historique", R.drawable.ic_history, history) { if (!history) { mode = Mode.HISTORY; highlight = null; renderAll() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f).apply { rightMargin = dp(6) })
        tabs.addView(tab("Corbeille", R.drawable.ic_delete, trashMode) { if (!trashMode) { mode = Mode.TRASH; renderAll() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f))
        toolbar.visibility = if (files) View.VISIBLE else View.GONE
    }

    private fun renderSortRow() {
        sortRow.removeAllViews()
        sortRow.addView(TextView(this).apply { text = "Trier :"; setTextColor(DIM); textSize = 13f; setPadding(0, 0, dp(6), 0) })
        listOf("date" to "Date", "name" to "Nom", "size" to "Taille").forEach { (k, t) ->
            sortRow.addView(TextView(this).apply {
                text = t; textSize = 13f; setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (sort == k) Color.WHITE else LILAC)
                background = if (sort == k) round(INDIGO, dp(12)) else round(0, dp(12), STROKE)
                setPadding(dp(12), dp(5), dp(12), dp(5))
                setOnClickListener { sort = k; renderList() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
    }

    private fun renderList() {
        list.removeAllViews()
        renderSortRow()
        sortRow.visibility = if (mode == Mode.HOME) View.GONE else View.VISIBLE
        crumb.visibility = View.VISIBLE
        if (loading && index == null) {
            crumb.text = ""
            list.addView(info("Je regarde ce que contient ton téléphone…", LILAC))
            return
        }
        when (mode) {
            Mode.HISTORY -> { crumb.visibility = View.GONE; renderHistory() }
            Mode.TRASH -> { crumb.visibility = View.GONE; renderTrash() }
            Mode.HOME -> renderHome()
            Mode.CATEGORY -> {
                val label = categories.firstOrNull { it.first == category }?.second ?: ""
                crumb.text = "Fichiers > $label"
                if (category == "daniel") list.addView(info(
                    "Daniel range tout dans des dossiers « ${StorageAssistant.DANIEL_FOLDER} » : Pictures (photos et captures), Movies (vidéos), " +
                        "Music (audio) et Documents. Les rangements des versions précédentes restaient près de leur dossier d'origine " +
                        "(par exemple DCIM/Screenshots/2026-12) : ils apparaissent aussi ici.", DIM))
                renderRows(sorted(categoryItems(category).map { rowOf(it) }))
            }
            Mode.FOLDER -> {
                crumb.text = "Stockage interne" + if (path.isEmpty()) "" else " > " + path.replace("/", " > ")
                if (!fullAccess()) list.addView(info("Je montre les photos, vidéos et audios de ce dossier. Pour voir aussi les autres fichiers, autorise l'accès à tous les fichiers depuis l'accueil de l'explorateur.", DIM))
                renderRows(sorted(folderRows(path)))
            }
            Mode.SEARCH -> {
                val q = TextUtil.norm(searchField.text.toString())
                crumb.text = "Recherche dans tout le stockage"
                val res = index?.items?.filter { TextUtil.norm(it.name).contains(q) }?.map { rowOf(it) } ?: emptyList()
                renderRows(sorted(res))
            }
        }
    }

    private fun renderHome() {
        crumb.text = ""
        crumb.visibility = View.GONE
        if (!StorageAssistant.hasMediaAccess(this)) {
            list.addView(permissionCard(
                "Autorise Daniel à voir tes fichiers",
                "Pour afficher tes photos, vidéos, audios et leur taille, Android me demande ton accord. La liste reste sur le téléphone.",
                "Autoriser"
            ) { Permissions.ask(this, StorageAssistant.mediaPermissions(), REQ_MEDIA) }, lp().apply { topMargin = dp(4) })
        } else if (Build.VERSION.SDK_INT >= 30 && !fullAccess()) {
            list.addView(permissionCard(
                "Voir tous les dossiers",
                "Sans accès à tous les fichiers, Android me cache les documents et APK des autres applis. Tu peux retirer cet accès quand tu veux.",
                "Autoriser"
            ) { askAllFiles() }, lp().apply { topMargin = dp(4) })
        }
        val idx = index
        list.addView(spaceCard(idx), lp().apply { topMargin = dp(4) })
        list.addView(sectionTitle("Catégories"), lp().apply { topMargin = dp(16) })
        categories.chunked(2).forEach { pair ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { i, (key, label, icon) ->
                val items = if (idx != null) categoryItems(key) else emptyList()
                line.addView(categoryTile(label, icon, if (idx == null) "—" else "${items.size} · ${DeviceInfo.size(items.sumOf { it.size })}", key == "daniel") {
                    category = key; mode = Mode.CATEGORY; shown = PAGE; renderAll()
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dp(8) })
            }
            if (pair.size == 1) line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(8) })
            list.addView(line, lp().apply { topMargin = dp(8) })
        }
        list.addView(sectionTitle("Dossiers du téléphone"), lp().apply { topMargin = dp(18) })
        val rows = folderRows("").sortedWith(compareByDescending<Row> { it.isDir }.thenBy { it.name.lowercase(Locale.FRANCE) })
        if (rows.isEmpty()) list.addView(info("Aucun dossier visible pour l'instant.", DIM))
        rows.forEach { list.addView(rowView(it)) }
    }

    private fun trashSize() = appTrash.sumOf { it.size } + androidTrash.sumOf { it.size }

    /** Par où commencer : la place qui reste, ce qui en prend le plus, et ce que garde encore la corbeille. */
    private fun spaceCard(idx: StorageAssistant.FileIndex?): View {
        val s = DeviceInfo.storage(this)
        val card = cardBase().apply { tag = "fichiers_espace" }
        card.addView(TextView(this).apply {
            text = if (s.total > 0) "Il reste ${DeviceInfo.size(s.free)} sur ${DeviceInfo.size(s.total)}" else "Android ne dit pas la place qui reste"
            setTextColor(Color.WHITE); textSize = 17f; setTypeface(typeface, Typeface.BOLD)
        })
        if (s.total > 0) card.addView(LinearLayout(this).apply {
            background = round(CARD2, dp(4))
            addView(View(this@FileManagerActivity).apply { background = round(if (s.usedPct >= 85) WARN else CYAN, dp(4)) },
                LinearLayout.LayoutParams(0, dp(8), s.usedPct.coerceIn(1, 100).toFloat()))
            addView(View(this@FileManagerActivity), LinearLayout.LayoutParams(0, dp(8), (100 - s.usedPct).coerceIn(0, 99).toFloat()))
        }, lp().apply { topMargin = dp(10) })
        val heaviest = if (idx == null) null else categories.filter { it.first != "daniel" }.map { it to categoryItems(it.first).sumOf { f -> f.size } }.maxByOrNull { it.second }?.takeIf { it.second > 0 }
        if (heaviest != null) card.addView(button("Le plus lourd : ${heaviest.first.second}, ${DeviceInfo.size(heaviest.second)}", false) {
            category = heaviest.first.first; mode = Mode.CATEGORY; sort = "size"; shown = PAGE; renderAll()
        }.apply { tag = "fichiers_plus_lourd" }, lp().apply { topMargin = dp(10) })
        val trash = trashSize()
        if (trash > 0) card.addView(button("La corbeille garde ${DeviceInfo.size(trash)}", false) { mode = Mode.TRASH; renderAll() }
            .apply { tag = "fichiers_corbeille" }, lp().apply { topMargin = dp(8) })
        return card
    }

    private fun renderRows(rows: List<Row>) {
        if (rows.isEmpty()) { list.addView(info("Rien ici.", DIM)); return }
        list.addView(TextView(this).apply {
            val files = rows.filter { !it.isDir }
            text = "${files.size} fichier${if (files.size > 1) "s" else ""}" + (if (rows.size > files.size) " · ${rows.size - files.size} dossier${if (rows.size - files.size > 1) "s" else ""}" else "") +
                " · " + DeviceInfo.size(files.sumOf { it.size })
            setTextColor(DIM); textSize = 13f; setPadding(dp(4), dp(2), 0, dp(4))
        })
        rows.take(shown).forEach { list.addView(rowView(it)) }
        if (rows.size > shown) list.addView(button("Afficher ${minOf(PAGE, rows.size - shown)} de plus", false) { shown += PAGE; renderList() }, lp().apply { topMargin = dp(8) })
    }

    private fun iconFor(r: Row): Int {
        if (r.isDir) return R.drawable.ic_folder
        val f = r.item
        val n = r.name.lowercase()
        return when {
            f?.isImage == true -> R.drawable.ic_camera
            f?.isVideo == true -> R.drawable.ic_play
            f?.isAudio == true -> R.drawable.ic_music
            n.endsWith(".pdf") -> R.drawable.ic_pdf
            n.endsWith(".apk") || n.endsWith(".xapk") -> R.drawable.ic_apps
            Regex("\\.(zip|rar|7z|tar|gz)$").containsMatchIn(n) -> R.drawable.ic_save
            Regex("\\.(jpe?g|png|webp|gif|heic)$").containsMatchIn(n) -> R.drawable.ic_camera
            Regex("\\.(mp4|mkv|mov|avi|3gp|webm)$").containsMatchIn(n) -> R.drawable.ic_play
            Regex("\\.(mp3|m4a|aac|ogg|opus|wav|flac|amr)$").containsMatchIn(n) -> R.drawable.ic_music
            else -> R.drawable.ic_document
        }
    }

    private fun rowView(r: Row): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(4), dp(8))
            background = round(CARD, dp(12))
        }
        val icon = ImageView(this).apply {
            setImageResource(iconFor(r))
            imageTintList = ColorStateList.valueOf(if (r.isDir) CYAN else LILAC)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = round(CARD2, dp(10))
            setPadding(dp(9), dp(9), dp(9), dp(9))
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(46), dp(46)).apply { rightMargin = dp(10) })
        r.item?.takeIf { it.isImage || it.isVideo }?.let { loadThumb(it, icon) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = r.name; setTextColor(Color.WHITE); textSize = 14.5f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
        })
        col.addView(TextView(this).apply {
            text = if (r.isDir) "${r.count} élément${if (r.count > 1) "s" else ""}" + (if (r.size > 0) " · ${DeviceInfo.size(r.size)}" else "")
            else DeviceInfo.size(r.size) + (if (r.modified > 0) " · " + dateFmt.format(Date(r.modified)) else "") +
                (if (mode == Mode.SEARCH || mode == Mode.CATEGORY) " · " + r.rel.trimEnd('/').ifEmpty { "/" } else "")
            setTextColor(DIM); textSize = 13f; maxLines = 1; ellipsize = TextUtils.TruncateAt.START
        })
        val entryId = r.item?.let { entryFor(it) }
        val sortedByDaniel = r.item?.let { isDaniel(it) } == true || (r.isDir && r.name.equals(StorageAssistant.DANIEL_FOLDER, true))
        if (sortedByDaniel) col.addView(TextView(this).apply {
            text = if (entryId != null) "Rangé par Daniel · voir dans l'historique" else "Rangé par Daniel"
            setTextColor(CYAN); textSize = 13f; setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(2), 0, 0)
            if (entryId != null) setOnClickListener { mode = Mode.HISTORY; highlight = entryId; renderAll() }
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!r.isDir) row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_more)
            imageTintList = ColorStateList.valueOf(LILAC)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            contentDescription = "Actions"
            setOnClickListener { fileMenu(r) }
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        row.setOnClickListener { if (r.isDir) { mode = Mode.FOLDER; path = norm(r.rel); shown = PAGE; renderAll(); scroll.scrollTo(0, 0) } else openFile(r) }
        row.setOnLongClickListener { if (!r.isDir) fileMenu(r); true }
        return LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(row, lp()); setPadding(0, dp(3), 0, dp(3)) }
    }

    @Suppress("DEPRECATION")
    private fun loadThumb(f: StorageAssistant.FileItem, view: ImageView) {
        val key = f.uri.toString()
        view.tag = key
        thumbCache.get(key)?.let { showThumb(view, it); return }
        if (thumbs.isShutdown) return
        thumbs.execute {
            val bmp = try {
                if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(f.uri, Size(160, 160), null)
                else if (f.isImage) MediaStore.Images.Thumbnails.getThumbnail(contentResolver, f.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
                else MediaStore.Video.Thumbnails.getThumbnail(contentResolver, f.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
            } catch (_: Exception) {
                null
            } ?: return@execute
            thumbCache.put(key, bmp)
            main.post { if (view.tag == key) showThumb(view, bmp) }
        }
    }

    private fun showThumb(view: ImageView, bmp: Bitmap) {
        view.imageTintList = null
        view.setPadding(0, 0, 0, 0)
        view.scaleType = ImageView.ScaleType.CENTER_CROP
        view.clipToOutline = true
        view.setImageBitmap(bmp)
    }

    // ================================================================ actions sur un fichier

    private fun mimeOf(r: Row): String = r.item?.mime?.takeIf { it.isNotBlank() }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(r.name.substringAfterLast('.', "").lowercase()) ?: "*/*"

    /** URI partageable : celui de MediaStore, ou obtenu en faisant indexer le fichier par Android. */
    private fun withUri(r: Row, then: (Uri) -> Unit) {
        r.item?.takeIf { it.uri.scheme == "content" }?.let { then(it.uri); return }
        val path = r.file?.absolutePath ?: r.item?.path ?: run { toast("Je ne trouve pas ce fichier."); return }
        try {
            MediaScannerConnection.scanFile(this, arrayOf(path), arrayOf(mimeOf(r))) { _, uri ->
                main.post { if (uri != null) then(uri) else toast("Android ne me laisse pas ouvrir ce fichier.") }
            }
        } catch (_: Exception) {
            toast("Android ne me laisse pas ouvrir ce fichier.")
        }
    }

    private fun openFile(r: Row) = withUri(r) { uri ->
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOf(r)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: Exception) {
            toast("Aucune appli ne sait ouvrir ce type de fichier.")
        }
    }

    private fun share(r: Row) = withUri(r) { uri ->
        try {
            startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType(mimeOf(r)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                "Partager « ${r.name} »"
            ))
        } catch (_: Exception) {
            toast("Le partage n'est pas disponible.")
        }
    }

    private fun fileMenu(r: Row) {
        val entryId = r.item?.let { entryFor(it) }
        val labels = arrayListOf("Ouvrir", "Partager", "Supprimer", "Ouvrir le dossier", "Détails")
        if (entryId != null) labels.add("Voir dans l'historique des rangements")
        dialog().setTitle(r.name).setItems(labels.toTypedArray()) { _, w ->
            when (labels[w]) {
                "Ouvrir" -> openFile(r)
                "Partager" -> share(r)
                "Supprimer" -> confirmDelete(r)
                "Ouvrir le dossier" -> { mode = Mode.FOLDER; path = norm(r.rel); shown = PAGE; searchField.setText(""); mode = Mode.FOLDER; renderAll() }
                "Détails" -> dialog().setTitle(r.name).setMessage(
                    "Dossier : Stockage interne > ${r.rel.trimEnd('/').replace("/", " > ").ifEmpty { "racine" }}\n" +
                        "Taille : ${DeviceInfo.size(r.size)}\n" +
                        (if (r.modified > 0) "Modifié le : ${dateTimeFmt.format(Date(r.modified))}\n" else "") +
                        "Type : ${mimeOf(r)}" + (if (entryId != null) "\n\nRangé ici par Daniel." else "")
                ).setPositiveButton("Fermer", null).show()
                else -> { mode = Mode.HISTORY; highlight = entryId; renderAll() }
            }
        }.show()
    }

    private fun itemOf(r: Row): StorageAssistant.FileItem? = r.item ?: r.file?.let { f ->
        val rel = r.rel
        StorageAssistant.FileItem(-1, Uri.fromFile(f), f.name, f.absolutePath, rel, f.length(), mimeOf(r), 0, f.lastModified())
    }

    /**
     * Supprimer = mettre à la corbeille, toujours. Android 11 et plus : corbeille d'Android pour les photos, vidéos et audios ;
     * sinon « Corbeille de Daniel ». La suppression définitive ne se fait que depuis l'onglet Corbeille.
     */
    private fun confirmDelete(r: Row) {
        val item = itemOf(r) ?: return
        val androidBin = Build.VERSION.SDK_INT >= 30 && item.isMedia && item.uri.scheme == "content"
        val until = dayFmt.format(Date(System.currentTimeMillis() + DanielTrash.KEEP_MS))
        dialog()
            .setTitle("Mettre « ${r.name} » à la corbeille ?")
            .setMessage(if (androidBin) "Le fichier va dans la corbeille d'Android. Tu pourras le remettre en place jusqu'au $until depuis l'onglet Corbeille."
            else "Le fichier va dans la « ${DanielTrash.FOLDER} ». Tu pourras le remettre en place jusqu'au $until depuis l'onglet Corbeille.")
            .setPositiveButton("Mettre à la corbeille") { _, _ ->
                if (androidBin) {
                    try {
                        pendingTrash = listOf(item)
                        val pi = MediaStore.createTrashRequest(contentResolver, listOf(item.uri), true)
                        @Suppress("DEPRECATION")
                        startIntentSenderForResult(pi.intentSender, REQ_TRASH, null, 0, 0, 0)
                    } catch (_: Exception) {
                        toast("Android a refusé la mise à la corbeille. Rien n'a été supprimé.")
                    }
                } else worker.execute {
                    val src = (r.file ?: item.path?.let { File(it) })
                    val dir = try { DanielTrash.dir(this) } catch (_: Exception) { null }
                    val moved = if (src != null && dir != null) DanielTrash.moveToTrash(dir, src) else null
                    if (moved != null) {
                        StorageHistory.add(this, StorageHistory.fromDeletes("Suppression depuis l'explorateur", "Supprimer « ${moved.name} »",
                            listOf(StorageAssistant.DeleteResult(item, StorageHistory.TRASHED, moved.id))))
                        try {
                            // Android oublie l'ancien emplacement ; le dossier de la corbeille est caché à la galerie (.nomedia).
                            MediaScannerConnection.scanFile(this, arrayOf(moved.originalPath), null, null)
                        } catch (_: Exception) {
                        }
                    }
                    main.post {
                        if (isFinishing || isDestroyed) return@post
                        toast(if (moved != null) "Mis à la corbeille, jusqu'au ${dayFmt.format(Date(moved.expiresAt))}."
                        else "Je n'ai pas pu mettre ce fichier à la corbeille. Rien n'a été supprimé.")
                        reload()
                    }
                }
            }
            .setNegativeButton("Annuler", null).show()
    }

    // ================================================================ corbeille

    @androidx.annotation.RequiresApi(30)
    private fun androidTrashed(): List<Trashed> {
        val filesUri = MediaStore.Files.getContentUri("external")
        val cols = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.MediaColumns.DATE_EXPIRES, MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            putStringArray(android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.MediaColumns.DATE_EXPIRES))
            putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, 500)
        }
        val out = ArrayList<Trashed>()
        contentResolver.query(filesUri, cols, args, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val base = when (c.getInt(3)) {
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    else -> continue
                }
                out += Trashed(android.content.ContentUris.withAppendedId(base, id), c.getString(1) ?: "?", c.getString(5) ?: "",
                    c.getLong(2), c.getLong(4) * 1000)
            }
        }
        return out
    }

    private fun renderTrash() {
        list.addView(info(
            "Un fichier supprimé arrive ici. Tu peux le remettre à sa place jusqu'à la date indiquée ; ensuite il est effacé pour de bon. " +
                "La suppression définitive ne se fait que d'ici, toujours après confirmation.", LILAC))
        if (appTrash.isEmpty() && androidTrash.isEmpty()) {
            list.addView(info(if (loading) "Chargement…" else "La corbeille est vide.", LILAC))
            return
        }
        // La corbeille protège, mais elle garde la place : le dire évite de chercher pourquoi rien ne s'est libéré
        val last = (appTrash.map { it.expiresAt } + androidTrash.map { it.expires }).maxOrNull() ?: 0L
        list.addView(info(
            "${DeviceInfo.size(trashSize())} encore occupés ici. La place se libère toute seule" + (if (last > 0) " au plus tard le ${dayFmt.format(Date(last))}" else "") +
                ", ou tout de suite si tu vides la corbeille.", Color.WHITE), lp().apply { topMargin = dp(6) })
        if (androidTrash.isNotEmpty()) {
            list.addView(sectionTitle("Corbeille d'Android (photos, vidéos, audios)"), lp().apply { topMargin = dp(12) })
            androidTrash.forEach { t ->
                list.addView(trashCard(t.name, t.size, t.rel.trimEnd('/').replace("/", " > ").ifEmpty { "Stockage interne" }, t.expires,
                    onRestore = { restoreAndroid(listOf(t.uri)) },
                    onDelete = { confirmForever(t.name) { deleteAndroidForever(listOf(t.uri)) } }), lp().apply { topMargin = dp(8) })
            }
        }
        if (appTrash.isNotEmpty()) {
            list.addView(sectionTitle(DanielTrash.FOLDER), lp().apply { topMargin = dp(16) })
            appTrash.forEach { t ->
                val folder = t.originalFolder.removePrefix(root.absolutePath).trim('/').replace("/", " > ").ifEmpty { "Stockage interne" }
                list.addView(trashCard(t.name, t.size, folder, t.expiresAt,
                    onRestore = { restoreApp(t) },
                    onDelete = { confirmForever(t.name) { deleteAppForever(listOf(t)) } }), lp().apply { topMargin = dp(8) })
            }
        }
        val total = appTrash.size + androidTrash.size
        list.addView(button("Vider la corbeille ($total)", false) {
            dialog().setTitle("Vider la corbeille ?")
                .setMessage("$total fichier${pl(total)} ${if (total > 1) "seront effacés" else "sera effacé"} définitivement, sans retour possible.")
                .setPositiveButton("Supprimer définitivement") { _, _ ->
                    if (appTrash.isNotEmpty()) deleteAppForever(appTrash)
                    if (androidTrash.isNotEmpty()) deleteAndroidForever(androidTrash.map { it.uri })
                }
                .setNegativeButton("Annuler", null).show()
        }, lp().apply { topMargin = dp(18) })
    }

    private fun trashCard(name: String, size: Long, from: String, expires: Long, onRestore: () -> Unit, onDelete: () -> Unit): View {
        val card = cardBase()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(iconBadge(R.drawable.ic_delete, WARN), LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(10) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = name; setTextColor(Color.WHITE); textSize = 14.5f; maxLines = 2; ellipsize = TextUtils.TruncateAt.MIDDLE })
        col.addView(TextView(this).apply {
            text = "${DeviceInfo.size(size)} · venait de $from" + if (expires > 0) "\nRécupérable jusqu'au ${dayFmt.format(Date(expires))}" else ""
            setTextColor(DIM); textSize = 13f
        })
        head.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(head)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Remettre en place", true, onRestore), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        row.addView(button("Supprimer définitivement", false, onDelete), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(row, lp().apply { topMargin = dp(10) })
        return card
    }

    private fun confirmForever(name: String, then: () -> Unit) {
        dialog().setTitle("Supprimer définitivement « $name » ?")
            .setMessage("Le fichier sera effacé du téléphone, sans retour possible.")
            .setPositiveButton("Supprimer définitivement") { _, _ -> then() }
            .setNegativeButton("Annuler", null).show()
    }

    private fun restoreApp(t: DanielTrash.Item) = worker.execute {
        val dir = DanielTrash.dir(this)
        val back = dir?.let { DanielTrash.restore(it, t.id) }
        if (back != null) try { MediaScannerConnection.scanFile(this, arrayOf(back.absolutePath), null, null) } catch (_: Exception) {}
        main.post {
            if (isFinishing || isDestroyed) return@post
            toast(if (back != null) "Remis en place : ${back.name}." else "Je n'ai pas pu remettre ce fichier en place. Il reste dans la corbeille.")
            reload()
        }
    }

    private fun deleteAppForever(items: List<DanielTrash.Item>) = worker.execute {
        val dir = DanielTrash.dir(this)
        val n = if (dir == null) 0 else items.count { DanielTrash.deleteForever(dir, it.id) }
        main.post {
            if (isFinishing || isDestroyed) return@post
            toast(if (n == items.size) "Supprimé définitivement." else "$n fichier${pl(n)} sur ${items.size} supprimé${pl(n)}.")
            reload()
        }
    }

    private fun restoreAndroid(uris: List<Uri>) {
        if (Build.VERSION.SDK_INT < 30) return
        try {
            val pi = MediaStore.createTrashRequest(contentResolver, uris, false)
            @Suppress("DEPRECATION")
            startIntentSenderForResult(pi.intentSender, REQ_TRASH_RESTORE, null, 0, 0, 0)
        } catch (_: Exception) {
            toast("Android ne trouve plus ce fichier dans sa corbeille.")
        }
    }

    private fun deleteAndroidForever(uris: List<Uri>) {
        if (Build.VERSION.SDK_INT < 30) return
        try {
            pendingTrashUris = uris
            val pi = MediaStore.createDeleteRequest(contentResolver, uris)
            @Suppress("DEPRECATION")
            startIntentSenderForResult(pi.intentSender, REQ_DELETE_FOREVER, null, 0, 0, 0)
        } catch (_: Exception) {
            pendingTrashUris = emptyList()
            toast("Android a refusé la suppression.")
        }
    }

    // ================================================================ historique des rangements

    private fun renderHistory() {
        list.addView(info(
            "Chaque rangement et chaque suppression faits par Daniel sont notés ici, sur le téléphone. Un rangement peut être annulé : " +
                "les fichiers retournent dans leur dossier d'origine. Les fichiers mis à la corbeille se restaurent pendant 30 jours ; " +
                "une suppression définitive ne peut pas être annulée.", DIM))
        legacyCard()?.let { list.addView(it, lp().apply { topMargin = dp(8) }) }
        if (entries.isEmpty()) {
            list.addView(info(if (loading) "Chargement…" else "Aucun rangement noté pour l'instant.", LILAC))
            return
        }
        var target: View? = null
        entries.forEach { e ->
            val v = entryCard(e)
            if (e.id == highlight) target = v
            list.addView(v, lp().apply { topMargin = dp(10) })
        }
        list.addView(button("Effacer l'historique", false) {
            dialog().setTitle("Effacer l'historique ?")
                .setMessage("Le journal sera vidé : tes fichiers ne bougent pas, mais tu ne pourras plus annuler ces rangements depuis Daniel.")
                .setPositiveButton("Effacer") { _, _ -> worker.execute { StorageHistory.clear(this); main.post { reload() } } }
                .setNegativeButton("Annuler", null).show()
        }, lp().apply { topMargin = dp(18) })
        target?.let { t -> scroll.post { scroll.smoothScrollTo(0, (t.top - dp(8)).coerceAtLeast(0)) } }
    }

    /** Dossiers rangés par une ancienne version de Daniel (avant le journal), pour les retrouver. */
    private fun legacyCard(): View? {
        val idx = index ?: return null
        val known = entries.flatMap { it.destinations }.map { it.lowercase() }.toSet()
        val folders = idx.items.asSequence().filter { StorageAssistant.isSortedByDaniel(it.relPath) }
            .groupBy { it.relPath.trimEnd('/') }.filterKeys { it.lowercase() !in known }
            .toList().sortedBy { it.first }
        if (folders.isEmpty()) return null
        val card = cardBase()
        card.addView(TextView(this).apply {
            text = "Rangements faits avant le journal"; setTextColor(Color.WHITE); textSize = 15.5f; setTypeface(typeface, Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = "Les versions précédentes de Daniel rangeaient sans noter. Tes fichiers sont ici (touche un dossier pour l'ouvrir) :"
            setTextColor(LILAC); textSize = 13f; setPadding(0, dp(4), 0, dp(4))
        })
        folders.take(12).forEach { (folder, items) ->
            card.addView(TextView(this).apply {
                text = "Stockage interne > " + folder.replace("/", " > ") + "  (${items.size} · ${DeviceInfo.size(items.sumOf { it.size })})"
                setTextColor(CYAN); textSize = 13f; setPadding(0, dp(6), 0, dp(6))
                setOnClickListener { mode = Mode.FOLDER; path = folder; shown = PAGE; renderAll() }
            })
        }
        if (folders.size > 12) card.addView(TextView(this).apply { text = "… et ${folders.size - 12} autres dossiers."; setTextColor(DIM); textSize = 13f })
        return card
    }

    private fun entryCard(e: StorageHistory.Entry): View {
        val card = cardBase()
        if (e.id == highlight) (card.background as? GradientDrawable)?.setStroke(dp(2), CYAN)
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(iconBadge(if (e.op == "move") R.drawable.ic_folder else R.drawable.ic_delete, if (e.op == "move") CYAN else WARN),
            LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = e.title.ifBlank { if (e.op == "move") "Rangement" else "Suppression" }; setTextColor(Color.WHITE); textSize = 15f; setTypeface(typeface, Typeface.BOLD) })
        col.addView(TextView(this).apply { text = dateTimeFmt.format(Date(e.time)); setTextColor(DIM); textSize = 13f })
        head.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(head)
        if (e.request.isNotBlank() && e.request != e.title) card.addView(TextView(this).apply {
            text = "Demande : « ${e.request} »"; setTextColor(LILAC); textSize = 13f; setPadding(0, dp(6), 0, 0)
        })
        val parts = ArrayList<String>()
        val undone = e.files.count { it.result == StorageHistory.UNDONE }
        val restored = e.files.count { it.result == StorageHistory.RESTORED }
        if (e.op == "move") parts.add("${e.moved} fichier${pl(e.moved)} rangé${pl(e.moved)}")
        if (e.trashed > 0) parts.add("${e.trashed} à la corbeille")
        if (e.deleted > 0) parts.add("${e.deleted} supprimé${pl(e.deleted)} définitivement")
        if (e.failed > 0) parts.add("${e.failed} échec${pl(e.failed)}")
        if (undone > 0) parts.add("$undone remis en place")
        if (restored > 0) parts.add("$restored restauré${pl(restored)}")
        card.addView(TextView(this).apply { text = parts.joinToString(" · "); setTextColor(Color.WHITE); textSize = 13f; setPadding(0, dp(6), 0, 0) })
        e.destinations.take(4).forEach { d ->
            card.addView(TextView(this).apply {
                text = "Vers : Stockage interne > " + d.replace("/", " > ")
                setTextColor(CYAN); textSize = 13f; setPadding(0, dp(4), 0, dp(2))
                setOnClickListener { mode = Mode.FOLDER; path = d; shown = PAGE; renderAll() }
            })
        }
        if (e.destinations.size > 4) card.addView(TextView(this).apply { text = "… et ${e.destinations.size - 4} autres dossiers"; setTextColor(DIM); textSize = 13f })
        if (e.undoneAt > 0) card.addView(TextView(this).apply { text = "Annulé le " + dateTimeFmt.format(Date(e.undoneAt)); setTextColor(GOOD); textSize = 13f; setPadding(0, dp(4), 0, 0) })
        if (e.restoredAt > 0) card.addView(TextView(this).apply { text = "Restauré le " + dateTimeFmt.format(Date(e.restoredAt)); setTextColor(GOOD); textSize = 13f; setPadding(0, dp(4), 0, 0) })
        if (e.op == "delete" && e.deleted > 0) card.addView(TextView(this).apply {
            text = "Les fichiers supprimés définitivement ne peuvent pas revenir."; setTextColor(DIM); textSize = 13f; setPadding(0, dp(4), 0, 0)
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(button("Détails", false) { details(e) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        val undo = StorageHistory.undoPlan(e)
        val restore = StorageHistory.restorePlan(e)
        if (undo.isNotEmpty()) actions.addView(button("Annuler", true) { confirmUndo(e) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        else if (restore.isNotEmpty()) actions.addView(button("Restaurer", true) { confirmRestore(e) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(actions, lp().apply { topMargin = dp(10) })
        return card
    }

    private fun resultText(f: StorageHistory.FileRecord) = when (f.result) {
        StorageHistory.OK -> "rangé"
        StorageHistory.FAILED -> "échec, n'a pas bougé"
        StorageHistory.TRASHED -> "à la corbeille"
        StorageHistory.DELETED -> "supprimé définitivement"
        StorageHistory.RESTORED -> "restauré"
        StorageHistory.UNDONE -> "remis à sa place d'origine"
        StorageHistory.UNDO_FAILED -> "n'a pas pu être remis en place"
        else -> f.result
    }

    private fun details(e: StorageHistory.Entry) {
        val text = e.files.take(400).joinToString("\n\n") { f ->
            "• " + f.name + " (" + DeviceInfo.size(f.size) + ")\n   " +
                (if (f.toRel != null) f.fromRel.trimEnd('/').ifEmpty { "/" } + "  →  " + f.toRel.trimEnd('/') + (f.newName?.let { " (renommé « $it »)" } ?: "")
                else "depuis " + f.fromRel.trimEnd('/').ifEmpty { "/" }) +
                "\n   " + resultText(f)
        } + if (e.files.size > 400) "\n\n… et ${e.files.size - 400} autres fichiers." else ""
        dialog().setTitle(e.title.ifBlank { "Détails" }).setMessage(dateTimeFmt.format(Date(e.time)) + "\n\n" + text).setPositiveButton("Fermer", null).show()
    }

    private fun confirmUndo(e: StorageHistory.Entry) {
        val plan = StorageHistory.undoPlan(e)
        if (plan.isEmpty()) { toast("Ce rangement ne peut plus être annulé."); return }
        val lines = plan.take(60).joinToString("\n") { "• ${it.name}\n   ${it.from.trimEnd('/')}  →  ${it.to.trimEnd('/')}" } +
            if (plan.size > 60) "\n… et ${plan.size - 60} autres." else ""
        dialog().setTitle("Annuler ce rangement ?")
            .setMessage("${plan.size} fichier${pl(plan.size)} vont retourner dans leur dossier d'origine. Rien n'est supprimé.\n\n$lines")
            .setPositiveButton("Remettre en place") { _, _ -> startUndo(e, plan) }
            .setNegativeButton("Non", null).show()
    }

    private fun startUndo(e: StorageHistory.Entry, plan: List<StorageHistory.UndoStep>) {
        pendingUndo = e to plan
        val media = plan.filter { it.media }.mapNotNull { it.uri?.let(Uri::parse)?.takeIf { u -> u.scheme == "content" } }
        if (StorageAssistant.needsWriteRequest(this) && media.isNotEmpty() && Build.VERSION.SDK_INT >= 30) {
            try {
                val pi = MediaStore.createWriteRequest(contentResolver, media)
                @Suppress("DEPRECATION")
                startIntentSenderForResult(pi.intentSender, REQ_WRITE_UNDO, null, 0, 0, 0)
                return
            } catch (_: Exception) {
            }
        }
        runUndo()
    }

    private fun runUndo() {
        val (e, plan) = pendingUndo ?: return
        pendingUndo = null
        toast("Je remets les fichiers en place…")
        worker.execute {
            val results = HashMap<Int, Boolean>()
            plan.forEach { st ->
                val uri = st.uri?.let(Uri::parse)?.takeIf { it.scheme == "content" }
                val p = File(File(root, st.from), st.name).absolutePath
                results[st.index] = StorageAssistant.relocate(this, uri, p, st.name, st.to).first
            }
            val updated = StorageHistory.applyUndo(e, results)
            StorageHistory.update(this, updated)
            val ok = results.values.count { it }
            val ko = results.size - ok
            main.post {
                if (isDestroyed) return@post
                dialog().setTitle("Rangement annulé")
                    .setMessage("$ok fichier${pl(ok)} remis dans leur dossier d'origine." + if (ko > 0) " $ko n'ont pas pu bouger (Android les protège ou ils ont été déplacés depuis)." else "")
                    .setPositiveButton("OK", null).show()
                highlight = e.id
                reload()
            }
        }
    }

    /** Les fichiers d'une suppression reviennent de deux corbeilles : celle de Daniel d'abord, puis celle d'Android, qui demande son propre accord. */
    private fun confirmRestore(e: StorageHistory.Entry) {
        val idx = StorageHistory.restorePlan(e)
        if (idx.isEmpty()) { toast("Ces fichiers ne sont plus dans la corbeille."); return }
        dialog().setTitle("Restaurer ces fichiers ?")
            .setMessage("${idx.size} fichier${pl(idx.size)} ${if (idx.size > 1) "vont sortir de la corbeille et retrouver leur" else "va sortir de la corbeille et retrouver sa"} place.")
            .setPositiveButton("Restaurer") { _, _ -> restore(e, idx) }
            .setNegativeButton("Non", null).show()
    }

    private fun restore(e: StorageHistory.Entry, idx: List<Int>) {
        val (mine, android) = idx.partition { StorageHistory.binId(e.files[it]) != null }
        if (mine.isEmpty()) { restoreFromAndroid(e, android); return }
        worker.execute {
            val dir = try { DanielTrash.dir(this) } catch (_: Exception) { null }
            val back = mine.filter { i ->
                val f = dir?.let { DanielTrash.restore(it, StorageHistory.binId(e.files[i])!!) }
                if (f != null) try { MediaScannerConnection.scanFile(this, arrayOf(f.absolutePath), null, null) } catch (_: Exception) {}
                f != null
            }
            val updated = StorageHistory.applyRestore(e, back, back.isNotEmpty())
            StorageHistory.update(this, updated)
            main.post {
                if (isFinishing || isDestroyed) return@post
                val lost = mine.size - back.size
                toast((if (back.isEmpty()) "" else "${back.size} fichier${pl(back.size)} remis en place. ") +
                    if (lost > 0) "$lost fichier${pl(lost)} n'${if (lost > 1) "étaient" else "était"} plus dans la corbeille." else "")
                highlight = e.id
                reload()
                if (android.isNotEmpty()) restoreFromAndroid(updated, android)
            }
        }
    }

    private fun restoreFromAndroid(e: StorageHistory.Entry, idx: List<Int>) {
        if (Build.VERSION.SDK_INT < 30) { toast("Ces fichiers ne sont plus dans la corbeille."); return }
        try {
            pendingRestore = e to idx
            val pi = MediaStore.createTrashRequest(contentResolver, idx.mapNotNull { e.files[it].uri?.let(Uri::parse) }, false)
            @Suppress("DEPRECATION")
            startIntentSenderForResult(pi.intentSender, REQ_RESTORE, null, 0, 0, 0)
        } catch (_: Exception) {
            toast("Android ne trouve plus ces fichiers dans la corbeille (vidée ou plus de 30 jours).")
        }
    }

    /** « Annule le dernier rangement » : montre l'entrée et demande confirmation. */
    private fun askUndoLast() {
        val last = entries.firstOrNull()
        if (last == null) {
            dialog().setTitle("Aucun rangement noté")
                .setMessage("Le journal est vide. Les rangements faits avant cette version ne sont pas notés : retrouve-les dans « Rangements faits avant le journal » ou dans « Rangés par Daniel ».")
                .setPositiveButton("OK", null).show()
            return
        }
        highlight = last.id
        renderList()
        when {
            StorageHistory.undoPlan(last).isNotEmpty() -> confirmUndo(last)
            StorageHistory.restorePlan(last).isNotEmpty() -> confirmRestore(last)
            else -> dialog().setTitle("Impossible d'annuler")
                .setMessage(if (last.undoneAt > 0) "Le dernier rangement a déjà été annulé." else "La dernière opération était une suppression définitive : elle ne peut pas être annulée.")
                .setPositiveButton("OK", null).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_WRITE_UNDO -> if (resultCode == RESULT_OK) runUndo() else { pendingUndo = null; toast("Annulation abandonnée. Rien n'a bougé.") }
            REQ_TRASH -> {
                val items = pendingTrash
                pendingTrash = emptyList()
                if (resultCode == RESULT_OK && items.isNotEmpty()) worker.execute {
                    StorageHistory.add(this, StorageHistory.fromDeletes("Suppression depuis l'explorateur",
                        if (items.size == 1) "Supprimer « ${items[0].name} »" else "Supprimer ${items.size} fichiers", items.map { StorageAssistant.DeleteResult(it, StorageHistory.TRASHED) }))
                    val until = dayFmt.format(Date(System.currentTimeMillis() + DanielTrash.KEEP_MS))
                    main.post { if (!isFinishing && !isDestroyed) { toast("Mis à la corbeille, récupérable jusqu'au $until (onglet Corbeille)."); reload() } }
                }
            }
            REQ_TRASH_RESTORE -> if (resultCode == RESULT_OK) { toast("Remis en place."); reload() }
            REQ_DELETE_FOREVER -> {
                val n = pendingTrashUris.size
                pendingTrashUris = emptyList()
                if (resultCode == RESULT_OK) { toast(if (n > 1) "$n fichiers supprimés définitivement." else "Supprimé définitivement."); reload() }
                else toast("Suppression annulée. Les fichiers restent dans la corbeille.")
            }
            REQ_RESTORE -> {
                val p = pendingRestore
                pendingRestore = null
                if (p != null && resultCode == RESULT_OK) worker.execute {
                    StorageHistory.update(this, StorageHistory.applyRestore(p.first, p.second, true))
                    main.post { toast("Fichiers restaurés."); highlight = p.first.id; reload() }
                }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MEDIA) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) reload()
            else if (Permissions.openIfNotAsked(this, permissions, grantResults)) refreshOnResume = true
            else toast("Sans cet accès, je ne peux pas afficher tes fichiers.")
        }
    }

    private fun askAllFiles() {
        if (Build.VERSION.SDK_INT < 30) return
        dialog().setTitle("Accès à tous les fichiers")
            .setMessage("Android va ouvrir un réglage : active « Autoriser l'accès pour gérer tous les fichiers » pour Daniel. " +
                "Je pourrai alors afficher tous les dossiers, documents et APK. Rien ne quitte le téléphone.")
            .setPositiveButton("Ouvrir le réglage") { _, _ ->
                refreshOnResume = true
                if (!Permissions.openFirst(this, Permissions.allFilesIntents(this))) toast("Réglage introuvable.")
            }
            .setNegativeButton("Plus tard", null).show()
    }

    // ================================================================ petits outils d'interface

    private fun pl(n: Int) = if (n > 1) "s" else ""

    private fun dialog() = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun lp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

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

    private fun header(): View = PanelViews.topBar(
        this, TITLE, "Voir ce qui prend de la place, ranger, récupérer", "Actualiser", onBack = { if (!goBack()) finish() }
    ) { reload() }

    private fun sectionTitle(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.WHITE); textSize = 17f; setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(4), 0, 0, 0)
    }

    private fun info(t: String, color: Int) = TextView(this).apply {
        text = t; setTextColor(color); textSize = 13f; setPadding(dp(4), dp(8), dp(4), dp(8))
    }

    private fun iconBadge(icon: Int, color: Int) = ImageView(this).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(color)
        background = round((color and 0x00FFFFFF) or 0x24000000, dp(12))
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }

    private fun button(t: String, primary: Boolean, onClick: () -> Unit) = PanelViews.button(this, t, primary, onClick)

    private fun categoryTile(label: String, icon: Int, sub: String, accent: Boolean, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(CARD2, CARD)).apply {
            cornerRadius = dp(16).toFloat(); setStroke(dp(1), if (accent) CYAN else STROKE)
        }
        setPadding(dp(12), dp(12), dp(10), dp(12))
        addView(iconBadge(icon, if (accent) CYAN else LILAC), LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(10) })
        val col = LinearLayout(this@FileManagerActivity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this@FileManagerActivity).apply { text = label; setTextColor(Color.WHITE); textSize = 14f; setTypeface(typeface, Typeface.BOLD); maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        col.addView(TextView(this@FileManagerActivity).apply { text = sub; setTextColor(DIM); textSize = 13f; maxLines = 1 })
        addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        setOnClickListener { onClick() }
    }

    private fun permissionCard(title: String, text: String, action: String, onClick: () -> Unit) = cardBase().apply {
        addView(TextView(this@FileManagerActivity).apply { this.text = title; setTextColor(Color.WHITE); textSize = 15f; setTypeface(typeface, Typeface.BOLD) })
        addView(TextView(this@FileManagerActivity).apply { this.text = text; setTextColor(LILAC); textSize = 13f; setPadding(0, dp(4), 0, dp(8)) })
        addView(button(action, true, onClick), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
}
