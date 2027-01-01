package com.daniel.voice

import android.content.Context
import android.content.res.Resources
import android.telephony.TelephonyManager
import java.util.Locale

/** Le texte [fr], dans la langue choisie. {0}, {1}… y sont remplacés par [args]. */
fun tr(fr: String, vararg args: Any?): String = Lang.now.say(fr, *args)

/** Un nom écrit par Android : dans la langue du téléphone, qui n'est pas toujours celle de Guidoigt. */
fun sys(fr: String, vararg args: Any?): String = (Lang.phone ?: Lang.now).say(fr, *args)

/** Ce qui part à l'IA : en français si Guidoigt parle français, en anglais sinon. */
internal fun ai(fr: String, en: String): String = if (Lang.french) fr else en

/**
 * Les deux langues de Guidoigt. Le code est écrit en français ; l'anglais a son fichier, `langues/en.txt` ([Book]) : les textes, les noms des
 * boutons du téléphone, et les mots qui permettent de comprendre une demande ([Gloss]).
 */
object Lang {
    private val MARK = Regex("\\{(\\d)\\}")

    /** [name] : tel que la personne le reconnaît. [tag] : pour la voix et la dictée, quand le téléphone parle une autre langue. */
    class Tongue internal constructor(val code: String, val name: String, val tag: String, regions: String) {
        /** Les pays dont la dictée et les voix connaissent cette langue. */
        internal val regions = regions.split(' ').toSet() + Locale.forLanguageTag(tag).country
        private val own: Book by lazy { Book.of(code) }
        internal val book: Book get() = test ?: own
        /** Comme [tr], dans cette langue-ci. */
        fun say(fr: String, vararg args: Any?): String {
            val t = book.text(fr)
            return if (args.isEmpty()) t else MARK.replace(t) { m -> args.getOrNull(m.groupValues[1].toInt())?.toString() ?: m.value }
        }
        /** Tests : un autre livre. */
        @Volatile internal var test: Book? = null
    }

    val FRENCH = Tongue("fr", "Français", "fr-FR", regions = "BE CA CH")
    val ENGLISH = Tongue("en", "English", "en-US", regions = "GB AU CA IE IN NZ ZA SG")
    val ALL = listOf(FRENCH, ENGLISH)

    fun byCode(code: String): Tongue? = ALL.firstOrNull { it.code == code }

    /** La langue de Guidoigt. */
    @Volatile var now: Tongue = FRENCH
        internal set
    /** Celle des applis du téléphone, qui donne le nom de leurs boutons. Null si Guidoigt ne la parle pas. */
    @Volatile var phone: Tongue? = FRENCH
        internal set
    /** Pour les dates, la voix et la dictée : celle du téléphone si c'est la même langue (« français du Québec »), sinon la plus courante. */
    @Volatile var locale: Locale = Locale.FRANCE
        internal set
    /** Le pays où l'on se trouve, en deux lettres : les numéros de téléphone n'y sont pas les mêmes. */
    @Volatile var country: String = "FR"
        internal set

    val french: Boolean get() = now === FRENCH
    /** Les boutons du téléphone ne sont pas dans la langue de Guidoigt. */
    internal val apart: Boolean get() = phone !== now

    /** La langue des boutons du téléphone, et le pays, tels qu'on les dit à l'IA. */
    internal val buttons: String get() = (phone?.let { Locale.forLanguageTag(it.tag) } ?: try { spoken().first() } catch (_: Exception) { locale }).getDisplayLanguage(if (french) Locale.FRENCH else Locale.ENGLISH)
    internal val inCountry: String get() = place(country, Locale.ENGLISH)

    /** Le nom d'un pays, dans la langue de Guidoigt. */
    fun place(country: String, language: Locale = locale): String = Locale.Builder().setRegion(country).build().getDisplayCountry(language)

    /** Le pays le plus courant de cette langue. */
    fun home(language: String): String = ALL.firstOrNull { it.code == language }?.let { Locale.forLanguageTag(it.tag).country }.orEmpty()

    /** Les langues du téléphone, la préférée d'abord. */
    private fun spoken(): List<Locale> = Resources.getSystem().configuration.locales.let { l -> (0 until l.size()).map { l[it] } }

    /** Ce que Guidoigt parlera si la personne ne choisit rien : la langue du téléphone, ou l'anglais. */
    fun usual(): Tongue = spoken().firstNotNullOfOrNull { byCode(it.language) } ?: ENGLISH

    /** La langue du téléphone n'est pas l'une des siennes : c'est à la personne de choisir, dès le premier écran. */
    fun unsure(): Boolean = spoken().none { byCode(it.language) != null }

    /** À refaire quand la personne choisit une langue, ou change celle du téléphone. */
    fun load(ctx: Context) {
        val spoken = spoken()
        now = byCode(Prefs(ctx).tongue) ?: usual()
        phone = spoken.firstOrNull()?.let { byCode(it.language) }
        locale = spoken.firstOrNull { it.language == now.code && it.country in now.regions } ?: Locale.forLanguageTag(now.tag)
        country = try { ctx.getSystemService(TelephonyManager::class.java)?.run { simCountryIso.orEmpty().ifEmpty { networkCountryIso.orEmpty() } } } catch (_: Exception) { null }
            .orEmpty().ifEmpty { spoken.firstOrNull()?.country.orEmpty() }.ifEmpty { home(now.code) }.uppercase(Locale.ROOT)
    }

    /** La personne choisit sa langue. Null : de nouveau celle du téléphone. */
    fun choose(ctx: Context, t: Tongue?) {
        Prefs(ctx).tongue = t?.code.orEmpty()
        load(ctx)
        Speaker.refreshAll()
    }

    /** Les livres qui comptent pour reconnaître un bouton ou un danger : la langue du téléphone et celle de Guidoigt. Le français et l'anglais sont dans le code. */
    internal fun books(): List<Book> = listOfNotNull(phone, now).filter { it !== FRENCH }.distinct().map { it.book }

    /** Une majuscule au début. */
    fun cap(s: String): String = s.replaceFirstChar { it.titlecase(locale) }
}
