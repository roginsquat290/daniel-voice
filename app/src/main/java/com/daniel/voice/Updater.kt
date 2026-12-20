package com.daniel.voice

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Mises à jour de l'appli : regarde la dernière version publiée sur GitHub,
 * la télécharge et lance l'installation (Android demande une confirmation).
 */
object Updater {
    const val REPO = "roginsquat290/daniel-voice"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"

    data class Release(val version: String, val notes: String, val apkUrl: String, val sizeMb: Long)

    fun currentVersion(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"

    /** "1.10" > "1.9" */
    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        val l = local.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Appel réseau bloquant : à faire hors du thread principal. Renvoie null s'il n'y a rien de plus récent. */
    fun check(ctx: Context): Release? {
        val conn = URL(API).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode == 404) throw RuntimeException("aucune version publiée pour l'instant")
            if (conn.responseCode !in 200..299) throw RuntimeException("GitHub a répondu ${conn.responseCode}")
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name")
            val assets = json.optJSONArray("assets")
            var url = ""
            var size = 0L
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) {
                    url = a.optString("browser_download_url"); size = a.optLong("size"); break
                }
            }
            Prefs(ctx).lastUpdateCheck = System.currentTimeMillis()
            if (url.isEmpty() || !isNewer(tag, currentVersion(ctx))) return null
            return Release(tag.trimStart('v', 'V'), json.optString("body"), url, size / 1_048_576)
        } finally {
            conn.disconnect()
        }
    }

    private fun apkFile(ctx: Context) =
        File(ctx.getExternalFilesDir("updates") ?: ctx.cacheDir, "daniel-update.apk")

    /** Télécharge la nouvelle version (gestionnaire de téléchargement d'Android). */
    fun download(ctx: Context, r: Release): Long {
        val f = apkFile(ctx)
        f.delete()
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(r.apkUrl))
                .setTitle("Daniel ${r.version}")
                .setDescription("Mise à jour de Daniel")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationUri(Uri.fromFile(f))
        )
        Prefs(ctx).updateDownloadId = id
        return id
    }

    /** null = pas de téléchargement en cours ; sinon pourcentage (100 = prêt à installer, -1 = échec). */
    fun downloadState(ctx: Context): Int? {
        val prefs = Prefs(ctx)
        val id = prefs.updateDownloadId
        if (id < 0) return null
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (c == null || !c.moveToFirst()) {
                prefs.updateDownloadId = -1; return -1
            }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> 100
                DownloadManager.STATUS_FAILED -> {
                    prefs.updateDownloadId = -1; -1
                }
                else -> if (total > 0) (got * 99 / total).toInt() else 0
            }
        }
    }

    /** Lance l'installation. Android demande d'abord d'autoriser Daniel à installer des applis. */
    fun install(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(ctx, "Autorisez Daniel à installer ses mises à jour, puis revenez.", Toast.LENGTH_LONG).show()
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val f = apkFile(ctx)
        if (!f.exists()) return false
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = pi.createSession(params)
        pi.openSession(sessionId).use { session ->
            session.openWrite("daniel.apk", 0, f.length()).use { out ->
                f.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(ctx, InstallReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val sender = PendingIntent.getBroadcast(ctx, sessionId, intent, flags).intentSender
            session.commit(sender)
        }
        Prefs(ctx).updateDownloadId = -1
        return true
    }
}

/** Reçoit le résultat de l'installation ; affiche la confirmation d'Android si nécessaire. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33)
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(confirm)
                } catch (_: Exception) {
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                Toast.makeText(context, "Mise à jour non installée. $msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}
