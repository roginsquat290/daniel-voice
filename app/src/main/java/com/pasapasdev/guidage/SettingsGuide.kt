package com.pasapasdev.guidage

import android.content.Intent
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
        val needsSettingsWord: Boolean = false
    )

    val ENTRIES = listOf(
        Entry(
            "dns", "le DNS privé", "dns( prive)?|dns personnalise|serveur dns",
            listOf(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS),
            "Il se trouve dans Réseau et internet ; sur Xiaomi, dans Connexion et partage."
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
            "partage de (la )?connexion|partager (ma |la |mon |sa )?(connexion( internet)?|internet|wi ?fi)|point d acces( wi ?fi)?|hotspot|modem|connexion partagee",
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
            listOf(Settings.ACTION_SOUND_SETTINGS)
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
            "date", "la date et l'heure", "date( et( l)? heure)?|heure|fuseau horaire",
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
        "(?:(?:ouvre|ouvrir|active|desactive|allume|eteins|coupe|mets|va|aller|affiche|montre|montre moi|emmene moi|accede|acceder|amene moi|je veux voir|je voudrais voir|ou (?:est|sont|se trouve|se trouvent|trouver)|comment (?:acceder|aller|trouver|regler|changer|modifier|activer|desactiver|mettre|remettre|enlever|retirer|allumer|eteindre|couper|arreter|passer|gerer|voir|ouvrir|afficher|faire)|je veux (?:regler|changer|modifier|activer|desactiver|gerer)|je voudrais (?:regler|changer|modifier|activer|desactiver)|regle|regler|gere|gerer|change|changer|modifie|modifier)\\b(?: moi)?(?: dans| a| aux| au| sur| vers| en)?(?: les| le| la| l| mes| mon| ma| un| une)? ?)?"
    private const val SETTINGS = "(?:(?:les |le |la |l )?(?:parametres|reglages|options|configuration|reglage|parametre)(?: du| de la| des| de l| de| d| pour les| pour la| pour le| pour l)?(?: |$))"

    /** Retire « ouvre les réglages du », renvoie (reste, la phrase contenait-elle « réglages » ?). */
    fun strip(n: String): Pair<String, Boolean> {
        var s = n.trim()
        s = Regex("^comment (?:je fais pour |faire pour |on fait pour |je peux |puis je )(?=\\S+ )").replace(s, "comment ")
        s = Regex("^comment (?=agrandir|reduire|grossir|changer|mettre|partager|diffuser|caster|projeter)").replace(s, "")
        s = Regex("^$LEAD").replace(s, "").trim()
        val withSettings = Regex("^$SETTINGS").containsMatchIn(s)
        if (withSettings) s = Regex("^$SETTINGS").replace(s, "").trim()
        s = Regex("^(?:les|le|la|l|mes|mon|ma|du|de|des) ").replace(s, "").trim()
        s = Regex(" (?:s il te plait|stp|svp|du telephone|de mon telephone|android)$").replace(s, "").trim()
        return s to withSettings
    }

    /** « Comment activer le Wi-Fi ? » parle d'un réglage, sans le mot « réglages ». */
    private val TURN = Regex("^comment (?:activer|desactiver|regler|gerer) ")
    /** Ce qui s'allume et s'éteint : « mettre le mode avion », « couper le Wi-Fi ». « Couper la batterie » ne veut rien dire. */
    private val SWITCH = Regex("^comment (?:mettre|remettre|enlever|retirer|allumer|eteindre|couper|arreter|passer) (?:(?:en|le|la|les|l|mes|mon|ma) )?(.+)$")
    private val SWITCHES = setOf("wifi", "bluetooth", "location", "network", "airplane", "dnd", "nfc", "notifs")

    /** Le réglage que demande [goal], écrit dans la langue de Guidâge : « envoyer une photo », « turn on dark mode ». */
    fun asked(goal: String): Entry? = if (Lang.french) find("comment " + TextUtil.norm(goal).replace("'", " ")) else elsewhere(goal)

    /** Ce que l'on peut dire autour du nom d'un réglage. */
    private val AROUND = "ouvrir activer desactiver allumer regler changer modifier mettre gerer voir aller trouver ou reglage telephone mode faire utiliser".split(' ').toSet()
    private val TURNS = setOf("reglage", "activer", "desactiver", "regler", "gerer")

    /** Dans une autre langue : le nom du réglage, et rien autour qui demande autre chose ([Book.SETTINGS]). */
    private fun elsewhere(goal: String): Entry? {
        val bits = Lang.now.book.settings.read(goal)
        val key = bits.mapNotNull { b -> b.to?.singleOrNull()?.takeIf { it.startsWith(Gloss.SETTING) } }.distinct().singleOrNull()?.removePrefix(Gloss.SETTING) ?: return null
        val words = bits.flatMap { it.to.orEmpty() }.filter { !it.startsWith(Gloss.SETTING) }
        if (bits.any { it.unknown || it.mark == "!" } || !AROUND.containsAll(words)) return null
        return ENTRIES.firstOrNull { it.key == key && (!it.needsSettingsWord || words.any { w -> w in TURNS } || key in SWITCHES && "mettre" in words) }
    }

    private fun Entry.named(vararg said: String) = Regex("^(?:$words)$").let { r -> said.any { r.matches(it) } }

    /** Le réglage demandé, ou null si la phrase ne parle pas d'un réglage connu. */
    fun find(n: String): Entry? {
        val (rest, named) = strip(n)
        val withSettings = named || TURN.containsMatchIn(n)
        if (rest.isEmpty()) return null
        // « le modèle de mon téléphone » : sa fin compte, cette fois
        val whole = if (Regex("(?:du|de mon) telephone$").containsMatchIn(n)) "$rest du telephone" else rest
        return ENTRIES.firstOrNull { e -> (withSettings || !e.needsSettingsWord) && e.named(rest, whole) } ?: SWITCH.find(n)?.let { m -> ENTRIES.firstOrNull { it.key in SWITCHES && it.named(m.groupValues[1]) } }
    }

}
