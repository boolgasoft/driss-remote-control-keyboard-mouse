package boolgasoft.driss.tools

import com.sun.jna.Library
import com.sun.jna.Native
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * One server per user: a second one would fail to open the port and stay alive for nothing,
 * with a second icon, a second uinput device on Linux and a log shared with the first.
 *
 * The lock is a lock on a file (driss.lock, next to the log), not the file itself: the
 * system releases it when the process ends, crash included, so a killed server never
 * blocks the next one. Another user's server is not seen here: the port stops it.
 *
 * A second launch shows the first one's window ([showExisting]): without an icon in the
 * notification area (GNOME without AppIndicator), launching the server again is the way back to
 * its window. The first listens on a port of the loopback ([listenForShow]), written with a
 * random token in driss.show, next to the lock, readable by the user alone: the token keeps
 * another program from opening the window. Windows gives the foreground to the process the user
 * just launched, not to a server in the background: the second launch hands it over first
 * (AllowSetForegroundWindow, to the process id written in driss.show too).
 */
object SingleInstance {

    private const val SHOW_FILE = "driss.show"
    private const val SHOW_ANSWER = "ok"
    private const val TIMEOUT_MS = 2000
    /** The first server may be starting still: its port comes once its window exists. */
    private const val SHOW_WAIT_MS = 10_000L
    private const val SHOW_RETRY_MS = 500L

    /** Kept for the life of the process: the lock goes with its channel. */
    private var mChannel: FileChannel? = null
    private var mLock: FileLock? = null

    /** True when a server of the user runs; nothing is kept nor signalled. */
    @JvmStatic
    fun isRunning(): Boolean {
        val lFile = File(LogFile.directory(), "driss.lock")
        if (!lFile.isFile) {
            return false
        }
        return try {
            FileChannel.open(lFile.toPath(), StandardOpenOption.WRITE).use { it.tryLock() == null }
        } catch (e: IOException) {
            false
        }
    }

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

    /**
     * For the server holding the lock, once its window exists: a second launch then calls
     * [onShow] (from a thread of its own). Nothing happens when the port cannot be opened: the
     * second launch says then that the server runs, as before.
     */
    @JvmStatic
    fun listenForShow(onShow: Runnable) {
        try {
            val lServer = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
            val lToken = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            writeShowFile("${lServer.localPort} $lToken ${ProcessHandle.current().pid()}")
            val lThread = Thread({
                while (true) {
                    try {
                        lServer.accept().use { lSocket ->
                            lSocket.soTimeout = TIMEOUT_MS
                            val lAsked = readLine(lSocket)
                            if (MessageDigest.isEqual(lAsked.toByteArray(), lToken.toByteArray())) {
                                println("single instance: launched again, window shown")
                                lSocket.getOutputStream().write("$SHOW_ANSWER\n".toByteArray(StandardCharsets.US_ASCII))
                                onShow.run()
                            }
                        }
                    } catch (e: IOException) {
                        // a caller gone or too slow: the next one is heard
                    }
                }
            }, "single-instance-show")
            lThread.isDaemon = true
            lThread.start()
        } catch (e: IOException) {
            System.err.println("single instance: no window shown from a second launch: $e")
        }
    }

    /**
     * For a second launch: asks the server holding the lock to show its window. True when it
     * did, and this process can end without a word. Waits up to [waitMs] for a server that is
     * starting.
     */
    @JvmStatic
    @JvmOverloads
    fun showExisting(waitMs: Long = SHOW_WAIT_MS): Boolean {
        val lFile = File(LogFile.directory(), SHOW_FILE)
        val lEnd = System.nanoTime() + waitMs * 1_000_000
        while (true) {
            try {
                val lParts = lFile.readText(StandardCharsets.US_ASCII).trim().split(' ')
                if (lParts.size == 3) {
                    allowForeground(lParts[2].toInt())
                    Socket().use { lSocket ->
                        lSocket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), lParts[0].toInt()), TIMEOUT_MS)
                        lSocket.soTimeout = TIMEOUT_MS
                        lSocket.getOutputStream().write("${lParts[1]}\n".toByteArray(StandardCharsets.US_ASCII))
                        if (readLine(lSocket) == SHOW_ANSWER) {
                            return true
                        }
                    }
                }
            } catch (e: Exception) {
                // no file yet, or the one of a former server: the first one may be starting
            }
            if (System.nanoTime() >= lEnd) {
                return false
            }
            Thread.sleep(SHOW_RETRY_MS)
        }
    }

    /** Windows: lets [pid] take the foreground, which this process launched by the user has. */
    private fun allowForeground(pid: Int) {
        if (Environnment.getOsFamily() != Environnment.OsFamily.WINDOWS) {
            return
        }
        try {
            if (!WinUser.INSTANCE.AllowSetForegroundWindow(pid)) {
                println("single instance: foreground not handed over (error ${Native.getLastError()})")
            }
        } catch (e: Throwable) {
            System.err.println("single instance: foreground not handed over: $e")
        }
    }

    /** What jna-platform's User32 does not declare. */
    @Suppress("FunctionName")
    private interface WinUser : Library {
        fun AllowSetForegroundWindow(dwProcessId: Int): Boolean

        companion object {
            val INSTANCE: WinUser by lazy { Native.load("user32", WinUser::class.java) }
        }
    }

    /** The port and the token, written whole (a reader never sees half of it), for the user alone. */
    private fun writeShowFile(content: String) {
        val lDir = LogFile.directory().toPath()
        val lTemp = Files.createTempFile(lDir, "driss", ".show")
        try {
            Files.setPosixFilePermissions(lTemp, PosixFilePermissions.fromString("rw-------"))
        } catch (e: UnsupportedOperationException) {
            // Windows: the folder is in the user's own profile
        }
        Files.write(lTemp, content.toByteArray(StandardCharsets.US_ASCII))
        Files.move(lTemp, lDir.resolve(SHOW_FILE), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    /** One short line, at most 128 bytes: what a caller sends is not trusted. */
    private fun readLine(socket: Socket): String {
        val lIn = socket.getInputStream()
        val lLine = StringBuilder()
        while (lLine.length < 128) {
            val lByte = lIn.read()
            if (lByte < 0 || lByte == '\n'.code) {
                break
            }
            lLine.append(lByte.toChar())
        }
        return lLine.toString().trim()
    }
}
