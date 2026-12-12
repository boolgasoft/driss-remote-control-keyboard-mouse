package boolgasoft.driss.update

import boolgasoft.driss.App
import boolgasoft.driss.release.Release as GitHubRelease
import boolgasoft.driss.tools.Environnment
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Is there a newer version of DRISS? Asked to GitHub's API, without an account: at startup,
 * then once a day while the server runs. On by default; the window turns it off. Only GitHub
 * is asked, and it sees the computer's IP address (said in the documentation).
 *
 * The latest release only (GitHub leaves drafts and pre-releases out of it), and only a tag
 * `release.build` (`2.2`) newer than this server: a trial tag (`2.2-rc1`) never counts.
 */
object UpdateCheck {

    private const val PREF_ENABLED = "updateCheck"

    /** GitHub's last answer, and its ETag: asked again with If-None-Match, an unchanged
     * release costs nothing (a 304 does not count among the 60 requests an hour). */
    @Volatile
    private var mEtag: String? = null
    @Volatile
    private var mLatestJson: String? = null

    /** A newer release: its page, and on Windows its installer and the signature of it. */
    class Release(
        val version: String,
        val pageUrl: String,
        val installer: Asset?,
        val signature: Asset?,
    ) {
        /** The installed program, and the release has both files for it: "Install". */
        val installable: Boolean
            get() = installer != null && signature != null && Environnment.isWindows()
                    && System.getProperty("jpackage.app-path") != null
    }

    class Asset(val name: String, val url: String, val size: Long)

    private val mExecutor = Executors.newSingleThreadScheduledExecutor { lRunnable ->
        Thread(lRunnable, "update check").apply { isDaemon = true }
    }

    @Volatile
    private var mListener: ((Release) -> Unit)? = null

    /** The newer release found last; null: none (yet). */
    @Volatile
    @JvmStatic
    var found: Release? = null
        private set

    @JvmStatic
    fun isEnabled(): Boolean = App.getPreferences().getBoolean(PREF_ENABLED, true)

    /** Turned on: asked at once (the daily checks never stop, they ask only when on). */
    @JvmStatic
    fun setEnabled(enabled: Boolean) {
        App.getPreferences().putBoolean(PREF_ENABLED, enabled)
        if (enabled) {
            mExecutor.execute(::checkNow)
        }
    }

    /** At startup: now, then every 24 hours; [listener] hears of each newer release found. */
    @JvmStatic
    fun start(listener: (Release) -> Unit) {
        mListener = listener
        mExecutor.scheduleWithFixedDelay(::checkNow, 0, 24, TimeUnit.HOURS)
    }

    private fun checkNow() {
        if (!isEnabled()) {
            return
        }
        try {
            val lRelease = latest() ?: return
            val lPrevious = found
            found = lRelease
            if (lPrevious?.version != lRelease.version) {
                println("update: version ${lRelease.version} available")
                mListener?.invoke(lRelease)
            }
        } catch (e: Exception) {
            // no network, GitHub unreachable or over its limit: asked again tomorrow
            println("update check failed: $e")
        }
    }

    /** The latest release if newer than this server, else null. */
    private fun latest(): Release? {
        // for trials: a release of our own, served on the local network (the installer must
        // still carry our signature: the address changes nothing to what gets installed)
        val lUrl = System.getenv("DRISS_UPDATE_API")?.takeIf { it.isNotBlank() } ?: GitHubRelease.API_URL
        val lBuilder = HttpRequest.newBuilder(URI.create(lUrl))
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DRISS-server")
            .timeout(Duration.ofSeconds(20))
        val lKnown = mLatestJson
        mEtag?.takeIf { lKnown != null }?.let { lBuilder.header("If-None-Match", it) }
        val lResponse = client().send(lBuilder.build(), HttpResponse.BodyHandlers.ofString())
        val lJson = when (lResponse.statusCode()) {
            304 -> lKnown!!
            200 -> lResponse.body().also { lBody ->
                mLatestJson = lBody
                mEtag = lResponse.headers().firstValue("ETag").orElse(null)
            }
            else -> error("HTTP ${lResponse.statusCode()}")
        }

        val lLatest = GitHubRelease.parse(lJson) ?: return null
        if (!lLatest.isNewerThan(App.VERSION)) {
            return null
        }
        val lInstallerName = "DRISS-server-${lLatest.tag}-setup-win64.exe"
        return Release(
            version = lLatest.tag,
            pageUrl = lLatest.pageUrl,
            installer = lLatest.asset(lInstallerName)?.let { Asset(it.name, it.url, it.size) },
            signature = lLatest.asset("$lInstallerName.sig")?.let { Asset(it.name, it.url, it.size) },
        )
    }

    /** Redirects followed: a release's files are served from another host. */
    internal fun client(): HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(20))
        .build()
}
