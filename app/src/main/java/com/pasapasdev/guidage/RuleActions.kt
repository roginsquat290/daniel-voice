package com.pasapasdev.guidage

import android.app.NotificationManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.text.format.DateFormat
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ce qu'un réflexe sait faire, en plus de prévenir et de lire un message. Une liste courte et sûre : rien n'envoie, ne paie ni ne supprime.
 * Comprendre la phrase est pur (RuleActionsTest) ; une action inconnue est refusée à la création, pas le jour où elle devait servir.
 */
object RuleActions {

    sealed interface Do {
        data object Play : Do
        data object Pause : Do
        data class Ring(val mode: Int) : Do
        data class Quiet(val on: Boolean) : Do
        data class Volume(val percent: Int) : Do
        data class Torch(val on: Boolean) : Do
        data class Tell(val what: What) : Do
        /** Une phrase à dire telle quelle. */
        data class Speak(val text: String) : Do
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
    private val SPEAK = Regex("(?:dis|rappelle|annonce)(?: moi)? (?:de |d |que )?(.+)")
    /** Une phrase à dire, écrite dans une autre langue ([Reflexes]). */
    internal const val SAY = "dis:"
    private val OPEN = Regex("(?:ouvre|lance|demarre)(?: moi)?(?: l application| l appli)? (.+)")
    private val REDO = Regex("(?:refais|fais|rejoue)(?: moi)?(?: le tour de main)? (.+)")

    /** [command] : sans accents ni majuscules ([Automations.parse]). [knack] : le tour de main de ce nom, s'il existe ; [app] : l'appli installée. */
    fun parse(command: String, knack: (String) -> String?, app: (String) -> String?): Do? {
        val n = command.trim()
        if (n.startsWith(SAY)) return Do.Speak(n.removePrefix(SAY).trim())
        knack(n)?.let { return Do.Redo(it) }
        VOLUME.matchEntire(n)?.let { m -> return m.groupValues[1].toInt().takeIf { it <= 100 }?.let { Do.Volume(it) } }
        return when {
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
            else -> REDO.matchEntire(n)?.let { knack(it.groupValues[1]) }?.let { Do.Redo(it) }
                ?: OPEN.matchEntire(n)?.let { app(it.groupValues[1]) }?.let { Do.Open(it) }
                ?: SPEAK.matchEntire(n)?.let { Do.Speak(it.groupValues[1]) }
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
            is Do.Ring -> { audio.ringerMode = d.mode; true }
            is Do.Quiet -> { ctx.getSystemService(NotificationManager::class.java).setInterruptionFilter(if (d.on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL); true }
            is Do.Volume -> { audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * d.percent / 100, AudioManager.FLAG_SHOW_UI); true }
            is Do.Torch -> torch(ctx, d.on)
            is Do.Tell -> { Say.tell(ctx, text(ctx, d.what)); true }
            is Do.Speak -> { Say.tell(ctx, Lang.cap(d.text) + "."); true }
            is Do.Open -> AppLauncher(ctx).run { find(d.app)?.let { launch(it) } == true }
            is Do.Redo -> Knacks(ctx).find(d.knack)?.let { Gestures.replay(ctx, it); true } == true
        }
    } catch (_: Exception) {
        false
    }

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
