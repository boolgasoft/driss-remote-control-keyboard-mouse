package boolgasoft.driss.release

import boolgasoft.driss.protocol.ProgramVersion
import kotlin.jvm.JvmStatic

/**
 * The latest release of DRISS, as GitHub's API gives it
 * (`GET` [API_URL], without an account): its tag, its page and its files.
 *
 * Only a tag `release.build` (`2.2`) is a release: a trial tag (`2.2-rc1`) never counts.
 * Asking GitHub, and keeping its answer, is each side's own business (java.net.http on the
 * server, HttpURLConnection on Android); what the answer says is read here, for both.
 */
class Release(
    val tag: String,
    val release: Int,
    val build: Int,
    val pageUrl: String,
    val assets: List<Asset>,
) {

    class Asset(val name: String, val url: String, val size: Long)

    fun asset(name: String): Asset? = assets.firstOrNull { it.name == name }

    /** Newer than the program [version] (its release and build; the protocols do not count). */
    fun isNewerThan(version: ProgramVersion): Boolean =
        release > version.release || (release == version.release && build > version.build)

    companion object {
        const val API_URL =
            "https://api.github.com/repos/boolgasoft/driss-remote-control-keyboard-mouse/releases/latest"

        /** Where a release with an unknown page is looked for. */
        const val RELEASES_URL = "https://github.com/boolgasoft/driss-remote-control-keyboard-mouse/releases"

        /** The file of each release that gives its protocols, see [ReleaseVersions]. */
        const val VERSIONS_FILE = "versions.json"

        private val TAG = Regex("""(\d+)\.(\d+)""")

        /**
         * The release GitHub's API describes in [json], or null when its tag is not a release's.
         * IllegalArgumentException when [json] is not such a description.
         */
        @JvmStatic
        fun parse(json: String): Release? {
            val lJson = Json.parse(json) as? Map<*, *> ?: throw IllegalArgumentException("not a release")
            val lTag = lJson["tag_name"] as? String ?: throw IllegalArgumentException("no tag_name")
            val lMatch = TAG.matchEntire(lTag) ?: return null
            val lAssets = (lJson["assets"] as? List<*>).orEmpty().mapNotNull { lAsset ->
                val lMap = lAsset as? Map<*, *> ?: return@mapNotNull null
                val lName = lMap["name"] as? String ?: return@mapNotNull null
                val lUrl = lMap["browser_download_url"] as? String ?: return@mapNotNull null
                Asset(lName, lUrl, (lMap["size"] as? Double)?.toLong() ?: -1)
            }
            return Release(
                tag = lTag,
                release = lMatch.groupValues[1].toInt(),
                build = lMatch.groupValues[2].toInt(),
                pageUrl = lJson["html_url"] as? String ?: RELEASES_URL,
                assets = lAssets,
            )
        }
    }
}
