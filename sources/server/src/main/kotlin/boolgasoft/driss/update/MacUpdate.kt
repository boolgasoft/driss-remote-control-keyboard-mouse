package boolgasoft.driss.update

import boolgasoft.driss.tools.MacSetup
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * The update of DRISS.app on macOS, by the app itself: no task nor service with more rights, the
 * app dragged into Applications by an administrator belongs to them. Tried on macOS 14 with an
 * app let through Gatekeeper: the app may rename its own bundle, without a question from macOS.
 *
 * The package (a zip of DRISS.app, its Ed25519 signature already checked) is unpacked next to
 * the app by ditto, checked (code signature, the same designated requirement as this app, the
 * version it says), then swapped with this app by two renames; the new version is started by
 * `open -n`, and this one ends. A file taken by Java has no quarantine: no Gatekeeper.
 *
 * Processes are started with the FORK mechanism (jpackage's options): the default one goes
 * through jspawnhelper, inside this app, which is away once swapped.
 *
 * The new version is started through LaunchServices, not by a child of this server: started by
 * our LaunchAgent, this server is a job of launchd, which kills its whole process group when it
 * ends. It waits for this one to end before it takes the lock ([afterUpdate]), then removes what
 * is left of this version.
 */
object MacUpdate {

    /** Where the package is unpacked, next to the app, hidden: on the same disk. */
    private const val STAGING = ".DRISS-update"

    /** This version, once swapped: removed by the new one. */
    private const val OLD = ".DRISS-old.app"

    const val AFTER_UPDATE = "--after-update"

    /** DRISS.app (…/DRISS.app), or null when the server is not the app. */
    @JvmStatic
    fun app(): File? = MacSetup.appLauncher()?.let { File(it.substringBefore(".app/Contents/MacOS/") + ".app") }

    /**
     * The app can replace itself: its folder is writable (an administrator in /Applications,
     * root:admin 775; anyone in ~/Applications). Renaming the app only takes that right, even if
     * another administrator put it there. Otherwise, the notice only.
     */
    @JvmStatic
    fun canInstall(): Boolean = app()?.parentFile?.canWrite() == true

    /** x64 or arm64, as the macOS packages name the processor; null for another one. */
    @JvmStatic
    fun arch(): String? = ServerPackage.linuxArch()

    /**
     * Installs [packageFile] (`DRISS-server-<version>-macos-<arch>.zip`, its signature checked),
     * starts it and ends this server; throws [UpdateInstall.Failure] and leaves this version in
     * place otherwise.
     */
    fun install(packageFile: File, version: String): Nothing {
        val lApp = app() ?: throw UpdateInstall.Failure("update.failedRefused", "not DRISS.app")
        val lParent = lApp.parentFile
        val lStaging = File(lParent, STAGING)
        val lOld = File(lParent, OLD)
        // what an earlier update left, if it was stopped halfway
        remove(lStaging)
        remove(lOld)
        if (!lStaging.mkdir()) {
            throw UpdateInstall.Failure("update.failedRefused", "cannot write in $lParent")
        }
        val lNew = File(lStaging, "DRISS.app")
        try {
            check(packageFile, lNew, lApp, version)
        } catch (e: Exception) {
            remove(lStaging)
            throw e
        }

        // the swap: this version aside, the new one in its place
        try {
            Files.move(lApp.toPath(), lOld.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            remove(lStaging)
            throw UpdateInstall.Failure("update.failedRefused", "$lApp not moved: $e")
        }
        try {
            Files.move(lNew.toPath(), lApp.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            putBack(lApp, lOld, lNew)
            remove(lStaging)
            throw UpdateInstall.Failure("update.failedRefused", "$lApp not replaced: $e")
        }
        println("update: DRISS $version put in place of this version ($lApp)")

        val lPid = ProcessHandle.current().pid().toString()
        val (lCode, lOutput) = run("/usr/bin/open", "-n", lApp.path, "--args", AFTER_UPDATE, lPid)
        if (lCode != 0) {
            // not started: this version back, the new one where it was unpacked
            putBack(lApp, lOld, lNew)
            remove(lStaging)
            throw UpdateInstall.Failure("update.failedRefused", "open: ${lOutput.ifBlank { "exit code $lCode" }}")
        }
        println("update: installed DRISS $version, the new server starts once this one has ended")
        exitProcess(0)
    }

    /**
     * The package unpacked into [new] and checked: a valid code signature, the same designated
     * requirement as [current] (another certificate would make the Mac lose the Accessibility
     * permission: refused), and it starts and says [version].
     */
    private fun check(packageFile: File, new: File, current: File, version: String) {
        // ditto, not Java: the symbolic links and the modes of the Java inside are kept
        val (lCode, lOutput) = run("/usr/bin/ditto", "-x", "-k", packageFile.path, new.parentFile.path)
        if (lCode != 0 || !File(new, "Contents/MacOS/DRISS").isFile) {
            throw UpdateInstall.Failure("update.failedRefused", "${packageFile.name} not unpacked: ${lOutput.ifBlank { "no DRISS.app" }}")
        }
        val (lVerify, lVerifyOutput) = run("/usr/bin/codesign", "--verify", "--deep", "--strict", new.path)
        if (lVerify != 0) {
            throw UpdateInstall.Failure("update.failedRefused", "code signature: $lVerifyOutput")
        }
        val lRequirement = requirement(new)
        val lCurrent = requirement(current)
        if (lRequirement == null || lRequirement != lCurrent || !lRequirement.contains("certificate root")) {
            throw UpdateInstall.Failure("update.failedRefused", "signed by another certificate ($lRequirement)")
        }
        val (lStart, lVersion) = run(File(new, "Contents/MacOS/DRISS").path, "--version")
        if (lStart != 0 || lVersion.trim() != version) {
            throw UpdateInstall.Failure("update.failedRefused", "the new version does not start ($lVersion)")
        }
    }

    /** The designated requirement of [app], as codesign prints it; null if it has none. */
    private fun requirement(app: File): String? {
        val (lCode, lOutput) = run("/usr/bin/codesign", "-d", "-r-", app.path)
        if (lCode != 0) return null
        return lOutput.lines().firstOrNull { it.startsWith("designated =>") }?.trim()
    }

    /** This version back in its place, the new one back where it was unpacked. */
    private fun putBack(app: File, old: File, new: File) {
        try {
            if (app.exists()) Files.move(app.toPath(), new.toPath(), StandardCopyOption.ATOMIC_MOVE)
            Files.move(old.toPath(), app.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Exception) {
            println("update: could not put back $old as $app: $e")
        }
    }

    /**
     * In the new version started by [install] (`--after-update <pid>`): waits for the former
     * server to end (it holds the lock until then), then removes what is left of it.
     */
    @JvmStatic
    fun afterUpdate(formerPid: String) {
        formerPid.toLongOrNull()?.let { ProcessHandle.of(it).orElse(null) }?.let { lFormer ->
            try {
                lFormer.onExit().get(30, TimeUnit.SECONDS)
            } catch (e: Exception) {
                println("update: the former server (pid $formerPid) has not ended: $e")
            }
        }
        val lParent = app()?.parentFile ?: return
        remove(File(lParent, OLD))
        remove(File(lParent, STAGING))
        println("update: started after the update")
    }

    /** Removes [file] and what it holds, without following links (rm, not Java). */
    private fun remove(file: File) {
        if (!file.exists() && !Files.isSymbolicLink(file.toPath())) return
        val (lCode, lOutput) = run("/bin/rm", "-rf", file.path)
        if (lCode != 0) println("update: $file not removed: $lOutput")
    }

    /** Runs a command to its end (up to 2 minutes): its exit code and output. */
    private fun run(vararg command: String): Pair<Int, String> = try {
        val lBuilder = ProcessBuilder(*command).redirectErrorStream(true)
        ServerPackage.cleanLauncherEnvironment(lBuilder)
        val lProcess = lBuilder.start()
        val lOutput = lProcess.inputStream.bufferedReader().readText().trim()
        if (lProcess.waitFor(2, TimeUnit.MINUTES)) {
            Pair(lProcess.exitValue(), lOutput)
        } else {
            lProcess.destroy()
            Pair(-1, "$lOutput (timed out)")
        }
    } catch (e: Exception) {
        Pair(-1, e.toString().lineSequence().first())
    }
}
