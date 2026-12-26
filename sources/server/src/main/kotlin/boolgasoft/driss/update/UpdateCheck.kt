package boolgasoft.driss.update

import boolgasoft.driss.App
import boolgasoft.driss.release.Release as GitHubRelease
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

    /** A newer release: its page, and the package of this system and its signature, if any. */
    class Release(
        val version: String,
        val pageUrl: String,
        val installer: Asset?,
        val signature: Asset?,
    ) {
        /** The installed program, and the release has both files for it: "Install". */
        val installable: Boolean
            get() = installer != null && signature != null && ServerPackage.isInstalled()
    }

    class Asset(val name: String, val url: String, val size: Long)

    private val mExecutor = Executors.newSingleThreadScheduledExecutor { lRunnable ->
        Thread(lRunnable, "update check").apply { isDaemon = true }
    }

    @Volatile
    private var mListener: ((Release, Boolean) -> Unit)? = null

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

    /**
     * At startup: now, then every 24 hours; [listener] hears of each newer release found (true),
     * and again (false) when the package of this system is added to it later, or withdrawn.
     */
    @JvmStatic
    fun start(listener: (Release, Boolean) -> Unit) {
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
                mListener?.invoke(lRelease, true)
            } else if (lPrevious.installable != lRelease.installable) {
                println("update: version ${lRelease.version}, package ${if (lRelease.installable) "added" else "withdrawn"}")
                mListener?.invoke(lRelease, false)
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
        val lInstallerName = ServerPackage.name(lLatest.tag)
        return Release(
            version = lLatest.tag,
            pageUrl = lLatest.pageUrl,
            installer = lInstallerName?.let { lLatest.asset(it) }?.let { Asset(it.name, it.url, it.size) },
            signature = lInstallerName?.let { lLatest.asset("$it.sig") }?.let { Asset(it.name, it.url, it.size) },
        )
    }

    /** Redirects followed: a release's files are served from another host. */
    internal fun client(): HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(20))
        .build()
}
