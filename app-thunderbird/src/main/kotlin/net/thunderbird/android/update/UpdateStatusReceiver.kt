package net.thunderbird.android.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/**
 * Receives the result of the installation started by [AppUpdater].
 *
 * The first update needs one tap from the user (Android asks to confirm). After that, Mon Courrier is the
 * installer of the app, and Android 12 or later installs the next updates without asking.
 */
class UpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val build = intent.getIntExtra(EXTRA_BUILD, 0)
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = confirmIntent(intent) ?: return
                AppUpdater.notify(
                    context,
                    "Mise à jour prête (build-$build)",
                    "Empreinte SHA-256 vérifiée. Touchez ici pour l'installer.",
                    confirm,
                )
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // The app restarts and says so itself.
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                AppUpdater.notify(
                    context,
                    "Mise à jour non installée",
                    "La version build-$build n'a pas pu être installée. $message".trim(),
                    null,
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun confirmIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

    companion object {
        const val EXTRA_BUILD = "mon_courrier_build"
    }
}
