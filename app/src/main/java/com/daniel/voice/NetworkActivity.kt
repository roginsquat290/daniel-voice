package com.daniel.voice

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.daniel.voice.HealthColors.BAD
import com.daniel.voice.HealthColors.CARD
import com.daniel.voice.HealthColors.CARD2
import com.daniel.voice.HealthColors.CYAN
import com.daniel.voice.HealthColors.DIM
import com.daniel.voice.HealthColors.GOOD
import com.daniel.voice.HealthColors.INDIGO
import com.daniel.voice.HealthColors.LILAC
import com.daniel.voice.HealthColors.NAVY
import com.daniel.voice.HealthColors.STROKE
import com.daniel.voice.HealthColors.WARN
import com.daniel.voice.NetworkTools.Kind
import com.daniel.voice.NetworkTools.Panel
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gestionnaire de réseau : connexion actuelle, tests (latence, DNS, débit), consommation de données,
 * réseaux Wi-Fi à proximité, raccourcis vers les bons réglages et conseils. Aucun réglage n'est changé
 * à la place de l'utilisateur : les boutons ouvrent l'écran Android correspondant.
 */
class NetworkActivity : Activity() {

    companion object {
        const val EXTRA_ACTION = "net_action"
        private const val REQ_LOCATION = 61

        /** Ouvre le gestionnaire. [action] : "test" (latence et DNS), "speed" (test de débit), "data" (consommation). */
        fun open(ctx: Context, action: String? = null) {
            try {
                val i = Intent(ctx, NetworkActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (action != null) i.putExtra(EXTRA_ACTION, action)
                if (!PhoneActions(ctx).start(i)) ctx.startActivity(i)
            } catch (_: Exception) {
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newFixedThreadPool(2)
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout

    private var conn: NetworkInfo.Connection? = null
    private var latency1: Long? = null
    private var latency8: Long? = null
    private var dnsMs: Long? = null
    private var testing = false
    private var speedMbps: Double? = null
    private var speedLive: String? = null
    private var speedCancel: AtomicBoolean? = null
    private var usage: NetworkInfo.Usage? = null
    private var usageLoading = false
    private var nearby: List<NetworkInfo.Nearby>? = null
    private var dataCard: LinearLayout? = null
    private var pendingAfterLocation: (() -> Unit)? = null
    private var verdict: NetworkTools.Verdict? = null
    private var detailsOpen = false

    /** Vrai tant que l'écran peut encore être dessiné (ni en fermeture, ni détruit, ni recréé). */
    private fun alive() = !isFinishing && !isDestroyed

    /** Exécute [block] sur le fil principal seulement si l'écran est encore vivant. */
    private fun ui(block: () -> Unit) {
        main.post { if (alive()) block() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(NAVY))
        window.statusBarColor = NAVY
        window.navigationBarColor = NAVY
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        scroll = ScrollView(this).apply { setBackgroundColor(NAVY); isFillViewport = true; addView(content) }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        setContentView(scroll)
        refresh()
        handleAction(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAction(intent)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        if (usage == null && NetworkInfo.hasUsageAccess(this)) loadUsage()
    }

    override fun onDestroy() {
        speedCancel?.set(true)
        main.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun handleAction(i: Intent?) {
        when (i?.getStringExtra(EXTRA_ACTION)) {
            "test" -> runTests()
            "speed" -> { detailsOpen = true; askSpeedTest() }
            "data" -> main.postDelayed({ if (alive()) dataCard?.let { scroll.smoothScrollTo(0, it.top) } }, 400)
        }
        i?.removeExtra(EXTRA_ACTION)
    }

    private fun refresh() {
        worker.execute {
            val c = try { NetworkInfo.read(this) } catch (_: Exception) { null }
            ui { conn = c; render() }
        }
    }

    // ------------------------------------------------------------------ rendu

    private fun render() {
        val y = scroll.scrollY
        content.removeAllViews()
        dataCard = null
        content.addView(header())
        content.addView(simpleCard(), lp(dp(12)))
        content.addView(detailsToggle(), lp(dp(12)))
        if (detailsOpen) {
            content.addView(connectionCard(), lp(dp(12)))
            content.addView(testsCard(), lp(dp(12)))
            content.addView(tipsCard(), lp(dp(12)))
        }
        content.addView(usageCard().also { dataCard = it }, lp(dp(12)))
        if (Edition.LOCATION) content.addView(nearbyCard(), lp(dp(12)))
        content.addView(actionsCard(), lp(dp(12)))
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun header(): View {
        val band = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(12), dp(16))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(INDIGO, CYAN)).apply { cornerRadius = dp(18).toFloat() }
        }
        band.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_network)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x33FFFFFF) }
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(14) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = "Gestionnaire de réseau"; setTextColor(Color.WHITE); textSize = 21f; setTypeface(typeface, Typeface.BOLD)
        })
        texts.addView(TextView(this).apply {
            text = "Connexion, tests, consommation et réglages, au même endroit."
            setTextColor(0xFFEFF1FF.toInt()); textSize = 13.5f; setPadding(0, dp(4), 0, 0)
        })
        band.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        band.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_refresh)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            contentDescription = "Actualiser"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x26FFFFFF) }
            setOnClickListener { refresh(); if (NetworkInfo.hasUsageAccess(this@NetworkActivity)) loadUsage() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        return band
    }

    /** Carte principale : un gros bouton et une réponse en une phrase, sans vocabulaire technique. */
    private fun simpleCard(): View {
        val card = detailCard(R.drawable.ic_pulse, "État de la connexion")
        val v = verdict
        val c = conn
        val (sentence, color) = when {
            testing -> "Test en cours, quelques secondes…" to CYAN
            v != null -> v.sentence to when (v.level) {
                NetworkTools.Level.OK -> GOOD; NetworkTools.Level.WARN -> WARN
                NetworkTools.Level.BAD -> BAD; NetworkTools.Level.INFO -> CYAN
            }
            c?.kind == Kind.NONE -> "Le téléphone n'est relié à aucun réseau pour l'instant." to BAD
            else -> "Lance le test : le résultat s'affiche en une phrase." to LILAC
        }
        card.addView(TextView(this).apply {
            text = sentence; setTextColor(color); textSize = 19f; setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
        })
        card.addView(button(if (testing) "Test en cours…" else if (v != null) "Relancer le test" else "Tester la connexion", true) {
            if (!testing) runTests()
        }.apply { textSize = 18f; setPadding(dp(14), dp(18), dp(14), dp(18)) }, lp(dp(10)))
        line(card, "Le test interroge des serveurs publics (Cloudflare et Google). Aucune donnée personnelle n'est transmise.", DIM)
        return card
    }

    private fun detailsToggle(): View = button(if (detailsOpen) "Masquer les détails" else "Détails", false) {
        detailsOpen = !detailsOpen
        render()
    }

    private fun connectionCard(): View {
        val c = conn
        val card = detailCard(if (c?.kind == Kind.MOBILE) R.drawable.ic_smartphone else R.drawable.ic_network, "Connexion actuelle")
        if (c == null) { line(card, "Lecture en cours…", DIM); return card }
        val stateColor = when {
            c.kind == Kind.NONE -> BAD
            !c.validated -> WARN
            else -> GOOD
        }
        card.addView(TextView(this).apply {
            text = when (c.kind) {
                Kind.NONE -> "Hors ligne"
                Kind.WIFI -> c.ssid ?: "Wi-Fi"
                else -> c.label
            }
            setTextColor(Color.WHITE); textSize = 22f; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setPadding(0, dp(10), 0, 0)
        })
        card.addView(chipRow(listOfNotNull(
            (if (c.kind == Kind.NONE) "Aucune connexion" else if (c.validated) "Internet accessible" else "Sans accès internet") to stateColor,
            if (c.kind == Kind.WIFI) "Wi-Fi" to CYAN else null,
            c.mobileGen?.takeIf { c.kind == Kind.MOBILE }?.let { it to CYAN },
            if (c.vpn) "VPN actif" to WARN else null,
            if (c.metered) "Facturé à l'usage" to LILAC else if (c.kind != Kind.NONE) "Illimité" to LILAC else null,
        )))
        if (c.kind == Kind.WIFI) {
            if (c.ssid == null && !Edition.LOCATION) {
                line(card, "Android affiche le nom de ton réseau dans ses réglages Wi-Fi.", DIM)
                card.addView(button("Voir mon réseau Wi-Fi", false) { openPanel(Panel.WIFI) }, lp(dp(8)))
            } else if (c.ssid == null) {
                val why = if (!NetworkInfo.hasLocation(this)) "Android cache le nom du Wi-Fi sans l'autorisation de localisation."
                else if (!NetworkInfo.locationEnabled(this)) "La localisation est coupée : Android cache alors le nom du Wi-Fi."
                else "Le nom du réseau est masqué."
                line(card, why, DIM)
                if (!NetworkInfo.hasLocation(this)) card.addView(button("Afficher le nom du Wi-Fi", false) { askLocation { refresh() } }, lp(dp(8)))
                else if (!NetworkInfo.locationEnabled(this)) card.addView(button("Activer la localisation", false) { openPanel(Panel.LOCATION) }, lp(dp(8)))
            }
            c.rssi?.let { kv(card, "Signal", "${NetworkTools.rssiLabel(it)} ($it dBm, ${NetworkTools.rssiLevel(it)}/4)", colorLevel(NetworkTools.rssiLevel(it))) }
            c.band?.let { b ->
                val ch = c.frequency?.let { NetworkTools.channel(it) } ?: 0
                kv(card, "Bande", b.label + (if (ch > 0) ", canal $ch" else "") + (c.frequency?.let { " ($it MHz)" } ?: ""))
            }
            c.linkMbps?.let { kv(card, "Vitesse de liaison", "$it Mbit/s") }
            c.wifiStandard?.let { kv(card, "Norme", it) }
        }
        if (c.mobileLevel != null || c.operator != null) {
            if (c.kind == Kind.WIFI) small(card, "Réseau mobile")
            c.operator?.let { kv(card, "Opérateur", it) }
            c.mobileGen?.let { kv(card, "Génération", it) }
            c.mobileLevel?.let { kv(card, "Signal mobile", NetworkTools.levelLabel(it) + (c.mobileDbm?.let { d -> " ($d dBm)" } ?: ""), colorLevel(it)) }
        }
        if (c.kind != Kind.NONE) {
            small(card, "Adresses")
            if (c.ips.isEmpty()) kv(card, "IP locale", "Inconnue") else c.ips.forEachIndexed { i, ip -> kv(card, if (i == 0) "IP locale" else "", ip) }
            kv(card, "Passerelle", c.gateway ?: "Inconnue")
            if (c.dns.isEmpty()) kv(card, "Serveurs DNS", "Inconnus") else c.dns.forEachIndexed { i, d -> kv(card, if (i == 0) "Serveurs DNS" else "", d) }
            kv(card, "DNS privé", when {
                c.privateDns && c.privateDnsName != null -> "Actif (${c.privateDnsName})"
                c.privateDns -> "Actif (automatique)"
                Build.VERSION.SDK_INT < 28 -> "Non disponible (Android 9 requis)"
                else -> "Inactif"
            }, if (c.privateDns) GOOD else null)
            kv(card, "VPN", if (c.vpn) "Actif" else "Aucun")
            kv(card, "Facturation", if (c.metered) "Réseau facturé à l'usage" else "Réseau illimité")
            if (c.downKbps > 0) kv(card, "Débit estimé par Android", "${c.downKbps / 1000} / ${c.upKbps / 1000} Mbit/s")
        }
        kv(card, "Économiseur de données", if (c.dataSaver) "Actif" else "Inactif", if (c.dataSaver) WARN else null)
        return card
    }

    private fun testsCard(): View {
        val card = detailCard(R.drawable.ic_pulse, "Tester ma connexion")
        line(card, "Latence vers 1.1.1.1 et 8.8.8.8, temps de réponse DNS et débit descendant. Rien n'est lancé sans ton appui.", DIM)
        fun ms(v: Long?) = when {
            testing && v == null -> "Mesure…"
            v == null -> "—"
            else -> "$v ms"
        }
        fun msColor(v: Long?, slow: Long) = v?.let { if (it > slow) WARN else GOOD }
        kv(card, "Latence Cloudflare (1.1.1.1)", ms(latency1), msColor(latency1, NetworkTools.SLOW_LATENCY_MS))
        kv(card, "Latence Google (8.8.8.8)", ms(latency8), msColor(latency8, NetworkTools.SLOW_LATENCY_MS))
        kv(card, "Résolution DNS", ms(dnsMs), msColor(dnsMs, NetworkTools.SLOW_DNS_MS))
        kv(card, "Débit descendant", speedLive ?: speedMbps?.let { NetworkTools.formatMbps(it) } ?: "—",
            speedMbps?.let { if (it < NetworkTools.SLOW_DOWN_MBPS) WARN else GOOD })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(if (testing) "Test en cours…" else "Latence et DNS", true) { if (!testing) runTests() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(button(if (speedCancel != null) "Arrêter" else "Test de débit", false) {
            val c = speedCancel
            if (c != null) c.set(true) else askSpeedTest()
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
        card.addView(row, lp(dp(12)))
        return card
    }

    private fun tipsCard(): View {
        val card = detailCard(R.drawable.ic_bolt, "Diagnostic et conseils")
        val c = conn ?: return card.also { line(it, "Lecture en cours…", DIM) }
        val tips = NetworkTools.diagnose(snapshot(c))
        tips.forEach { t ->
            val color = when (t.level) {
                NetworkTools.Level.OK -> GOOD; NetworkTools.Level.INFO -> CYAN
                NetworkTools.Level.WARN -> WARN; NetworkTools.Level.BAD -> BAD
            }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = round((color and 0x00FFFFFF) or 0x18000000, dp(12))
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            box.addView(TextView(this).apply { text = t.title; setTextColor(color); textSize = 14.5f; setTypeface(typeface, Typeface.BOLD) })
            box.addView(TextView(this).apply { text = t.text; setTextColor(LILAC); textSize = 13f; setPadding(0, dp(3), 0, 0) })
            t.panel?.let { p ->
                box.addView(TextView(this).apply {
                    text = "Ouvrir le réglage"
                    setTextColor(CYAN); textSize = 13f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(6), 0, 0)
                    setOnClickListener { openPanel(p) }
                })
            }
            card.addView(box, lp(dp(8)))
        }
        if (latency1 == null && dnsMs == null && !testing) line(card, "Lance « Latence et DNS » pour un diagnostic plus complet.", DIM)
        return card
    }

    private fun usageCard(): LinearLayout {
        val card = detailCard(R.drawable.ic_storage, "Consommation de données")
        if (!Edition.APP_USAGE) {
            line(card, "Android compte les données de chaque appli, en Wi-Fi et en données mobiles.", DIM)
            card.addView(button("Voir ma consommation", false) { openPanel(Panel.MOBILE_DATA) }.apply { tag = "reseau_donnees" }, lp(dp(10)))
            return card
        }
        if (!NetworkInfo.hasUsageAccess(this)) {
            line(card, "Pour compter les données par appli, Android demande l'« accès aux données d'utilisation ». Les chiffres restent sur ton téléphone.", DIM)
            card.addView(button("Autoriser l'accès", true) { openUsageAccess() }, lp(dp(10)))
            return card
        }
        val u = usage
        if (u == null) {
            line(card, if (usageLoading) "Calcul en cours…" else "Touche pour calculer.", DIM)
            if (!usageLoading) card.addView(button("Calculer", false) { loadUsage() }, lp(dp(8)))
            return card
        }
        small(card, "Ce mois-ci (depuis le 1er)")
        kv(card, "Wi-Fi", NetworkTools.formatBytes(u.wifi))
        kv(card, "Données mobiles", u.mobile?.let { NetworkTools.formatBytes(it) } ?: "Non lisible sur cette version d'Android")
        if (u.apps.isNotEmpty()) {
            small(card, "Par appli")
            u.apps.take(15).forEach { a ->
                kv(card, a.label, buildString {
                    append(NetworkTools.formatBytes(a.total))
                    if (u.mobileReadable && a.mobile > 0) append(" (mobile ${NetworkTools.formatBytes(a.mobile)})")
                })
            }
        }
        card.addView(button("Limites et alertes de données", false) { openPanel(Panel.MOBILE_DATA) }, lp(dp(10)))
        return card
    }

    private fun nearbyCard(): View {
        val card = detailCard(R.drawable.ic_network, "Réseaux Wi-Fi à proximité")
        if (!NetworkInfo.hasLocation(this)) {
            line(card, "Android exige l'autorisation de localisation pour lister les Wi-Fi autour de toi. Daniel ne s'en sert pas pour te localiser.", DIM)
            card.addView(button("Autoriser et chercher", false) { askLocation { scan() } }, lp(dp(10)))
        } else {
            val list = nearby
            if (list == null) card.addView(button("Chercher les réseaux", false) { scan() }, lp(dp(10)))
            else if (list.isEmpty()) line(card, if (NetworkInfo.locationEnabled(this)) "Aucun réseau visible pour l'instant." else "Active la localisation pour voir les réseaux.", DIM)
            else {
                list.take(20).forEach { n ->
                    kv(card, n.ssid + if (n.ssid == conn?.ssid) "  (connecté)" else "",
                        listOfNotNull(n.band?.label, NetworkTools.rssiLabel(n.rssi), if (n.secured) "protégé" else "ouvert").joinToString(" · "),
                        if (!n.secured) WARN else colorLevel(NetworkTools.rssiLevel(n.rssi)))
                }
                card.addView(button("Actualiser", false) { scan() }, lp(dp(10)))
            }
        }
        line(card, "Les réseaux enregistrés et leurs mots de passe ne sont pas lisibles par une appli : Android les protège. Pour les voir ou partager un mot de passe, passe par Réglages, Wi-Fi.", DIM)
        return card
    }

    private fun actionsCard(): View {
        val card = detailCard(R.drawable.ic_settings, "Réglages rapides")
        line(card, "Chaque bouton ouvre l'écran Android correspondant : rien n'est changé sans toi.", DIM)
        val items = listOf(
            "Connexion internet" to Panel.INTERNET, "Wi-Fi" to Panel.WIFI,
            "Données mobiles" to Panel.MOBILE_DATA, "DNS privé" to Panel.PRIVATE_DNS,
            "VPN" to Panel.VPN, "Point d'accès" to Panel.HOTSPOT,
            "Mode avion" to Panel.AIRPLANE, "Économiseur de données" to Panel.DATA_SAVER,
            "NFC" to Panel.NFC, "Localisation" to Panel.LOCATION,
        )
        items.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { i, (label, p) ->
                row.addView(button(label, false) { openPanel(p) },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dp(10) })
            }
            card.addView(row, lp(dp(8)))
        }
        return card
    }

    // ------------------------------------------------------------------ actions

    private fun snapshot(c: NetworkInfo.Connection) = NetworkTools.Snapshot(
        kind = c.kind, wifiRssi = c.rssi, band = c.band,
        mobileLevel = if (c.kind == Kind.MOBILE) c.mobileLevel else null,
        latencyMs = listOfNotNull(latency1, latency8).minOrNull(), dnsMs = dnsMs, downMbps = speedMbps,
        privateDns = c.privateDns, vpn = c.vpn, dataSaver = c.dataSaver,
        validated = c.validated || c.kind == Kind.NONE,
    )

    private fun runTests() {
        if (testing) return
        testing = true; latency1 = null; latency8 = null; dnsMs = null; verdict = null
        render()
        worker.execute {
            val fresh = try { NetworkInfo.read(this) } catch (_: Exception) { null }
            val a = NetworkInfo.tcpLatency("1.1.1.1")
            ui { latency1 = a; render() }
            val b = NetworkInfo.tcpLatency("8.8.8.8")
            ui { latency8 = b; render() }
            val d = listOf("example.com", "wikipedia.org", "google.com").mapNotNull { NetworkInfo.dnsTime(this, it) }.minOrNull()
            ui {
                dnsMs = d; testing = false
                if (fresh != null) conn = fresh
                conn?.let { verdict = NetworkTools.verdict(snapshot(it), a != null || b != null, d != null) }
                render()
            }
        }
    }

    private fun askSpeedTest() {
        if (speedCancel != null) return
        val c = conn ?: NetworkInfo.read(this)
        if (c.kind == Kind.NONE) { toast("Pas de connexion : impossible de mesurer le débit."); return }
        if (c.kind == Kind.MOBILE || c.metered) {
            AlertDialog.Builder(this)
                .setTitle("Test sur données mobiles")
                .setMessage("Le test télécharge environ 10 Mo, décomptés de ton forfait. Tu peux l'arrêter à tout moment.")
                .setPositiveButton("Lancer") { _, _ -> runSpeedTest() }
                .setNegativeButton("Annuler", null)
                .show()
        } else runSpeedTest()
    }

    private fun runSpeedTest() {
        val cancel = AtomicBoolean(false)
        speedCancel = cancel; speedMbps = null; speedLive = "Démarrage…"
        render()
        worker.execute {
            val r = NetworkInfo.speedTest(NetworkInfo.SPEED_BYTES, cancel) { bytes, mbps ->
                ui {
                    if (speedCancel === cancel) {
                        speedLive = "${NetworkTools.formatMbps(mbps)} (${NetworkTools.formatBytes(bytes)})"
                        render()
                    }
                }
            }
            ui {
                speedCancel = null; speedLive = null
                speedMbps = r
                if (r == null) toast(if (cancel.get()) "Test de débit arrêté." else "Le test de débit n'a pas abouti.")
                render()
            }
        }
    }

    private fun loadUsage() {
        if (usageLoading) return
        usageLoading = true
        worker.execute {
            val u = try { NetworkInfo.monthUsage(this) } catch (_: Exception) { null }
            ui { usage = u; usageLoading = false; render() }
        }
    }

    private fun scan() {
        worker.execute {
            val first = NetworkInfo.nearby(this, rescan = true)
            ui { nearby = first; render() }
            // Le scan demandé arrive quelques secondes plus tard. Quitter l'écran interrompt l'attente
            // (shutdownNow) : on s'arrête proprement au lieu de laisser l'exception fermer l'appli.
            try {
                Thread.sleep(4000)
            } catch (_: InterruptedException) {
                return@execute
            }
            if (Thread.currentThread().isInterrupted) return@execute
            val second = NetworkInfo.nearby(this, rescan = false)
            ui { nearby = second; render() }
        }
    }

    private fun askLocation(then: () -> Unit) {
        if (NetworkInfo.hasLocation(this)) { then(); return }
        AlertDialog.Builder(this)
            .setTitle("Autorisation de localisation")
            .setMessage("Android considère le nom des Wi-Fi comme une information de position. Pour afficher ton réseau et ceux autour de toi, il faut autoriser la localisation. Daniel ne s'en sert pas pour te localiser et rien ne quitte le téléphone.")
            .setPositiveButton("Continuer") { _, _ ->
                pendingAfterLocation = then
                requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOCATION)
            }
            .setNegativeButton("Plus tard", null)
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_LOCATION) return
        val action = pendingAfterLocation
        pendingAfterLocation = null
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) action?.invoke()
        else if (permissions.isNotEmpty() && !shouldShowRequestPermissionRationale(permissions[0])) {
            toast("Autorisation refusée. Tu peux l'accorder dans les réglages de l'appli, rubrique Autorisations.")
            tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } else render()
    }

    private fun openUsageAccess() {
        toast("Cherche Daniel dans la liste et active l'accès.")
        if (!tryStart(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName"))))
            tryStart(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    private fun openPanel(p: Panel) {
        val intents = mutableListOf<Intent>()
        fun a(action: String) = intents.add(Intent(action))
        val q = Build.VERSION.SDK_INT >= 29
        when (p) {
            Panel.INTERNET -> { if (q) a(Settings.Panel.ACTION_INTERNET_CONNECTIVITY); a(Settings.ACTION_WIRELESS_SETTINGS) }
            Panel.WIFI -> { if (q) a(Settings.Panel.ACTION_WIFI); a(Settings.ACTION_WIFI_SETTINGS) }
            Panel.NFC -> { if (q) a(Settings.Panel.ACTION_NFC); a(Settings.ACTION_NFC_SETTINGS) }
            Panel.MOBILE_DATA -> { if (Build.VERSION.SDK_INT >= 28) a(Settings.ACTION_DATA_USAGE_SETTINGS); a(Settings.ACTION_DATA_ROAMING_SETTINGS) }
            Panel.PRIVATE_DNS -> {
                toast("Choisis « Nom d'hôte du fournisseur » puis saisis dns.google ou one.one.one.one.")
                a("android.settings.PRIVATE_DNS_SETTINGS")
            }
            Panel.VPN -> a(Settings.ACTION_VPN_SETTINGS)
            Panel.HOTSPOT -> {
                a("android.settings.TETHER_SETTINGS")
                intents.add(Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"))
            }
            Panel.AIRPLANE -> a(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            Panel.DATA_SAVER -> { a("android.settings.DATA_SAVER_SETTINGS"); if (Build.VERSION.SDK_INT >= 28) a(Settings.ACTION_DATA_USAGE_SETTINGS) }
            Panel.LOCATION -> a(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        }
        a(Settings.ACTION_WIRELESS_SETTINGS)
        if (intents.none { tryStart(it) }) toast("Cet écran n'existe pas sur ce téléphone.")
    }

    private fun tryStart(i: Intent): Boolean = try {
        startActivity(i); true
    } catch (_: Exception) {
        false
    }

    // ------------------------------------------------------------------ petites vues

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun colorLevel(level: Int) = when {
        level >= 3 -> GOOD; level == 2 -> WARN; else -> BAD
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = top }

    private fun round(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius.toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun detailCard(icon: Int, title: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(CARD2, CARD)).apply {
            cornerRadius = dp(18).toFloat(); setStroke(dp(1), STROKE)
        }
        setPadding(dp(16), dp(14), dp(16), dp(14))
        addView(LinearLayout(this@NetworkActivity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(this@NetworkActivity).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(CYAN)
                background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor((CYAN and 0x00FFFFFF) or 0x24000000) }
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
            addView(TextView(this@NetworkActivity).apply {
                text = title; setTextColor(Color.WHITE); textSize = 16f; setTypeface(typeface, Typeface.BOLD)
            })
        })
    }

    private fun chipRow(chips: List<Pair<String, Int>>) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(8), 0, dp(4))
        chips.forEach { (t, color) ->
            addView(TextView(this@NetworkActivity).apply {
                text = t; setTextColor(color); textSize = 11.5f; setTypeface(typeface, Typeface.BOLD)
                background = round((color and 0x00FFFFFF) or 0x22000000, dp(10))
                setPadding(dp(8), dp(3), dp(8), dp(3))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }
    }

    private fun button(t: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = t
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE); textSize = 14f; setTypeface(typeface, Typeface.BOLD)
        background = if (primary) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(INDIGO, CYAN)).apply { cornerRadius = dp(14).toFloat() }
        else round(0x00000000, dp(14), STROKE)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun kv(card: LinearLayout, k: String, v: String, color: Int? = null) {
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(5), 0, dp(1))
            addView(TextView(this@NetworkActivity).apply { text = k; setTextColor(DIM); textSize = 13f },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@NetworkActivity).apply {
                text = v; setTextColor(color ?: Color.WHITE); textSize = 13f; gravity = Gravity.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f))
        })
    }

    private fun line(card: LinearLayout, t: String, color: Int) {
        card.addView(TextView(this).apply { text = t; setTextColor(color); textSize = 13f; setPadding(0, dp(8), 0, 0) })
    }

    private fun small(card: LinearLayout, t: String) {
        card.addView(TextView(this).apply {
            text = t.uppercase(Locale.FRANCE); setTextColor(CYAN); textSize = 11f; letterSpacing = 0.1f; setPadding(0, dp(12), 0, dp(2))
        })
    }
}
