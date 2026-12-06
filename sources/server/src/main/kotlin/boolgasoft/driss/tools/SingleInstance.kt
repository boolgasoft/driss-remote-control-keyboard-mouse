package boolgasoft.driss.tools

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.StandardOpenOption

/**
 * One server per user: a second one would fail to open the port and stay alive for nothing,
 * with a second icon, a second uinput device on Linux and a log shared with the first.
 *
 * The lock is a lock on a file (driss.lock, next to the log), not the file itself: the
 * system releases it when the process ends, crash included, so a killed server never
 * blocks the next one. Another user's server is not seen here: the port stops it.
 */
object SingleInstance {

    /** Kept for the life of the process: the lock goes with its channel. */
    private var mChannel: FileChannel? = null
    private var mLock: FileLock? = null

    /**
     * True when this process is the user's only server, and keeps the lock until it ends.
     * When the lock cannot be tried (folder not writable, file system without locks), true
     * as well: better two servers, which the port then stops, than none.
     */
    @JvmStatic
    fun acquire(): Boolean {
        return try {
            val lDir = LogFile.directory()
            Files.createDirectories(lDir.toPath())
            val lChannel = FileChannel.open(File(lDir, "driss.lock").toPath(),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            val lLock = lChannel.tryLock()
            if (lLock == null) {
                lChannel.close()
                false
            } else {
                mChannel = lChannel
                mLock = lLock
                InstallerSignals.serverStarted()
                true
            }
        } catch (e: IOException) {
            System.err.println("single instance lock not available, start anyway: $e")
            true
        }
    }
}
