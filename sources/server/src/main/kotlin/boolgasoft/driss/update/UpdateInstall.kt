package boolgasoft.driss.update

import boolgasoft.driss.tools.LogFile
import java.io.File
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import kotlin.system.exitProcess

/**
 * "Install": the package and its .sig downloaded into the server's folder of the user
 * (`<temp>/driss-<user>/update`) and checked, then handed to what installs it with the rights
 * the server does not have (Updater):
 *
 * - Windows: the task "DRISS update" started, which installs without a UAC prompt; an accepted
 *   update closes this server and starts the new one (the installer does).
 * - Linux: both files dropped in /var/lib/driss/incoming, then the file `request`, which starts
 *   the service driss-update (as root); once it says "installed", this server starts the new
 *   one and ends.
 * - macOS: DRISS.app replaces itself (MacUpdate), starts the new version and ends.
 *
 * A refused one leaves this server running, and says why. In a thread of its own: [install]
 * blocks until the updater has answered.
 */
object UpdateInstall {

    private const val TASK = "DRISS update"

    /** How long the task has to answer, its first run (Java started cold) included. */
    private val TASK_TIMEOUT = Duration.ofSeconds(90)

    /** How long the Linux service has to install, once it has accepted the package. */
    private val LINUX_INSTALL_TIMEOUT = Duration.ofSeconds(120)

    /** What the window shows while it goes on. */
    enum class Step { DOWNLOADING, INSTALLING }

    /** Why it stopped, for the window: a key of the texts and its argument. */
    class Failure(val textKey: String, val detail: String) : Exception("$textKey: $detail")

    /**
     * Downloads, checks, starts the task and waits for its answer. Returns when the installer
     * runs (the server is about to be closed); throws [Failure] otherwise.
     */
    @JvmStatic
    fun install(release: UpdateCheck.Release, onStep: (Step) -> Unit) {
        val lInstaller = release.installer ?: throw Failure("update.failedNoFile", release.version)
        val lSignature = release.signature ?: throw Failure("update.failedNoFile", release.version)
        onStep(Step.DOWNLOADING)
        val lDir = File(LogFile.directory(), "update")
        lDir.mkdirs()
        // only this release in the folder: the updater takes the most recent one it finds
        lDir.listFiles()?.filter { it.isFile }?.forEach { it.delete() }

        val lSigFile = download(lSignature, lDir)
        val lExeFile = download(lInstaller, lDir)
        // checked here too: a damaged download is told at once, not by the task's log
        val lContent = lExeFile.readBytes()
        if (!PackageSignature.verify(lExeFile.name, lContent, lSigFile.readText(Charsets.US_ASCII))) {
            lExeFile.delete()
            lSigFile.delete()
            throw Failure("update.failedSignature", lExeFile.name)
        }
        println("update: ${lExeFile.name} downloaded and checked")

        onStep(Step.INSTALLING)
        UpdateLog.copyNewLines()    // what came before: not the answer we wait for
        if (ServerPackage.isLinux()) {
            installLinux(lExeFile, lSigFile)
            return
        }
        if (ServerPackage.isMac()) {
            MacUpdate.install(lExeFile, release.version)
        }
        println("update: starting the task \"$TASK\"")
        val lProcess = ProcessBuilder("schtasks", "/Run", "/TN", TASK).redirectErrorStream(true).start()
        val lOutput = lProcess.inputStream.bufferedReader().readText().trim()
        if (lProcess.waitFor() != 0) {
            throw Failure("update.failedTask", lOutput)
        }
        waitForAnswer()
    }

    /**
     * Linux: the package dropped for the service driss-update, then its answer awaited; once
     * installed, the new server started and this one ended.
     */
    private fun installLinux(packageFile: File, signatureFile: File) {
        val lIncoming = ServerPackage.LINUX_INCOMING
        try {
            // the signature first: the service looks for packages, then for their .sig
            Files.copy(signatureFile.toPath(), File(lIncoming, signatureFile.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
            Files.copy(packageFile.toPath(), File(lIncoming, packageFile.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
            // last, once both are whole: what starts the service
            File(lIncoming, ServerPackage.LINUX_REQUEST).createNewFile()
        } catch (e: Exception) {
            throw Failure("update.failedDrop", "$lIncoming: $e")
        }
        println("update: ${packageFile.name} dropped in $lIncoming, waiting for the service driss-update")
        waitForAnswer()
        val lEnd = System.nanoTime() + LINUX_INSTALL_TIMEOUT.toNanos()
        while (System.nanoTime() < lEnd) {
            Thread.sleep(500)
            for (lLine in UpdateLog.copyNewLines()) {
                when {
                    lLine.contains("installed DRISS") -> restartLinux()
                    lLine.contains("failed:") ->
                        throw Failure("update.failedRefused", lLine.substringAfter("failed:").trim())
                }
            }
        }
        throw Failure("update.failedNoAnswer", "driss-update")
    }

    /** The new server, started once this one has ended (it keeps the lock until then). */
    private fun restartLinux(): Nothing {
        val lPid = ProcessHandle.current().pid()
        val lBuilder = ProcessBuilder(
            "setsid", "sh", "-c",
            "while kill -0 $lPid 2>/dev/null; do sleep 0.5; done; exec ${ServerPackage.LINUX_APP}/bin/DRISS",
        ).redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
        ServerPackage.cleanLauncherEnvironment(lBuilder)
        lBuilder.start()
        println("update: installed, the new server starts once this one has ended")
        exitProcess(0)
    }

    /** The task's answer, read in its log: accepted, or refused and why. */
    private fun waitForAnswer() {
        val lEnd = System.nanoTime() + TASK_TIMEOUT.toNanos()
        while (System.nanoTime() < lEnd) {
            Thread.sleep(500)
            for (lLine in UpdateLog.copyNewLines()) {
                when {
                    lLine.contains("starting the installer") -> return
                    lLine.contains("refused:") ->
                        throw Failure("update.failedRefused", lLine.substringAfter("refused:").trim())
                    lLine.contains("failed:") || lLine.contains("no installer") ->
                        throw Failure("update.failedRefused", lLine.substringAfter(' ').trim())
                }
            }
        }
        throw Failure("update.failedNoAnswer", if (ServerPackage.isLinux()) "driss-update" else TASK)
    }

    /** [asset] into [dir], under its name; written whole or not at all. */
    private fun download(asset: UpdateCheck.Asset, dir: File): File {
        val lTarget = File(dir, asset.name)
        val lPart = File(dir, asset.name + ".part")
        val lRequest = HttpRequest.newBuilder(URI.create(asset.url))
            .header("User-Agent", "DRISS-server")
            .timeout(Duration.ofMinutes(10))
            .build()
        val lResponse = UpdateCheck.client().send(lRequest, HttpResponse.BodyHandlers.ofFile(lPart.toPath()))
        if (lResponse.statusCode() != 200) {
            lPart.delete()
            throw Failure("update.failedDownload", "${asset.name}: HTTP ${lResponse.statusCode()}")
        }
        if (asset.size >= 0 && lPart.length() != asset.size) {
            lPart.delete()
            throw Failure("update.failedDownload", "${asset.name}: ${lPart.length()} / ${asset.size}")
        }
        Files.move(lPart.toPath(), lTarget.toPath(), StandardCopyOption.REPLACE_EXISTING)
        return lTarget
    }
}
