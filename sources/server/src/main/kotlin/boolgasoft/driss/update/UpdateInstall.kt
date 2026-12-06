package boolgasoft.driss.update

import boolgasoft.driss.tools.LogFile
import java.io.File
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration

/**
 * "Install", Windows: the installer and its .sig downloaded into the server's folder of the
 * user (`<temp>\driss-<user>\update`), then the task "DRISS update" started, which installs
 * without a UAC prompt (Updater). An accepted update closes this server and starts the new
 * one; a refused one leaves it running, and says why.
 *
 * In a thread of its own: [install] blocks until the task has answered.
 */
object UpdateInstall {

    private const val TASK = "DRISS update"

    /** How long the task has to answer, its first run (Java started cold) included. */
    private val TASK_TIMEOUT = Duration.ofSeconds(90)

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
        println("update: ${lExeFile.name} downloaded and checked, starting the task \"$TASK\"")

        onStep(Step.INSTALLING)
        UpdateLog.copyNewLines()    // what came before: not the answer we wait for
        val lProcess = ProcessBuilder("schtasks", "/Run", "/TN", TASK).redirectErrorStream(true).start()
        val lOutput = lProcess.inputStream.bufferedReader().readText().trim()
        if (lProcess.waitFor() != 0) {
            throw Failure("update.failedTask", lOutput)
        }
        waitForAnswer()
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
        throw Failure("update.failedNoAnswer", TASK)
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
