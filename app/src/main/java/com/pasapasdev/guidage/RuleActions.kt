package com.pasapasdev.guidage

import android.app.NotificationManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ce qu'un réflexe sait faire, en plus de prévenir et de lire un message. Une liste sûre : rien n'envoie, ne paie ni ne supprime. Pour écrire
 * à quelqu'un ou l'appeler, un réflexe propose un pas à pas, et c'est la personne qui touche « Envoyer ».
 * Comprendre la phrase est pur (RuleActionsTest) ; une action inconnue est refusée à la création, pas le jour où elle devait servir.
 */
object RuleActions {

    sealed interface Do {
        data object Play : Do
        data object Pause : Do
        data class Ring(val mode: Int) : Do
        data class Quiet(val on: Boolean) : Do
        /** [ring] : la sonnerie. Sinon, la musique et les vidéos. */
        data class Volume(val percent: Int, val ring: Boolean = false) : Do
        data class Torch(val on: Boolean) : Do
        data class Tell(val what: What) : Do
        /** Une phrase à dire telle quelle. */
        data class Speak(val text: String) : Do
        /** Un rappel en grand, qui reste jusqu'à « C'est fait » ([Reminders]). */
        data class Show(val text: String) : Do
        /** Le même rappel, qui propose de montrer comment faire, geste après geste. */
        data class Guide(val goal: String) : Do
        data class Open(val app: String) : Do
        /** Un tour de main, par son nom. */
        data class Redo(val knack: String) : Do
    }

    /** Ce que l'on peut demander, avec les mots à écrire. */
    val KNOWN: List<String> get() = listOf(
        tr("préviens-moi, lis-moi le message"), tr("dis-moi l'heure, la date ou la batterie"), tr("dis-moi de prendre mon parapluie (ta phrase)"),
        tr("ouvre Spotify (le nom d'une appli)"), tr("mets de la musique, coupe la musique"), tr("mets le silencieux, le vibreur, remets le son"),
        tr("active ou désactive Ne pas déranger"), tr("mets le volume à 30"), tr("allume ou éteins la lampe"), tr("fais (le nom d'un tour de main)")
    )

    enum class What { TIME, DATE, BATTERY }

    private val PLAY = Regex("(?:mets|lance|joue|demarre|remets|relance)(?: moi)?(?: de)?(?: la| ma)? (?:musique|playlist)")
    private val PAUSE = Regex("(?:coupe|arrete|stoppe|mets en pause)(?: la| ma)? musique|mets la musique en pause")
    private val SILENT = Regex("(?:(?:mets(?: toi)?|passe)(?: le telephone)?(?: en| le)? ?(?:mode )?|active le mode )silencieux|coupe (?:le son|la sonnerie)")
    private val VIBRATE = Regex("(?:(?:mets(?: toi)?|passe)(?: le telephone)?(?: en| le)? ?(?:mode )?|active le (?:mode )?)vibreur")
    private val NORMAL = Regex("(?:remets|active|retablis|mets)(?: le son| la sonnerie)|(?:desactive|enleve|coupe) le (?:mode )?(?:silencieux|vibreur)")
    private val QUIET_ON = Regex("(?:active|mets|passe)(?: le| en)?(?: mode)? ne pas deranger")
    private val QUIET_OFF = Regex("(?:desactive|coupe|enleve)(?: le)?(?: mode)? ne pas deranger")
    private val VOLUME = Regex("(?:mets|regle|baisse|monte|augmente)(?: le)? (?:volume|son) a (\\d{1,3})(?: pour ?cents?)?")
    private val TORCH_ON = Regex("(?:allume|active|mets)(?: la| ma)? (?:lampe(?: torche)?|torche|lumiere)")
    private val TORCH_OFF = Regex("(?:eteins|coupe|desactive)(?: la| ma)? (?:lampe(?: torche)?|torche|lumiere)")
    private val TIME = Regex("(?:dis|donne|annonce)(?: moi)? (?:l )?(?:heure|quelle heure il est)")
    private val DATE = Regex("(?:dis|donne|annonce)(?: moi)? (?:la date|quel jour on est|le jour)")
    private val BATTERY = Regex("(?:dis|donne|annonce)(?: moi)? (?:le niveau de (?:la |ma )?batterie|(?:la |ma )batterie)")
    private val RING = Regex("(?:mets|regle|baisse|monte|augmente)(?: le volume de)? la sonnerie (?:a (\\d{1,3})(?: pour ?cents?)?|au max(?:imum)?|a fond)")
    private val LOUDEST = Regex("(?:mets|regle|monte|augmente)(?: le)? (?:volume|son) (?:au max(?:imum)?|a fond)")
    private val REMIND = Regex("(?:rappelle|rappelez)(?: moi)?(?: de| d| que| qu)? (.+)|fais(?: moi)? penser (?:a|au|aux|de|d|que) (.+)|(?:previens|avertis)(?: moi)? (?:de|d|que|qu) (.+)|affiche(?: moi)?(?: en grand)? (.+)")
    private val SPEAK = Regex("(?:dis|annonce)(?: moi)? (?:de |d |que |qu )?(.+)")
    private val GUIDE = Regex("(?:montre|explique)(?: moi)? comment (.+)|guide(?: moi)? pour (.+)|aide(?: moi)? a (.+)|propose(?: moi)? (?:de |d )(.+)")
    private val OPEN = Regex("(?:ouvre|lance|demarre)(?: moi)?(?: l application| l appli)? (.+)")
    private val REDO = Regex("(?:refais|fais|rejoue)(?: moi)?(?: le tour de main)? (.+)")

    /** Ce qui suit est à dire, à rappeler ou à montrer, mot pour mot : ce n'est plus une phrase à comprendre. */
    internal const val SAY = "dis:"
    internal const val SHOW = "affiche:"
    internal const val GUIDANCE = "montre:"
    private val WORDS = listOf(SAY, SHOW, GUIDANCE)

    /** [knack] : le tour de main de ce nom, s'il existe ; [app] : l'appli installée. */
    fun parse(command: String, knack: (String) -> String?, app: (String) -> String?): Do? {
        val c = command.trim()
        WORDS.firstOrNull { c.startsWith(it) }?.let { w -> return c.removePrefix(w).trim().ifEmpty { null }?.let { t -> when (w) { SAY -> Do.Speak(t); SHOW -> Do.Show(t); else -> Do.Guide(t) } } }
        val f = Folded(c)
        knack(f.text)?.let { return Do.Redo(it) }
        fixed(f.text)?.let { return it }
        fun words(r: Regex) = said(r, f)
        return words(REDO)?.let(knack)?.let { Do.Redo(it) }
            ?: words(OPEN)?.let(app)?.let { Do.Open(it) }
            ?: words(REMIND)?.let { Do.Show(it) }
            ?: words(GUIDE)?.let { Do.Guide(it) }
            ?: words(SPEAK)?.let { Do.Speak(it) }
    }

    /** Ce que [r] attrape dans la phrase, avec ses vrais mots. */
    private fun said(r: Regex, f: Folded): String? = r.matchEntire(f.text)?.groups?.drop(1)?.firstNotNullOfOrNull { it }?.let { f.words(it.range) }

    /** Une action qui n'a besoin d'aucun nom. */
    private fun fixed(n: String): Do? {
        VOLUME.matchEntire(n)?.let { m -> return m.groupValues[1].toInt().takeIf { it <= 100 }?.let { Do.Volume(it) } }
        RING.matchEntire(n)?.let { m -> return (m.groupValues[1].toIntOrNull() ?: 100).takeIf { it <= 100 }?.let { Do.Volume(it, ring = true) } }
        return when {
            LOUDEST.matches(n) -> Do.Volume(100)
            PLAY.matches(n) -> Do.Play
            PAUSE.matches(n) -> Do.Pause
            SILENT.matches(n) -> Do.Ring(AudioManager.RINGER_MODE_SILENT)
            VIBRATE.matches(n) -> Do.Ring(AudioManager.RINGER_MODE_VIBRATE)
            NORMAL.matches(n) -> Do.Ring(AudioManager.RINGER_MODE_NORMAL)
            QUIET_ON.matches(n) -> Do.Quiet(true)
            QUIET_OFF.matches(n) -> Do.Quiet(false)
            TORCH_ON.matches(n) -> Do.Torch(true)
            TORCH_OFF.matches(n) -> Do.Torch(false)
            TIME.matches(n) -> Do.Tell(What.TIME)
            DATE.matches(n) -> Do.Tell(What.DATE)
            BATTERY.matches(n) -> Do.Tell(What.BATTERY)
            else -> null
        }
    }

    // ------------------------------------------------------------------ garder l'action avec ses vrais mots

    /** L'action écrite en français, telle qu'elle se garde : ce qui est à dire, à rappeler ou à ouvrir y est mot pour mot. */
    private fun exact(written: String): String {
        val f = Folded(written)
        if (fixed(f.text) != null) return f.text
        fun words(r: Regex) = said(r, f)
        return words(REDO)?.let { "fais $it" } ?: words(OPEN)?.let { "ouvre $it" }
            ?: words(REMIND)?.let { SHOW + Lang.cap(it) } ?: words(GUIDE)?.let { GUIDANCE + it } ?: words(SPEAK)?.let { SAY + Lang.cap(it) } ?: written
    }

    private val THEN = Regex("(?i),? (?:et )?(?:puis|ensuite) |,? et |, ")

    /** « Coupe la musique puis allume la lampe » : deux actions. « Rappelle-moi mes clés et mon badge » n'en est qu'une. */
    internal fun split(written: String): List<String> {
        val parts = written.split(THEN).filter { it.isNotBlank() }
        return if (parts.size in 2..Automations.MOST_ACTIONS && parts.all { LED.containsMatchIn(Folded(it).text) } && distinct(parts.map { exact(it) })) parts.map { exact(it) } else listOf(exact(written))
    }
    private val LED = Regex("^(?:mets|met|lance|joue|demarre|remets|relance|coupe|arrete|stoppe|passe|active|desactive|retablis|enleve|regle|baisse|monte|augmente|allume|eteins|dis|donne|annonce|rappelle|ouvre|affiche|montre|refais)\\b")

    /** Ces morceaux sont autant d'actions. Après un texte libre, « et » en fait partie : « rappelle-moi de sortir et fermer la porte ». */
    internal fun distinct(commands: List<String?>): Boolean = commands.withIndex().all { (i, c) ->
        val d = c?.let { parse(it, { null }, { a -> a }) }
        d != null && (i == commands.lastIndex || d !is Do.Speak && d !is Do.Show && d !is Do.Guide)
    }

    /** Ce que fait cette action, à la première personne : « je mets de la musique ». Null : Guidâge ne sait plus la faire. */
    fun say(command: String): String? = Folded(command).text.let { all -> parse(command, { k -> k.takeIf { Folded(it).text != all } }, { it }) }?.let { d ->
        when (d) {
            Do.Play -> tr("je mets de la musique")
            Do.Pause -> tr("je coupe la musique")
            is Do.Ring -> when (d.mode) { AudioManager.RINGER_MODE_SILENT -> tr("je mets le téléphone en silencieux"); AudioManager.RINGER_MODE_VIBRATE -> tr("je mets le téléphone en vibreur"); else -> tr("je remets la sonnerie") }
            is Do.Quiet -> if (d.on) tr("j'active « {0} »", sys("Ne pas déranger")) else tr("je désactive « {0} »", sys("Ne pas déranger"))
            is Do.Volume -> if (d.ring) tr("je mets la sonnerie à {0}\u00A0%", d.percent) else tr("je mets le volume à {0}\u00A0%", d.percent)
            is Do.Torch -> if (d.on) tr("j'allume la lampe") else tr("j'éteins la lampe")
            is Do.Tell -> when (d.what) { What.TIME -> tr("je te dis l'heure"); What.DATE -> tr("je te dis la date"); What.BATTERY -> tr("je te dis le niveau de la batterie") }
            is Do.Speak -> tr("je dis : « {0} »", d.text)
            is Do.Show -> tr("je te le rappelle en grand : « {0} »", d.text)
            is Do.Guide -> tr("je te propose de te montrer : « {0} »", d.goal)
            is Do.Open -> tr("j'ouvre {0}", d.app)
            is Do.Redo -> tr("je refais « {0} »", d.knack)
        }
    }

    fun parse(ctx: Context, command: String): Do? = parse(command, { Knacks(ctx).find(it)?.name }, { AppLauncher(ctx).find(it)?.label })

    /** Il faut d'abord l'accès « Ne pas déranger » d'Android : à demander quand l'utilisateur crée la règle, pas quand elle se déclenche. */
    fun needsQuietAccess(ctx: Context, d: Do): Boolean =
        (d is Do.Quiet || d is Do.Ring && d.mode != AudioManager.RINGER_MODE_VIBRATE) && !ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    /** Fait l'action. Faux : Android l'a refusée. */
    fun run(ctx: Context, d: Do): Boolean = try {
        val audio = ctx.getSystemService(AudioManager::class.java)
        fun key(code: Int) { audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
        when (d) {
            Do.Play -> { key(KeyEvent.KEYCODE_MEDIA_PLAY); true }
            Do.Pause -> { key(KeyEvent.KEYCODE_MEDIA_PAUSE); true }
            is Do.Ring -> { rang = SystemClock.uptimeMillis(); audio.ringerMode = d.mode; true }
            is Do.Quiet -> { rang = SystemClock.uptimeMillis(); ctx.getSystemService(NotificationManager::class.java).setInterruptionFilter(if (d.on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL); true }
            is Do.Volume -> (if (d.ring) AudioManager.STREAM_RING else AudioManager.STREAM_MUSIC).let { s -> audio.setStreamVolume(s, audio.getStreamMaxVolume(s) * d.percent / 100, AudioManager.FLAG_SHOW_UI); true }
            is Do.Torch -> torch(ctx, d.on)
            is Do.Tell -> { Say.tell(ctx, text(ctx, d.what)); true }
            is Do.Speak -> { Say.tell(ctx, Lang.cap(d.text).let { if (it.last() in TextUtil.ENDS) it else "$it." }); true }
            is Do.Show -> { Reminders.add(ctx, d.text); true }
            is Do.Guide -> { Reminders.add(ctx, Lang.cap(d.goal), goal = d.goal); true }
            is Do.Open -> AppLauncher(ctx).run { find(d.app)?.let { launch(it) } == true }
            is Do.Redo -> Knacks(ctx).find(d.knack)?.let { Gestures.replay(ctx, it); true } == true
        }
    } catch (_: Exception) {
        false
    }

    /** Un réflexe vient de changer la sonnerie ([Automations.Kind.SILENT]). */
    fun justRang(): Boolean = SystemClock.uptimeMillis() - rang < 3_000L
    private var rang = -3_000L

    private fun torch(ctx: Context, on: Boolean): Boolean {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return false
        cm.setTorchMode(id, on)
        return true
    }

    private fun text(ctx: Context, what: What): String = when (what) {
        What.TIME -> Automations.timeText(SimpleDateFormat("HH:mm", Locale.ROOT).format(Date()))
        What.DATE -> if (Lang.french) "Nous sommes le " + SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(Date()) + "."
            else tr("Nous sommes : {0}.", SimpleDateFormat(DateFormat.getBestDateTimePattern(Lang.locale, "EEEEdMMMM"), Lang.locale).format(Date()))
        What.BATTERY -> tr("Batterie à {0} pour cent.", ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
    }
}
