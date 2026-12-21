package com.daniel.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.DnsResolver
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Process
import android.os.SystemClock
import android.telephony.CellSignalStrengthCdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthTdscdma
import android.telephony.CellSignalStrengthWcdma
import android.telephony.TelephonyManager
import com.daniel.voice.NetworkTools.Kind
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gestionnaire de réseau : lecture de l'état de la connexion et mesures (latence, DNS, débit, consommation).
 * Lecture seule : rien n'est modifié dans les réglages. Les mesures ne partent que sur demande de l'utilisateur.
 */
object NetworkInfo {

    data class Connection(
        val kind: Kind,
        val label: String,
        val ssid: String? = null,
        val ssidHidden: Boolean = false,
        val rssi: Int? = null,
        val linkMbps: Int? = null,
        val frequency: Int? = null,
        val band: NetworkTools.Band? = null,
        val wifiStandard: String? = null,
        val mobileGen: String? = null,
        val mobileLevel: Int? = null,
        val mobileDbm: Int? = null,
        val operator: String? = null,
        val ips: List<String> = emptyList(),
        val gateway: String? = null,
        val dns: List<String> = emptyList(),
        val privateDns: Boolean = false,
        val privateDnsName: String? = null,
        val vpn: Boolean = false,
        val metered: Boolean = false,
        val dataSaver: Boolean = false,
        val validated: Boolean = false,
        val downKbps: Int = 0,
        val upKbps: Int = 0,
    )

    fun hasLocation(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun locationEnabled(ctx: Context): Boolean = try {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled
        else lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    } catch (_: Exception) {
        false
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun read(ctx: Context): Connection {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = try { cm.activeNetwork } catch (_: Exception) { null }
        val caps = net?.let { try { cm.getNetworkCapabilities(it) } catch (_: Exception) { null } }
        val dataSaver = try { cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED } catch (_: Exception) { false }
        if (caps == null) return Connection(Kind.NONE, "Aucune connexion", dataSaver = dataSaver)
        val lp = try { cm.getLinkProperties(net) } catch (_: Exception) { null }
        val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
            (try { cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true } } catch (_: Exception) { false })
        val kind = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Kind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Kind.MOBILE
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Kind.ETHERNET
            else -> Kind.OTHER
        }
        val ips = lp?.linkAddresses?.mapNotNull { la ->
            val a = la.address
            if (a.isLoopbackAddress || a.isLinkLocalAddress) null else a.hostAddress?.substringBefore('%')
        }?.sortedBy { if (it.contains(':')) 1 else 0 } ?: emptyList()
        val gateway = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null && it.gateway is Inet4Address }?.gateway?.hostAddress
            ?: lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway?.isAnyLocalAddress == false }?.gateway?.hostAddress?.substringBefore('%')
        val dns = lp?.dnsServers?.mapNotNull { it.hostAddress?.substringBefore('%') } ?: emptyList()
        val privDns = if (Build.VERSION.SDK_INT >= 28) lp?.isPrivateDnsActive == true else false
        val privName = if (Build.VERSION.SDK_INT >= 28) lp?.privateDnsServerName else null
        var c = Connection(
            kind = kind,
            label = when (kind) {
                Kind.WIFI -> "Wi-Fi"; Kind.MOBILE -> "Données mobiles"; Kind.ETHERNET -> "Ethernet"; else -> "Autre"
            },
            ips = ips, gateway = gateway, dns = dns, privateDns = privDns, privateDnsName = privName, vpn = vpn,
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            dataSaver = dataSaver,
            validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            downKbps = caps.linkDownstreamBandwidthKbps, upKbps = caps.linkUpstreamBandwidthKbps,
        )
        if (kind == Kind.WIFI) {
            try {
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val wi = wm.connectionInfo
                if (wi != null) {
                    val freq = wi.frequency.takeIf { it > 0 }
                    val ssid = NetworkTools.cleanSsid(wi.ssid)
                    c = c.copy(
                        ssid = ssid, ssidHidden = ssid == null,
                        rssi = wi.rssi.takeIf { it in -127..0 },
                        linkMbps = wi.linkSpeed.takeIf { it > 0 },
                        frequency = freq, band = freq?.let { NetworkTools.bandFromFrequency(it) },
                        wifiStandard = if (Build.VERSION.SDK_INT >= 30) wifiStandard(wi.wifiStandard) else null,
                    )
                }
            } catch (_: Exception) {
            }
        }
        // Le signal mobile est utile même en Wi-Fi (repli) : lu sans autorisation sur Android 9 et plus.
        mobile(ctx)?.let { (gen, level, dbm, op) -> c = c.copy(mobileGen = gen, mobileLevel = level, mobileDbm = dbm, operator = op) }
        if (kind == Kind.MOBILE && c.mobileGen != null) c = c.copy(label = "Données mobiles ${c.mobileGen}")
        return c
    }

    private fun wifiStandard(s: Int): String? = when (s) {
        4 -> "Wi-Fi 4 (802.11n)"
        5 -> "Wi-Fi 5 (802.11ac)"
        6 -> "Wi-Fi 6 (802.11ax)"
        7 -> "WiGig (802.11ad, 60 GHz)"
        8 -> "Wi-Fi 7 (802.11be)"
        1 -> "802.11a/b/g"
        else -> null
    }

    @androidx.annotation.RequiresApi(29)
    private fun generation(cells: List<android.telephony.CellSignalStrength>, best: android.telephony.CellSignalStrength?): String? = when {
        cells.any { it is CellSignalStrengthNr } -> "5G"
        best == null -> null
        best is CellSignalStrengthLte -> "4G"
        best is CellSignalStrengthWcdma || best is CellSignalStrengthTdscdma -> "3G"
        best is CellSignalStrengthGsm || best is CellSignalStrengthCdma -> "2G"
        else -> null
    }

    data class Mobile(val gen: String?, val level: Int?, val dbm: Int?, val operator: String?)

    private fun mobile(ctx: Context): Mobile? = try {
        val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        if (tm == null || tm.simState != TelephonyManager.SIM_STATE_READY) null else {
            val op = tm.networkOperatorName?.takeIf { it.isNotBlank() }
            if (Build.VERSION.SDK_INT >= 28) {
                val ss = tm.signalStrength
                val cells = if (Build.VERSION.SDK_INT >= 29) ss?.cellSignalStrengths.orEmpty() else emptyList()
                val best = cells.maxByOrNull { it.level }
                val gen = if (Build.VERSION.SDK_INT >= 29) generation(cells, best) else null
                Mobile(gen, ss?.level, best?.dbm?.takeIf { it in -150..-20 }, op)
            } else Mobile(null, null, null, op)
        }
    } catch (_: Exception) {
        null
    }

    /** Phrase courte pour la voix. */
    fun sentence(ctx: Context, c: Connection = read(ctx)): String = when (c.kind) {
        Kind.NONE -> "Tu n'es pas connecté à internet."
        Kind.WIFI -> buildString {
            append(if (c.ssid != null) "Tu es connecté au Wi-Fi ${c.ssid}" else "Tu es connecté en Wi-Fi")
            c.band?.let { append(" en ${it.label}") }
            c.rssi?.let { append(", signal ${NetworkTools.rssiLabel(it).lowercase()}") }
            c.linkMbps?.let { append(", liaison à $it mégabits") }
            append(".")
            if (!c.validated) append(" Mais internet ne répond pas.")
            if (c.vpn) append(" Un VPN est actif.")
        }
        Kind.MOBILE -> buildString {
            append("Tu es en données mobiles")
            c.mobileGen?.let { append(" $it") }
            c.operator?.let { append(" chez $it") }
            c.mobileLevel?.let { append(", signal ${NetworkTools.levelLabel(it).lowercase()}") }
            append(".")
            if (c.dataSaver) append(" L'économiseur de données est actif.")
            if (c.vpn) append(" Un VPN est actif.")
        }
        else -> "Tu es connecté en ${c.label}."
    }

    // ------------------------------------------------------------------ mesures

    /** Temps d'ouverture d'une connexion TCP (équivalent d'un ping sans droits particuliers), en ms ; null si échec. */
    fun tcpLatency(host: String, port: Int = 443, timeoutMs: Int = 3000): Long? = try {
        val addr = InetAddress.getByName(host)
        var best: Long? = null
        repeat(3) {
            Socket().use { s ->
                val t0 = SystemClock.elapsedRealtimeNanos()
                s.connect(InetSocketAddress(addr, port), timeoutMs)
                val ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000
                best = if (best == null) ms else minOf(best!!, ms)
            }
        }
        best
    } catch (_: Exception) {
        null
    }

    /** Temps de résolution DNS en ms (sans le cache du téléphone sur Android 10+) ; null si échec. */
    fun dnsTime(ctx: Context, host: String): Long? {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val latch = CountDownLatch(1)
                var ok = false
                val ex = Executors.newSingleThreadExecutor()
                val t0 = SystemClock.elapsedRealtimeNanos()
                var t1 = 0L
                DnsResolver.getInstance().query(cm.activeNetwork, host, DnsResolver.FLAG_NO_CACHE_LOOKUP, ex, CancellationSignal(),
                    object : DnsResolver.Callback<List<InetAddress>> {
                        override fun onAnswer(answer: List<InetAddress>, rcode: Int) {
                            t1 = SystemClock.elapsedRealtimeNanos(); ok = answer.isNotEmpty(); latch.countDown()
                        }
                        override fun onError(error: DnsResolver.DnsException) { latch.countDown() }
                    })
                latch.await(5, TimeUnit.SECONDS)
                ex.shutdown()
                if (ok) return (t1 - t0) / 1_000_000
            } catch (_: Exception) {
            }
        }
        return try {
            val t0 = SystemClock.elapsedRealtimeNanos()
            InetAddress.getAllByName(host)
            (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000
        } catch (_: Exception) {
            null
        }
    }

    const val SPEED_URL = "https://speed.cloudflare.com/__down?bytes="
    const val SPEED_BYTES = 10_000_000L

    /**
     * Test de débit descendant : télécharge [bytes] octets (jetés aussitôt) et mesure le débit.
     * [progress] reçoit (octets reçus, débit courant en Mbit/s). S'arrête dès que [cancel] passe à true.
     */
    fun speedTest(bytes: Long, cancel: AtomicBoolean, progress: (Long, Double) -> Unit): Double? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(SPEED_URL + bytes).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 10000; useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
            }
            conn.inputStream.use { ins ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                val first = ins.read(buf)
                if (first <= 0) return null
                val t0 = SystemClock.elapsedRealtimeNanos()
                var lastReport = t0
                while (!cancel.get()) {
                    val r = ins.read(buf)
                    if (r < 0) break
                    total += r
                    val now = SystemClock.elapsedRealtimeNanos()
                    if (now - lastReport > 250_000_000L) {
                        lastReport = now
                        progress(total, NetworkTools.throughputMbps(total, now - t0))
                    }
                    if (now - t0 > 20_000_000_000L) break // 20 s au plus
                }
                if (cancel.get()) null else NetworkTools.throughputMbps(total, SystemClock.elapsedRealtimeNanos() - t0)
            }
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    // ------------------------------------------------------------------ consommation

    fun hasUsageAccess(ctx: Context): Boolean = try {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        if (mode == AppOpsManager.MODE_DEFAULT) ctx.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        else mode == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) {
        false
    }

    data class AppUsage(val label: String, val wifi: Long, val mobile: Long) { val total get() = wifi + mobile }

    data class Usage(val wifi: Long, val mobile: Long?, val apps: List<AppUsage>, val mobileReadable: Boolean)

    /** Consommation du mois en cours, totale et par appli. Nécessite l'accès aux données d'utilisation. */
    fun monthUsage(ctx: Context): Usage? {
        if (!hasUsageAccess(ctx)) return null
        val nsm = ctx.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager ?: return null
        val end = System.currentTimeMillis() + 60_000
        val start = NetworkTools.monthStart(System.currentTimeMillis())
        val perUid = HashMap<Int, LongArray>()
        fun collect(type: Int, idx: Int): Long? = try {
            var sum = 0L
            val stats = nsm.querySummary(type, null, start, end)
            val b = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                stats.getNextBucket(b)
                val v = b.rxBytes + b.txBytes
                sum += v
                perUid.getOrPut(b.uid) { LongArray(2) }[idx] += v
            }
            stats.close()
            sum
        } catch (_: Exception) {
            null
        }
        val wifi = collect(ConnectivityManager.TYPE_WIFI, 0) ?: 0L
        val mobile = collect(ConnectivityManager.TYPE_MOBILE, 1)
        val pm = ctx.packageManager
        val merged = HashMap<String, LongArray>()
        perUid.forEach { (uid, v) ->
            val label = when (uid) {
                NetworkStats.Bucket.UID_REMOVED -> "Applis désinstallées"
                NetworkStats.Bucket.UID_TETHERING -> "Partage de connexion"
                Process.SYSTEM_UID, 0 -> "Système Android"
                else -> {
                    val pkgs = try { pm.getPackagesForUid(uid) } catch (_: Exception) { null }
                    val pkg = pkgs?.firstOrNull()
                    if (pkg == null) "Système Android"
                    else if (pkgs.size > 1) "Services système"
                    else try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
                }
            }
            val m = merged.getOrPut(label) { LongArray(2) }
            m[0] += v[0]; m[1] += v[1]
        }
        val apps = merged.map { (k, v) -> AppUsage(k, v[0], v[1]) }.filter { it.total > 0 }.sortedByDescending { it.total }
        return Usage(wifi, mobile, apps, mobile != null)
    }

    fun usageSentence(u: Usage): String = buildString {
        append("Ce mois-ci : ${NetworkTools.formatBytes(u.wifi)} en Wi-Fi")
        if (u.mobile != null) append(" et ${NetworkTools.formatBytes(u.mobile)} en données mobiles")
        append(".")
        u.apps.firstOrNull()?.let { append(" L'appli qui consomme le plus : ${it.label}, ${NetworkTools.formatBytes(it.total)}.") }
    }

    // ------------------------------------------------------------------ réseaux à proximité

    data class Nearby(val ssid: String, val rssi: Int, val band: NetworkTools.Band?, val secured: Boolean)

    /** Réseaux Wi-Fi visibles (dernier scan). Nécessite la localisation. [rescan] : demande un nouveau scan (limité par Android). */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun nearby(ctx: Context, rescan: Boolean): List<Nearby> {
        if (!hasLocation(ctx)) return emptyList()
        return try {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (rescan) try { wm.startScan() } catch (_: Exception) {}
            wm.scanResults.orEmpty().mapNotNull { r ->
                val name = (if (Build.VERSION.SDK_INT >= 33) r.wifiSsid?.toString() else r.SSID)?.let { NetworkTools.cleanSsid(it) }
                    ?: return@mapNotNull null
                val caps = r.capabilities ?: ""
                Nearby(name, r.level, NetworkTools.bandFromFrequency(r.frequency),
                    caps.contains("WPA") || caps.contains("WEP") || caps.contains("SAE") || caps.contains("EAP"))
            }.groupBy { it.ssid + "|" + it.band }.map { (_, l) -> l.maxByOrNull { it.rssi }!! }
                .sortedByDescending { it.rssi }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
