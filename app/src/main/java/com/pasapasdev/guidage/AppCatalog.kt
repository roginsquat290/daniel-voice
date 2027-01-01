package com.pasapasdev.guidage

/** Les grands services utilisés en France : comment on les appelle, et leur paquet Android, lu sur leur page Play Store. Rien n'est deviné. */
object AppCatalog {

    /** Ce que fait le service : une demande ne veut pas dire la même chose dans une messagerie et dans une boutique. */
    enum class Kind {
        OTHER, MUSIC, VIDEO, CHAT, MAPS, SOCIAL, SHOP
    }

    data class Service(
        val key: String,
        val name: String,
        val kind: Kind,
        /** Autres façons de le dire, et ce que la dictée en écrit parfois (accents, espaces et majuscules ne comptent pas). */
        val spoken: List<String>,
        /** Paquets Android, du plus courant au moins courant (version « Lite » en dernier). */
        val pkgs: List<String>
    )

    val SERVICES = listOf(
        Service(
            "youtube", "YouTube", Kind.VIDEO, listOf("yt", "youtub"),
            listOf("com.google.android.youtube")
        ),
        Service(
            "youtube_music", "YouTube Music", Kind.MUSIC, listOf("youtube musique", "yt music", "yt musique"),
            listOf("com.google.android.apps.youtube.music")
        ),
        Service(
            "facebook", "Facebook", Kind.SOCIAL, listOf("fb", "facebook lite"),
            listOf("com.facebook.katana", "com.facebook.lite")
        ),
        Service(
            "messenger", "Messenger", Kind.CHAT, listOf("facebook messenger", "messenger facebook"),
            listOf("com.facebook.orca")
        ),
        Service(
            "leboncoin", "Leboncoin", Kind.SHOP, listOf("bon coin"),
            listOf("fr.leboncoin")
        ),
        Service(
            "instagram", "Instagram", Kind.SOCIAL, listOf("insta", "insta gramme", "instagram lite"),
            listOf("com.instagram.android", "com.instagram.lite")
        ),
        Service(
            "tiktok", "TikTok", Kind.SOCIAL, listOf("tic toc", "tik toc", "tiktok lite"),
            listOf("com.zhiliaoapp.musically", "com.zhiliaoapp.musically.go")
        ),
        Service(
            "whatsapp", "WhatsApp", Kind.CHAT, listOf("watsap", "watsapp", "whatsap", "watts app", "what s up", "whatsapp business", "wa business"),
            listOf("com.whatsapp", "com.whatsapp.w4b")
        ),
        Service(
            "snapchat", "Snapchat", Kind.CHAT, listOf("snap"),
            listOf("com.snapchat.android")
        ),
        Service(
            "x", "X", Kind.SOCIAL, listOf("twitter", "x twitter", "reseau x"),
            listOf("com.twitter.android")
        ),
        Service(
            "pinterest", "Pinterest", Kind.SOCIAL, emptyList(),
            listOf("com.pinterest")
        ),
        Service(
            "linkedin", "LinkedIn", Kind.SOCIAL, emptyList(),
            listOf("com.linkedin.android")
        ),
        Service(
            "amazon", "Amazon", Kind.SHOP, listOf("amazone", "amazon shopping"),
            listOf("com.amazon.mShop.android.shopping")
        ),
        Service(
            "vinted", "Vinted", Kind.SHOP, emptyList(),
            listOf("fr.vinted")
        ),
        Service(
            "ebay", "eBay", Kind.SHOP, listOf("i bay"),
            listOf("com.ebay.mobile")
        ),
        Service(
            "aliexpress", "AliExpress", Kind.SHOP, listOf("allez express"),
            listOf("com.alibaba.aliexpresshd")
        ),
        Service(
            "temu", "Temu", Kind.SHOP, listOf("temou"),
            listOf("com.einnovation.temu")
        ),
        Service(
            "spotify", "Spotify", Kind.MUSIC, listOf("spotify lite"),
            listOf("com.spotify.music", "com.spotify.lite")
        ),
        Service(
            "deezer", "Deezer", Kind.MUSIC, emptyList(),
            listOf("deezer.android.app", "deezer.android.app.nobilling")
        ),
        Service(
            "netflix", "Netflix", Kind.VIDEO, emptyList(),
            listOf("com.netflix.mediaclient")
        ),
        Service(
            "maps", "Google Maps", Kind.MAPS, listOf("maps", "google map"),
            listOf("com.google.android.apps.maps")
        ),
        Service(
            "waze", "Waze", Kind.MAPS, emptyList(),
            listOf("com.waze")
        ),
        Service(
            "play_store", "Play Store", Kind.OTHER, listOf("google play store", "google play", "magasin d applications"),
            listOf("com.android.vending")
        ),
        Service(
            "booking", "Booking", Kind.OTHER, listOf("booking point com", "bookingcom"),
            listOf("com.booking")
        ),
        Service(
            "airbnb", "Airbnb", Kind.OTHER, listOf("air b and b"),
            listOf("com.airbnb.android")
        ),
        Service(
            "doctolib", "Doctolib", Kind.OTHER, listOf("docto libre"),
            listOf("fr.doctolib.www")
        ),
        Service(
            "sncf", "SNCF Connect", Kind.OTHER, listOf("sncf", "oui sncf"),
            listOf("com.vsct.vsc.mobile.horaireetresa.android")
        ),
        Service(
            "uber_eats", "Uber Eats", Kind.OTHER, listOf("uber eat", "uber it", "uber its"),
            listOf("com.ubercab.eats")
        ),
        Service(
            "wikipedia", "Wikipédia", Kind.OTHER, listOf("wiki"),
            listOf("org.wikipedia")
        ),
        Service(
            "reddit", "Reddit", Kind.SOCIAL, listOf("redit"),
            listOf("com.reddit.frontpage")
        ),
        Service(
            "twitch", "Twitch", Kind.VIDEO, emptyList(),
            listOf("tv.twitch.android.app")
        ),
        Service(
            "google", "Google", Kind.OTHER, emptyList(),
            listOf("com.google.android.googlequicksearchbox")
        ),
    )

    // ------------------------------------------------------------------ noms

    /** Minuscules, sans accents ni ponctuation ; l'apostrophe devient une espace (« l'appli » -> « l appli »). */
    fun words(s: String): String = TextUtil.norm(s).replace("'", " ").replace(SPACES, " ").trim()

    /** Le nom sans aucune espace : « le bon coin », « You Tube » et « what's app » deviennent « leboncoin », « youtube », « whatsapp ». */
    fun compact(s: String): String = words(s).replace(" ", "")

    private val SPACES = Regex("\\s+")
    private val ARTICLE = Regex("^(?:le|la|les|l|un|une|mon|ma|mes) ")
    private val APP_LEAD = Regex("^(?:(?:l|mon|ma|une|la|cette|mes|les) )?(?:applications?|applis?|apps?)(?: (?:de la|de l|de|du|des|d|pour)(?= ))? ")

    /** Sans « l'appli » ni l'article du début, s'il reste quelque chose (« la météo » -> « meteo », « l appli de musique » -> « musique »). */
    fun bare(words: String): String {
        val w = APP_LEAD.replace(words, "").ifBlank { words }
        return ARTICLE.replace(w, "").ifBlank { w }
    }

    private val byCompact: Map<String, Service> = buildMap {
        SERVICES.forEach { s -> (listOf(s.name) + s.spoken).forEach { put(compact(it), s) } }
    }

    /** Noms d'un seul mot, assez longs pour accepter une lettre de travers. Jamais « Google … » : Google Pay n'est pas Google Play. */
    private val fuzzy: Map<String, Service> =
        SERVICES.filter { ' ' !in it.name && it.key != "google" }.associateBy { compact(it.name) }.filterKeys { it.length >= 6 }

    /**
     * Le service nommé, ou null. La phrase doit être le nom entier : une phrase qui contient seulement un nom ne compte pas.
     * Une lettre de travers passe dans un nom assez long (« pinterst »).
     */
    fun byName(said: String): Service? {
        val w = words(said)
        if (w.isEmpty() || w.length > 40) return null
        val tries = listOf(w, bare(w)).distinct()
        return tries.firstNotNullOfOrNull { byCompact[it.replace(" ", "")] }
            // Un seul mot : « Leboncoin à » n'est pas un nom mal dit, c'est le début de « Leboncoin à Lyon »
            ?: tries.filter { ' ' !in it }.firstNotNullOfOrNull { c -> fuzzy.entries.firstOrNull { closeEnough(c, it.key) }?.value }
    }

    /** Même première lettre et au plus une lettre d'écart (deux dans un nom de dix lettres ou plus) ; jamais sur un nom court. */
    fun closeEnough(a: String, b: String): Boolean {
        val short = minOf(a.length, b.length)
        if (short < 6 || a[0] != b[0]) return false
        val max = if (short >= 10) 2 else 1
        return kotlin.math.abs(a.length - b.length) <= max && TextUtil.levenshtein(a, b) <= max
    }

    fun byPackage(pkg: String): Service? = SERVICES.firstOrNull { pkg in it.pkgs }

    fun byKey(key: String): Service = SERVICES.first { it.key == key }
}
