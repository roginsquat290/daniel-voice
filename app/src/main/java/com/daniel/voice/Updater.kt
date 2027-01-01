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
 * Édition play : rien de tout cela, c'est le Play Store qui met Guidoigt à jour ([storeIntents]).
 */
object Updater {
    const val CHANGELOG_URL = "https://github.com/roginsquat290/guidoigt/blob/main/CHANGELOG.md"

    const val REPO = "roginsquat290/guidoigt"
    /** Fiche de la dernière version, publiée sur la branche « updates » du dépôt. */
    private const val MANIFEST = "https://raw.githubusercontent.com/$REPO/updates/latest.json"

    data class Release(val version: String, val notes: String, val apkUrl: String, val sizeMb: Long)

    fun currentVersion(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"

    /** La fiche de Guidoigt dans le Play Store : l'appli Play Store, sinon la page web. */
    fun storeIntents(ctx: Context) = listOf(
        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${ctx.packageName}")).setPackage("com.android.vending"),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${ctx.packageName}"))
    )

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
        if (!Edition.SELF_UPDATE) return null
        val conn = URL(MANIFEST + "?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.useCaches = false
            if (conn.responseCode == 404) throw RuntimeException(tr("aucune version publiée pour l'instant"))
            if (conn.responseCode !in 200..299) throw RuntimeException(tr("le serveur a répondu {0}", conn.responseCode))
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val version = json.optString("version")
            val url = json.optString("apk")
            Prefs(ctx).lastUpdateCheck = System.currentTimeMillis()
            if (url.isEmpty() || !isNewer(version, currentVersion(ctx))) return null
            return Release(version, json.optString("notes"), url, json.optLong("sizeMb"))
        } finally {
            conn.disconnect()
        }
    }

    private fun apkFile(ctx: Context) =
        File(ctx.getExternalFilesDir("updates") ?: ctx.cacheDir, "guidoigt.apk")

    /** Télécharge la nouvelle version (gestionnaire de téléchargement d'Android). */
    fun download(ctx: Context, r: Release): Long {
        if (!Edition.SELF_UPDATE) return -1
        val f = apkFile(ctx)
        f.delete()
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(r.apkUrl))
                .setTitle(tr("Guidoigt {0}", r.version))
                .setDescription(tr("Mise à jour de Guidoigt"))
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

    /** Une seule préparation d'installation à la fois, hors du fil principal. */
    private val installExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile var installing = false
        private set

    /**
     * Lance l'installation. Android demande d'abord d'autoriser Guidoigt à installer des applis.
     * La copie de l'APK dans la session PackageInstaller et le fsync se font
     * sur un fil de fond ; [onResult] est appelé sur le fil principal avec null si tout s'est bien
     * passé (Android prend le relais), sinon un message clair en français.
     * Retourne false si l'installation n'a pas été lancée (autorisation manquante ou déjà en cours).
     */
    fun install(ctx: Context, onResult: (String?) -> Unit): Boolean {
        if (!Edition.SELF_UPDATE) return false
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(ctx, tr("Autorise Guidoigt à installer ses mises à jour, puis reviens."), Toast.LENGTH_LONG).show()
            try {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) { }
            return false
        }
        if (installing) return false
        installing = true
        val app = ctx.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        installExecutor.execute {
            val error = try {
                installBlocking(app); null
            } catch (t: Throwable) {
                installErrorMessage(t)
            }
            main.post {
                installing = false
                onResult(error)
            }
        }
        return true
    }

    /** Travail long (copie + fsync + commit) : jamais sur le fil principal. */
    private fun installBlocking(ctx: Context) {
        val f = apkFile(ctx)
        if (!f.exists() || f.length() == 0L) {
            Prefs(ctx).updateDownloadId = -1
            throw java.io.FileNotFoundException(f.path)
        }
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = pi.createSession(params)
        var committed = false
        try {
            pi.openSession(sessionId).use { session ->
                session.openWrite("guidoigt.apk", 0, f.length()).use { out ->
                    f.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val intent = Intent(ctx, InstallReceiver::class.java)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val sender = PendingIntent.getBroadcast(ctx, sessionId, intent, flags).intentSender
                session.commit(sender)
                committed = true
            }
        } finally {
            // Session ratée : on la libère pour ne pas garder son fichier temporaire
            if (!committed) try { pi.abandonSession(sessionId) } catch (_: Exception) { }
        }
        Prefs(ctx).updateDownloadId = -1
    }

    /** Message clair (en français) pour une erreur pendant la préparation de l'installation. */
    fun installErrorMessage(t: Throwable): String {
        val msg = generateSequence(t) { it.cause }.mapNotNull { it.message }.joinToString(" ").lowercase()
        return when {
            t is java.io.FileNotFoundException ->
                tr("Le fichier de la mise à jour est introuvable. Télécharge-la de nouveau.")
            "enospc" in msg || "no space" in msg || "not enough space" in msg || "insufficient storage" in msg ->
                tr("Pas assez de place pour installer la mise à jour. Libère de l'espace sur le téléphone, puis réessaie.")
            t is SecurityException ->
                tr("Android a refusé l'installation. Vérifie que Guidoigt a le droit d'installer des applis, puis réessaie.")
            t is java.io.IOException ->
                tr("Impossible de préparer la mise à jour (erreur de lecture ou d'écriture). Réessaie, ou télécharge-la de nouveau.")
            else ->
                tr("La mise à jour n'a pas pu être préparée. Réessaie plus tard.")
        }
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
                Toast.makeText(context, tr("Mise à jour non installée. {0}", msg), Toast.LENGTH_LONG).show()
            }
        }
    }
}
