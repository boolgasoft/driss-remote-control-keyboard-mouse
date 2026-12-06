package boolgasoft.driss.tools

import boolgasoft.driss.App
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import javax.swing.SwingUtilities

/**
 * Windows: how the installer (Inno Setup, driss.iss) sees a running server and closes it,
 * without anybody at a keyboard: DRISS may be the only keyboard and mouse of the computer, so
 * the installer never asks to close it.
 *
 * - a mutex per session namespace, while the server runs (AppMutexes in driss.iss);
 * - an event that the installer sets to make the server quit, as its own "Quit" does;
 * - the updater's mutex, while `DRISS.exe --update` runs: the installer waits for it to end,
 *   since it replaces the files that process runs from.
 *
 * Same names in driss.iss. The local name for this session, "Global\" for the others.
 */
object InstallerSignals {

    private val SERVER_MUTEXES = listOf("boolgasoft.driss.server", "Global\\boolgasoft.driss.server")
    private val QUIT_EVENTS = listOf("boolgasoft.driss.server.quit", "Global\\boolgasoft.driss.server.quit")
    private val UPDATER_MUTEXES = listOf("boolgasoft.driss.updater", "Global\\boolgasoft.driss.updater")

    /** Kept for the life of the process: the system closes them when it ends. */
    private val mHandles = mutableListOf<WinNT.HANDLE>()

    /** For the running server: its mutexes, and a thread that quits it when the installer asks. */
    @JvmStatic
    fun serverStarted() {
        if (!Environnment.isWindows()) {
            return
        }
        try {
            SERVER_MUTEXES.forEach { createMutex(it) }
            val lEvents = QUIT_EVENTS.mapNotNull { lName ->
                // manual reset: set once, the server quits
                Kernel32.INSTANCE.CreateEvent(null, true, false, lName)?.also { mHandles.add(it) }
                    ?: run { System.err.println("event $lName not created: ${Kernel32.INSTANCE.GetLastError()}"); null }
            }
            if (lEvents.isNotEmpty()) {
                val lThread = Thread({ waitForQuit(lEvents) }, "installer quit")
                lThread.isDaemon = true
                lThread.start()
            }
        } catch (e: Throwable) {
            // JNA missing or refused: the installer will not see the server, nothing else
            System.err.println("installer signals not created: $e")
        }
    }

    /** For `DRISS.exe --update`: the installer waits for these mutexes to go. */
    @JvmStatic
    fun updaterStarted() {
        if (!Environnment.isWindows()) {
            return
        }
        try {
            UPDATER_MUTEXES.forEach { createMutex(it) }
        } catch (e: Throwable) {
            System.err.println("updater mutex not created: $e")
        }
    }

    private fun createMutex(name: String) {
        Kernel32.INSTANCE.CreateMutex(null, false, name)?.let { mHandles.add(it) }
            ?: System.err.println("mutex $name not created: ${Kernel32.INSTANCE.GetLastError()}")
    }

    private fun waitForQuit(events: List<WinNT.HANDLE>) {
        val lResult = Kernel32.INSTANCE.WaitForMultipleObjects(events.size, events.toTypedArray(),
            false, WinBase.INFINITE)
        if (lResult == WinBase.WAIT_FAILED) {
            System.err.println("waiting for the installer failed: ${Kernel32.INSTANCE.GetLastError()}")
            return
        }
        println("asked to quit by the installer")
        SwingUtilities.invokeLater { App.exit() }
    }
}
