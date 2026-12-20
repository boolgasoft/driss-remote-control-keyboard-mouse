package boolgasoft.driss.update

import boolgasoft.driss.tools.Environnment
import java.io.File

/**
 * The package of the server for this system, as a release names it, and where the installed
 * program lives: what the update needs to know of the system it runs on.
 *
 * - Windows: `DRISS-server-<version>-setup-win64.exe`, installed in Program Files, updated by
 *   the scheduled task "DRISS update".
 * - Linux: `DRISS-server-<version>-linux-<x64|arm64>.run`, installed in /opt/driss, updated by
 *   the service driss-update (systemd), which the server starts by dropping the package in
 *   /var/lib/driss/incoming.
 * - macOS: `DRISS-server-<version>-macos-<x64|arm64>.zip`, DRISS.app dragged into a folder of
 *   applications, which replaces itself (MacUpdate) when that folder is writable.
 */
object ServerPackage {

    /** Where the Linux installer puts the program. */
    const val LINUX_APP = "/opt/driss"

    /** The Linux installer's folder of the updates: incoming/, update/, update.log. */
    @JvmField
    val LINUX_STATE = File("/var/lib/driss")

    /** Where the servers drop a new version, and the file that starts driss-update. */
    @JvmField
    val LINUX_INCOMING = File(LINUX_STATE, "incoming")

    const val LINUX_REQUEST = "request"

    @JvmStatic
    fun isLinux(): Boolean = Environnment.getOsFamily() == Environnment.OsFamily.LINUX

    /**
     * Removes from [builder]'s environment what jpackage's launcher leaves to the children of the
     * program: a launcher started with _JPACKAGE_LAUNCHER set does not start the program it is in
     * (seen on Linux: the new version's check passed although it could not start), and
     * LD_LIBRARY_PATH points into this version's folder.
     */
    @JvmStatic
    fun cleanLauncherEnvironment(builder: ProcessBuilder) {
        builder.environment().remove("_JPACKAGE_LAUNCHER")
        if (isLinux()) {
            builder.environment().remove("LD_LIBRARY_PATH")
        }
    }

    /** x64 or arm64, as the Linux packages name the processor; null for another one. */
    @JvmStatic
    fun linuxArch(): String? = when (System.getProperty("os.arch")) {
        "amd64", "x86_64" -> "x64"
        "aarch64", "arm64" -> "arm64"
        else -> null
    }

    /** The name of the package of [version] (release.build) for this system; null if none. */
    @JvmStatic
    fun name(version: String): String? = when {
        Environnment.isWindows() -> "DRISS-server-$version-setup-win64.exe"
        isLinux() -> linuxArch()?.let { "DRISS-server-$version-linux-$it.run" }
        isMac() -> MacUpdate.arch()?.let { "DRISS-server-$version-macos-$it.zip" }
        else -> null
    }

    @JvmStatic
    fun isMac(): Boolean = Environnment.getOsFamily() == Environnment.OsFamily.MACINTOSH

    /**
     * The program installed by its installer, which can update itself: jpackage's launcher (not
     * `java -jar`), on Linux in /opt/driss with its folder of updates, on macOS DRISS.app in a
     * folder it may write to.
     */
    @JvmStatic
    fun isInstalled(): Boolean {
        val lLauncher = System.getProperty("jpackage.app-path") ?: return false
        return when {
            Environnment.isWindows() -> true
            isLinux() -> lLauncher.startsWith("$LINUX_APP/") && LINUX_INCOMING.isDirectory
            isMac() -> MacUpdate.canInstall()
            else -> false
        }
    }
}
