package boolgasoft.driss.tools

import com.sun.jna.platform.win32.Advapi32Util
import boolgasoft.driss.update.ServerPackage
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Windows: DRISS started by hand (Start menu, double click) gets the rights chosen at the
 * installation. A shortcut only gives the user's usual rights; the scheduled task "DRISS",
 * made by the installer, starts the server as administrator without a UAC prompt.
 *
 * Only when that task is there, enabled, asks for the highest rights and starts this very
 * program. Removed or disabled by the user, DRISS starts as any program does.
 */
object ScheduledStart {

    /** Same name in driss.iss. */
    private const val TASK = "DRISS"

    /** The one that installs an update (UpdateInstall). */
    private const val UPDATE_TASK = "DRISS update"

    /** Java starting cold, the window made: then the server answers. */
    private const val SERVER_START_MS = 20_000L

    /**
     * True when the task has started the server and its window is shown: this process can end.
     * False: start here. To call without holding the lock of [SingleInstance].
     */
    @JvmStatic
    fun startElevated(): Boolean {
        if (!Environnment.isWindows()) {
            return false
        }
        // set by jpackage's launcher: only the installed program has a task
        val lProgram = System.getProperty("jpackage.app-path") ?: return false
        return try {
            if (Advapi32Util.isCurrentProcessElevated()) {
                return false
            }
            val lTask = schtasks("/Query", "/TN", TASK, "/XML") ?: return false
            isElevatedStartOf(lTask, lProgram) &&
                schtasks("/Run", "/TN", TASK) != null &&
                SingleInstance.showExisting(SERVER_START_MS)
        } catch (e: Throwable) {
            System.err.println("scheduled start not used: $e")
            false
        }
    }

    /** True when the task [xml] is enabled, asks for the highest rights and starts [program]. */
    internal fun isElevatedStartOf(xml: String, program: String): Boolean {
        val lCommand = element(xml, "Command")?.trim()?.trim('"')?.replace("&amp;", "&") ?: return false
        return element(xml, "RunLevel")?.trim() == "HighestAvailable" &&
            !isDisabled(xml) &&
            File(lCommand).path.equals(File(program).path, ignoreCase = true)
    }

    /**
     * For the log of the installed server: a line for each task of the installer that is missing
     * or disabled, and what does not work without it. On a thread of its own.
     */
    @JvmStatic
    fun logMissingTasks() {
        if (!Environnment.isWindows() || !ServerPackage.isInstalled()) {
            return
        }
        Thread({
            try {
                missing(TASK, schtasks("/Query", "/TN", TASK, "/XML"),
                    "no start with the session; opened by hand, DRISS has the usual rights")?.let { println(it) }
                missing(UPDATE_TASK, schtasks("/Query", "/TN", UPDATE_TASK, "/XML"),
                    "an update cannot be installed from the window")?.let { println(it) }
            } catch (e: Exception) {
                println("scheduled tasks not checked: $e")
            }
        }, "scheduled-tasks").apply { isDaemon = true }.start()
    }

    /** The line for [task], whose XML is [xml] (null: not found), or null when it is ready. */
    internal fun missing(task: String, xml: String?, consequence: String): String? {
        val lState = when {
            xml == null -> "not found"
            isDisabled(xml) -> "disabled"
            else -> return null
        }
        return "scheduled task \"$task\" $lState: $consequence (the installer, run again, makes it)"
    }

    /** The triggers have an <Enabled> of their own: only the one of the settings counts. */
    private fun isDisabled(xml: String): Boolean =
        element(element(xml, "Settings") ?: "", "Enabled")?.trim() == "false"

    private fun element(xml: String, name: String): String? =
        Regex("<$name(?:\\s[^>]*)?>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)

    /** The output of schtasks, or null when it failed. */
    private fun schtasks(vararg arguments: String): String? {
        val lProcess = ProcessBuilder("schtasks", *arguments).redirectErrorStream(true).start()
        val lOutput = lProcess.inputStream.bufferedReader().readText()
        return if (lProcess.waitFor(10, TimeUnit.SECONDS) && lProcess.exitValue() == 0) lOutput else null
    }
}
