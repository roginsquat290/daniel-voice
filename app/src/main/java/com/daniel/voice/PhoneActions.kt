package com.daniel.voice

import android.Manifest
import android.app.NotificationManager
import android.app.SearchManager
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
import android.provider.CallLog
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

    val canReadContacts: Boolean get() = has(Manifest.permission.READ_CONTACTS)
    /** Un SMS part tout seul ; sinon il s'ouvre écrit dans l'appli de messages, et l'utilisateur touche « Envoyer ». */
    val canSendSms: Boolean get() = has(Manifest.permission.SEND_SMS)

    fun findContact(spoken: String): Contact? = findContacts(spoken).firstOrNull()

    /** Les contacts qui répondent le mieux à ce nom : plusieurs quand on ne peut pas choisir (deux « Paul »). Un numéro par personne, le mobile d'abord. */
    fun findContacts(spoken: String): List<Contact> {
        if (!canReadContacts) return emptyList()
        val cr = context.contentResolver
        val c = cr.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY
            ), null, null, null
        ) ?: return emptyList()
        class Found(val contact: Contact, val score: Int, val rank: Int)
        val found = mutableListOf<Found>()
        c.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: continue
                val num = it.getString(1) ?: continue
                val s = TextUtil.matchScore(spoken, name)
                if (s >= 60) found.add(Found(Contact(name, num), s, if (it.getInt(3) != 0) 0 else if (it.getInt(2) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE) 1 else 2))
            }
        }
        val best = found.maxOfOrNull { it.score } ?: return emptyList()
        return found.filter { it.score == best }.sortedBy { it.rank }.distinctBy { it.contact.name }.map { it.contact }
    }

    /** La liste des appels, dans l'appli Téléphone : Daniel ne la lit pas. */
    fun callHistory(): Boolean = start(Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE)) || start(Intent(Intent.ACTION_DIAL))

    /** Le nom sous lequel ce numéro est enregistré, si les contacts sont accessibles. */
    fun nameOf(number: String): String? {
        if (!canReadContacts) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return try {
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: Exception) {
            null
        }
    }

    /** Renvoie un numéro si ce qui a été dit ressemble à un numéro de téléphone (« le 15 » compris). */
    fun asPhoneNumber(spoken: String): String? {
        val digits = spoken.filter { it.isDigit() || it == '+' }
        return if (digits.count { it.isDigit() } >= 3 || digits in EMERGENCY) digits else null
    }

    /** Un numéro d'urgence s'affiche dans le téléphone, prêt à être composé : Android réserve à l'utilisateur le geste d'appeler. */
    fun call(number: String): Boolean {
        val uri = Uri.parse("tel:" + Uri.encode(number))
        return if (has(Manifest.permission.CALL_PHONE) && number !in EMERGENCY) start(Intent(Intent.ACTION_CALL, uri))
        else start(Intent(Intent.ACTION_DIAL, uri))
    }

    /** SMS parti ; seulement écrit dans l'appli de messages (pas d'autorisation, ou envoi impossible) ; ou raté. */
    enum class Sms { SENT, READY, FAILED }

    fun sendSms(number: String, text: String): Sms {
        fun prepare() = if (start(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", text))) Sms.READY else Sms.FAILED
        if (!canSendSms) return prepare()
        return try {
            val sms: SmsManager = if (Build.VERSION.SDK_INT >= 31)
                context.getSystemService(SmsManager::class.java)
            else @Suppress("DEPRECATION") SmsManager.getDefault()
            val parts = sms.divideMessage(text)
            sms.sendMultipartTextMessage(number, null, parts, null, null)
            Sms.SENT
        } catch (_: Exception) {
            prepare()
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

    /** L'appli de fichiers du téléphone. false avant Android 10, ou s'il n'y en a pas. */
    fun openFiles(): Boolean = Build.VERSION.SDK_INT >= 29 && start(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_FILES))

    /** L'écran d'Android qui compte les données de chaque appli. */
    fun dataUsage(): Boolean = (Build.VERSION.SDK_INT >= 28 && start(Intent(Settings.ACTION_DATA_USAGE_SETTINGS))) || start(Intent(Settings.ACTION_WIRELESS_SETTINGS))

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

    /** « cherche … sur Firefox » : la recherche internet, dans ce navigateur. */
    fun webSearchWith(browser: String, q: String): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))).setPackage(browser)) || webSearch(q)

    private val installed get() = InstalledApps.of(context)

    /**
     * Ouvre une adresse : dans l'appli installée qui sait l'ouvrir s'il y en a une, sinon dans le navigateur.
     * [forceBrowser] : l'utilisateur a clairement demandé le site, on n'ouvre pas l'appli à la place ; dans [browser] s'il l'a nommé.
     */
    fun openUrl(url: String, forceBrowser: Boolean = false, browser: String? = null): Boolean {
        val uri = Uri.parse(if (url.startsWith("http", ignoreCase = true)) url else "https://$url")
        if (forceBrowser) {
            // Sans viser le navigateur, Android ouvrirait quand même l'appli liée à ce site
            (browser ?: installed.browser())?.let { if (start(Intent(Intent.ACTION_VIEW, uri).setPackage(it))) return true }
            return start(Intent(Intent.ACTION_VIEW, uri))
        }
        if (installed.openersOf(uri).any { start(Intent(Intent.ACTION_VIEW, uri).setPackage(it)) }) return true
        // Page d'accueil d'un service dont l'appli est là, mais qui n'ouvre pas ses propres liens : l'appli elle-même
        if (uri.path.orEmpty().trim('/').isEmpty() && uri.query == null) {
            AppCatalog.byUrl(uri.toString())?.let { installed.forService(it) }?.let { installed.launchIntent(it) }?.let { if (start(it)) return true }
        }
        return start(Intent(Intent.ACTION_VIEW, uri))
    }

    /**
     * Lance une recherche DANS une appli installée, par un moyen qu'elle accepte : son lien de recherche vérifié
     * ([AppCatalog.Way]), sinon la recherche Android classique. false : il faut passer par sa loupe.
     */
    fun searchInApp(app: InstalledApp, q: String): Boolean {
        if (AppCatalog.byPackage(app.pkg)?.key == "google") return webSearch(q)
        if (AppRole.BROWSER in app.roles) return webSearchWith(app.pkg, q)
        for (way in AppCatalog.byPackage(app.pkg)?.ways.orEmpty()) {
            val i = when (way) {
                is AppCatalog.Way.Link -> Intent(Intent.ACTION_VIEW, Uri.parse(AppCatalog.fill(way.template, q)))
                AppCatalog.Way.Search -> Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, q)
                AppCatalog.Way.Send -> Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, q)
            }
            if (start(i.setPackage(app.pkg))) return true
        }
        return installed.searchIntent(app, q)?.let { start(it) } == true
    }

    fun navigate(place: String): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place)))) ||
            start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))))

    /** « navigue vers Lyon avec Waze » : dans l'appli de cartes nommée, par son lien documenté. */
    fun navigateWith(app: InstalledApp, place: String): Boolean =
        AppCatalog.byPackage(app.pkg)?.route?.let { start(Intent(Intent.ACTION_VIEW, Uri.parse(AppCatalog.fill(it, place))).setPackage(app.pkg)) } == true

    fun showOnMap(place: String): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))))

    fun camera(video: Boolean = false): Boolean = start(
        Intent(if (video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    )

    /**
     * Demande à l'appli de musique [pkg] de jouer [query] (vide : ce qu'elle veut, par exemple la dernière liste écoutée).
     * C'est l'intention prévue par Android pour cela ; false si l'appli ne la gère pas.
     */
    fun playMusic(query: String, pkg: String): Boolean = start(
        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(pkg)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
    )

    val musicActive: Boolean get() = audio.isMusicActive

    /** Recherche une vidéo : dans l'appli YouTube si elle est installée, sinon sur le site. */
    fun youtube(query: String): Boolean {
        val yt = AppCatalog.byKey("youtube")
        return installed.forService(yt)?.let { searchInApp(it, query) } == true || openUrl(AppCatalog.siteSearchUrl(yt, query) ?: yt.site)
    }

    fun shareText(text: String): Boolean = start(
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
    )

    companion object {
        /** Un numéro s'affiche et se lit par groupes de deux chiffres. */
        fun spaced(number: String) = if (number.length == 10 && number.startsWith("0")) number.chunked(2).joinToString(" ") else number

        /** Les numéros d'urgence français, et le nom qu'on leur donne. */
        val EMERGENCY = mapOf(
            "15" to "le SAMU", "17" to "la police", "18" to "les pompiers", "112" to "les secours", "114" to "les secours par SMS",
            "115" to "le SAMU social", "119" to "l'enfance en danger", "191" to "les secours en avion", "196" to "les secours en mer"
        )

        /** « Appelle les pompiers », « appelle le SAMU » : le numéro, sans passer par les contacts. [n] : sans accents ni majuscules. */
        fun emergency(n: String): String? {
            val w = n.trim().removePrefix("le ").removePrefix("la ").removePrefix("les ").removePrefix("l ").removePrefix("numero ").trim()
            return when {
                w in EMERGENCY -> w
                Regex("^(?:samu|urgences? medicales?)$").matches(w) -> "15"
                Regex("^(?:police|gendarmes?|gendarmerie|police secours)$").matches(w) -> "17"
                Regex("^(?:pompiers?|sapeurs? pompiers?)$").matches(w) -> "18"
                Regex("^(?:secours|urgences?|numero d urgence|ambulance|a l aide|de l aide)$").matches(w) -> "112"
                else -> null
            }
        }
    }
}
