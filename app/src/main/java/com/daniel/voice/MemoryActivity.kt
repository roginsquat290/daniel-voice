package com.daniel.voice

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Mémoire sélective : les tâches apprises, les trajets montrés et les raccourcis personnels de Daniel.
 * Recherche, « Garder » (jamais oublié automatiquement), suppression une à une ou en lot,
 * oubli automatique des éléments inutilisés, et guidage du rangement par l'IA (avec confirmation).
 */
class MemoryActivity : DanielScreen() {

    /** Élément de mémoire : tâche apprise ("task"), trajet montré ("route") ou raccourci personnel ("alias"). */
    private data class Item(
        val id: String, val kind: String, val key: String, val title: String, val detail: String,
        val pinned: Boolean, val lastUsed: Long, val uses: Int
    ) {
        val search: String get() = TextUtil.norm("$title $detail")
    }

    private lateinit var shortcuts: Shortcuts
    private lateinit var routes: RouteBook
    private lateinit var list: LinearLayout
    private lateinit var countText: TextView
    private lateinit var bulkBar: LinearLayout
    private lateinit var bulkBtn: Button
    private lateinit var proposalBox: LinearLayout
    private lateinit var pendingWrap: LinearLayout
    private lateinit var pendingCard: LinearLayout
    private var query = ""
    private val selected = LinkedHashSet<String>()
    private var items = listOf<Item>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shortcuts = Shortcuts(this)
        routes = RouteBook(this)
        setupScreen()
        topBar("Mémoire", "Ce que Daniel a appris, et ce qu'il garde")
        buildPending()
        buildOptions()
        buildGuidance()
        buildList()
        refreshers.add { reload() }
    }

    // ---------------------------------------------------------------- données

    private fun loadItems(): List<Item> {
        val out = mutableListOf<Item>()
        shortcuts.learned().forEachIndexed { i, l ->
            val n = l.actions.length()
            out.add(
                Item(
                    "t$i", "task", l.phrase, l.phrase,
                    shortcuts.summary(l).ifBlank { "$n geste${if (n > 1) "s" else ""}" },
                    l.pinned, l.lastUsed, l.uses
                )
            )
        }
        routes.all().forEachIndexed { i, r -> out.add(Item("g$i", "route", r.goal, r.goal, r.summary, r.pinned, r.lastUsed, r.uses)) }
        shortcuts.aliasList().sortedBy { it.trigger }.forEachIndexed { i, a ->
            out.add(Item("r$i", "alias", a.trigger, "« ${a.trigger} »", a.command, a.pinned, a.lastUsed, 0))
        }
        // Les éléments gardés d'abord, puis les plus récemment utilisés
        return out.sortedWith(compareByDescending<Item> { it.pinned }.thenByDescending { it.lastUsed })
    }

    private fun reload() {
        renderPending()
        items = loadItems()
        selected.retainAll(items.map { it.id }.toSet())
        render()
    }

    private fun forget(ids: Collection<String>) {
        val byId = items.associateBy { it.id }
        for (id in ids) {
            val it = byId[id] ?: continue
            when (it.kind) { "task" -> shortcuts.forgetLearned(it.key); "route" -> routes.forget(it.key); else -> shortcuts.removeAlias(it.key) }
        }
        selected.removeAll(ids.toSet())
    }

    private fun setPinned(it: Item, pinned: Boolean) {
        when (it.kind) { "task" -> shortcuts.setLearnedPinned(it.key, pinned); "route" -> routes.setPinned(it.key, pinned); else -> shortcuts.setAliasPinned(it.key, pinned) }
    }

    private fun ago(t: Long): String {
        if (t <= 0) return "pas encore utilisé"
        val days = ((System.currentTimeMillis() - t) / 86_400_000L).toInt()
        return when {
            days <= 0 -> "utilisé aujourd'hui"
            days == 1 -> "utilisé hier"
            else -> "utilisé il y a $days jours"
        }
    }

    // ---------------------------------------------------------------- tâches à valider

    /**
     * Section « À valider » : une tâche réussie n'est rejouée qu'une fois validée ici (ou par un « oui » à Daniel).
     * Sans réponse, elle est oubliée au bout de [Shortcuts.PENDING_DAYS] jours.
     */
    private fun buildPending() {
        val parent = container
        pendingWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(pendingWrap, lpFull())
        container = pendingWrap
        try {
            pendingCard = section("À valider", R.drawable.ic_check) {}
        } finally {
            container = parent
        }
        renderPending()
    }

    private fun renderPending() {
        if (!::pendingCard.isInitialized) return
        val pending = shortcuts.pendingLearned()
        pendingWrap.visibility = if (pending.isEmpty()) View.GONE else View.VISIBLE
        pendingCard.removeAllViews()
        if (pending.isEmpty()) return
        val parent = container
        container = pendingCard
        try {
            para(
                "Daniel a réussi ces tâches. Valide celles qu'il doit retenir pour les refaire sans IA. Même validées, il te demande ton accord " +
                    "avant d'envoyer, de payer ou de supprimer. Tant qu'elles ne sont pas validées, il ne les rejoue jamais. Sans réponse, elles sont oubliées au bout de ${Shortcuts.PENDING_DAYS} jours.", 13f
            )
            pending.forEach { l -> pendingCard.addView(pendingView(l), lpFull(dp(10))) }
            if (pending.size > 1) button("Tout refuser") {
                AlertDialog.Builder(this)
                    .setTitle("Refuser ${pending.size} tâches ?")
                    .setMessage("Daniel ne les retiendra pas. Les tâches déjà validées ne sont pas touchées.")
                    .setPositiveButton("Tout refuser") { _, _ ->
                        val n = shortcuts.rejectPending()
                        toast("$n tâche${if (n > 1) "s" else ""} refusée${if (n > 1) "s" else ""}")
                        reload()
                    }
                    .setNegativeButton("Annuler", null)
                    .show()
            }.icon(R.drawable.ic_close, RED)
        } finally {
            container = parent
        }
    }

    private fun pendingView(l: Shortcuts.Learned): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = round(FIELD, dp(14), STROKE)
        }
        box.addView(TextView(this).apply {
            text = l.phrase; textSize = 15f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        val steps = (0 until l.actions.length()).mapNotNull { l.actions.optJSONObject(it) }.map { AiAgent.describeStep(it) }
        box.addView(TextView(this).apply {
            text = steps.take(8).mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n") + (if (steps.size > 8) "\n…" else "")
            textSize = 13f; setTextColor(LILAC); setPadding(0, dp(4), 0, dp(4))
        })
        val left = if (l.created > 0) Shortcuts.PENDING_DAYS - ((System.currentTimeMillis() - l.created) / 86_400_000L).toInt() else Shortcuts.PENDING_DAYS
        box.addView(TextView(this).apply {
            text = if (left <= 1) "Oubliée demain sans réponse" else "Oubliée dans $left jours sans réponse"
            textSize = 13f; setTextColor(DIM)
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val ok = newButton("Valider", primary = true).apply {
            icon(R.drawable.ic_check)
            setOnClickListener {
                shortcuts.validateLearned(l.phrase)
                toast("Validée : Daniel la refera tout seul")
                reload()
            }
        }
        val no = newButton("Refuser").apply {
            icon(R.drawable.ic_close, RED)
            setOnClickListener {
                shortcuts.rejectPending(l.phrase)
                toast("Refusée : Daniel ne la retiendra pas")
                reload()
            }
        }
        row.addView(ok, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        row.addView(no, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        box.addView(row, lpFull(dp(6)))
        return box
    }

    // ---------------------------------------------------------------- réglages de la mémoire

    private fun buildOptions() = section("Réglages de la mémoire", R.drawable.ic_settings) {
        if (Edition.AUTONOMOUS_AI) switch("Apprendre tout seul les nouvelles tâches réussies", prefs.learnTasks) {
            prefs.learnTasks = it
        }
        if (Edition.AUTONOMOUS_AI) para(
            "Quand l'IA réussit une tâche, Daniel te demande s'il doit la retenir pour la refaire en quelques secondes. " +
                "Si tu coupes ce réglage, il n'apprend plus rien de nouveau et garde ce qu'il sait déjà.", 13f
        )
        switch("Retenir les gestes que Daniel t'a montrés", prefs.keepRoutes) { prefs.keepRoutes = it }
        para("Redemande « montre-moi comment » : Daniel te les remontre aussitôt, même sans internet. Rien ne quitte ton téléphone.", 13f)
        title("Oublier automatiquement ce qui ne sert plus")
        val choices = listOf(0 to "Jamais", 30 to "Après 30 jours sans utilisation", 90 to "Après 90 jours sans utilisation", 180 to "Après 180 jours sans utilisation")
        radios(choices.map { it.first.toString() to it.second }, prefs.memoryForgetDays.toString()) {
            prefs.memoryForgetDays = it.toIntOrNull() ?: 0
            val n = shortcuts.pruneStale() + routes.pruneStale()
            if (n > 0) toast("$n élément${if (n > 1) "s" else ""} oublié${if (n > 1) "s" else ""}")
            reload()
        }
        para("Les éléments marqués « Gardé » ne sont jamais oubliés automatiquement.", 13f)
    }

    // ---------------------------------------------------------------- guidage par l'IA

    private fun buildGuidance() = section("Trier en une phrase", R.drawable.ic_ai) {
        para(
            "Dis en une phrase ce que Daniel doit garder ou oublier. Il te propose un tri, et rien n'est changé avant ta confirmation.", 13f
        )
        val instr = field("ex. : oublie tout ce qui concerne WhatsApp", "").apply {
            isSingleLine = false; minLines = 2; maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            gravity = Gravity.TOP or Gravity.START
        }
        para("Autres exemples : « garde seulement les tâches de messages », « oublie ce que je n'utilise jamais ».", 13f)
        para(
            "Avec une IA en ligne, la liste de tes tâches lui est envoyée, sauf si Daniel y repère des données sensibles. Sans IA, Daniel trie par mots-clés.", 13f
        )
        val status = para("", 13f).apply { visibility = View.GONE }
        lateinit var go: Button
        go = button("Proposer un tri", primary = true) {
            val text = instr.text.toString().trim()
            if (text.isEmpty()) {
                toast("Écris d'abord ce que Daniel doit garder ou oublier"); return@button
            }
            val snapshot = loadItems()
            if (snapshot.isEmpty()) {
                toast("La mémoire est vide pour l'instant"); return@button
            }
            go.isEnabled = false; go.alpha = 0.6f
            status.visibility = View.VISIBLE
            status.text = "Daniel réfléchit…"
            proposalBox.visibility = View.GONE
            Thread {
                val p = try {
                    aiProposal(text, snapshot)
                } catch (e: Exception) {
                    keywordProposal(text, snapshot, "Sans IA disponible (${e.message?.take(120) ?: "erreur"}), tri par mots-clés : ")
                }
                ui.post {
                    if (isFinishing) return@post
                    go.isEnabled = true; go.alpha = 1f
                    status.visibility = View.GONE
                    showProposal(p, snapshot)
                }
            }.start()
        }.icon(R.drawable.ic_ai)
        proposalBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        container.addView(proposalBox, lpFull(dp(8)))
    }

    private class Proposal(val forget: List<String>, val keep: List<String>, val explanation: String)

    /** Demande le tri à l'IA (appel bloquant, hors du fil principal). */
    private fun aiProposal(instruction: String, snapshot: List<Item>): Proposal {
        val listing = JSONArray()
        snapshot.forEach {
            listing.put(
                JSONObject().put("id", it.id)
                    .put("type", when (it.kind) { "task" -> "tâche apprise"; "route" -> "gestes montrés à l'utilisateur"; else -> "raccourci personnel" })
                    .put("texte", it.title.take(120)).put("détail", it.detail.take(160))
                    .put("utilisations", it.uses).put("dernier_usage", ago(it.lastUsed))
            )
        }
        val system = "Tu ranges la mémoire de Daniel, un assistant vocal Android. On te donne des éléments (tâches apprises, gestes montrés et " +
            "raccourcis) et une consigne de l'utilisateur. Classe CHAQUE id dans exactement une liste : \"keep\" (garder) ou " +
            "\"forget\" (oublier), en suivant la consigne au plus près ; dans le doute, garde. Réponds uniquement en JSON : " +
            "{\"keep\":[ids],\"forget\":[ids],\"explanation\":\"une ou deux phrases en français, tutoiement\"}"
        val prompt = "Consigne : $instruction\n\nÉléments :\n$listing"
        val raw = AiText.ask(this, system, prompt, usage = "chat", json = true)
        val s = raw.indexOf('{'); val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) throw IllegalStateException("réponse illisible")
        val o = JSONObject(raw.substring(s, e + 1))
        fun ids(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        val valid = snapshot.map { it.id }.toSet()
        val forget = ids("forget").filter { it in valid }.distinct()
        val keep = ids("keep").filter { it in valid && it !in forget }.distinct()
        return Proposal(forget, keep, o.optString("explanation").ifBlank { "Voici le tri proposé." })
    }

    /** Tri de secours, sans IA : par mots-clés de la consigne. */
    private fun keywordProposal(instruction: String, snapshot: List<Item>, prefix: String): Proposal {
        val n = TextUtil.norm(instruction)
        val keepMode = Regex("\\b(garde|conserve)s? (seulement|uniquement|que)\\b|\\bne garde que\\b|\\bgarde juste\\b").containsMatchIn(n)
        val stop = setOf(
            "oublie", "oublier", "efface", "supprime", "enleve", "retire", "garde", "garder", "conserve", "seulement", "uniquement",
            "tout", "tous", "toutes", "les", "des", "une", "qui", "que", "quoi", "concerne", "concernant", "avec", "pour", "dans",
            "taches", "tache", "raccourcis", "raccourci", "memoire", "elements", "element", "choses", "chose", "juste", "mes", "ton",
            "tes", "son", "ses", "sur", "par", "est", "sont", "pas", "plus", "jamais", "rien", "celles", "ceux", "cela", "ça", "lie", "liees"
        )
        val words = n.split(' ').map { it.trim('\'') }.filter { it.length >= 3 && it !in stop }
        val never = Regex("\\b(jamais|pas) (utilise|servi|sert)").containsMatchIn(n)
        val match = snapshot.filter { item -> words.any { item.search.contains(it) } || (never && item.uses == 0 && item.kind != "alias") }.map { it.id }.toSet()
        val all = snapshot.map { it.id }
        val forget = if (keepMode) all.filter { it !in match } else all.filter { it in match }
        val keep = all.filter { it !in forget }
        val what = if (words.isEmpty()) "aucun mot-clé reconnu" else words.joinToString(", ") { "« $it »" }
        return Proposal(forget, keep, prefix + what + (if (keepMode) " (garder seulement ce qui correspond)." else "."))
    }

    private fun showProposal(p: Proposal, snapshot: List<Item>) {
        val box = proposalBox
        box.removeAllViews()
        box.visibility = View.VISIBLE
        box.background = round(FIELD, dp(14), CYAN)
        box.setPadding(dp(14), dp(12), dp(14), dp(12))
        val byId = snapshot.associateBy { it.id }
        val protected = p.forget.mapNotNull { byId[it] }.filter { it.pinned }
        val toForget = p.forget.mapNotNull { byId[it] }.filter { !it.pinned }
        val toKeep = snapshot.filter { it.id !in toForget.map { f -> f.id } }

        fun text(t: String, size: Float = 14f, color: Int = LILAC, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size; setTextColor(color); setPadding(0, dp(4), 0, dp(4))
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }.also { box.addView(it) }

        text("Proposition", 16f, Color.WHITE, true)
        text(p.explanation, 13.5f)
        if (protected.isNotEmpty()) text(
            "${protected.size} élément${if (protected.size > 1) "s" else ""} marqué${if (protected.size > 1) "s" else ""} « Gardé » " +
                "ne ser${if (protected.size > 1) "ont" else "a"} pas oublié${if (protected.size > 1) "s" else ""}. Retire « Gardé » d'abord si tu veux vraiment l'oublier.",
            13f, AMBER
        )
        val checks = mutableListOf<Pair<CheckBox, Item>>()
        text(if (toForget.isEmpty()) "Rien à oublier." else "À oublier (décoche ce que tu veux garder) :", 13.5f, Color.WHITE, true)
        toForget.forEach { item ->
            val cb = CheckBox(this).apply {
                text = "${item.title}\n${item.detail}"; isChecked = true
                styleSwitch(this); textSize = 13.5f
            }
            box.addView(cb, lpFull())
            checks.add(cb to item)
        }
        val keptNames = toKeep.take(6).joinToString(", ") { it.title.take(40) } + (if (toKeep.size > 6) "…" else "")
        text(
            "Gardé : ${toKeep.size} élément${if (toKeep.size > 1) "s" else ""}" + (if (toKeep.isNotEmpty()) " ($keptNames)" else ""),
            13f, DIM
        )
        @Suppress("DEPRECATION")
        val pinKept = android.widget.Switch(this).apply {
            text = "Marquer aussi les éléments gardés comme « Gardé »"; styleSwitch(this); textSize = 13.5f
            setPadding(0, dp(8), 0, dp(8)); switchPadding = dp(12)
            visibility = if (p.keep.isEmpty() || toKeep.isEmpty()) View.GONE else View.VISIBLE
        }
        box.addView(pinKept, lpFull())

        val apply = newButton("Appliquer", primary = true).apply { icon(R.drawable.ic_check) }
        val cancel = newButton("Annuler").apply { icon(R.drawable.ic_close) }
        box.addView(apply, lpFull(dp(8)))
        box.addView(cancel, lpFull(dp(6)))
        cancel.setOnClickListener { box.visibility = View.GONE }
        apply.setOnClickListener {
            val ids = checks.filter { it.first.isChecked }.map { it.second.id }
            items = snapshot
            forget(ids)
            if (pinKept.isChecked) {
                val kept = p.keep.toSet()
                snapshot.filter { it.id in kept && it.id !in ids }.forEach { setPinned(it, true) }
            }
            box.visibility = View.GONE
            toast(if (ids.isEmpty()) "Mémoire inchangée" else "${ids.size} élément${if (ids.size > 1) "s" else ""} oublié${if (ids.size > 1) "s" else ""}")
            reload()
        }
    }

    // ---------------------------------------------------------------- liste

    private fun buildList() {
        page.addView(TextView(this).apply {
            text = "Éléments en mémoire"; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(dp(4), dp(22), 0, 0)
        }.icon(R.drawable.ic_bookmark, CYAN))

        val search = newField("Chercher (ex. : message, WhatsApp, lampe)", "").apply {
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0)
            compoundDrawablePadding = dp(10)
            compoundDrawableTintList = ColorStateList.valueOf(DIM)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = TextUtil.norm(s); render()
                }
            })
        }
        page.addView(search, lpFull(dp(10)))

        countText = TextView(this).apply { textSize = 13f; setTextColor(DIM); setPadding(dp(4), dp(8), 0, dp(2)) }
        page.addView(countText)

        // Barre de sélection multiple
        bulkBar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        bulkBtn = newButton("").apply {
            icon(R.drawable.ic_delete, RED)
            setOnClickListener { confirmForget(selected.toList()) }
        }
        val clear = newButton("Annuler la sélection").apply {
            setOnClickListener { selected.clear(); render() }
        }
        bulkBar.addView(bulkBtn, lpFull(dp(6)))
        bulkBar.addView(clear, lpFull(dp(6)))
        page.addView(bulkBar, lpFull())

        val selectAll = newButton("Tout sélectionner (résultats affichés)").apply {
            setOnClickListener {
                selected.addAll(visible().map { it.id }); render()
            }
        }
        page.addView(selectAll, lpFull(dp(6)))

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list, lpFull())
    }

    private fun visible(): List<Item> {
        if (query.isBlank()) return items
        val words = query.split(' ').filter { it.isNotBlank() }
        return items.filter { item -> words.all { item.search.contains(it) || Shortcuts.key(item.title).contains(it) } }
    }

    private fun render() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val v = visible()
        val tasks = items.count { it.kind == "task" }
        val shown = items.count { it.kind == "route" }
        val aliases = items.size - tasks - shown
        countText.text = if (query.isBlank())
            "$tasks tâche${if (tasks > 1) "s" else ""} apprise${if (tasks > 1) "s" else ""} · $shown montrée${if (shown > 1) "s" else ""} · $aliases raccourci${if (aliases > 1) "s" else ""} personnel${if (aliases > 1) "s" else ""}"
        else "${v.size} résultat${if (v.size > 1) "s" else ""}"
        bulkBar.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
        bulkBtn.text = "Oublier la sélection (${selected.size})"
        if (items.isEmpty()) {
            emptyState(R.drawable.ill_memoire_vide, 104, "La mémoire est vide. Daniel retient ici les tâches qu'${if (Edition.AUTONOMOUS_AI) "il a réussies avec l'IA" else "il a apprises en te regardant faire"}, " +
                "les gestes qu'il t'a montrés, et tes raccourcis (« quand je dis bonne nuit, fais mode silencieux »).", list)
            return
        }
        if (v.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Rien ne correspond à ta recherche."
                textSize = 14f; setTextColor(LILAC); gravity = Gravity.CENTER
                setPadding(dp(8), dp(24), dp(8), dp(24))
            }, lpFull())
            return
        }
        v.forEach { list.addView(itemView(it), lpFull(dp(10))) }
    }

    private fun itemView(it: Item): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(10), dp(6), dp(10))
            background = round(NAVY, dp(16), if (it.id in selected) CYAN else STROKE)
        }
        val cb = CheckBox(this).apply {
            isChecked = it.id in selected; styleSwitch(this)
            contentDescription = "Sélectionner"
            setOnCheckedChangeListener { _, c ->
                if (c) selected.add(it.id) else selected.remove(it.id)
                render()
            }
        }
        box.addView(cb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), 0, dp(4), 0) }
        col.addView(TextView(this).apply {
            text = when (it.kind) { "task" -> "Tâche apprise"; "route" -> "Montre-moi comment"; else -> "Raccourci" }
            textSize = 13f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (it.kind == "alias") 0xFFA5B4FC.toInt() else CYAN)
        })
        col.addView(TextView(this).apply {
            text = it.title; textSize = 15f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        col.addView(TextView(this).apply {
            text = (if (it.kind == "alias") "Fait : " else "") + it.detail; textSize = 13f; setTextColor(LILAC)
            maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        col.addView(TextView(this).apply {
            text = buildString {
                if (it.pinned) append("Gardé · ")
                if (it.uses > 0) append("${it.uses} fois · ")
                append(ago(it.lastUsed))
            }
            textSize = 13f; setTextColor(if (it.pinned) CYAN else DIM); setPadding(0, dp(2), 0, 0)
        })
        box.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        actions.addView(iconButton(R.drawable.ic_pin, if (it.pinned) "Ne plus garder" else "Garder", if (it.pinned) CYAN else DIM) {
            setPinned(it, !it.pinned)
            toast(if (it.pinned) "N'est plus protégé de l'oubli" else "Gardé : ne sera jamais oublié automatiquement")
            reload()
        }.apply { if (it.pinned) background = round(0x3322D3EE, dp(22)) }, LinearLayout.LayoutParams(dp(42), dp(42)))
        actions.addView(iconButton(R.drawable.ic_delete, "Oublier", RED) { confirmForget(listOf(it.id)) },
            LinearLayout.LayoutParams(dp(42), dp(42)).apply { topMargin = dp(4) })
        box.addView(actions)
        return box
    }

    private fun confirmForget(ids: List<String>) {
        if (ids.isEmpty()) return
        val byId = items.associateBy { it.id }
        val chosen = ids.mapNotNull { byId[it] }
        val pinned = chosen.count { it.pinned }
        AlertDialog.Builder(this)
            .setTitle(if (chosen.size == 1) "Oublier cet élément ?" else "Oublier ${chosen.size} éléments ?")
            .setMessage(
                chosen.take(8).joinToString("\n") { "- " + it.title.take(60) } + (if (chosen.size > 8) "\n…" else "") +
                    (if (pinned > 0) "\n\n$pinned élément${if (pinned > 1) "s sont marqués" else " est marqué"} « Gardé »." else "")
            )
            .setPositiveButton("Oublier") { _, _ ->
                forget(ids)
                reload()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }
}
