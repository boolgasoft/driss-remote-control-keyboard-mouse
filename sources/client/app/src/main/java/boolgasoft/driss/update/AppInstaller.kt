package boolgasoft.driss.update

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import boolgasoft.driss.App
import boolgasoft.driss.R
import boolgasoft.driss.release.Release
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException

/**
 * The app updates itself: it downloads the release's APK and hands it to Android's
 * PackageInstaller. Android checks it: the same package, signed with the same key as the
 * installed app, and newer; and asks the user, unless the app installed itself the last time
 * (Android 12 and later), when it may let the update through without a question.
 *
 * Offered only when the new app can still talk to every server known (AppUpdateAdvice.Offer):
 * the phone may be a computer's only keyboard and mouse. Otherwise only Settings > About
 * installs it, once the user has confirmed.
 */
object AppInstaller {

    private const val TIMEOUT_MS = 20_000

    /** A release's APK, as packageAllRelease names it. */
    fun apkName(release: Release): String = "driss-${release.tag}.apk"

    /** The release has an APK to install. */
    fun canInstall(release: Release): Boolean = release.asset(apkName(release)) != null

    enum class State { IDLE, DOWNLOADING, INSTALLING }

    /**
     * Where the update is: downloading, then installing until Android answers (it asks the
     * user, then installs and stops the app). The banner says so, and a second tap does nothing:
     * back on the main screen while Android installs, "available" would invite one.
     */
    @Volatile
    var state = State.IDLE
        private set

    fun isBusy(): Boolean = state != State.IDLE

    private fun setState(state: State) {
        this.state = state
        AppUpdateCheck.changed()
    }

    /** Android's final answer, but success (the app is stopped then): back to "available". */
    fun finished() {
        setState(State.IDLE)
    }

    /**
     * Installs [release], from [activity] (the banner, Settings > About). First, if Android
     * needs it, the user allows DRISS to install apps; then the APK is downloaded in the
     * background and handed over; AppUpdateCheck's listeners hear of each step. A failed
     * download opens the release's page in the browser.
     */
    fun install(activity: Activity, release: Release) {
        if (isBusy()) {
            return
        }
        // Android 8 and later: "install unknown apps", allowed to DRISS once
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            App.showToast(R.string.text_update_allow_install)
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${activity.packageName}".toUri()))
            return
        }
        // before: "unknown sources", for every app. Asked here too: Android's own "Install
        // blocked" never answers when it is closed, and the update would stay "installing"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O && !unknownSourcesAllowed(activity)) {
            App.showToast(R.string.text_update_allow_unknown)
            activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            return
        }
        val lAsset = release.asset(apkName(release)) ?: return
        val lContext = activity.applicationContext
        setState(State.DOWNLOADING)
        Thread({
            try {
                val lApk = try {
                    download(lContext, lAsset.url, apkName(release))
                } catch (e: IOException) {
                    // the browser may manage it (its own certificates); useless without a network
                    if (e !is UnknownHostException) {
                        activity.runOnUiThread { activity.openPage(release.pageUrl) }
                    }
                    throw e
                }
                // until InstallResultReceiver hears from Android
                setState(State.INSTALLING)
                handOver(lContext, lApk)
            } catch (e: Exception) {
                App.debug(e)
                App.showToast(lContext.getString(R.string.text_update_failed, e.message ?: e.toString()))
                setState(State.IDLE)
            }
        }, "update install").start()
    }

    @Suppress("DEPRECATION")   // the only way before Android 8
    private fun unknownSourcesAllowed(context: Context): Boolean =
        Settings.Secure.getInt(context.contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1

    /** The APK, in the app's cache (update/), complete or not at all. */
    private fun download(context: Context, url: String, name: String): File {
        val lDir = File(context.cacheDir, "update")
        lDir.deleteRecursively()
        lDir.mkdirs()
        val lFile = File(lDir, name)
        val lPart = File(lDir, "$name.part")
        val lConnection = URL(url).openConnection() as HttpURLConnection
        try {
            ReleaseTls.prepare(context, lConnection)
            lConnection.connectTimeout = TIMEOUT_MS
            lConnection.readTimeout = TIMEOUT_MS
            lConnection.setRequestProperty("User-Agent", "DRISS-app")
            val lCode = lConnection.responseCode
            if (lCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP $lCode")
            }
            lConnection.inputStream.use { lIn -> lPart.outputStream().use { lIn.copyTo(it) } }
        } finally {
            lConnection.disconnect()
        }
        if (!lPart.renameTo(lFile)) {
            throw IOException("cannot keep $name")
        }
        return lFile
    }

    /** Writes the APK into an install session and commits it; Android answers to InstallResultReceiver. */
    private fun handOver(context: Context, apk: File) {
        val lInstaller = context.packageManager.packageInstaller
        val lParams = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        lParams.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // no question when the app installed itself the last time; Android decides
            lParams.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val lSessionId = lInstaller.createSession(lParams)
        lInstaller.openSession(lSessionId).use { lSession ->
            apk.inputStream().use { lIn ->
                lSession.openWrite(apk.name, 0, apk.length()).use { lOut ->
                    lIn.copyTo(lOut)
                    lSession.fsync(lOut)
                }
            }
            // mutable: Android adds the status and, when needed, the confirmation to show
            val lFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            else PendingIntent.FLAG_UPDATE_CURRENT
            val lIntent = PendingIntent.getBroadcast(context, lSessionId,
                Intent(context, InstallResultReceiver::class.java), lFlags)
            lSession.commit(lIntent.intentSender)
        }
    }
}
