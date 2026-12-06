package boolgasoft.driss.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import boolgasoft.driss.App
import boolgasoft.driss.R
import boolgasoft.driss.release.AppUpdateAdvice

/** What to say of [advice], null when nothing (banner and Settings > About). */
fun updateText(context: Context, advice: AppUpdateAdvice): String? = when (advice) {
    is AppUpdateAdvice.Offer ->
        when (AppInstaller.state) {
            AppInstaller.State.DOWNLOADING -> context.getString(R.string.text_update_downloading, advice.release.tag)
            AppInstaller.State.INSTALLING -> context.getString(R.string.text_update_installing, advice.release.tag)
            AppInstaller.State.IDLE -> context.getString(R.string.text_update_available, advice.release.tag)
        }
    is AppUpdateAdvice.ServersFirst -> context.getString(R.string.text_update_servers_first,
        advice.release.tag, advice.servers.joinToString(", "))
    AppUpdateAdvice.None -> null
}

/** The release's page, in the browser: what changes, the app and the server. */
fun Context.openReleasePage(advice: AppUpdateAdvice) {
    val lUrl = when (advice) {
        is AppUpdateAdvice.Offer -> advice.release.pageUrl
        is AppUpdateAdvice.ServersFirst -> advice.release.pageUrl
        AppUpdateAdvice.None -> return
    }
    try {
        startActivity(Intent(Intent.ACTION_VIEW, lUrl.toUri()))
    } catch (e: ActivityNotFoundException) {
        App.showToast(lUrl)
    }
}

/** The release's APK can be installed from here: Install rather than View. */
fun installable(advice: AppUpdateAdvice): Boolean =
    advice is AppUpdateAdvice.Offer && AppInstaller.canInstall(advice.release)

/** What a tap on the notice does: install the new app when it may be, else the release's page. */
fun Activity.actOnUpdate(advice: AppUpdateAdvice) {
    if (advice is AppUpdateAdvice.Offer && installable(advice)) {
        AppInstaller.install(this, advice.release)
    } else {
        openReleasePage(advice)
    }
}
