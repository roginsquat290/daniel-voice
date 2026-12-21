package com.daniel.voice

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.Settings
import android.view.Display
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Tout ce que Daniel sait lire du téléphone : stockage, applications, système, mémoire vive, processeur, GPU,
 * batterie, écran et réseau. Chaque lecture est protégée : une valeur illisible devient simplement « inconnue ».
 * Les parties lentes ([apps], [gpu]) sont à appeler hors du fil principal.
 */
object DeviceInfo {

    // ------------------------------------------------------------------ modèles

    data class Storage(val total: Long, val free: Long) {
        val used get() = (total - free).coerceAtLeast(0)
        val usedPct get() = if (total > 0) (used * 100 / total).toInt() else 0
    }

    /** Répartition par catégorie fournie par Android (avec l'accès aux données d'utilisation). */
    data class StorageSplit(val images: Long, val videos: Long, val audio: Long, val apps: Long, val other: Long)

    data class Os(
        val release: String, val sdk: Int, val patch: String, val patchAgeMonths: Int,
        val manufacturer: String, val brand: String, val model: String, val skin: String?, val uptimeMs: Long
    )

    data class Ram(val total: Long, val avail: Long, val low: Boolean, val threshold: Long) {
        val usedPct get() = if (total > 0) ((total - avail) * 100 / total).toInt() else 0
        val availPct get() = 100 - usedPct
    }

    data class Cpu(
        val cores: Int, val maxMhz: Int, val minMhz: Int, val curMhz: List<Int>, val abi: String,
        val soc: String, val tempC: Float?, val clusters: List<Pair<Int, Int>>, val thermalStatus: Int, val headroom: Float?
    )

    data class Gpu(val renderer: String, val vendor: String, val version: String)

    data class Battery(
        val level: Int, val health: Int, val tempC: Float, val voltageMv: Int, val charging: Boolean,
        val plug: String, val cycles: Int?, val technology: String
    ) {
        val healthText get() = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Bonne"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Surchauffe"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Usée"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Surtension"
            BatteryManager.BATTERY_HEALTH_COLD -> "Trop froide"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Défaut"
            else -> "Inconnue"
        }
    }

    data class Screen(val width: Int, val height: Int, val dpi: Int, val refresh: Float, val maxRefresh: Float, val hdr: Boolean)

    data class Network(val type: String, val downKbps: Int, val upKbps: Int, val metered: Boolean, val vpn: Boolean)

    data class AppInfo(
        val pkg: String, val label: String, val system: Boolean, val installTime: Long, val lastUsed: Long,
        val appBytes: Long, val dataBytes: Long, val cacheBytes: Long, val batteryExempt: Boolean, val bgLocation: Boolean
    ) {
        val totalBytes get() = appBytes + dataBytes
    }

    data class Apps(
        val all: List<AppInfo>, val usageAccess: Boolean, val unused: List<AppInfo>, val exempt: List<AppInfo>,
        val bgLocation: List<AppInfo>, val totalCache: Long
    ) {
        val total get() = all.size
        val user get() = all.count { !it.system }
    }

    // ------------------------------------------------------------------ stockage

    fun storage(ctx: Context): Storage {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val ssm = ctx.getSystemService(StorageStatsManager::class.java)
                val total = ssm.getTotalBytes(StorageManager.UUID_DEFAULT)
                val free = ssm.getFreeBytes(StorageManager.UUID_DEFAULT)
                if (total > 0) return Storage(total, free)
            }
        } catch (_: Exception) {
        }
        return try {
            val s = StatFs(Environment.getDataDirectory().path)
            Storage(s.totalBytes, s.availableBytes)
        } catch (_: Exception) {
            Storage(0, 0)
        }
    }

    /** Répartition officielle (images, vidéos, audio, applis). Demande l'accès aux données d'utilisation. */
    fun storageSplit(ctx: Context): StorageSplit? = try {
        val ssm = ctx.getSystemService(StorageStatsManager::class.java)
        val ext = ssm.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
        val st = storage(ctx)
        var appBytes = 0L
        try {
            val u = ssm.queryStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
            appBytes = u.appBytes + u.dataBytes - ext.totalBytes
            if (appBytes < 0) appBytes = u.appBytes
        } catch (_: Exception) {
        }
        val known = ext.imageBytes + ext.videoBytes + ext.audioBytes + appBytes
        StorageSplit(ext.imageBytes, ext.videoBytes, ext.audioBytes, appBytes, (st.used - known).coerceAtLeast(0))
    } catch (_: Exception) {
        null
    }

    // ------------------------------------------------------------------ système

    fun os(): Os {
        val patch = try { Build.VERSION.SECURITY_PATCH ?: "" } catch (_: Exception) { "" }
        var age = -1
        try {
            val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch)
            if (d != null) {
                val c = Calendar.getInstance()
                val p = Calendar.getInstance().apply { time = d }
                age = ((c.get(Calendar.YEAR) - p.get(Calendar.YEAR)) * 12 + c.get(Calendar.MONTH) - p.get(Calendar.MONTH)).coerceAtLeast(0)
            }
        } catch (_: Exception) {
        }
        val skin = run {
            val hyper = prop("ro.mi.os.version.name")
            val miui = prop("ro.miui.ui.version.name")
            val oneui = prop("ro.build.version.oneui")
            val color = prop("ro.build.version.opporom")
            val emui = prop("ro.build.version.emui")
            when {
                hyper.isNotBlank() -> "HyperOS ${hyper.removePrefix("OS")}"
                miui.isNotBlank() -> "MIUI ${miui.removePrefix("V")}"
                oneui.isNotBlank() -> oneui.toIntOrNull()?.let { "One UI ${it / 10000}.${(it / 100) % 100}" } ?: "One UI"
                color.isNotBlank() -> "ColorOS ${color.removePrefix("V")}"
                emui.isNotBlank() -> emui.replace("_", " ")
                else -> null
            }
        }
        return Os(
            Build.VERSION.RELEASE ?: "?", Build.VERSION.SDK_INT, patch, age,
            Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.BRAND ?: "", Build.MODEL ?: "",
            skin, SystemClock.elapsedRealtime()
        )
    }

    /** Propriété système (ex. ro.miui.ui.version.name), vide si absente. */
    fun prop(key: String): String = try {
        val c = Class.forName("android.os.SystemProperties")
        (c.getMethod("get", String::class.java).invoke(null, key) as? String).orEmpty().trim()
    } catch (_: Exception) {
        ""
    }

    // ------------------------------------------------------------------ mémoire vive

    fun ram(ctx: Context): Ram = try {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        Ram(mi.totalMem, mi.availMem, mi.lowMemory, mi.threshold)
    } catch (_: Exception) {
        Ram(0, 0, false, 0)
    }

    // ------------------------------------------------------------------ processeur

    private fun readInt(path: String): Int? = try {
        File(path).takeIf { it.canRead() }?.readText()?.trim()?.toLongOrNull()?.toInt()
    } catch (_: Exception) {
        null
    }

    fun cpu(ctx: Context): Cpu {
        val cores = Runtime.getRuntime().availableProcessors()
        val max = ArrayList<Int>()
        val min = ArrayList<Int>()
        val cur = ArrayList<Int>()
        for (i in 0 until cores) {
            val base = "/sys/devices/system/cpu/cpu$i/cpufreq/"
            readInt(base + "cpuinfo_max_freq")?.let { max.add(it / 1000) }
            readInt(base + "cpuinfo_min_freq")?.let { min.add(it / 1000) }
            readInt(base + "scaling_cur_freq")?.let { cur.add(it / 1000) }
        }
        // grappes de cœurs : 4 x 1,8 GHz + 3 x 2,4 GHz + 1 x 3,2 GHz
        val clusters = max.groupingBy { it }.eachCount().toSortedMap().map { it.value to it.key }
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "?"
        var thermal = -1
        var headroom: Float? = null
        try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (Build.VERSION.SDK_INT >= 29) thermal = pm.currentThermalStatus
            if (Build.VERSION.SDK_INT >= 30) headroom = pm.getThermalHeadroom(0).takeIf { !it.isNaN() }
        } catch (_: Exception) {
        }
        return Cpu(cores, max.maxOrNull() ?: 0, min.minOrNull() ?: 0, cur, abi, soc(), cpuTemp(), clusters, thermal, headroom)
    }

    /** Nom lisible de la puce : « Qualcomm SM8550 », « MediaTek MT6877 »… */
    fun soc(): String {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                val model = Build.SOC_MODEL
                val man = Build.SOC_MANUFACTURER
                if (!model.isNullOrBlank() && model != Build.UNKNOWN) {
                    val brand = when {
                        man.contains("QTI", true) || man.contains("Qualcomm", true) -> "Qualcomm Snapdragon"
                        man.contains("Mediatek", true) -> "MediaTek"
                        man.contains("Samsung", true) -> "Samsung Exynos"
                        man.contains("Google", true) -> "Google Tensor"
                        man.contains("Spreadtrum", true) || man.contains("Unisoc", true) -> "Unisoc"
                        man.isBlank() || man == Build.UNKNOWN -> ""
                        else -> man
                    }
                    return "$brand $model".trim()
                }
            }
        } catch (_: Exception) {
        }
        val board = prop("ro.board.platform").ifBlank { Build.BOARD ?: "" }
        val hw = Build.HARDWARE ?: ""
        return listOf(hw, board).filter { it.isNotBlank() }.distinct().joinToString(" / ").ifBlank { "inconnu" }
    }

    /** Température du processeur via les zones thermiques (souvent illisibles sur Android récent). */
    fun cpuTemp(): Float? {
        var best: Float? = null
        try {
            for (i in 0 until 60) {
                val dir = File("/sys/class/thermal/thermal_zone$i")
                if (!dir.exists()) break
                val type = try { File(dir, "type").readText().trim().lowercase() } catch (_: Exception) { continue }
                if (!(type.contains("cpu") || type.contains("tsens") || type.contains("soc") || type.contains("mtktscpu") || type.contains("big") || type.contains("little"))) continue
                val raw = try { File(dir, "temp").readText().trim().toFloat() } catch (_: Exception) { continue }
                val c = if (raw > 1000) raw / 1000f else if (raw > 200) raw / 10f else raw
                if (c in 15f..115f) best = maxOf(best ?: 0f, c)
            }
        } catch (_: Exception) {
        }
        return best
    }

    // ------------------------------------------------------------------ GPU

    @Volatile
    private var gpuCache: Gpu? = null

    /** Lit le nom du processeur graphique dans un petit contexte OpenGL invisible. Hors du fil principal. */
    @Synchronized
    fun gpu(): Gpu? {
        gpuCache?.let { return it }
        try {
            val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (dpy == EGL14.EGL_NO_DISPLAY) return null
            val v = IntArray(2)
            if (!EGL14.eglInitialize(dpy, v, 0, v, 1)) return null
            val attrs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            if (!EGL14.eglChooseConfig(dpy, attrs, 0, configs, 0, 1, num, 0) || num[0] == 0) return null
            val cfg = configs[0] ?: return null
            val ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            if (ctx == EGL14.EGL_NO_CONTEXT) return null
            val surf = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            var g: Gpu? = null
            try {
                if (EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) {
                    g = Gpu(
                        GLES20.glGetString(GLES20.GL_RENDERER).orEmpty(),
                        GLES20.glGetString(GLES20.GL_VENDOR).orEmpty(),
                        GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
                    )
                }
            } finally {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
                EGL14.eglDestroyContext(dpy, ctx)
            }
            gpuCache = g?.takeIf { it.renderer.isNotBlank() }
            return gpuCache
        } catch (_: Throwable) {
            return null
        }
    }

    // ------------------------------------------------------------------ batterie

    fun battery(ctx: Context): Battery? = try {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (i == null) null else {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plug = when (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
                BatteryManager.BATTERY_PLUGGED_AC -> "secteur"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "sans fil"
                else -> ""
            }
            val cycles = if (Build.VERSION.SDK_INT >= 34) i.getIntExtra("android.os.extra.CYCLE_COUNT", -1).takeIf { it >= 0 } else null
            Battery(
                if (level >= 0) level * 100 / scale else -1,
                i.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN),
                i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f,
                i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0),
                status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
                plug, cycles, i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty()
            )
        }
    } catch (_: Exception) {
        null
    }

    // ------------------------------------------------------------------ écran et réseau

    @Suppress("DEPRECATION")
    fun screen(ctx: Context): Screen? = try {
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val d = dm.getDisplay(Display.DEFAULT_DISPLAY)
        val m = android.util.DisplayMetrics()
        d.getRealMetrics(m)
        val maxR = try { d.supportedModes.maxOf { it.refreshRate } } catch (_: Exception) { d.refreshRate }
        val hdr = try { (d.hdrCapabilities?.supportedHdrTypes?.size ?: 0) > 0 } catch (_: Exception) { false }
        Screen(minOf(m.widthPixels, m.heightPixels), maxOf(m.widthPixels, m.heightPixels), m.densityDpi, d.refreshRate, maxR, hdr)
    } catch (_: Exception) {
        null
    }

    fun network(ctx: Context): Network = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        if (caps == null) Network("Hors ligne", 0, 0, false, false) else {
            val type = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Données mobiles"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Autre"
            }
            Network(
                type, caps.linkDownstreamBandwidthKbps, caps.linkUpstreamBandwidthKbps,
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            )
        }
    } catch (_: Exception) {
        Network("Inconnu", 0, 0, false, false)
    }

    // ------------------------------------------------------------------ applications

    fun hasUsageAccess(ctx: Context): Boolean = try {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        if (mode == AppOpsManager.MODE_DEFAULT) ctx.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        else mode == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) {
        false
    }

    /** Analyse des applications installées (celles qui ont une icône). Lent : hors du fil principal. */
    @Suppress("DEPRECATION")
    fun apps(ctx: Context): Apps {
        val pm = ctx.packageManager
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val usage = hasUsageAccess(ctx)
        val lastUsed = HashMap<String, Long>()
        if (usage) try {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            usm.queryAndAggregateUsageStats(now - 90 * day, now).forEach { (p, s) -> lastUsed[p] = s.lastTimeUsed }
        } catch (_: Exception) {
        }
        val ssm = try { ctx.getSystemService(StorageStatsManager::class.java) } catch (_: Exception) { null }
        val power = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        // Ne jamais proposer de désinstaller le lanceur ou le clavier utilisés
        val protectedPkgs = HashSet<String>().apply {
            add(ctx.packageName)
            try {
                pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName?.let { add(it) }
            } catch (_: Exception) {
            }
            try {
                Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')?.let { add(it) }
            } catch (_: Exception) {
            }
        }

        val pkgs = try {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName }.distinct()
        } catch (_: Exception) {
            emptyList()
        }
        val list = ArrayList<AppInfo>()
        for (p in pkgs) {
            try {
                val pi: PackageInfo = pm.getPackageInfo(p, PackageManager.GET_PERMISSIONS)
                val ai = pi.applicationInfo ?: continue
                val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                var appB = 0L
                var dataB = 0L
                var cacheB = 0L
                if (usage && ssm != null) try {
                    val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, p, Process.myUserHandle())
                    appB = st.appBytes; dataB = st.dataBytes; cacheB = st.cacheBytes
                } catch (_: Exception) {
                }
                val reqs = pi.requestedPermissions
                val flags = pi.requestedPermissionsFlags
                var bgLoc = false
                if (reqs != null && flags != null) for (k in reqs.indices) {
                    if (reqs[k] == "android.permission.ACCESS_BACKGROUND_LOCATION" && (flags[k] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) bgLoc = true
                }
                val exempt = try { power.isIgnoringBatteryOptimizations(p) } catch (_: Exception) { false }
                list.add(
                    AppInfo(
                        p, ai.loadLabel(pm).toString(), system, pi.firstInstallTime,
                        lastUsed[p] ?: 0L, appB, dataB, cacheB, exempt && p != ctx.packageName, bgLoc
                    )
                )
            } catch (_: Exception) {
            }
        }
        val unused = if (!usage) emptyList() else list.filter {
            !it.system && it.pkg !in protectedPkgs && it.installTime < now - 30 * day && it.lastUsed < now - 30 * day
        }.sortedByDescending { it.totalBytes }
        return Apps(
            list.sortedBy { it.label.lowercase() }, usage, unused,
            list.filter { it.batteryExempt && !it.system },
            list.filter { it.bgLocation && !it.system },
            list.sumOf { it.cacheBytes }
        )
    }

    // ------------------------------------------------------------------ phrases parlées

    fun size(b: Long): String {
        if (b <= 0) return "0 o"
        val units = listOf("o", "Ko", "Mo", "Go", "To")
        var v = b.toDouble()
        var u = 0
        while (v >= 1000 && u < units.size - 1) { v /= 1024; u++ }
        val s = if (v >= 100 || u <= 1) String.format(Locale.FRANCE, "%.0f", v) else String.format(Locale.FRANCE, "%.1f", v)
        return "$s ${units[u]}"
    }

    fun ghz(mhz: Int) = if (mhz >= 1000) String.format(Locale.FRANCE, "%.2f GHz", mhz / 1000f).replace(",00 ", " ") else "$mhz MHz"

    fun storageSentence(ctx: Context): String {
        val s = storage(ctx)
        if (s.total <= 0) return "Je n'arrive pas à lire le stockage."
        return "Il te reste ${size(s.free)} libres sur ${size(s.total)}, ${s.usedPct} % est utilisé."
    }

    fun ramSentence(ctx: Context): String {
        val r = ram(ctx)
        if (r.total <= 0) return "Je n'arrive pas à lire la mémoire vive."
        return "Mémoire vive : ${size(r.avail)} libres sur ${size(r.total)}" + if (r.low) ", c'est très juste en ce moment." else "."
    }

    fun cpuSentence(ctx: Context): String {
        val c = cpu(ctx)
        val clusters = if (c.clusters.size > 1) " (" + c.clusters.reversed().joinToString(" + ") { "${it.first} à ${ghz(it.second)}" } + ")" else ""
        val max = if (c.maxMhz > 0) ", jusqu'à ${ghz(c.maxMhz)}" else ""
        return "Ton processeur est un ${c.soc}, ${c.cores} cœurs$max$clusters, architecture ${c.abi}."
    }

    fun androidSentence(): String {
        val o = os()
        val skin = o.skin?.let { " avec $it" } ?: ""
        val patch = when {
            o.patchAgeMonths < 0 -> ""
            o.patchAgeMonths == 0 -> " Le correctif de sécurité date de ce mois-ci."
            else -> " Le correctif de sécurité a ${o.patchAgeMonths} mois" + if (o.patchAgeMonths > 6) ", pense à chercher une mise à jour." else "."
        }
        return "Ton ${o.manufacturer} ${o.model} est sous Android ${o.release}$skin.$patch"
    }

    fun gpuSentence(): String {
        val g = gpu() ?: return "Je n'arrive pas à lire le processeur graphique."
        return "Ton processeur graphique est un ${g.renderer}, de ${g.vendor}."
    }
}
