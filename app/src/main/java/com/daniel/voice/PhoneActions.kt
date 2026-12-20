package com.daniel.voice

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SmsManager
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Actions « système » qui ne passent pas par l'écran : appels, SMS, volume, lampe, réglages… */
class PhoneActions(private val context: Context) {

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /**
     * Lance une activité. On passe par le service d'accessibilité quand il tourne, car Android
     * autorise alors l'ouverture d'écrans depuis l'arrière-plan.
     */
    fun start(intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ctx: Context = ControlService.instance ?: context
        return try {
            ctx.startActivity(intent); true
        } catch (_: Exception) {
            false
        }
    }

    private fun has(perm: String) =
        context.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------- contacts / appels / SMS

    data class Contact(val name: String, val number: String)

    fun findContact(spoken: String): Contact? {
        if (!has(Manifest.permission.READ_CONTACTS)) return null
        val cr = context.contentResolver
        val c = cr.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ), null, null, null
        ) ?: return null
        var best: Contact? = null
        var bestScore = 0
        c.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: continue
                val num = it.getString(1) ?: continue
                val s = TextUtil.matchScore(spoken, name)
                if (s > bestScore) {
                    bestScore = s; best = Contact(name, num)
                }
            }
        }
        return if (bestScore >= 60) best else null
    }

    /** Renvoie un numéro si ce qui a été dit ressemble à un numéro de téléphone. */
    fun asPhoneNumber(spoken: String): String? {
        val digits = spoken.filter { it.isDigit() || it == '+' }
        return if (digits.count { it.isDigit() } >= 3) digits else null
    }

    fun call(number: String): Boolean {
        val uri = Uri.parse("tel:" + Uri.encode(number))
        return if (has(Manifest.permission.CALL_PHONE)) start(Intent(Intent.ACTION_CALL, uri))
        else start(Intent(Intent.ACTION_DIAL, uri))
    }

    fun sendSms(number: String, text: String): Boolean {
        if (!has(Manifest.permission.SEND_SMS)) {
            return start(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", text))
        }
        return try {
            val sms: SmsManager = if (Build.VERSION.SDK_INT >= 31)
                context.getSystemService(SmsManager::class.java)
            else @Suppress("DEPRECATION") SmsManager.getDefault()
            val parts = sms.divideMessage(text)
            sms.sendMultipartTextMessage(number, null, parts, null, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun answerCall(): Boolean = mediaKey(KeyEvent.KEYCODE_HEADSETHOOK)

    // ------------------------------------------------------------- son

    fun volume(up: Boolean, steps: Int = 2) {
        repeat(steps) {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
        }
    }

    fun setVolumePercent(p: Int) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (max * p.coerceIn(0, 100) / 100), AudioManager.FLAG_SHOW_UI)
    }

    fun mute(on: Boolean) {
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
            AudioManager.FLAG_SHOW_UI
        )
    }

    /** Mode silencieux / vibreur / normal. Renvoie false s'il faut l'autorisation « Ne pas déranger ». */
    fun ringerMode(mode: Int): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mode == AudioManager.RINGER_MODE_SILENT && !nm.isNotificationPolicyAccessGranted) {
            start(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return false
        }
        return try {
            audio.ringerMode = mode; true
        } catch (_: SecurityException) {
            start(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); false
        }
    }

    fun doNotDisturb(on: Boolean): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            start(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return false
        }
        nm.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return true
    }

    fun mediaKey(code: Int): Boolean {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return true
    }

    // ------------------------------------------------------------- lampe torche, luminosité

    fun torch(on: Boolean): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cm.setTorchMode(id, on); true
        } catch (_: Exception) {
            false
        }
    }

    /** Luminosité 0..100. Demande l'autorisation « Modifier les paramètres système » si besoin. */
    fun brightness(percent: Int): Boolean {
        if (!Settings.System.canWrite(context)) {
            start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName)))
            return false
        }
        Settings.System.putInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        Settings.System.putInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (percent.coerceIn(0, 100) * 255 / 100)
        )
        return true
    }

    fun autoBrightness(): Boolean {
        if (!Settings.System.canWrite(context)) return brightness(50)
        Settings.System.putInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        )
        return true
    }

    // ------------------------------------------------------------- réglages

    /** Depuis Android 10 les applis ne peuvent plus couper le Wi-Fi elles-mêmes : on ouvre le panneau. */
    fun wifiPanel() = start(
        if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)
    )

    fun internetPanel() = start(
        if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        else Intent(Settings.ACTION_WIRELESS_SETTINGS)
    )

    fun bluetoothSettings() = start(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    fun volumePanel() = start(
        if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_VOLUME) else Intent(Settings.ACTION_SOUND_SETTINGS)
    )

    fun openSettings(which: String?): Boolean {
        val action = when (TextUtil.norm(which ?: "")) {
            "wifi", "wi fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "son", "sons", "sonnerie" -> Settings.ACTION_SOUND_SETTINGS
            "affichage", "ecran", "luminosite" -> Settings.ACTION_DISPLAY_SETTINGS
            "batterie" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "applications", "applis" -> Settings.ACTION_APPLICATION_SETTINGS
            "localisation", "gps", "position" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "accessibilite" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "date", "heure" -> Settings.ACTION_DATE_SETTINGS
            "langue", "langues" -> Settings.ACTION_LOCALE_SETTINGS
            "securite" -> Settings.ACTION_SECURITY_SETTINGS
            "stockage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "reseau", "donnees mobiles", "donnees" -> Settings.ACTION_WIRELESS_SETTINGS
            "mode avion", "avion" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "notifications" -> if (Build.VERSION.SDK_INT >= 26) Settings.ACTION_APP_NOTIFICATION_SETTINGS else Settings.ACTION_SETTINGS
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val i = Intent(action)
        if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) {
            i.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        return start(i) || start(Intent(Settings.ACTION_SETTINGS))
    }

    // ------------------------------------------------------------- horloge

    fun setAlarm(hour: Int, minute: Int, label: String? = null): Boolean = start(
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .apply { label?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) } }
    )

    fun setTimer(seconds: Int): Boolean = start(
        Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    )

    fun showAlarms(): Boolean = start(Intent(AlarmClock.ACTION_SHOW_ALARMS))

    fun timeText(): String =
        "Il est " + SimpleDateFormat("H 'heures' mm", Locale.FRENCH).format(Date())

    fun dateText(): String =
        "Nous sommes le " + SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRENCH).format(Date())

    fun batteryText(): String {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = bm.isCharging
        return "Batterie à $level pour cent" + if (charging) ", en charge" else ""
    }

    // ------------------------------------------------------------- web, cartes, médias

    fun webSearch(q: String): Boolean =
        start(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", q)) ||
            start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))))

    fun openUrl(url: String): Boolean {
        val u = if (url.startsWith("http")) url else "https://$url"
        return start(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
    }

    fun navigate(place: String): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place)))) ||
            start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))))

    fun showOnMap(place: String): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))))

    fun camera(video: Boolean = false): Boolean = start(
        Intent(if (video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    )

    fun playMusic(query: String): Boolean = start(
        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(android.app.SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
    ) || start(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query)))
    )

    fun youtube(query: String): Boolean = start(
        Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", query)
    ) || start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))))

    fun shareText(text: String): Boolean = start(
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
    )
}
