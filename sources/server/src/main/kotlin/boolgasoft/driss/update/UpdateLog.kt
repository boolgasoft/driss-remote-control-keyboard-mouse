package boolgasoft.driss.update

import boolgasoft.driss.App
import java.io.File
import java.io.RandomAccessFile

/**
 * Copies into the server's log (driss.log) what `DRISS.exe --update` wrote in
 * `<app>\update\update.log` (Windows), or the service driss-update in
 * `/var/lib/driss/update.log` (Linux): one log to read, to save and to send, the update
 * included.
 *
 * Read by the server, with the rights of the user (who may read Program Files), and never
 * the other way round: the updater runs elevated, and must not write into driss.log, in a
 * folder the user controls (a link put in its place would make it write elsewhere).
 *
 * Only the lines not copied yet: how many bytes were is kept in the preferences. To call at
 * startup (an accepted update restarts the server) and once the task "DRISS update" ends (a
 * refused one leaves the server running).
 */
object UpdateLog {

    private const val PREF_COPIED = "updateLogCopied"

    /** Far above what a few attempts write: a bigger file is not ours to copy whole. */
    private const val MAX_COPY = 64L * 1024

    /** The updater's log of the installed program; null elsewhere (development). */
    private fun file(): File? = when {
        !ServerPackage.isInstalled() -> null
        ServerPackage.isLinux() -> File(ServerPackage.LINUX_STATE, "update.log")
        // the app installs its update itself, in its own log; never a file inside the app
        ServerPackage.isMac() -> null
        else -> System.getProperty("jpackage.app-path")
            ?.let { File(File(it).absoluteFile.parentFile, "update${File.separator}update.log") }
    }

    /** The lines copied this time (empty: nothing new), for whoever waits for the task. */
    @JvmStatic
    fun copyNewLines(): List<String> {
        val lFile = file() ?: return emptyList()
        val lPrefs = App.getPreferences()
        try {
            if (!lFile.isFile) {
                // uninstalled and installed again: the next log starts from zero
                lPrefs.putLong(PREF_COPIED, 0)
                return emptyList()
            }
            val lLength = lFile.length()
            var lFrom = lPrefs.getLong(PREF_COPIED, 0)
            if (lFrom > lLength) {
                lFrom = 0   // a new file, shorter than the one copied before
            }
            if (lFrom == lLength) {
                return emptyList()
            }
            lFrom = maxOf(lFrom, lLength - MAX_COPY)
            val lBytes = ByteArray((lLength - lFrom).toInt())
            RandomAccessFile(lFile, "r").use { lIn ->
                lIn.seek(lFrom)
                lIn.readFully(lBytes)
            }
            // up to the last line break: a line still being written is copied next time
            val lText = String(lBytes, Charsets.UTF_8)
            val lEnd = lText.lastIndexOf('\n') + 1
            if (lEnd == 0) {
                return emptyList()
            }
            val lLines = lText.substring(0, lEnd).lines().filter { it.isNotBlank() }
            lLines.forEach { println("update: $it") }
            lPrefs.putLong(PREF_COPIED, lFrom + lText.substring(0, lEnd).toByteArray(Charsets.UTF_8).size)
            return lLines
        } catch (e: Exception) {
            System.err.println("update log not copied: $e")
            return emptyList()
        }
    }
}
