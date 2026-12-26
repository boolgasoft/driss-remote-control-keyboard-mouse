package boolgasoft.driss.tools

import boolgasoft.driss.App
import boolgasoft.driss.update.ServerPackage
import java.io.File

/**
 * Linux: the user's own start of DRISS with the session, written by the installer
 * (~/.config/autostart/driss.desktop). Up to 2.4 it had no `--hidden`, and an update, installed
 * by root, does not touch the users' files: the server puts it there itself.
 */
object LinuxSetup {

    private const val COMMAND = "Exec=${ServerPackage.LINUX_APP}/start.sh"

    @JvmStatic
    fun atLaunch() {
        if (!ServerPackage.isLinux()) {
            return
        }
        val lFile = File(System.getProperty("user.home"), ".config/autostart/driss.desktop")
        try {
            if (!lFile.isFile) {
                return
            }
            val lText = lFile.readText()
            val lHidden = withHidden(lText)
            if (lHidden != lText) {
                lFile.writeText(lHidden)
                println("start with the session: ${App.HIDDEN} added in $lFile")
            }
        } catch (e: Exception) {
            System.err.println("start with the session: $lFile not changed: $e")
        }
    }

    /** [desktop] with `--hidden` on the installer's own command; any other one is left alone. */
    internal fun withHidden(desktop: String): String =
        desktop.lines().joinToString("\n") { if (it.trimEnd() == COMMAND) "$COMMAND ${App.HIDDEN}" else it }
}
