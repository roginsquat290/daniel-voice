package com.daniel.voice

import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings

/**
 * Accès direct aux réglages d'Android, nommés comme on les dit à voix haute.
 * La partie « reconnaître la phrase » est pure (testée sans téléphone).
 */
object SettingsGuide {

    /** Un réglage : ce qu'on dit, les écrans à essayer dans l'ordre, et un conseil court lu à voix haute. */
    data class Entry(
        val key: String,
        val label: String,
        val words: String,
        val actions: List<String>,
        val tip: String = "",
        /** true : la phrase doit contenir « réglages » ou « paramètres » (ex. « clavier », « comptes »). */
        val needsSettingsWord: Boolean = false,
        /** Réglage sans écran direct : après l'ouverture, Daniel touche ce libellé (contrôle de l'écran). */
        val tapAfter: List<String> = emptyList()
    )

    /** Réglages propres à une appli : « notifications de WhatsApp », « autorisations de Maps ». */
    enum class AppPage { NOTIFICATIONS, DETAILS, BATTERY }

    data class AppTarget(val page: AppPage, val app: String)

    val ENTRIES = listOf(
        Entry(
            "dns", "le DNS privé", "dns( prive)?|dns personnalise|serveur dns",
            listOf(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS),
            "Il se trouve dans Réseau et internet ; sur Xiaomi, dans Connexion et partage.",
            tapAfter = listOf("DNS privé", "Private DNS", "Connexion et partage", "Plus de paramètres de connectivité")
        ),
        Entry(
            "overlay", "l'affichage par-dessus les autres applis",
            "superposition|affichage par dessus( les autres applis| les autres applications)?|fenetres flottantes",
            listOf(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        ),
        Entry(
            "notiflistener", "l'accès aux notifications", "acces aux notifications",
            listOf(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        ),
        Entry(
            "usageaccess", "l'accès aux données d'utilisation", "acces (aux donnees )?d utilisation|donnees d utilisation",
            listOf(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        ),
        Entry(
            "unknown", "l'installation d'applis inconnues",
            "sources inconnues|applis? inconnues|applications? inconnues|installer des (applis|applications) inconnues",
            listOf(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Settings.ACTION_SECURITY_SETTINGS)
        ),
        Entry(
            "assistant", "l'assistant et la saisie vocale",
            "assistant( vocal| par defaut)?|saisie vocale|reconnaissance vocale|commande vocale",
            listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        ),
        Entry(
            "print", "l'impression", "impression|imprimante|imprimer",
            listOf(Settings.ACTION_PRINT_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "vibration", "le son et les vibrations", "vibrations?|son des touches|retour haptique|vibreur",
            listOf(Settings.ACTION_SOUND_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "dataSaver", "l'économiseur de données", "economiseur de donnees|economie de donnees",
            listOf("android.settings.DATA_SAVER_SETTINGS", "android.settings.DATA_USAGE_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS)
        ),
        Entry(
            "tether", "le partage de connexion",
            "partage de (la )?connexion|point d acces( wi ?fi)?|hotspot|modem|connexion partagee",
            listOf("android.settings.TETHER_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS),
            "Active le point d'accès. Sur l'autre appareil, choisis ce réseau Wi-Fi et écris le mot de passe affiché ici."
        ),
        Entry(
            "saver", "l'économiseur de batterie",
            "(economiseur|economie|mode economie|mode eco) (de |d )?(batterie|energie)|mode economie|economiseur",
            listOf(Settings.ACTION_BATTERY_SAVER_SETTINGS, Intent.ACTION_POWER_USAGE_SUMMARY)
        ),
        Entry(
            "usage", "la consommation de la batterie par application",
            "consommation (de |d )?(la )?batterie|qui (consomme|vide) (ma |la )?batterie|utilisation de la batterie",
            listOf(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS)
        ),
        Entry("vpn", "le VPN", "vpn", listOf(Settings.ACTION_VPN_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)),
        Entry(
            "data", "la consommation de données",
            "consommation (de |des )?donnees|utilisation des donnees|forfait|limite de donnees|data",
            listOf("android.settings.DATA_USAGE_SETTINGS", Settings.ACTION_DATA_ROAMING_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
        ),
        Entry(
            "roaming", "l'itinérance des données",
            "itinerance( des donnees)?|roaming|donnees a l etranger",
            listOf(Settings.ACTION_DATA_ROAMING_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
        ),
        Entry(
            "default", "les applications par défaut",
            "applications? par defaut|applis? par defaut|navigateur par defaut|application de sms par defaut",
            listOf(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS)
        ),
        Entry(
            "keyboard", "le clavier",
            "clavier|claviers|saisie|correcteur|dictee",
            listOf(Settings.ACTION_INPUT_METHOD_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "night", "l'éclairage nocturne",
            "eclairage nocturne|lumiere bleue|filtre (de )?lumiere bleue|mode lecture|confort (des yeux|visuel)",
            listOf("android.settings.NIGHT_DISPLAY_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS)
        ),
        Entry(
            "dark", "le thème sombre",
            "(mode|theme) (sombre|nuit|noir)|dark mode",
            listOf("android.settings.DARK_THEME_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS)
        ),
        Entry(
            "timeout", "la mise en veille de l'écran",
            "mise en veille( de l ecran)?|veille de l ecran|delai (de mise en veille|d extinction)|extinction de l ecran",
            listOf(Settings.ACTION_DISPLAY_SETTINGS)
        ),
        Entry(
            "cast", "la diffusion de l'écran",
            "(diffuser|caster|projeter|partager) (mon |l )?ecran( sur la tele| sur la tv)?|diffusion|cast|chromecast|recopie d ecran|ecran sur la (tele|tv)",
            listOf(Settings.ACTION_CAST_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
        ),
        Entry(
            "update", "la mise à jour du système",
            "mises? a jour (du systeme|d android|systeme|du telephone)|mise a jour android",
            listOf("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS)
        ),
        Entry(
            "accounts", "les comptes et la synchronisation",
            "comptes?|synchronisation|synchro",
            listOf(Settings.ACTION_SYNC_SETTINGS, Settings.ACTION_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "accounts2", "les comptes et la synchronisation",
            "mes comptes|compte google|synchronisation( des comptes)?",
            listOf(Settings.ACTION_SYNC_SETTINGS, Settings.ACTION_SETTINGS)
        ),
        Entry(
            "dev", "les options pour les développeurs",
            "options? (pour les |de )?developpeurs?|mode developpeur|developpeurs?|developpement",
            listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_DEVICE_INFO_SETTINGS),
            "Si elles ne sont pas visibles, touche sept fois le numéro de version dans « À propos du téléphone »."
        ),
        Entry(
            "about", "les informations du téléphone",
            "a propos (du telephone|de mon telephone)|infos? (du|sur le|de mon) telephone|modele (du|de mon) telephone|informations (du|de mon) telephone",
            listOf(Settings.ACTION_DEVICE_INFO_SETTINGS)
        ),
        Entry(
            "wallpaper", "le fond d'écran",
            "fond d ecran|fonds d ecran|wallpaper",
            listOf(Intent.ACTION_SET_WALLPAPER, Settings.ACTION_DISPLAY_SETTINGS)
        ),
        Entry(
            "privacy", "la confidentialité",
            "confidentialite|vie privee|gestionnaire (des )?autorisations|autorisations des applis",
            listOf(Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_SECURITY_SETTINGS)
        ),
        Entry(
            "lock", "le verrouillage de l'écran",
            "verrouillage( de l ecran)?|ecran de verrouillage|code (de deverrouillage|pin)|empreinte( digitale)?|reconnaissance faciale|schema",
            listOf(Settings.ACTION_SECURITY_SETTINGS)
        ),
        Entry(
            "dnd", "le mode Ne pas déranger",
            "ne pas deranger|mode concentration",
            listOf("android.settings.ZEN_MODE_SETTINGS", Settings.ACTION_SOUND_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "ringtone", "la sonnerie",
            "sonneries?|son des notifications|son de notification",
            listOf(Settings.ACTION_SOUND_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "notifs", "les notifications",
            "notifications",
            listOf("android.settings.NOTIFICATION_SETTINGS", Settings.ACTION_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "wifi", "le Wi-Fi", "wi ?fi|reseaux wi ?fi|mot de passe (du )?wi ?fi",
            listOf(Settings.ACTION_WIFI_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "bluetooth", "le Bluetooth", "bluetooth|appareils connectes",
            listOf(Settings.ACTION_BLUETOOTH_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "location", "la localisation", "localisation|gps|position",
            listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "storage", "le stockage", "stockage|memoire de stockage",
            listOf(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "apps", "les applications", "applications|applis|gestion des applications",
            listOf(Settings.ACTION_APPLICATION_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "accessibility", "l'accessibilité", "accessibilite",
            listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "language", "la langue", "langues?|langue du telephone",
            listOf(Settings.ACTION_LOCALE_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "date", "la date et l'heure", "date( et heure)?|heure|fuseau horaire",
            listOf(Settings.ACTION_DATE_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "nfc", "le NFC et le paiement sans contact", "nfc|paiement sans contact|sans contact",
            listOf(Settings.ACTION_NFC_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
        ),
        Entry(
            "display", "l'affichage", "affichage|ecran|taille d affichage",
            listOf(Settings.ACTION_DISPLAY_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "sound", "le son", "son|sons|volume|audio|sons et vibrations",
            listOf(Settings.ACTION_SOUND_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "battery", "la batterie", "batterie|energie|autonomie",
            listOf(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "network", "le réseau mobile", "reseau|reseaux|donnees|donnees mobiles|internet|carte sim|sim|4g|5g",
            listOf(Settings.ACTION_WIRELESS_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "airplane", "le mode avion", "mode avion|avion",
            listOf(Settings.ACTION_AIRPLANE_MODE_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "security", "la sécurité", "securite",
            listOf(Settings.ACTION_SECURITY_SETTINGS), needsSettingsWord = true
        ),
        Entry(
            "textsize", "la taille du texte", "taille (du texte|de la police|des caracteres)|agrandir (le texte|la police)|texte plus gros",
            listOf(Settings.ACTION_DISPLAY_SETTINGS), "Le réglage s'appelle « Taille de la police » ou « Taille du texte »."
        ),
    )

    private const val LEAD =
        "(?:(?:ouvre|ouvrir|active|desactive|allume|eteins|coupe|mets|va|aller|affiche|montre|montre moi|emmene moi|accede|acceder|amene moi|je veux voir|je voudrais voir|ou (?:est|sont|se trouve|se trouvent|trouver)|comment (?:acceder|aller|trouver|regler|changer|modifier|activer|desactiver|mettre|gerer|voir)|je veux (?:regler|changer|modifier|activer|desactiver|gerer)|je voudrais (?:regler|changer|modifier|activer|desactiver)|regle|regler|gere|gerer|change|changer|modifie|modifier)\\b(?: moi)?(?: dans| a| aux| au| sur| vers)?(?: les| le| la| l| mes| mon| ma| un| une)? ?)?"
    private const val SETTINGS = "(?:(?:les |le |la |l )?(?:parametres|reglages|options|configuration|reglage|parametre)(?: du| de la| des| de l| de| d| pour les| pour la| pour le| pour l)?(?: |$))"

    /** Retire « ouvre les réglages du », renvoie (reste, la phrase contenait-elle « réglages » ?). */
    fun strip(n: String): Pair<String, Boolean> {
        var s = n.trim()
        s = Regex("^comment (?:je fais pour |faire pour |on fait pour |je peux |puis je )(?=\\S+ )").replace(s, "comment ")
        s = Regex("^comment (?=agrandir|reduire|grossir|changer|mettre)").replace(s, "")
        s = Regex("^$LEAD").replace(s, "").trim()
        val withSettings = Regex("^$SETTINGS").containsMatchIn(s)
        if (withSettings) s = Regex("^$SETTINGS").replace(s, "").trim()
        s = Regex("^(?:les|le|la|l|mes|mon|ma|du|de|des) ").replace(s, "").trim()
        s = Regex(" (?:s il te plait|stp|svp|du telephone|de mon telephone|android)$").replace(s, "").trim()
        return s to withSettings
    }

    /** Le réglage demandé, ou null si la phrase ne parle pas d'un réglage connu. */
    fun find(n: String): Entry? {
        val (rest, withSettings) = strip(n)
        if (rest.isEmpty()) return null
        return ENTRIES.firstOrNull { e ->
            (withSettings || !e.needsSettingsWord) && Regex("^(?:${e.words})$").matches(rest)
        }
    }

    /** « réglages du truc » que Daniel ne connaît pas et qui n'est pas une appli connue : ce qu'il faut chercher. */
    fun unknownTarget(n: String): String? {
        val (rest, withSettings) = strip(n)
        if (!withSettings || rest.isEmpty() || rest.split(' ').size > 6) return null
        if (rest in setOf("rapides", "rapide", "systeme", "android", "telephone", "du telephone")) return null
        return rest
    }

    /** « notifications de WhatsApp », « autorisations de l'appli Maps », « réglages de Snapchat ». */
    fun appTarget(n: String): AppTarget? {
        if (find(n) != null) return null
        val (rest0, withSettings) = strip(n)
        val rest = rest0.removePrefix("les ").trim()
        val m = Regex("^(notifications?|autorisations?|permissions?|infos?|informations|details|batterie|economie de batterie|consommation)(?: de l application| de l appli| de l app| d| de| du| des| pour)? (.+)$").find(rest)
        val word = m?.groupValues?.get(1)
        val raw = when {
            m != null -> m.groupValues[2]
            withSettings -> rest.removePrefix("l application ").removePrefix("l appli ")
            else -> return null
        }
        val app = raw.removePrefix("l ").removePrefix("le ").removePrefix("la ").removePrefix("les ").trim()
        if (app.isEmpty() || app.split(' ').size > 4) return null
        // « paramètres du wifi » est un réglage d'Android, pas une appli
        if (find("reglages $app") != null || app in setOf("telephone", "mon telephone", "systeme", "android", "daniel", "rapides", "rapide", "avances", "generaux", "systeme android")) return null
        val page = when {
            word == null -> AppPage.DETAILS
            word.startsWith("notif") -> AppPage.NOTIFICATIONS
            word.startsWith("batterie") || word.startsWith("economie") || word.startsWith("consommation") -> AppPage.BATTERY
            else -> AppPage.DETAILS
        }
        return AppTarget(page, app)
    }
}

/**
 * Dépannage à la voix : Daniel reconnaît le souci, mesure les réglages en cause,
 * dit ce qu'il a trouvé et ne corrige qu'après un « oui ».
 * La logique (phrase -> souci, mesures -> constats) est pure et testée.
 */
object Troubleshoot {

    enum class Issue { RING, MEDIA, CALL, NOTIFICATIONS, BATTERY, SLOW, STORAGE, INTERNET, SCREEN_TIMEOUT, ROTATION, BLUETOOTH, GENERIC }

    enum class Fix(val done: String) {
        RAISE_RING("sonnerie montée"),
        RAISE_MEDIA("volume multimédia monté"),
        RAISE_CALL("volume d'appel monté"),
        RINGER_NORMAL("mode sonnerie remis"),
        DND_OFF("Ne pas déranger coupé"),
        AUTO_BRIGHTNESS("luminosité automatique activée"),
        TIMEOUT_SHORT("mise en veille réglée à 30 secondes"),
        TIMEOUT_LONG("mise en veille réglée à 2 minutes"),
        ROTATION_ON("rotation automatique activée"),
        BATTERY_SAVER("économiseur de batterie ouvert"),
    }

    data class Detected(val issue: Issue, val app: String? = null)

    data class Diagnosis(val findings: List<String>, val fixes: List<Fix>, val tip: String = "")

    /** Mesures du son, en pourcentage. ringer : 0 silencieux, 1 vibreur, 2 normal. */
    data class SoundState(
        val ring: Int, val media: Int, val call: Int,
        val ringer: Int, val dnd: Boolean, val bluetoothAudio: Boolean, val mediaMuted: Boolean = false
    )

    data class BatteryState(
        val level: Int, val charging: Boolean, val saver: Boolean,
        val brightness: Int, val autoBrightness: Boolean, val timeoutSec: Int
    )

    private val NEG = "(?:ne |n )?"

    fun detect(n: String): Detected? {
        fun has(p: String) = Regex(p).containsMatchIn(n)
        // Le souci doit être formulé comme un problème : pas de déclenchement sur une simple commande.
        val problem = has("\\b(pas|plus|jamais|mal|probleme|souci|bug|rame|lent|lente|vite|faible|bas|trop|pourquoi|plein|pleine|sature|coupe|depanne|depannage|repare|marche|fonctionne)\\b")
        if (!problem) return null
        return when {
            has("(j entends|on m entend|ils m entendent|il m entend|elle m entend|j entend) mal|(volume|son) (d appel|des appels|en appel|pendant les appels) (trop )?(bas|faible)|mal (en|pendant les) appels?|correspondant") ->
                Detected(Issue.CALL)
            has("${NEG}entends? (pas|plus|jamais) (mes appels|les appels|la sonnerie|le telephone sonner|mon telephone sonner|quand on m appelle|les notifications)|${NEG}sonne (pas|plus|jamais)|rate (mes|les|tous mes) appels|pas de sonnerie|sonnerie (ne marche|ne fonctionne|trop (basse|faible)|coupee)|appels? en silence") ->
                Detected(Issue.RING)
            has("notifications?") && has("${NEG}(recois|vois|ai|arrivent|marchent|fonctionnent|s affichent|sonnent|apparaissent) (pas|plus|jamais)|(pas|plus) de notifications?|notifications? (en retard|bloquees|ne)") ->
                Detected(Issue.NOTIFICATIONS, appFrom(n))
            has("(pas|plus) de son|${NEG}entends? (pas|plus|rien)|le son ${NEG}(marche|fonctionne) (pas|plus)|son (trop )?(faible|bas|coupe)|(musique|video|videos|youtube) (sans son|muette)") ->
                Detected(Issue.MEDIA)
            has("batterie|autonomie|charge") && has("(se )?(vide|decharge|fond|baisse|descend)|tient (pas|plus)|ne dure (pas|plus)|(trop )?vite|rapidement|faible|mauvaise|nulle|charge (pas|plus|lentement|mal)") ->
                Detected(Issue.BATTERY)
            has("(telephone|memoire|stockage|portable|espace) (est )?(plein|pleine|sature|saturee)|(plus|pas assez) (de place|d espace)|stockage insuffisant|memoire (pleine|insuffisante)") ->
                Detected(Issue.STORAGE)
            has("internet|wi ?fi|4g|5g|reseau|connexion|donnees mobiles") && has("${NEG}(marche|fonctionne|capte|passe|se connecte) (pas|plus)|(pas|plus) (d|de) (internet|reseau|connexion|wi ?fi)|lente?|coupe|probleme|souci|bug") ->
                Detected(Issue.INTERNET)
            has("bluetooth|casque|ecouteurs|enceinte|montre connectee|voiture|airpods") && has("${NEG}(se )?(connecte|marche|fonctionne|appaire|associe|trouve)s? (pas|plus)|probleme|souci|coupe|decroche") ->
                Detected(Issue.BLUETOOTH)
            has("ecran") && has("s eteint (trop vite|tout le temps|trop tot|tout seul)|(se met|passe) en veille trop (vite|tot)") ->
                Detected(Issue.SCREEN_TIMEOUT)
            has("(ecran|rotation|image)") && has("${NEG}(tourne|pivote|bascule)s? (pas|plus)|rotation (automatique )?(ne|bloquee|marche pas)|reste (bloque )?en (portrait|vertical)") ->
                Detected(Issue.ROTATION)
            has("\\b(rame|rament|lag|lague|saccade|freeze|plante|bloque|est lent|est trop lent|est tres lent|devient lent|ralenti|lenteurs?)\\b") ->
                Detected(Issue.SLOW)
            has("probleme (avec|sur|de) (mon|le) (telephone|portable|smartphone)|mon (telephone|portable) (a un probleme|ne marche pas bien|fait n importe quoi|bug)|^(depanne|depannage|aide moi a (depanner|reparer))") ->
                Detected(Issue.GENERIC)
            else -> null
        }
    }

    /** « je ne reçois pas les notifications de WhatsApp » -> « whatsapp ». */
    fun appFrom(n: String): String? {
        val m = Regex("notifications? (?:de l application |de l appli |de |d |du |sur )(.+?)(?: (?:ne|n)\\b.*)?$").find(n) ?: return null
        val app = m.groupValues[1].trim().removePrefix("l ").removePrefix("le ").removePrefix("la ")
        return app.takeIf { it.isNotBlank() && it.split(' ').size <= 3 }
    }

    fun sound(issue: Issue, s: SoundState): Diagnosis {
        val f = mutableListOf<String>()
        val fixes = mutableListOf<Fix>()
        var tip = ""
        when (issue) {
            Issue.RING -> {
                if (s.dnd) { f += "le mode Ne pas déranger est activé"; fixes += Fix.DND_OFF }
                when (s.ringer) {
                    0 -> { f += "ton téléphone est en mode silencieux"; fixes += Fix.RINGER_NORMAL }
                    1 -> { f += "ton téléphone est en mode vibreur"; fixes += Fix.RINGER_NORMAL }
                }
                if (s.ring < 35) { f += "la sonnerie est très basse, à ${s.ring} pour cent"; fixes += Fix.RAISE_RING }
                if (s.bluetoothAudio) tip = "Un appareil Bluetooth est connecté : la sonnerie peut partir vers lui."
            }
            Issue.MEDIA -> {
                if (s.mediaMuted || s.media == 0) { f += "le volume multimédia est coupé"; fixes += Fix.RAISE_MEDIA }
                else if (s.media < 25) { f += "le volume multimédia est très bas, à ${s.media} pour cent"; fixes += Fix.RAISE_MEDIA }
                if (s.bluetoothAudio) {
                    f += "le son part vers un appareil Bluetooth connecté"
                    tip = "Si tu veux le son sur le téléphone, déconnecte le casque ou l'enceinte dans les réglages Bluetooth."
                }
            }
            Issue.CALL -> {
                if (s.call < 60) { f += "le volume des appels est bas, à ${s.call} pour cent"; fixes += Fix.RAISE_CALL }
                if (s.bluetoothAudio) f += "les appels passent par un appareil Bluetooth"
                tip = "Si on t'entend mal, vérifie que rien ne couvre le micro en bas du téléphone, et retire la coque pour essayer."
            }
            else -> {}
        }
        if (f.isEmpty() && tip.isEmpty()) {
            tip = "Les réglages du son sont bons. Si le souci continue, redémarre le téléphone ; je t'ouvre les réglages du son."
        }
        return Diagnosis(f, fixes, tip)
    }

    fun battery(b: BatteryState): Diagnosis {
        val f = mutableListOf<String>()
        val fixes = mutableListOf<Fix>()
        if (!b.saver && !b.charging && b.level <= 50) { f += "l'économiseur de batterie est désactivé alors qu'il te reste ${b.level} pour cent"; fixes += Fix.BATTERY_SAVER }
        if (!b.autoBrightness && b.brightness >= 70) { f += "la luminosité est forte, à ${b.brightness} pour cent"; fixes += Fix.AUTO_BRIGHTNESS }
        if (b.timeoutSec > 60) { f += "l'écran reste allumé ${if (b.timeoutSec >= 120) "${b.timeoutSec / 60} minutes" else "${b.timeoutSec} secondes"} sans rien toucher"; fixes += Fix.TIMEOUT_SHORT }
        val tip = "Je t'ouvre ensuite la consommation par application pour voir qui vide la batterie."
        return Diagnosis(f, fixes, tip)
    }

    /** La phrase dite : constats, puis la question. */
    fun speech(d: Diagnosis): String {
        val sb = StringBuilder()
        if (d.findings.isNotEmpty()) {
            sb.append("J'ai trouvé : ").append(d.findings.joinToString(", ", postfix = ". "))
        }
        if (d.tip.isNotBlank()) sb.append(d.tip).append(' ')
        if (d.fixes.isNotEmpty()) sb.append(if (d.fixes.size == 1) "Je corrige ?" else "Je corrige tout ?")
        return sb.toString().trim()
    }

    /** Liste de ce qui a été fait, en une phrase. */
    fun doneText(done: List<Fix>): String =
        if (done.isEmpty()) "Je n'ai rien pu changer. Si un écran d'autorisation s'est ouvert, autorise Daniel puis redemande-moi."
        else "C'est fait : " + done.joinToString(", ") { it.done } + "."
}

/** Exécute le dépannage et l'accès aux réglages sur le téléphone. */
class Helpdesk(
    private val context: Context,
    private val phone: PhoneActions,
    private val launcher: AppLauncher,
    private val listener: CommandProcessor.Listener,
    /** Réglage que Daniel ne connaît pas : il va le chercher dans les Paramètres (IA) au lieu de ne rien faire. */
    private val onUnknownSetting: (String) -> Unit = {}
) {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** true si la phrase était une demande de réglage ou un souci à dépanner. */
    fun handle(n: String): Boolean = troubleshoot(n) || openSetting(n)

    // ------------------------------------------------------------- réglages

    fun openSetting(n: String): Boolean {
        SettingsGuide.find(n)?.let { e ->
            if (open(e.actions)) {
                listener.say(("Voici ${e.label}. " + e.tip).trim())
                if (e.tapAfter.isNotEmpty()) tapThrough(e.tapAfter, 0)
            } else listener.say("Je n'ai pas pu ouvrir ${e.label} sur ce téléphone.")
            return true
        }
        SettingsGuide.appTarget(n)?.let { t ->
            val app = launcher.find(t.app) ?: return@let
            if (!openApp(t.page, app.pkg)) {
                listener.say("Je n'ai pas pu ouvrir les réglages de ${app.label}."); return true
            }
            val what = when (t.page) {
                SettingsGuide.AppPage.NOTIFICATIONS -> "les notifications de ${app.label}"
                SettingsGuide.AppPage.BATTERY -> "la batterie de ${app.label}. Choisis « Aucune restriction » pour qu'elle ne soit pas mise en veille"
                SettingsGuide.AppPage.DETAILS -> "les réglages de ${app.label}"
            }
            listener.say("Voici $what.")
            return true
        }
        // « réglages du … » inconnu : on ne reste jamais sans rien ouvrir
        SettingsGuide.unknownTarget(n)?.let { onUnknownSetting(it); return true }
        return false
    }

    /** Touche le premier libellé visible parmi [labels] (deux écrans au plus), pour atteindre un réglage sans écran direct. */
    private fun tapThrough(labels: List<String>, depth: Int) {
        if (depth > 2) return
        main.postDelayed({
            val a = ControlService.instance ?: return@postDelayed
            val hit = labels.indexOfFirst { a.clickByText(it) }
            // Un libellé intermédiaire (« Connexion et partage ») : on cherche le réglage sur l'écran suivant
            if (hit > 1) tapThrough(labels.take(2), depth + 1)
        }, 1100)
    }

    private fun open(actions: List<String>): Boolean {
        for (a in actions) {
            val i = Intent(a)
            if (a == Intent.ACTION_SET_WALLPAPER) {
                if (phone.start(Intent.createChooser(i, "Fond d'écran"))) return true
                continue
            }
            if (phone.start(i)) return true
        }
        return phone.start(Intent(Settings.ACTION_SETTINGS))
    }

    private fun openApp(page: SettingsGuide.AppPage, pkg: String): Boolean {
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        return when (page) {
            SettingsGuide.AppPage.NOTIFICATIONS -> phone.start(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            ) || phone.start(details)
            else -> phone.start(details)
        }
    }

    // ------------------------------------------------------------- dépannage

    fun troubleshoot(n: String): Boolean {
        val d = Troubleshoot.detect(n) ?: return false
        when (d.issue) {
            Troubleshoot.Issue.RING, Troubleshoot.Issue.MEDIA, Troubleshoot.Issue.CALL -> {
                val diag = Troubleshoot.sound(d.issue, soundState())
                respond(diag) { if (diag.findings.isEmpty() && diag.fixes.isEmpty()) phone.openSettings("son") }
            }
            Troubleshoot.Issue.NOTIFICATIONS -> notifications(d.app)
            Troubleshoot.Issue.BATTERY -> {
                val diag = Troubleshoot.battery(batteryState())
                respond(diag) { phone.start(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) || phone.openSettings("batterie") }
            }
            Troubleshoot.Issue.SLOW -> {
                HealthActivity.open(context, section = HealthActivity.SECTION_OPTIMIZE)
                listener.say("Je regarde ce qui ralentit ton téléphone. Voici les points qui comptent, triés par gain ; touche-les pour corriger.")
            }
            Troubleshoot.Issue.STORAGE -> if (Edition.ALL_FILES) {
                HealthActivity.open(context, "ce qui prend de la place")
                listener.say("Voici ce qui prend le plus de place. Rien n'est supprimé sans ton accord, et tout passe par la corbeille.")
            } else {
                phone.openSettings("stockage")
                listener.say(CommandProcessor.STORAGE_SCREEN)
            }
            Troubleshoot.Issue.INTERNET -> {
                NetworkActivity.open(context, "test")
                listener.say("Je teste ta connexion et je te dis ce qui ne va pas.")
            }
            Troubleshoot.Issue.SCREEN_TIMEOUT -> {
                val sec = timeoutSec()
                if (sec in 1..60) {
                    respond(Troubleshoot.Diagnosis(listOf("l'écran se met en veille après $sec secondes"), listOf(Troubleshoot.Fix.TIMEOUT_LONG)))
                } else {
                    phone.openSettings("affichage")
                    listener.say("La mise en veille est déjà longue. Vérifie le mode économie d'énergie, il peut la raccourcir. Voici l'affichage.")
                }
            }
            Troubleshoot.Issue.ROTATION -> {
                val on = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
                if (!on) respond(Troubleshoot.Diagnosis(listOf("la rotation automatique est désactivée"), listOf(Troubleshoot.Fix.ROTATION_ON)))
                else listener.say("La rotation automatique est déjà activée. Certaines applis restent en portrait ; essaie dans la galerie ou YouTube.")
            }
            Troubleshoot.Issue.BLUETOOTH -> {
                val off = try { BluetoothAdapter.getDefaultAdapter()?.isEnabled == false } catch (_: Exception) { false }
                phone.bluetoothSettings()
                listener.say(
                    if (off) "Le Bluetooth est désactivé. Active-le sur cet écran, puis rallume ton appareil."
                    else "Voici le Bluetooth. Oublie l'appareil, remets-le en mode appairage, puis touche-le dans la liste pour le reconnecter."
                )
            }
            Troubleshoot.Issue.GENERIC -> {
                listener.expectFollowUp("Dis-moi ce qui ne va pas : le son, les appels, la batterie, internet, les notifications ou la lenteur ?") { ans ->
                    val n2 = TextUtil.norm(ans).replace("'", " ").trim()
                    val hint = when {
                        Regex("sonne|appel").containsMatchIn(n2) -> "je n entends pas mes appels"
                        Regex("son|musique|video").containsMatchIn(n2) -> "pas de son"
                        Regex("batterie|autonomie").containsMatchIn(n2) -> "ma batterie se vide trop vite"
                        Regex("internet|wi ?fi|reseau|connexion").containsMatchIn(n2) -> "internet ne marche pas"
                        Regex("notif").containsMatchIn(n2) -> "je ne recois pas mes notifications"
                        Regex("lent|rame|lenteur").containsMatchIn(n2) -> "mon telephone rame"
                        Regex("place|stockage|memoire|plein").containsMatchIn(n2) -> "mon telephone est plein"
                        Regex("bluetooth|casque|ecouteur|enceinte").containsMatchIn(n2) -> "mon casque ne se connecte pas"
                        else -> null
                    }
                    if (hint == null || !troubleshoot(hint)) {
                        MaintenanceActivity.open(context)
                        listener.say("Voici l'entretien du téléphone : santé, vitesse, place et connexion.")
                    }
                }
            }
        }
        return true
    }

    private fun notifications(appName: String?) {
        val findings = mutableListOf<String>()
        val fixes = mutableListOf<Troubleshoot.Fix>()
        if (dndOn()) { findings += "le mode Ne pas déranger est activé"; fixes += Troubleshoot.Fix.DND_OFF }
        val app = appName?.let { launcher.find(it) }
        var tip = ""
        if (app != null) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(app.pkg)) {
                tip = "Android peut endormir ${app.label} pour économiser la batterie. Sur Xiaomi, mets « Économiseur de batterie » sur « Aucune restriction » et active le démarrage automatique."
            }
        }
        val after = {
            if (app != null) openApp(SettingsGuide.AppPage.NOTIFICATIONS, app.pkg) else phone.start(Intent("android.settings.NOTIFICATION_SETTINGS")) || phone.openSettings("notifications")
            Unit
        }
        val diag = Troubleshoot.Diagnosis(findings, fixes, (tip + " Vérifie aussi que les notifications sont autorisées sur l'écran qui s'ouvre.").trim())
        respond(diag, after)
    }

    /** Dit les constats ; s'il y a des corrections, demande « Je corrige ? » et n'agit qu'après un oui. */
    private fun respond(d: Troubleshoot.Diagnosis, after: () -> Unit = {}) {
        val text = Troubleshoot.speech(d).ifBlank { "Je ne vois rien d'anormal dans les réglages." }
        if (d.fixes.isEmpty()) {
            listener.say(text); after(); return
        }
        listener.expectFollowUp(text) { ans ->
            if (SeeAndAct.isYes(ans) || Regex("^(corrige|repare|regle)").containsMatchIn(TextUtil.norm(ans))) {
                val done = d.fixes.filter { apply(it) }
                listener.say(Troubleshoot.doneText(done))
            } else {
                listener.say("D'accord, je ne change rien.")
            }
            after()
        }
    }

    private fun apply(f: Troubleshoot.Fix): Boolean = try {
        when (f) {
            Troubleshoot.Fix.RAISE_RING -> setPct(AudioManager.STREAM_RING, 80)
            Troubleshoot.Fix.RAISE_MEDIA -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                setPct(AudioManager.STREAM_MUSIC, 60)
            }
            Troubleshoot.Fix.RAISE_CALL -> setPct(AudioManager.STREAM_VOICE_CALL, 85)
            Troubleshoot.Fix.RINGER_NORMAL -> phone.ringerMode(AudioManager.RINGER_MODE_NORMAL)
            Troubleshoot.Fix.DND_OFF -> phone.doNotDisturb(false)
            Troubleshoot.Fix.AUTO_BRIGHTNESS -> writeSystem(Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
            Troubleshoot.Fix.TIMEOUT_SHORT -> writeSystem(Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
            Troubleshoot.Fix.TIMEOUT_LONG -> writeSystem(Settings.System.SCREEN_OFF_TIMEOUT, 120_000)
            Troubleshoot.Fix.ROTATION_ON -> writeSystem(Settings.System.ACCELEROMETER_ROTATION, 1)
            Troubleshoot.Fix.BATTERY_SAVER -> phone.start(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
    } catch (_: Exception) {
        false
    }

    private fun writeSystem(key: String, value: Int): Boolean {
        if (!Settings.System.canWrite(context)) {
            phone.start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName)))
            return false
        }
        return Settings.System.putInt(context.contentResolver, key, value)
    }

    private fun setPct(stream: Int, pct: Int): Boolean {
        val max = audio.getStreamMaxVolume(stream)
        val target = (max * pct / 100).coerceAtLeast(1)
        if (audio.getStreamVolume(stream) < target) audio.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
        return true
    }

    // ------------------------------------------------------------- mesures

    private fun pct(stream: Int): Int {
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        return audio.getStreamVolume(stream) * 100 / max
    }

    private fun dndOn(): Boolean = try {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
    } catch (_: Exception) {
        false
    }

    private fun soundState(): Troubleshoot.SoundState {
        val bt = try {
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
        } catch (_: Exception) {
            false
        }
        val muted = audio.isStreamMute(AudioManager.STREAM_MUSIC)
        return Troubleshoot.SoundState(
            pct(AudioManager.STREAM_RING), pct(AudioManager.STREAM_MUSIC), pct(AudioManager.STREAM_VOICE_CALL),
            audio.ringerMode, dndOn(), bt, muted
        )
    }

    private fun timeoutSec(): Int =
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 30_000) / 1000

    private fun batteryState(): Troubleshoot.BatteryState {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val cr = context.contentResolver
        val auto = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        val bright = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) * 100 / 255
        return Troubleshoot.BatteryState(
            bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100),
            bm.isCharging, pm.isPowerSaveMode, bright, auto, timeoutSec()
        )
    }
}
