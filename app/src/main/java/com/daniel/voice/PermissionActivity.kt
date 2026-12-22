package com.daniel.voice

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast

/**
 * Demande une autorisation au moment où elle sert (« appelle Marie » a besoin des contacts), puis reprend la demande.
 * Écran transparent : l'utilisateur ne voit que la question d'Android.
 */
class PermissionActivity : Activity() {

    private val permission get() = intent.getStringExtra(EXTRA_PERMISSION).orEmpty()
    private var askedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) { finishWith(true); return }
        askedAt = android.os.SystemClock.uptimeMillis()
        if (savedInstanceState == null) requestPermissions(arrayOf(permission), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (permissions.isEmpty()) return   // demande interrompue (écran tourné) : Android la reposera
        val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        // Refusée deux fois, Android ne pose plus la question : elle se règle dans les infos de l'appli
        if (!ok && !shouldShowRequestPermissionRationale(permission) && android.os.SystemClock.uptimeMillis() - askedAt < 500) {
            Permissions.openFirst(this, listOf(Permissions.appInfoIntent(this)))
            Toast.makeText(this, "Android ne pose plus la question. Touche « Autorisations », puis autorise ce dont Daniel a besoin.", Toast.LENGTH_LONG).show()
        }
        finishWith(ok)
    }

    private fun finishWith(ok: Boolean) {
        val retry = intent.getStringExtra(EXTRA_RETRY)
        if (ok && !retry.isNullOrBlank()) VoiceService.typed(this, retry)
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    companion object {
        private const val EXTRA_PERMISSION = "permission"
        private const val EXTRA_RETRY = "retry"

        /** [retry] : la demande à refaire une fois l'autorisation accordée. */
        fun intent(ctx: Context, permission: String, retry: String): Intent =
            Intent(ctx, PermissionActivity::class.java).putExtra(EXTRA_PERMISSION, permission).putExtra(EXTRA_RETRY, retry).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
