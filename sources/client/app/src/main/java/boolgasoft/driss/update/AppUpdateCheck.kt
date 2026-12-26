package boolgasoft.driss.update

import android.content.SharedPreferences
import androidx.core.content.edit
import boolgasoft.driss.App
import boolgasoft.driss.protocol.ProgramVersion
import boolgasoft.driss.release.AppUpdateAdvice
import boolgasoft.driss.release.Release
import boolgasoft.driss.release.ReleaseVersions
import boolgasoft.driss.ui.settings.DrissSettings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Is there a newer version of DRISS, and can this app take it? GitHub is asked at each start
 * of the app (on by default; Settings > Options turns it off), with If-None-Match: an unchanged
 * release costs one 304, which does not count among the 60 requests an hour GitHub allows an
 * address. GitHub sees the phone's address (said in the documentation).
 *
 * What is found is kept: the latest release and its versions.json. What to say about it
 * ([advice]) is worked out from them without the network, with the last version of each
 * server seen: again at each connection, so that a server just updated lifts the
 * "update the server first" at once.
 *
 * Nothing is said unless the release was reached at this start: what is kept alone is not
 * enough, the phone must be able to download the update (no network, the address down).
 */
object AppUpdateCheck {

    private const val PREF_SOURCE = "update_source"
    private const val PREF_ETAG = "update_etag"
    private const val PREF_LATEST = "update_latest"
    private const val PREF_VERSIONS = "update_versions"
    private const val PREF_DISMISSED = "update_dismissed"
    private const val PREF_SERVER = "server_version_"

    /** Debuggable builds only: another address than GitHub's, for trials (adb, see ControlActivity). */
    const val PREF_API = "update_api"

    private const val TIMEOUT_MS = 20_000

    /** The release answered at this start (200 or 304): the update can be downloaded. */
    @Volatile
    private var mReachable = false

    /** Told, on any thread, when the advice may have changed. */
    private val mListeners = CopyOnWriteArraySet<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        mListeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        mListeners.remove(listener)
    }

    /** Tells the listeners; also AppInstaller, when its state changes. */
    fun changed() {
        for (lListener in mListeners) {
            lListener()
        }
    }

    private fun preferences(): SharedPreferences = App.getPreferences()

    fun isEnabled(): Boolean =
        preferences().getBoolean(DrissSettings.UPDATE_CHECK.key, DrissSettings.UPDATE_CHECK.default)

    /** Asks GitHub in the background, if on; nothing is said when it cannot be reached. */
    fun checkAsync(api: String?) {
        if (!isEnabled()) {
            return
        }
        Thread({
            try {
                check(api ?: Release.API_URL)
                mReachable = true
                changed()
            } catch (e: Exception) {
                // no network, GitHub unreachable or over its limit: nothing said, asked again
                // at the next start
                App.debug(e)
            }
        }, "update check").start()
    }

    /** Asks [api]; a new answer is kept, an unchanged one (304) leaves what is kept. */
    private fun check(api: String) {
        val lPreferences = preferences()
        // an ETag only means something to the address that gave it
        val lKnown = lPreferences.getString(PREF_LATEST, null)
            ?.takeIf { lPreferences.getString(PREF_SOURCE, null) == api }
        val lConnection = open(api)
        lConnection.setRequestProperty("Accept", "application/vnd.github+json")
        lPreferences.getString(PREF_ETAG, null)?.takeIf { lKnown != null }?.let {
            lConnection.setRequestProperty("If-None-Match", it)
        }
        try {
            when (val lCode = lConnection.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> return
                HttpURLConnection.HTTP_OK -> {}
                else -> throw IOException("HTTP $lCode")
            }
            val lLatest = lConnection.inputStream.bufferedReader().use { it.readText() }
            val lEtag = lConnection.getHeaderField("ETag")
            // versions.json: the protocols of the new app; without it, the careful rule
            val lVersions = Release.parse(lLatest)?.asset(Release.VERSIONS_FILE)?.let { lAsset ->
                try {
                    download(lAsset.url).also { ReleaseVersions.parse(it) }
                } catch (e: Exception) {
                    App.debug(e)
                    null
                }
            }
            lPreferences.edit {
                putString(PREF_SOURCE, api)
                putString(PREF_LATEST, lLatest)
                if (lEtag != null) putString(PREF_ETAG, lEtag) else remove(PREF_ETAG)
                if (lVersions != null) putString(PREF_VERSIONS, lVersions) else remove(PREF_VERSIONS)
            }
        } finally {
            lConnection.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", "DRISS-app")
        }

    /** A release's file: GitHub sends it from another host, on the same scheme (followed). */
    private fun download(url: String): String {
        val lConnection = open(url)
        ReleaseTls.prepare(App.getContext(), lConnection)
        try {
            val lCode = lConnection.responseCode
            if (lCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP $lCode")
            }
            return lConnection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            lConnection.disconnect()
        }
    }

    /** Forgets what was found, and the banner closed: the next check asks again in full (another address). */
    fun forget() {
        mReachable = false
        preferences().edit {
            remove(PREF_SOURCE)
            remove(PREF_ETAG)
            remove(PREF_LATEST)
            remove(PREF_VERSIONS)
            remove(PREF_DISMISSED)
        }
        changed()
    }

    /** The server of the remote computer [name] answered: its version, for [advice]. */
    fun recordServer(name: String, version: ProgramVersion) {
        val lKey = PREF_SERVER + name
        if (preferences().getString(lKey, null) != version.toString()) {
            preferences().edit { putString(lKey, version.toString()) }
            changed()
        }
    }

    /** What to say now; the servers of the remote computers in [names] (the app's list) only. */
    fun advice(names: List<String>): AppUpdateAdvice {
        if (!isEnabled() || !mReachable) {
            return AppUpdateAdvice.None
        }
        val lPreferences = preferences()
        val lRelease = lPreferences.getString(PREF_LATEST, null)?.let { runCatching { Release.parse(it) }.getOrNull() }
        val lNewApp = lPreferences.getString(PREF_VERSIONS, null)?.let { runCatching { ReleaseVersions.parse(it) }.getOrNull() }
        val lServers = names.mapNotNull { lName ->
            lPreferences.getString(PREF_SERVER + lName, null)?.let(::parseVersion)?.let { lName to it }
        }.toMap()
        return AppUpdateAdvice.advise(App.VERSION, lRelease, lNewApp, lServers)
    }

    /** "2.1.6.6" back to a version, null when it is not one. */
    private fun parseVersion(text: String): ProgramVersion? {
        val lNumbers = text.split('.').map { it.toIntOrNull() ?: return null }
        return if (lNumbers.size == 4) ProgramVersion(lNumbers[0], lNumbers[1], lNumbers[2], lNumbers[3]) else null
    }

    /** The banner's ✕: this advice for this release no longer shown (the next one will be). */
    fun dismiss(advice: AppUpdateAdvice) {
        dismissKey(advice)?.let { preferences().edit { putString(PREF_DISMISSED, it) } }
    }

    fun isDismissed(advice: AppUpdateAdvice): Boolean =
        dismissKey(advice)?.let { it == preferences().getString(PREF_DISMISSED, null) } ?: true

    /** The release and the kind of advice: "update the server first" closed, "offer" still shows. */
    private fun dismissKey(advice: AppUpdateAdvice): String? = when (advice) {
        is AppUpdateAdvice.Offer -> "${advice.release.tag}:offer"
        is AppUpdateAdvice.ServersFirst -> "${advice.release.tag}:servers"
        AppUpdateAdvice.None -> null
    }
}
