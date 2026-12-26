package boolgasoft.driss.tools

import boolgasoft.driss.App
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.platform.mac.CoreFoundation
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The setting up of DRISS.app on macOS, by the app itself: there is no installer, the app is
 * dragged into Applications. Nothing is done when the server is not that app (java -jar).
 *
 * - The server of the zip (java -jar .../driss.jar), started with the session by the LaunchAgent
 *   drissserver.plist the former docs had written: stopped and that file removed, before the
 *   app checks that it is the only server (that server holds the same lock).
 * - The start with the session: a LaunchAgent of our own, which starts the app; asked once, at
 *   the first launch, then changed in the server's window. Its path follows the app, if it moved.
 * - The Accessibility permission: asked through macOS's own dialog, which also adds DRISS to
 *   the list in System Settings, unticked.
 */
object MacSetup {

    /** The label of our LaunchAgent: the app's identifier. */
    private const val LABEL = "boolgasoft.driss"

    /** The LaunchAgent of the former docs, which started java -jar .../driss.jar. */
    private val OLD_AGENT = File(System.getProperty("user.home"), "Library/LaunchAgents/drissserver.plist")

    private val AGENT = File(System.getProperty("user.home"), "Library/LaunchAgents/$LABEL.plist")

    /** The launcher of DRISS.app (…/DRISS.app/Contents/MacOS/DRISS), or null when not the app. */
    @JvmStatic
    fun appLauncher(): String? {
        if (!System.getProperty("os.name", "").startsWith("Mac")) return null
        val lLauncher = System.getProperty("jpackage.app-path") ?: return null
        return if (lLauncher.contains(".app/Contents/MacOS/")) lLauncher else null
    }

    @JvmStatic
    fun isApp(): Boolean = appLauncher() != null

    /**
     * Started by macOS from a read-only copy at a random path (App Translocation): the app was
     * opened where it was downloaded, not moved into Applications by the Finder. Nothing is set
     * up from there (the LaunchAgent would point to a path that goes away, no update possible).
     */
    @JvmStatic
    fun isTranslocated(): Boolean = appLauncher()?.contains("/AppTranslocation/") == true

    // ---- the server of the zip ----------------------------------------------------------

    /**
     * Stops the server of the zip and removes its LaunchAgent; true when one was found. Before
     * SingleInstance: a server of the zip running holds the same lock.
     */
    @JvmStatic
    fun removeOldServer(): Boolean {
        if (!isApp() || !OLD_AGENT.isFile) return false
        if (!OLD_AGENT.readText().contains("driss.jar")) return false
        // bootout stops the server it started, then forgets the agent
        run("launchctl", "bootout", "gui/${uid()}", OLD_AGENT.path)
        if (OLD_AGENT.delete()) {
            println("macOS: the server of the zip, started with the session, replaced by DRISS.app"
                + " (${OLD_AGENT.path} removed)")
        }
        return true
    }

    // ---- the start with the session -------------------------------------------------------

    @JvmStatic
    fun startsWithSession(): Boolean = AGENT.isFile

    /** Writes or removes our LaunchAgent; read by launchd at the next login. */
    @JvmStatic
    fun setStartsWithSession(start: Boolean) {
        val lLauncher = appLauncher() ?: return
        if (start) {
            AGENT.parentFile.mkdirs()
            AGENT.writeText(agentText(lLauncher))
        } else {
            AGENT.delete()
        }
    }

    /**
     * At each launch of the app: the question, once (preference [asked]); and our LaunchAgent
     * written again if it differs: the app moved since, or an earlier version wrote it.
     */
    @JvmStatic
    fun atLaunch(asked: () -> Boolean, ask: () -> Boolean) {
        val lLauncher = appLauncher() ?: return
        if (!asked()) {
            setStartsWithSession(ask())
        } else if (AGENT.isFile && AGENT.readText() != agentText(lLauncher)) {
            AGENT.writeText(agentText(lLauncher))
        }
    }

    private fun agentText(launcher: String): String {
        fun xml(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            |<plist version="1.0">
            |<dict>
            |    <key>Label</key>
            |    <string>$LABEL</string>
            |    <key>ProgramArguments</key>
            |    <array>
            |        <string>${xml(launcher)}</string>
            |        <string>${App.HIDDEN}</string>
            |    </array>
            |    <key>RunAtLoad</key>
            |    <true/>
            |</dict>
            |</plist>
            |""".trimMargin()
    }

    // ---- the Accessibility permission -----------------------------------------------------

    private interface ApplicationServices : Library {
        fun AXIsProcessTrusted(): Byte
        fun AXIsProcessTrustedWithOptions(options: CoreFoundation.CFTypeRef): Byte

        companion object {
            val INSTANCE: ApplicationServices = Native.load("ApplicationServices", ApplicationServices::class.java)
        }
    }

    @JvmStatic
    fun isTrusted(): Boolean = ApplicationServices.INSTANCE.AXIsProcessTrusted().toInt() != 0

    /**
     * The app without the Accessibility permission: it does not listen until it has it (App),
     * so that macOS asks one question at a time (Accessibility, then the firewall, at the first
     * listening) and the phone does not connect to a server that can do nothing.
     */
    @JvmStatic
    fun waitsForAccessibility(): Boolean = isApp() && !isTrusted()

    /** System Settings, at Privacy & Security > Accessibility. */
    @JvmStatic
    fun openAccessibilitySettings() {
        run("/usr/bin/open", "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility")
    }

    /**
     * When the permission is missing: macOS's dialog, which offers to open System Settings and
     * puts DRISS in the list (the user ticks it); then, in the log, the moment it is given, and
     * [onGiven] run (on a thread of its own). The app only: started from a terminal, the
     * permission goes to the terminal.
     */
    @JvmStatic
    fun requestAccessibility(onGiven: Runnable) {
        if (!isApp() || isTrusted()) return
        val lPrompt = CoreFoundation.CFStringRef(NativeLibrary.getInstance("ApplicationServices")
            .getGlobalVariableAddress("kAXTrustedCheckOptionPrompt").getPointer(0))
        val lTrue = CoreFoundation.CFTypeRef(NativeLibrary.getInstance("CoreFoundation")
            .getGlobalVariableAddress("kCFBooleanTrue").getPointer(0))
        val lOptions = CoreFoundation.INSTANCE.CFDictionaryCreateMutable(null, CoreFoundation.CFIndex(1), null, null)
        try {
            lOptions.setValue(lPrompt, lTrue)
            ApplicationServices.INSTANCE.AXIsProcessTrustedWithOptions(lOptions)
        } finally {
            CoreFoundation.INSTANCE.CFRelease(lOptions)
        }
        Thread({
            while (!isTrusted()) {
                Thread.sleep(2000)
            }
            println("macOS: the Accessibility permission is given")
            onGiven.run()
        }, "accessibility").apply { isDaemon = true }.start()
    }

    // ---- the uninstall ------------------------------------------------------------------

    /**
     * Removes DRISS from this account of the Mac, as the installers of the other systems do:
     * macOS tells no program when its app goes to the bin, so this is the way to leave nothing
     * behind. The LaunchAgent, the computer's key and the paired devices ([dataFolder]), the
     * preferences ([preferences]), then the app itself, to the bin. Null when done, else what
     * failed: the app could not go to the bin (the rest is gone).
     */
    @JvmStatic
    fun uninstall(dataFolder: File, preferences: java.util.prefs.Preferences): String? {
        val lLauncher = appLauncher() ?: return "not DRISS.app"
        AGENT.delete()
        if (!dataFolder.deleteRecursively()) {
            println("macOS: $dataFolder not removed whole")
        }
        try {
            preferences.removeNode()
            preferences.flush()
        } catch (e: Exception) {
            println("macOS: preferences not removed: $e")
        }
        // …/DRISS.app/Contents/MacOS/DRISS: the app, three levels up
        val lApp = File(lLauncher).parentFile.parentFile.parentFile
        return try {
            if (java.awt.Desktop.getDesktop().moveToTrash(lApp)) {
                println("macOS: DRISS removed, $lApp in the bin")
                null
            } else {
                "$lApp"
            }
        } catch (e: Exception) {
            "$lApp: $e"
        }
    }

    // ---- helpers ------------------------------------------------------------------------

    private fun uid(): String = run("id", "-u").trim()

    /** Runs a command, waits up to 10 s; its output, or "" if it failed. */
    private fun run(vararg command: String): String = try {
        val lProcess = ProcessBuilder(*command).redirectErrorStream(true).start()
        val lOutput = lProcess.inputStream.bufferedReader().readText()
        lProcess.waitFor(10, TimeUnit.SECONDS)
        lOutput
    } catch (e: Exception) {
        println("macOS: ${command.joinToString(" ")} failed: $e")
        ""
    }
}
