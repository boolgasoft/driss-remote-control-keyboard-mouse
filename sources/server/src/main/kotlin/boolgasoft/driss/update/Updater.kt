package boolgasoft.driss.update

import boolgasoft.driss.App
import boolgasoft.driss.tools.InstallerSignals
import boolgasoft.driss.tools.LogFile
import java.io.File
import java.time.LocalDateTime
import kotlin.system.exitProcess

/**
 * `DRISS.exe --update`, Windows: installs an update that the server has downloaded, without
 * anybody at a keyboard. DRISS may be the only keyboard and mouse of the computer: no window
 * of the installer, and no UAC prompt, which shows on the secure desktop that DRISS never
 * reaches.
 *
 * It runs in the scheduled task "DRISS update" (created by the installer, with the highest
 * rights of the user), which the user, and so the server, may start without a UAC prompt.
 * A program of the user may start it too: what it runs is therefore this code, in Program
 * Files, which only an administrator may change, and it installs nothing but a package that
 * we signed, newer than the installed one (no going back to an older version, with its bugs):
 *
 * 1. the installer and its .sig, in the server's folder of the user (`<temp>\driss-<user>\update`);
 * 2. read once, checked, and written into `<app>\update`, where only an administrator writes:
 *    nothing may replace it between the check and the start;
 * 3. started with no window (`/VERYSILENT`): it closes the server, installs, starts the
 *    server again. This process ends first: the installer waits for it.
 *
 * What happened goes to `<app>\update\update.log`, which the user may read, and which the
 * server copies into its own log (UpdateLog).
 */
object Updater {

    /** `DRISS-server-2.2-setup-win64.exe`: the version is release.build. */
    private val INSTALLER_NAME = Regex("""DRISS-server-(\d+)\.(\d+)-setup-win64\.exe""")

    /** Far above the installer's size (~25 MB): the file is read whole, to be checked. */
    private const val MAX_SIZE = 200L * 1024 * 1024

    private var mLog: File? = null

    @JvmStatic
    fun run(): Nothing {
        InstallerSignals.updaterStarted()
        val lCode = try {
            if (update()) 0 else 1
        } catch (e: Exception) {
            log("failed: $e")
            1
        }
        exitProcess(lCode)
    }

    private fun update(): Boolean {
        // set by jpackage's launcher: <app>\DRISS.exe
        val lAppDir = System.getProperty("jpackage.app-path")?.let { File(it).absoluteFile.parentFile }
        if (lAppDir == null) {
            System.err.println("--update only runs in the installed program (DRISS.exe)")
            return false
        }
        val lDestDir = File(lAppDir, "update")
        lDestDir.mkdirs()
        mLog = File(lDestDir, "update.log")
        log("DRISS ${App.VERSION.release}.${App.VERSION.build}, update")

        val lSourceDir = File(LogFile.directory(), "update")
        val lFound = lSourceDir.listFiles()
            ?.mapNotNull { lFile -> INSTALLER_NAME.matchEntire(lFile.name)?.let { lFile to it } }
            ?.maxWithOrNull(compareBy({ it.second.groupValues[1].toInt() }, { it.second.groupValues[2].toInt() }))
        if (lFound == null) {
            log("no installer in $lSourceDir")
            return false
        }
        val (lSource, lMatch) = lFound
        val lRelease = lMatch.groupValues[1].toInt()
        val lBuild = lMatch.groupValues[2].toInt()
        log("found ${lSource.name}")

        // newer only: the same version neither, nothing to do
        val lInstalled = App.VERSION
        if (lRelease < lInstalled.release || (lRelease == lInstalled.release && lBuild <= lInstalled.build)) {
            log("refused: not newer than the installed version")
            return false
        }

        val lSigFile = File(lSourceDir, lSource.name + ".sig")
        if (!lSigFile.isFile) {
            log("refused: no ${lSigFile.name}")
            return false
        }
        if (lSource.length() > MAX_SIZE) {
            log("refused: too big (${lSource.length()} bytes)")
            return false
        }
        // read once: what is checked is what is written below
        val lContent = lSource.readBytes()
        val lSignature = lSigFile.readText(Charsets.US_ASCII)
        if (!PackageSignature.verify(lSource.name, lContent, lSignature)) {
            log("refused: bad signature")
            return false
        }

        // the earlier installers and their logs go; this log stays
        lDestDir.listFiles()?.filter { it.isFile && it != mLog }?.forEach { it.delete() }
        val lInstaller = File(lDestDir, lSource.name)
        lInstaller.writeBytes(lContent)
        log("signature good, starting the installer")

        ProcessBuilder(
            lInstaller.path,
            "/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART",
            // tells the installer it runs elevated from the start (see driss.iss)
            "/UPDATE=1",
            "/LOG=" + File(lDestDir, "setup.log").path,
        ).start()

        // the user's copy is no longer needed: the server finds a clean folder next time
        lSource.delete()
        lSigFile.delete()
        return true
    }

    private fun log(message: String) {
        val lLine = "${LocalDateTime.now().withNano(0)} $message"
        println(lLine)
        try {
            mLog?.appendText(lLine + System.lineSeparator(), Charsets.UTF_8)
        } catch (e: Exception) {
            System.err.println("update log not written: $e")
        }
    }
}
