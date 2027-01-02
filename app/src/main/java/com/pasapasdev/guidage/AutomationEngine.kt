package com.pasapasdev.guidage

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Déclenche les automatisations « Quand… alors… » tant que le contrôle de l'écran est activé : batterie, chargeur, casque et Bluetooth, Wi-Fi,
 * messages et appels manqués, appli ouverte, sonnerie coupée, heure fixe. Aucune IA, et rien n'est retenu de ce qui passe.
 * [fire] reçoit la règle et, pour un message, son texte.
 */
class AutomationEngine(private val ctx: Context, private val fire: (Automations.Rule, String?) -> Unit) {

    companion object {
        @Volatile
        var instance: AutomationEngine? = null
            private set

        const val ACTION_ALARM = "com.pasapasdev.guidage.AUTOMATION_ALARM"
        const val EXTRA_ID = "automation_id"

        private val WIRED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
        /** La journée commence à 4 h : déverrouiller son téléphone à minuit et demi n'est pas le premier geste du matin. */
        private const val DAWN = 4L
        /** Une notification mise à jour arrive plusieurs fois. */
        private const val SAME_MS = 10_000L
        /** Un rappel que le téléphone éteint a laissé passer s'affiche encore pendant ce temps-là. */
        private const val MISSED_MS = 3 * 3_600_000L
        private const val DUE = "dus"
        private const val MORNING = "matin"
        /** Un lien, même écrit sans « https ». */
        private val LINK = Regex("https?://|www\\.|\\b[a-z0-9-]+\\.(?:com|fr|net|org|info|app|link|top|xyz|site|online|shop|me|co|io|ly)(?:/|\\b)", RegexOption.IGNORE_CASE)
        private val MISSED = Regex("\\bappels? (?:manques?|en absence)|\\bmissed (?:voice |video )?calls?\\b")
        private val PHONE = Regex("dialer|\\.phone$|telecom|incallui|contacts")
        private val CODE = Regex("(?<!\\d)\\d{3}[ -]?\\d{3}(?!\\d)|(?<!\\d)\\d{4,8}(?!\\d)|\\b[A-Z]-\\d{4,8}\\b")
        /** Un code arrive aussi sans ce mot : « utilise 482913 pour te connecter ». */
        private val CODE_WORDS = Regex("\\b(?:codes?|otp|2fa|verifi\\w*|verify\\w*|valid\\w*|confirmation|authenti\\w*|connexion|connecter|login|log in|sign in|signing in|securite|security|usage unique|one time|password|passcode|pin|cvv|identifiant|mot de passe|ne (?:le |la |les |jamais )?(?:partage|communique|donne|divulgue|transmet)\\w*|(?:don t|do not|never) (?:share|give|tell))\\b")

        /** Un code reçu, une banque, un soignant : ce message n'est ni lu à voix haute ni affiché par Guidâge. */
        internal fun private(ctx: Context, pkg: String, text: String): Boolean = AiRouter.isSensitive(ctx, text, pkg) || CODE.containsMatchIn(text) && AppCatalog.words(text).let { CODE_WORDS.containsMatchIn(it) || Guards.holds("code", it) }
    }

    private val main = Handler(Looper.getMainLooper())
    private var rules: List<Automations.Rule> = emptyList()
    private var started = false

    // États précédents : une règle ne se déclenche qu'au changement (pas à chaque mesure)
    private var lastLevel = -1
    private var lastPlugged: Boolean? = null
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var wifiUp: Boolean? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> plugged(true)
                Intent.ACTION_POWER_DISCONNECTED -> plugged(false)
                Intent.ACTION_USER_PRESENT -> { unlocked(); Reminders.look() }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> ringer(audio.ringerMode)
                // L'heure du téléphone a changé : « 8 h » n'est plus au même moment
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> scheduleAlarms()
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    if (level >= 0) battery(level * 100 / scale)
                }
            }
        }
    }

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            // Les appareils déjà connectés au démarrage arrivent aussi ici : on les ignore au premier appel
            if (!audioReady) { audioReady = true; return }
            added.forEach { d ->
                when (d.type) {
                    in WIRED -> each(Automations.Kind.HEADPHONES) { true }
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> {
                        each(Automations.Kind.BLUETOOTH) { true }
                        each(Automations.Kind.HEADPHONES) { true }
                    }
                }
            }
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = removed.forEach { d ->
            when (d.type) {
                in WIRED -> each(Automations.Kind.HEADPHONES_OFF) { true }
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> {
                    each(Automations.Kind.BLUETOOTH_OFF) { true }
                    each(Automations.Kind.HEADPHONES_OFF) { true }
                }
            }
        }
    }
    private var audioReady = false

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = main.post { wifi(true) }.let { }
        override fun onLost(network: Network) = main.post { wifi(false) }.let { }
    }

    fun start() {
        if (started) return
        started = true
        instance = this
        audioReady = false // le premier rappel liste de nouveau les appareils déjà branchés
        missed() // avant de poser les alarmes suivantes, qui effacent les heures d'avant
        reload()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ringer = audio.ringerMode
        try { ctx.registerReceiver(batteryReceiver, f) } catch (_: Exception) {}
        try { audio.registerAudioDeviceCallback(audioCallback, main) } catch (_: Exception) {}
        try {
            cm.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), netCallback)
        } catch (_: Exception) {}
    }

    fun stop() {
        if (!started) return
        started = false
        if (instance === this) instance = null
        exact.values.forEach { alarms.cancel(it) }; exact.clear()
        try { ctx.unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { audio.unregisterAudioDeviceCallback(audioCallback) } catch (_: Exception) {}
        try { cm.unregisterNetworkCallback(netCallback) } catch (_: Exception) {}
    }

    fun reload() {
        rules = Automations.all(ctx).filter { it.enabled }
        scheduleAlarms()
    }

    private inline fun each(kind: Automations.Kind, test: (Automations.Rule) -> Boolean) {
        rules.filter { it.kind == kind && now(it) && test(it) }.forEach { r -> main.post { fire(r, null) } }
    }

    /** Ce réflexe marche à cette heure-ci, et ce jour-ci. */
    private fun now(r: Automations.Rule, at: LocalDateTime = LocalDateTime.now()): Boolean = ReflexTime.within(r, at)

    private fun battery(level: Int) {
        val prev = lastLevel
        lastLevel = level
        if (prev < 0) return
        if (prev < 100 && level >= 100) each(Automations.Kind.BATTERY_FULL) { true }
        each(Automations.Kind.BATTERY_LOW) { r -> val t = r.param.toIntOrNull() ?: 20; prev >= t && level < t }
        each(Automations.Kind.BATTERY_ABOVE) { r -> val t = r.param.toIntOrNull() ?: 80; prev < t && level >= t }
    }

    private fun plugged(on: Boolean) {
        val prev = lastPlugged
        lastPlugged = on
        if (prev == on) return
        each(if (on) Automations.Kind.CHARGER_ON else Automations.Kind.CHARGER_OFF) { true }
    }

    private fun wifi(up: Boolean) {
        val prev = wifiUp
        wifiUp = up
        if (prev == null || prev == up) return // le premier état connu sert de point de départ
        each(if (up) Automations.Kind.WIFI_ON else Automations.Kind.WIFI_OFF) { true }
    }

    private var ringer = AudioManager.RINGER_MODE_NORMAL

    private fun ringer(mode: Int) {
        val before = ringer
        ringer = mode
        // Un réflexe qui vient de couper la sonnerie n'a pas à s'en étonner
        if (before == AudioManager.RINGER_MODE_NORMAL && mode != before && !RuleActions.justRang()) each(Automations.Kind.SILENT) { true }
    }

    /** La première fois de la journée, parmi les heures où le réflexe marche. Seul le jour est retenu, et seulement si un réflexe s'en sert. */
    private fun unlocked() {
        val mine = rules.filter { it.kind == Automations.Kind.UNLOCK }.ifEmpty { return }
        val day = LocalDateTime.now().minusHours(DAWN).toLocalDate().toString()
        val done = try { JSONObject(sp.getString(MORNING, "{}")!!) } catch (_: Exception) { JSONObject() }
        val first = mine.filter { now(it) && done.optString("${it.id}") != day }.ifEmpty { return }
        sp.edit().putString(MORNING, JSONObject(mine.associate { "${it.id}" to if (it in first) day else done.optString("${it.id}") }).toString()).apply()
        first.forEach { r -> main.post { fire(r, null) } }
    }

    /** L'appli à l'écran, pour n'agir qu'une fois quand elle s'ouvre. Rien d'autre n'en est gardé. */
    private var front = ""
    private val homes by lazy { AppLauncher(ctx).homes() }

    fun opened(pkg: String) {
        if (pkg == front || rules.none { it.kind == Automations.Kind.APP_OPENED }) return
        // Le clavier et le volet des notifications ne sont pas des applis : celle d'avant est toujours là
        val app = InstalledApps.of(ctx).byPackage(pkg)
        if (app == null && pkg !in homes) return
        front = pkg
        if (app != null) each(Automations.Kind.APP_OPENED) { named(it.param, app.label) }
    }

    private fun named(wanted: String, label: String) = TextUtil.norm(label).let { l -> TextUtil.norm(wanted).let { w -> l.isNotEmpty() && w.isNotEmpty() && (l.contains(w) || w.contains(l)) } }

    /** L'empreinte du dernier message de chaque réflexe, jamais ses mots. */
    private var heard = HashMap<Long, Pair<Int, Long>>()

    /** Notification reçue ([ControlService]). [title] : qui écrit. [missed] : Android dit que c'est un appel manqué. */
    fun notification(pkg: String, title: String, body: String, appLabel: String?, missed: Boolean = false) {
        val text = listOf(title, body).filter { it.isNotEmpty() }.joinToString(" : ")
        val call = missed || PHONE.containsMatchIn(pkg) && MISSED.containsMatchIn(TextUtil.norm(text))
        val message = Automations.isMessageApp(pkg)
        rules.filter { r ->
            when (r.kind) {
                Automations.Kind.MESSAGE_FROM -> !call && message && Automations.matchesSender(r.param, text)
                Automations.Kind.APP_NOTIFICATION -> named(r.param, appLabel.orEmpty())
                Automations.Kind.KEYWORD -> message && r.param.isNotBlank() && " ${TextUtil.norm(r.param)} " in " ${TextUtil.norm(text)} "
                Automations.Kind.MISSED_CALL -> call && (r.param.isEmpty() || Automations.matchesSender(r.param, text))
                // Une personne enregistrée écrit sous son nom, un inconnu sous son numéro
                Automations.Kind.UNKNOWN_LINK -> message && title.none { it.isLetter() } && title.count { it.isDigit() } >= 5 && LINK.containsMatchIn(body)
                else -> false
            }
        }.filter { now(it) }.forEach { r ->
            val at = System.currentTimeMillis()
            if (heard[r.id]?.let { it.first == text.hashCode() && at - it.second < SAME_MS } == true) return@forEach
            heard[r.id] = text.hashCode() to at
            val said = if (private(ctx, pkg, text)) tr("Je ne le lis pas à voix haute : il contient peut-être un code ou quelque chose de privé.") else text
            main.post { fire(r, said) }
        }
    }

    // ------------------------------------------------------------------ heure fixe

    private fun alarmIntent(id: Long): PendingIntent = PendingIntent.getBroadcast(
        ctx, (id % Int.MAX_VALUE).toInt(),
        Intent(ctx, AutomationAlarmReceiver::class.java).setAction(ACTION_ALARM).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private val alarms = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val sp = ctx.getSharedPreferences("automations", Context.MODE_PRIVATE)
    /** Quand chaque réflexe doit sonner. */
    private val due = HashMap<Long, Long>()
    private val exact = HashMap<Long, AlarmManager.OnAlarmListener>()

    /**
     * Sans l'autorisation des réveils, Android ne garde l'heure exacte que pour une appli sortie de l'économie de batterie, ou tant que le
     * téléphone est éveillé ([AlarmManager.OnAlarmListener]). Téléphone endormi, l'autre alarme peut avoir jusqu'à une heure de retard : la
     * première des deux l'emporte.
     */
    @SuppressLint("ScheduleExactAlarm", "MissingPermission")
    private fun scheduleAlarms() {
        val now = LocalDateTime.now()
        due.clear()
        Automations.all(ctx).filter { it.kind == Automations.Kind.TIME }.forEach { r ->
            val sleepy = alarmIntent(r.id)
            alarms.cancel(sleepy)
            exact.remove(r.id)?.let { alarms.cancel(it) }
            if (!r.enabled) return@forEach
            val at = ReflexTime.next(r, now.plusSeconds(5))?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: return@forEach
            due[r.id] = at
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, sleepy)
            } catch (_: SecurityException) {
                try { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, sleepy) } catch (_: Exception) {}
                val awake = AlarmManager.OnAlarmListener { alarm(r.id) }
                try { alarms.setExact(AlarmManager.RTC_WAKEUP, at, "guidage", awake, main); exact[r.id] = awake } catch (_: Exception) {}
            } catch (_: Exception) {}
        }
        // Gardé pour les rappels qu'un téléphone éteint aurait laissés passer
        sp.edit().putString(DUE, JSONObject(due.mapKeys { "${it.key}" }).toString()).apply()
    }

    /** Alarme reçue, de l'un ou l'autre côté. Celle qui arrive en second trouve le réflexe déjà réglé pour la fois d'après. */
    fun alarm(id: Long) {
        val at = due[id] ?: return
        if (System.currentTimeMillis() < at - 5_000L) return
        due.remove(id)
        val r = rules.firstOrNull { it.id == id } ?: return
        main.post { fire(r, null) }
        again(r)
    }

    /** La fois d'après. « Une seule fois » : c'est fait, le réflexe s'efface. */
    private fun again(r: Automations.Rule) = if (ReflexTime.next(r, LocalDateTime.now().plusSeconds(5)) == null) Automations.remove(ctx, r.id) else scheduleAlarms()

    /** Le téléphone était éteint, ou Android avait arrêté Guidâge : un rappel manqué de peu s'affiche avec son heure. */
    private fun missed() {
        val before = try { JSONObject(sp.getString(DUE, "{}")!!) } catch (_: Exception) { return }
        val now = System.currentTimeMillis()
        Automations.all(ctx).filter { it.enabled && it.kind == Automations.Kind.TIME }.forEach { r ->
            val at = before.optLong("${r.id}")
            if (at <= 0L || now - at !in 60_000L..MISSED_MS) return@forEach
            r.actions.forEach { c -> when (val d = RuleActions.parse(ctx, c)) { is RuleActions.Do.Show -> Reminders.add(ctx, d.text, at = at); is RuleActions.Do.Guide -> Reminders.add(ctx, Lang.cap(d.goal), d.goal, at); else -> {} } }
            if (ReflexTime.next(r, LocalDateTime.now()) == null) Automations.remove(ctx, r.id)
        }
    }
}

/** Heure fixe atteinte : transmise au moteur s'il tourne. */
class AutomationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AutomationEngine.ACTION_ALARM) return
        AutomationEngine.instance?.alarm(intent.getLongExtra(AutomationEngine.EXTRA_ID, -1))
    }
}
