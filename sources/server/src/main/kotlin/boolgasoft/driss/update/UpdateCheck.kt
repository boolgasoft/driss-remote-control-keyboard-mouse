package boolgasoft.driss.update

import boolgasoft.driss.App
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

    private const val LATEST =
        "https://api.github.com/repos/boolgasoft/driss-remote-control-keyboard-mouse/releases/latest"

    private const val PREF_ENABLED = "updateCheck"

    private val TAG = Regex("""(\d+)\.(\d+)""")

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
        val lUrl = System.getenv("DRISS_UPDATE_API")?.takeIf { it.isNotBlank() } ?: LATEST
        val lRequest = HttpRequest.newBuilder(URI.create(lUrl))
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DRISS-server")
            .timeout(Duration.ofSeconds(20))
            .build()
        val lResponse = client().send(lRequest, HttpResponse.BodyHandlers.ofString())
        check(lResponse.statusCode() == 200) { "HTTP ${lResponse.statusCode()}" }

        val lJson = Json.parse(lResponse.body()) as? Map<*, *> ?: error("not a release")
        val lTag = lJson["tag_name"] as? String ?: error("no tag_name")
        val lMatch = TAG.matchEntire(lTag) ?: return null
        val lRelease = lMatch.groupValues[1].toInt()
        val lBuild = lMatch.groupValues[2].toInt()
        val lMine = App.VERSION
        if (lRelease < lMine.release || (lRelease == lMine.release && lBuild <= lMine.build)) {
            return null
        }
        val lAssets = (lJson["assets"] as? List<*>).orEmpty().mapNotNull { lAsset ->
            val lMap = lAsset as? Map<*, *> ?: return@mapNotNull null
            val lName = lMap["name"] as? String ?: return@mapNotNull null
            val lUrl = lMap["browser_download_url"] as? String ?: return@mapNotNull null
            Asset(lName, lUrl, (lMap["size"] as? Double)?.toLong() ?: -1)
        }
        val lInstallerName = "DRISS-setup-$lTag-windows-x64.exe"
        return Release(
            version = lTag,
            pageUrl = lJson["html_url"] as? String
                ?: "https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases",
            installer = lAssets.firstOrNull { it.name == lInstallerName },
            signature = lAssets.firstOrNull { it.name == "$lInstallerName.sig" },
        )
    }

    /** Redirects followed: a release's files are served from another host. */
    internal fun client(): HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(20))
        .build()
}
