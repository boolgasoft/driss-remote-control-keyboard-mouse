package boolgasoft.driss.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import boolgasoft.driss.App
import boolgasoft.driss.R
import boolgasoft.driss.release.AppUpdateAdvice
import boolgasoft.driss.release.Release

/** What to say of [advice], null when nothing (banner and Settings > About). */
fun updateText(context: Context, advice: AppUpdateAdvice): String? = when (advice) {
    is AppUpdateAdvice.Offer -> progressText(context, advice.release)
        ?: context.getString(R.string.text_update_available, advice.release.tag)
    // installed anyway from the settings: its progress, as for an offer
    is AppUpdateAdvice.ServersFirst -> progressText(context, advice.release)
        ?: context.getString(R.string.text_update_servers_first,
            advice.release.tag, advice.servers.keys.joinToString(", "))
    AppUpdateAdvice.None -> null
}

/** Where the installation of [release] is, null when none runs. */
private fun progressText(context: Context, release: Release): String? = when (AppInstaller.state) {
    AppInstaller.State.DOWNLOADING -> context.getString(R.string.text_update_downloading, release.tag)
    AppInstaller.State.INSTALLING -> context.getString(R.string.text_update_installing, release.tag)
    AppInstaller.State.IDLE -> null
}

/** What "update anyway" costs: the servers left behind, and the last version seen of each. */
fun updateAnywayText(context: Context, advice: AppUpdateAdvice.ServersFirst): String =
    context.getString(R.string.text_update_anyway_message,
        advice.servers.entries.joinToString(", ") { (lName, lVersion) ->
            "$lName (${lVersion.release}.${lVersion.build})"
        })

/** The release's page, in the browser: what changes, the app and the server. */
fun Context.openReleasePage(advice: AppUpdateAdvice) {
    val lUrl = when (advice) {
        is AppUpdateAdvice.Offer -> advice.release.pageUrl
        is AppUpdateAdvice.ServersFirst -> advice.release.pageUrl
        AppUpdateAdvice.None -> return
    }
    openPage(lUrl)
}

/** [url] in the browser; shown when there is none. */
fun Context.openPage(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (e: ActivityNotFoundException) {
        App.showToast(url)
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
