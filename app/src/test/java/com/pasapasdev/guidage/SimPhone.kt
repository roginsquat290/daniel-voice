package com.pasapasdev.guidage

/*
 * Un téléphone simulé pour le guidage, avec sa propre horloge : des écrans, un doigt qui touche ce que Guidâge entoure, un clavier, et une
 * IA dont la réponse arrive geste par geste (GuideRunnerTest, GuideHurdlesTest).
 */

internal const val WHATSAPP = "com.whatsapp"
internal const val SETTINGS = "com.android.settings"
internal const val HOME = "com.miui.home"
internal const val W = 1080
internal const val H = 2400
/** Le haut du clavier, quand il est ouvert. */
internal const val KEYS = 1560

/** Un écran simulé : ses boutons, et ce que chacun ouvre. */
internal class Page(val pkg: String, vararg labels: String, val fields: List<String> = emptyList(), val shade: Boolean = false) {
    var labels = labels.toList()
    val opens = HashMap<String, () -> Unit>()
    val typed = HashMap<String, String>()
    var focus = ""
    val checked = HashMap<String, Boolean>()
    var hidden = emptyList<String>()
    /** Les boutons qui ne prennent pas toute une ligne. */
    val zones = HashMap<String, Zone>()
    /** Ce qui appartient à une page internet, et non au navigateur. */
    val web = HashSet<String>()
    /** La touche du clavier qui valide, comme il la nomme. Null : l'écran n'a pas de clavier simulé. */
    var key: String? = null
    val keyboard get() = key != null && focus.isNotEmpty()
    fun zone(label: String) = zones[label] ?: (labels + fields).indexOf(label).let { Zone(0, 200 + it * 160, W, 340 + it * 160) }
    fun screen() = GuideScreen(pkg, labels.map { Spot(it, zone(it), clickable = !it.startsWith("#"), checked = checked[it], pkg = pkg, web = it in web) } +
        fields.map { Spot(typed[it] ?: it, zone(it), clickable = true, editable = true, focused = it == focus, text = typed[it].orEmpty(), pkg = pkg) }, W, H, shade, keyboardTop = if (keyboard) KEYS else 0)
}

/** Ce que l'appli signale de l'appui : tout, seulement le toucher (écrans Compose, Flutter), ou rien du tout. */
internal enum class Signals { CLICK, TOUCH, NOTHING }

internal class Phone(var page: Page, var signals: Signals = Signals.CLICK, val reaction: Long = 900) : GuideDevice {
    var clock = 100_000L
    private val agenda = java.util.PriorityQueue<Pair<Long, () -> Unit>>(compareBy { it.first })
    override val marks = Marks()
    override val homes = setOf(HOME)
    val cards = mutableListOf<Pair<Long, GuideCard>>()
    val spoken = mutableListOf<String>()
    /** Ce que l'on entend, à quelle heure ; "" : Guidâge se tait. */
    val voice = mutableListOf<Pair<Long, String>>()
    val opened = mutableListOf<String>()
    val touches = mutableListOf<Pair<Long, String>>()
    val apps = hashMapOf("WhatsApp" to WHATSAPP, "Paramètres" to SETTINGS)
    val fronts = HashMap<String, Page>()
    var seen = 0
    var looks = 0
    /** L'utilisateur fait ce qui est entouré. Sinon, le test décide. */
    var obeys = true
    /** Temps que met l'appli à afficher l'écran suivant. */
    var loading = 250L

    fun at(delay: Long, what: () -> Unit) { agenda.add(clock + delay to what) }
    private fun play(until: Long) { while (agenda.isNotEmpty() && agenda.peek()!!.first <= until) agenda.poll()!!.let { clock = maxOf(clock, it.first); it.second() } }

    override fun now() = clock
    override fun await(ms: Long) {
        val until = clock + ms
        val first = agenda.peek()?.first
        if (first != null && first <= until) play(first) else clock = until
        check(clock < 100_000L + 900_000) { "le guidage ne finit pas : ${cards.takeLast(3)}" }
    }
    override fun pause(ms: Long) { val until = clock + ms; play(until); clock = until }
    override fun wake() {}
    override fun screen(): GuideScreen { looks++; pause(40); return page.screen() }
    override fun show(card: GuideCard) {
        val before = cards.lastOrNull()?.second
        cards.add(clock to card)
        if (obeys && card.zone != null && card.zone != before?.zone) {
            val p = page
            if (card.zone == KEY) at(reaction) { if (page === p && p.keyboard && cards.last().second.zone == KEY) press() }
            else at(reaction) { if (page === p && cards.last().second.zone == card.zone) (p.labels + p.fields).firstOrNull { p.zone(it) == card.zone }?.let { touch(it) } }
        }
    }
    override fun say(text: String) { spoken.add(text); voice.add(clock to text) }
    override fun hush() { voice.add(clock to "") }
    override fun seen() { seen++ }
    override fun packageOf(app: String) = apps[app]
    override fun appName(pkg: String) = apps.entries.firstOrNull { it.value == pkg }?.key ?: pkg
    override fun open(pkg: String): Boolean { opened.add(pkg); at(400) { go(fronts.getValue(pkg)) }; return true }
    override fun write(field: Spot, text: String): Boolean { page.fields.firstOrNull { page.zone(it) == field.zone }?.let { page.typed[it] = text; page.focus = it }; marks.text = clock; return true }
    override fun enterKey() = if (page.keyboard) EnterKey(page.key!!, KEY) else null
    override fun hidden(names: List<String>) = if (page.hidden.any { h -> GuideMatch.name(names, h) >= GuideMatch.SURE }) 1 else 0
    override fun engages(spot: Spot, screen: GuideScreen) = ConsentGuard.kindOf(spot.label, ConsentGuard.Sight(screen.pkg, "", ConsentGuard.Place.CHAT))

    fun go(p: Page) { page = p; if (signals == Signals.TOUCH) marks.content = clock else marks.window = clock }
    fun touch(label: String, long: Boolean = false) {
        val p = page
        touches.add(clock to label)
        if (signals != Signals.NOTHING) marks.touch = clock
        val done = clock + 70
        if (signals == Signals.CLICK) at(70) { marks.click(Click(done, label, { p.zone(label) }, long)) }
        if (label in p.fields) at(100) { p.focus = label; marks.content = clock }
        p.checked[label]?.let { c -> at(100) { p.checked[label] = !c; marks.content = clock } }
        p.opens[label]?.let { o -> at(70 + loading) { o() } }
    }
    /** La touche du clavier qui valide : il se ferme, et la recherche part. Le clavier n'est pas l'appli : elle n'en signale rien. */
    fun press() {
        val p = page
        touches.add(clock to KEY_NAME); marks.touch = clock
        at(120) { p.focus = ""; marks.content = clock }
        p.opens[KEY_NAME]?.let { o -> at(120 + loading) { o() } }
    }
    /** Écrit dans ce champ, lettre après lettre. */
    fun types(field: String, text: String, each: Long = 250) { val p = page; text.indices.forEach { k -> at((k + 1) * each) { if (page === p && p.focus == field) { p.typed[field] = text.take(k + 1); marks.touch = clock; marks.text = clock } } } }
    fun link(from: Page, label: String, to: Page) { from.opens[label] = { go(to) } }
    fun scroll(more: List<String>) { marks.touch = clock; at(60) { marks.scrolled(clock); page.labels = more }; at(160) { marks.scrolled(clock) }; at(260) { marks.scrolled(clock) } }

    val rings get() = cards.filter { it.second.zone != null }
    /** Entre le toucher et l'anneau suivant. */
    fun delays() = touches.mapNotNull { (t, _) -> rings.firstOrNull { it.first > t }?.let { it.first - t } }
}

/** L'IA simulée : le premier geste arrive au bout de [first] ms, les suivants toutes les [each] ms. */
internal class Ai(val phone: Phone, vararg answers: List<GuideStep>?, val first: Long = 1000, val each: Long = 150) : GuidePlanner {
    private val left = ArrayDeque(answers.toList())
    val asked = mutableListOf<GuidePlanner.Request>()
    val dropped = mutableListOf<Route>()
    var hides = { _: GuideScreen -> false }
    override fun ask(r: GuidePlanner.Request): Route? {
        asked.add(r)
        val steps = (if (left.isEmpty()) return null else left.removeFirst()) ?: return Route().also { phone.at(first) { it.close("pas de connexion internet") } }
        val route = Route()
        steps.forEachIndexed { k, s -> phone.at(first + k * each) { route.add(s) } }
        phone.at(first + steps.size * each) { route.close() }
        return route
    }
    override fun drop(route: Route) { dropped.add(route) }
    override fun canSee(screen: GuideScreen) = !hides(screen)
}

/** La touche du clavier qui valide : sa place, et son nom dans les touchers. */
internal val KEY = Zone(919, 2128, 1068, 2243)
internal const val KEY_NAME = "(clavier)"
