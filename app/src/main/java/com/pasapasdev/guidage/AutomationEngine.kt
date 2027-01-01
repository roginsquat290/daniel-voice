package com.pasapasdev.guidage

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
import java.util.Calendar

/**
 * Déclenche les automatisations « Quand… alors… » tant que le contrôle de l'écran est activé :
 * batterie, chargeur, casque et Bluetooth, Wi-Fi, messages reçus, heure fixe.
 * [fire] reçoit la règle et, pour un message, son texte.
 */
class AutomationEngine(private val ctx: Context, private val fire: (Automations.Rule, String?) -> Unit) {

    companion object {
        @Volatile
        var instance: AutomationEngine? = null
            private set

        const val ACTION_ALARM = "com.pasapasdev.guidage.AUTOMATION_ALARM"
        const val EXTRA_ID = "automation_id"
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
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET ->
                        each(Automations.Kind.HEADPHONES) { true }
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> {
                        each(Automations.Kind.BLUETOOTH) { true }
                        each(Automations.Kind.HEADPHONES) { true }
                    }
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
        reload()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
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
        try { ctx.unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { audio.unregisterAudioDeviceCallback(audioCallback) } catch (_: Exception) {}
        try { cm.unregisterNetworkCallback(netCallback) } catch (_: Exception) {}
    }

    fun reload() {
        rules = Automations.all(ctx).filter { it.enabled }
        scheduleAlarms()
    }

    private inline fun each(kind: Automations.Kind, test: (Automations.Rule) -> Boolean) {
        rules.filter { it.kind == kind && test(it) }.forEach { r -> main.post { fire(r, null) } }
    }

    private fun battery(level: Int) {
        val prev = lastLevel
        lastLevel = level
        if (prev < 0) return
        if (prev < 100 && level >= 100) each(Automations.Kind.BATTERY_FULL) { true }
        each(Automations.Kind.BATTERY_LOW) { r -> val t = r.param.toIntOrNull() ?: 20; prev >= t && level < t }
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

    /** Notification reçue ([ControlService]). */
    fun notification(pkg: String, text: String, appLabel: String?) {
        rules.forEach { r ->
            when (r.kind) {
                Automations.Kind.MESSAGE_FROM -> if (Automations.isMessageApp(pkg) && Automations.matchesSender(r.param, text)) main.post { fire(r, text) }
                Automations.Kind.APP_NOTIFICATION -> {
                    val label = TextUtil.norm(appLabel ?: "")
                    val want = TextUtil.norm(r.param)
                    if (label.isNotEmpty() && (label.contains(want) || want.contains(label))) main.post { fire(r, text) }
                }
                else -> {}
            }
        }
    }

    // ------------------------------------------------------------------ heure fixe

    private fun alarmIntent(id: Long): PendingIntent = PendingIntent.getBroadcast(
        ctx, (id % Int.MAX_VALUE).toInt(),
        Intent(ctx, AutomationAlarmReceiver::class.java).setAction(ACTION_ALARM).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun scheduleAlarms() {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        Automations.all(ctx).filter { it.kind == Automations.Kind.TIME }.forEach { r ->
            val pi = alarmIntent(r.id)
            am.cancel(pi)
            if (!r.enabled) return@forEach
            val (h, m) = r.param.split(':').map { it.toInt() }
            val c = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis() + 5_000) add(Calendar.DAY_OF_YEAR, 1)
            }
            // Heure approximative (quelques minutes près) : pas besoin d'autorisation d'alarme exacte
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi) } catch (_: Exception) {}
        }
    }

    /** Alarme reçue par [AutomationAlarmReceiver]. */
    fun alarm(id: Long) {
        rules.firstOrNull { it.id == id && it.kind == Automations.Kind.TIME }?.let { r -> main.post { fire(r, null) } }
        scheduleAlarms() // le lendemain
    }
}

/** Heure fixe atteinte : transmise au moteur s'il tourne. */
class AutomationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AutomationEngine.ACTION_ALARM) return
        AutomationEngine.instance?.alarm(intent.getLongExtra(AutomationEngine.EXTRA_ID, -1))
    }
}
