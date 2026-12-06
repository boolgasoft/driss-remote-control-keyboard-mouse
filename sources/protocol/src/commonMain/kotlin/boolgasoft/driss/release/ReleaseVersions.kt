package boolgasoft.driss.release

import boolgasoft.driss.protocol.ProgramVersion
import kotlin.jvm.JvmStatic

/**
 * versions.json, a file of each release: the version of its app and server, and the protocols
 * they speak, `{"version": "2.2", "protocolMin": 6, "protocolMax": 7}`. GitHub's description
 * of a release does not say which protocols it speaks; the app needs them before offering
 * itself (see [AppUpdateAdvice]). Written by the build (packageAllRelease).
 */
object ReleaseVersions {

    private val VERSION = Regex("""(\d+)\.(\d+)""")

    /** The text of versions.json for [version]. */
    @JvmStatic
    fun write(version: ProgramVersion): String =
        "{\"version\": \"${version.release}.${version.build}\", " +
            "\"protocolMin\": ${version.protocolMin}, \"protocolMax\": ${version.protocolMax}}\n"

    /** The version [json] gives; IllegalArgumentException when it is not a versions.json. */
    @JvmStatic
    fun parse(json: String): ProgramVersion {
        val lJson = Json.parse(json) as? Map<*, *> ?: throw IllegalArgumentException("not a versions.json")
        val lVersion = lJson["version"] as? String ?: throw IllegalArgumentException("no version")
        val lMatch = VERSION.matchEntire(lVersion) ?: throw IllegalArgumentException("bad version $lVersion")
        val lMin = (lJson["protocolMin"] as? Double)?.toInt() ?: throw IllegalArgumentException("no protocolMin")
        val lMax = (lJson["protocolMax"] as? Double)?.toInt() ?: throw IllegalArgumentException("no protocolMax")
        return ProgramVersion(lMatch.groupValues[1].toInt(), lMatch.groupValues[2].toInt(), lMin, lMax)
    }
}
