package com.pasapasdev.guidage

/**
 * Comprendre une demande écrite en anglais, sans IA. Chaque expression connue ([Book.WORDS]) devient les mots français que Guidâge comprend
 * déjà. L'ordre des mots change d'une langue à l'autre : une demande se compare donc comme un ensemble de mots. Un mot inconnu le reste :
 * c'est le nom d'une personne, ou alors la demande n'est pas reconnue et part à l'IA.
 *
 * Dans `[mots]`, cinq clés ne sont pas des mots français : « - » les petits mots, « > » ce qui amène une personne (« à Marie »), « @ » ce qui
 * amène une appli (« sur WhatsApp »), « ? » ce qui demande comment faire, et « ! » ce que Guidâge ne sait pas faire (« demain »).
 * « … » au milieu d'une expression : d'autres mots s'y glissent, comme dans « turn the sound on ».
 * Logique pure (GlossTest).
 */
internal class Gloss(book: Book, settings: Boolean = false) {

    /** Un morceau de la demande. [raw] : tel qu'il est écrit. [to] : les mots français qu'il veut dire, aucun pour un petit mot, null s'il est inconnu. */
    class Bit(val raw: String, val to: List<String>?, val mark: String = "", val words: List<String> = emptyList(), /** Où il est dans la phrase. */ val start: Int = 0, val end: Int = 0) {
        val unknown get() = to == null
        /** Il apprend quelque chose : ni un petit mot, ni une politesse, ni « comment ». */
        val useful get() = unknown || to!!.isNotEmpty()
        fun says(w: String) = to != null && w in to
    }

    private class Word(val text: String, val open: Boolean) {
        fun matches(w: String) = if (open) w.startsWith(text) else w == text
    }

    /** [tail] : ce qui vient après « … ». */
    private class Expression(val words: List<Word>, val to: List<String>, val mark: String, val tail: List<Word> = emptyList()) {
        /** La plus longue l'emporte ; à longueur égale, la plus précise, puis celle qui se dit d'un seul tenant. */
        val weight = (words + tail).let { all -> all.size * 1000 + all.sumOf { it.text.length * 2 - (if (it.open) 1 else 0) } } - (if (tail.isEmpty()) 0 else 500)
    }

    private val expressions: Map<String, List<Expression>> = HashMap<String, MutableList<Expression>>().apply {
        val names = if (settings) book.part(Book.SETTINGS).mapKeys { SETTING + it.key } else emptyMap()
        for ((key, said) in names + book.part(Book.WORDS)) {
            val (marks, to) = key.split(' ').partition { k -> k.all { it in "->@?!" } }
            val mark = marks.joinToString("")
            for (s in said) {
                val (words, tail) = listOf(s.substringBefore('…'), s.substringAfter('…', "")).map { half -> split(half).map { Word(it.trimEnd('*'), it.endsWith('*')) } }
                if (words.isNotEmpty()) getOrPut(words[0].text.take(2)) { mutableListOf() }.add(Expression(words, to, mark, tail))
            }
        }
    }

    /** Une expression du fichier, comme [pieces] : la même simplification des deux côtés, et l'étoile reste. */
    private fun split(s: String) = s.trim().split(Regex("\\s+")).flatMap { w ->
        words(w.trimEnd('*')).split(' ').filter { it.isNotEmpty() }.let { if (w.endsWith('*') && it.isNotEmpty()) it.dropLast(1) + (it.last() + "*") else it }
    }

    private fun words(s: String) = AppCatalog.words(s)

    /** Un mot tel qu'il est écrit, sa forme simplifiée, et sa place. [pause] : une virgule le précède. */
    private class Piece(val raw: String, val word: String, val start: Int, val end: Int, val pause: Boolean)

    private fun pieces(text: String): List<Piece> = TOKEN.findAll(text.replace('’', '\'').replace('ʼ', '\'')).flatMap { m ->
        val pause = text.substring(0, m.range.first).trimEnd().let { it.isNotEmpty() && it.last() in PAUSES }
        m.value.split('\'').asSequence().filter { it.isNotEmpty() }
            .flatMap { p -> words(p).split(' ').asSequence().filter { it.isNotEmpty() }.map { w -> Piece(p, w, m.range.first, m.range.last + 1, pause) } }
    }.toList()

    /** La demande, morceau par morceau. */
    fun read(text: String): List<Bit> = read(pieces(text))

    /** [words] est écrit là, mot pour mot. */
    private fun at(p: List<Piece>, i: Int, words: List<Word>) = i + words.size <= p.size && words.indices.all { k -> words[k].matches(p[i + k].word) }

    /** Où l'expression commencée en [from] se termine : au bout de la phrase si elle le peut, sinon au plus près. -1 : nulle part. */
    private fun end(p: List<Piece>, from: Int, tail: List<Word>): Int {
        var near = -1
        for (j in from + 1..minOf(p.size - tail.size, from + 8)) {
            if (p[j].pause) break
            if (!at(p, j, tail)) continue
            if (near < 0) near = j
            if (j + tail.size == p.size || p[j + tail.size].pause) return j
        }
        return near
    }

    private fun read(p: List<Piece>): List<Bit> {
        val out = ArrayList<Bit>()
        /** Les mots qui terminent une expression commencée plus tôt. */
        val closed = HashSet<Int>()
        var i = 0
        while (i < p.size) {
            if (i in closed) { out += Bit("", emptyList(), "-", start = p[i].start, end = p[i].start); i++; continue }
            var best: Expression? = null
            var tail = -1
            for (e in expressions[p[i].word.take(2)].orEmpty()) {
                if (best != null && e.weight <= best.weight || !at(p, i, e.words) || (1 until e.words.size).any { i + it in closed }) continue
                val j = if (e.tail.isEmpty()) -1 else end(p, i + e.words.size, e.tail)
                if (e.tail.isEmpty() || j > 0) { best = e; tail = j }
            }
            if (tail > 0) closed += tail until tail + best!!.tail.size
            val here = p.subList(i, i + (best?.words?.size ?: 1))
            out += Bit(here.joinToString(" ") { it.raw }, best?.to, best?.mark.orEmpty(), here.map { it.word }, here.first().start, here.last().end)
            i += here.size
        }
        return out
    }

    /** Pour comparer deux demandes : « send some photos » et « send a photo » sont la même. */
    fun key(text: String): String = read(text).filter { it.useful }.joinToString(" ") { b -> b.to?.joinToString(" ") ?: b.words.joinToString(" ") }

    // ------------------------------------------------------------------ l'appli nommée

    /** [app] : l'appli installée que la demande nomme, et [service] si c'est un grand service. [bits] : le reste. [elsewhere] : elle en nomme une autre, qui n'est pas là. */
    class Said(val bits: List<Bit>, val app: InstalledApp?, val elsewhere: Boolean, val service: AppCatalog.Service? = null) {
        /** Les mots français de la demande, sans les petits mots. */
        val words: Set<String> = bits.flatMapTo(LinkedHashSet()) { it.to.orEmpty() }
        /** Guidâge ne sait pas faire ce qu'elle demande (« demain »), ou l'appli n'est pas là. */
        val refused: Boolean = elsewhere || bits.any { it.mark == "!" }
        /** Elle demande comment faire. */
        val how: Boolean = bits.any { it.mark == "?" }
        val unknown: List<Bit> = bits.filter { it.unknown }
    }

    private val nicknames: Map<String, AppCatalog.Service> = book.part("applis").entries.flatMap { (key, said) -> said.map { AppCatalog.compact(it) to AppCatalog.byKey(key) } }.toMap()

    fun said(text: String, apps: List<InstalledApp>): Said {
        val p = pieces(text)
        fun named(names: Set<String>, from: Int, n: Int) = p.subList(from, from + n).joinToString("") { it.word } in names
        val spans = p.indices.flatMap { i -> (minOf(4, p.size - i) downTo 1).map { i to it } }.sortedByDescending { it.second }
        // Une marque se reconnaît partout : « envoyer un message WhatsApp »
        for ((i, n) in spans) {
            val s = nicknames.entries.firstOrNull { named(setOf(it.key), i, n) }?.value ?: AppCatalog.SERVICES.firstOrNull { s -> named(compact(s), i, n) } ?: continue
            // « Google » seul, ou « X » au milieu d'une phrase, ne nomment pas l'appli
            if (s.key == "google" || s.key == "x") continue
            return without(p, i, n, AppNames.installed(s, apps), elsewhere = AppNames.installed(s, apps) == null, s)
        }
        for ((i, n) in spans) if (named(OTHERS, i, n)) { val a = apps.firstOrNull { a -> named(a.forms, i, n) }; return without(p, i, n, a, elsewhere = a == null) }
        // Une appli au nom ordinaire (« Photos ») : seulement là où l'on nomme un endroit (« dans Photos », « l'appli Photos »)
        val whole = read(p)
        for ((i, n) in spans) {
            val a = apps.firstOrNull { a -> named(a.forms, i, n) } ?: continue
            // « phone number » ne parle pas de l'appli Phone
            if (whole.any { !it.unknown && it.start < p[i].start && it.end >= p[i].end }) continue
            if (placed(read(p.subList(0, i)), read(p.subList(i + n, p.size)))) return without(p, i, n, a, elsewhere = false)
        }
        return Said(whole, null, false)
    }

    private fun compact(s: AppCatalog.Service) = (s.spoken + s.name).mapTo(HashSet()) { AppCatalog.compact(it) }

    /** Ce qui précède ou suit un nom dit que c'est celui d'un endroit. */
    private fun placed(before: List<Bit>, after: List<Bit>): Boolean {
        if (after.firstOrNull()?.says(APP) == true) return true
        for (b in before.asReversed()) when { b.says(APP) || '@' in b.mark -> return true; b.mark == "-" -> {}; else -> return false }
        return false
    }

    private fun without(p: List<Piece>, i: Int, n: Int, app: InstalledApp?, elsewhere: Boolean, service: AppCatalog.Service? = null): Said {
        // « l'appli WhatsApp » : le mot « appli » n'apprend rien de plus
        val before = read(p.subList(0, i)).toMutableList()
        val after = read(p.subList(i + n, p.size)).toMutableList()
        while (before.lastOrNull()?.let { it.mark == "-" || it.says(APP) } == true && before.any { it.says(APP) }) before.removeAt(before.lastIndex)
        if (after.firstOrNull()?.says(APP) == true) after.removeAt(0)
        return Said(before + after, app, elsewhere, service)
    }

    // ------------------------------------------------------------------ à qui

    /** Le nom de la personne : « » si la demande n'en donne pas, null si un mot inconnu n'en est pas un. */
    fun who(s: Said): String? {
        val at = s.bits.indexOfFirst { it.unknown }
        if (at < 0) return ""
        val last = s.bits.indexOfLast { it.unknown }
        val name = s.bits.subList(at, last + 1)
        if (name.size > 3 || name.any { !it.unknown }) return null
        val before = s.bits.subList(0, at).lastOrNull { it.mark != "-" }
        return when {
            before != null && '>' in before.mark -> true
            before != null && '@' in before.mark -> false
            // Sans « à » devant, seule une majuscule dit que c'est un nom ; celle du premier mot ne dit rien
            else -> at > 0 && name.all { it.raw.first().isUpperCase() }
        }.let { if (it) name.joinToString(" ") { b -> b.raw } else null }
    }

    companion object {
        /** Devant la clé d'un réglage ([SettingsGuide]), pour ne pas la confondre avec un mot. */
        const val SETTING = "="
        private const val APP = "application"
        private val TOKEN = Regex("[\\p{L}\\p{N}\\p{Mn}']+")
        private const val PAUSES = ",;"
        /** D'autres applis, que Guidâge ne connaît pas par cœur : les nommer, c'est ne pas parler de WhatsApp. */
        private val OTHERS = setOf(
            "telegram", "signal", "viber", "skype", "discord", "zoom", "teams", "microsoftteams", "imo", "line", "wechat", "threema", "outlook", "gmail", "chrome", "googlechrome", "firefox",
            "googlephotos", "samsunginternet", "opera", "brave", "bluesky", "threads", "shein", "nextdoor", "tinder", "badoo", "deliveroo", "glovo"
        )
    }
}
