package boolgasoft.driss.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import boolgasoft.driss.App
import boolgasoft.driss.R
import java.io.File

/**
 * Android's answer to the update handed over by AppInstaller: show its confirmation when it
 * asks the user, or say why it failed. On success Android stops the app, which the user opens
 * again: nothing to do here.
 */
class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val lStatus = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (lStatus) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // "Do you want to update this app?": the user tapped Install a moment ago
                val lConfirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?: return
                context.startActivity(lConfirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            // cancelled by the user: nothing to say, the banner offers it again
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                forgetApk(context)
                AppInstaller.finished()
            }
            else -> {
                forgetApk(context)
                AppInstaller.finished()
                val lMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $lStatus"
                App.showToast(context.getString(R.string.text_update_failed, lMessage))
            }
        }
    }

    private fun forgetApk(context: Context) {
        File(context.cacheDir, "update").deleteRecursively()
    }
}
