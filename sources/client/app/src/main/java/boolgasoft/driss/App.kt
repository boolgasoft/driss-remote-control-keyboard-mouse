package boolgasoft.driss

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Vibrator
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isNotEmpty
import boolgasoft.driss.core.keyboard.ServerKeyboard
import boolgasoft.driss.pref.ConnectPrefList
import boolgasoft.driss.protocol.AuthenticationCommand
import boolgasoft.driss.protocol.AuthenticationCommandResponse
import boolgasoft.driss.protocol.BaseCommand
import boolgasoft.driss.protocol.CharsetCommand
import boolgasoft.driss.protocol.CharsetRequestCommand
import boolgasoft.driss.protocol.CommandConnection
import boolgasoft.driss.protocol.DataWriter
import boolgasoft.driss.protocol.ICommandReceiver
import boolgasoft.driss.protocol.KeyboardStatusCommand
import boolgasoft.driss.protocol.ProgramVersion
import boolgasoft.driss.ui.settings.DrissSettings
import boolgasoft.driss.update.AppUpdateCheck
import java.io.EOFException
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue

class App : Application() {

    override fun onCreate() {
        super.onCreate()

        sInstance = this

        // The file android.preference.PreferenceManager used (deprecated): the settings stay.
        sPreferences = getSharedPreferences(packageName + "_preferences", Context.MODE_PRIVATE)
        DrissSettings.applyDefaults(sPreferences)

        sVibrator = getSystemService(Vibrator::class.java)

        sConnPrefList = ConnectPrefList(sPreferences)

        // at each start of the app: is there a newer version? (and the APK of the last update
        // installed, or given up, no longer needed)
        java.io.File(cacheDir, "update").deleteRecursively()
        AppUpdateCheck.checkAsync(updateApi())

        // thread safe fifo queue to send commands in correct order
        Thread {
            try {
                while (true) {
                    val lCommand = sCommandsToSend.take()
                    if (lCommand === StopCommand) {
                        break
                    }
                    sendCommand(lCommand)
                }
            } catch (e: InterruptedException) {
                // noop
            }
        }.start()
    }

    override fun onTerminate() {
        // close current connection to the server
        closeCommandConnectionAsync()

        // stop the "command to send" queue thread
        try {
            sCommandsToSend.clear()
            sCommandsToSend.put(StopCommand)
        } catch (e: InterruptedException) {
            // noop
        }

        super.onTerminate()
    }

    /** Stops the "command to send" queue thread. */
    private object StopCommand : BaseCommand() {
        override fun write(writer: DataWriter) {
            // noop
        }
    }

    companion object {

        /** Version of this app, set by hand in build.gradle.kts. */
        val VERSION = ProgramVersion(BuildConfig.DRISS_RELEASE, BuildConfig.DRISS_BUILD,
            BuildConfig.DRISS_PROTOCOL_MIN, BuildConfig.DRISS_PROTOCOL_MAX)

        private const val CONNECT_TRIES = 3

        /** Between two attempts to connect. */
        private const val CONNECT_RETRY_MS = 1000L

        /** What the server said at authentication, null when not connected. */
        @Volatile
        private var sServerInfo: AuthenticationCommandResponse? = null

        /** What the server says of its keyboard: characters, keys, input method. */
        private val sServerKeyboard = ServerKeyboard()

        private lateinit var sInstance: App
        private lateinit var sPreferences: SharedPreferences
        private lateinit var sVibrator: Vibrator
        private lateinit var sConnPrefList: ConnectPrefList

        /** Guards the connection fields below; taken after sCommandReceivers when both are. */
        private val sConnectionLock = Any()
        private var sCommandConnection: CommandConnection? = null

        /** A thread is trying to connect. */
        private var sConnecting = false

        /** Attempts left to connect, back to CONNECT_TRIES at each return. */
        private var sConnectTriesLeft = 0

        private val sCommandReceivers = HashSet<ICommandReceiver>()

        private val sToastHandler = Handler(Looper.getMainLooper())
        private var sToast: Toast? = null

        private val sCommandsToSend = LinkedBlockingQueue<BaseCommand>()

        fun getPreferences(): SharedPreferences = sPreferences

        /** Debuggable builds only: the address asked for a newer version, when not GitHub's (trials). */
        fun updateApi(): String? =
            if ((sInstance.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0)
                sPreferences.getString(AppUpdateCheck.PREF_API, null)?.takeIf { it.isNotBlank() }
            else null

        /** The names of the remote computers of the list, for AppUpdateCheck.advice. */
        fun connectionNames(): List<String> =
            (0 until sConnPrefList.getCount()).map { sConnPrefList.get(it).name }

        /**
         * Shows the activity over the lock screen when the "show_when_locked" setting is on: if it
         * was open when the screen locked, it comes back on wake without unlocking. Off by default,
         * since anyone holding the locked phone could then drive the PC. Activities that are not
         * shown this way (settings, connections) still ask to unlock.
         */
        fun applyShowWhenLocked(activity: Activity) {
            val lShow = sPreferences.getBoolean("show_when_locked", false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                activity.setShowWhenLocked(lShow)
            } else {
                @Suppress("DEPRECATION")
                if (lShow) {
                    activity.window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                } else {
                    activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                }
            }
        }

        fun getConnectionPrefList(): ConnectPrefList = sConnPrefList

        /** The server's answer at authentication (version, platform), null when not connected. */
        fun getServerInfo(): AuthenticationCommandResponse? = sServerInfo

        private fun closeCommandConnectionAsync() {
            sServerInfo = null
            sServerKeyboard.reset()
            synchronized(sConnectionLock) {
                val lConnection = sCommandConnection
                if (lConnection != null) {
                    Thread { lConnection.close() }.start()
                    sCommandConnection = null
                }
            }
        }

        private fun connectToServerAndDispatchReceivedCommands() {
            var lConnection: CommandConnection? = null

            // A single failure (the Wi-Fi waking up) must not leave the app disconnected until the
            // next return to it: a few attempts, and a word only when they have all failed.
            while (lConnection == null) {
                val lConnPref = sConnPrefList.used
                if (lConnPref == null) {
                    synchronized(sConnectionLock) {
                        sConnecting = false
                    }
                    showToast(R.string.text_no_remote_computer_selected)
                    return
                }

                var lGaveUp = false
                var lAttempt: CommandConnection? = null
                try {
                    lAttempt = lConnPref.connect()
                } catch (e: IOException) {
                    debug(e)
                }
                synchronized(sCommandReceivers) {
                    synchronized(sConnectionLock) {
                        if (sCommandReceivers.isEmpty()) {
                            // the app left meanwhile: nobody is waiting for this connection
                            sConnecting = false
                            lAttempt?.close()
                            return
                        }
                        if (lAttempt != null) {
                            sConnecting = false
                            sCommandConnection = lAttempt
                            lConnection = lAttempt
                        } else if (--sConnectTriesLeft <= 0) {
                            sConnecting = false
                            lGaveUp = true
                        }
                    }
                }
                if (lGaveUp) {
                    showToast(R.string.text_connection_refused)
                    return
                }
                if (lConnection == null) {
                    try {
                        Thread.sleep(CONNECT_RETRY_MS)
                    } catch (e: InterruptedException) {
                        // noop
                    }
                }
            }

            val lCurrent: CommandConnection = lConnection
            try {
                showToast(R.string.text_connection_established)
                sendCommand(AuthenticationCommand(VERSION, sConnPrefList.used!!.password))

                while (isCurrentConnection(lCurrent)) {
                    // read() blocks until input data is available or end of data is detected.
                    // The established connection is bidirectional, so the server can send commands
                    // to the client even if the client has not previously requested it.
                    val lCommand = lCurrent.read() ?: throw EOFException("The server closed the connection")
                    dispatchReceivedCommand(lCommand)
                }
            } catch (e: IOException) {
                if (isCurrentConnection(lCurrent)) {
                    showToast(R.string.text_connection_closed)
                }
                // else closed on purpose, the app being hidden: nothing to tell
            } finally {
                // a connection closed on purpose may already have a successor: not this one to close
                if (isCurrentConnection(lCurrent)) {
                    sCommandsToSend.clear()
                    closeCommandConnectionAsync()
                }
            }
        }

        private fun isCurrentConnection(connection: CommandConnection): Boolean =
            synchronized(sConnectionLock) { sCommandConnection === connection }

        fun addCommandReceiver(commandReceiver: ICommandReceiver) {
            synchronized(sCommandReceivers) {
                sCommandReceivers.add(commandReceiver)
                synchronized(sConnectionLock) {
                    if (sCommandConnection == null) {
                        sConnectTriesLeft = CONNECT_TRIES
                        if (!sConnecting) {
                            sConnecting = true
                            Thread { connectToServerAndDispatchReceivedCommands() }.start()
                        }
                    }
                }
            }
        }

        fun removeCommandReceiver(commandReceiver: ICommandReceiver) {
            synchronized(sCommandReceivers) {
                sCommandReceivers.remove(commandReceiver)
                if (sCommandReceivers.isEmpty()) {
                    // disconnect from server
                    sCommandsToSend.clear()
                    closeCommandConnectionAsync()
                }
            }
        }

        private fun sendCommand(command: BaseCommand) {
            synchronized(sConnectionLock) {
                try {
                    sCommandConnection?.write(command)
                } catch (e: IOException) {
                    debug(e)
                }
            }
        }

        fun sendCommandAsync(command: BaseCommand) {
            sCommandsToSend.offer(command)
        }

        /** The touchpad's and the mouse buttons' vibration, if the user wants it. */
        fun vibrate() {
            val lMs = DrissSettings.touchpadVibrationMs(sPreferences)
            if (lMs > 0) {
                @Suppress("DEPRECATION")
                sVibrator.vibrate(lMs.toLong())
            }
        }

        /** The keyboard's vibration: the keyboard decides when, how long (the setting given), and whether the user wants it. */
        fun vibrateKey(ms: Int) {
            @Suppress("DEPRECATION")
            sVibrator.vibrate(ms.toLong())
        }

        fun showToast(resId: Int) {
            showToast(sInstance.resources.getString(resId))
        }

        fun showToast(message: String) {
            sToastHandler.post {
                sToast?.cancel()

                val lToast = Toast.makeText(sInstance, message, Toast.LENGTH_SHORT)
                sToast = lToast
                lToast.setMargin(0f, 0f)
                lToast.setGravity(Gravity.CENTER, 0, 0)

                // On some platforms, the toast text is not centered by default. Since Android 11
                // (API 30), customising text toasts is no longer allowed: view is null, and
                // setMargin() and setGravity() are ignored. The system already centres the text,
                // so what follows only concerns earlier versions.
                @Suppress("DEPRECATION")
                val lView = lToast.view
                if (lView != null) {
                    lView.foregroundGravity = Gravity.CENTER
                    if (lView is LinearLayout) {
                        lView.gravity = Gravity.CENTER
                        val lChild = if (lView.isNotEmpty()) lView.getChildAt(0) else null
                        if (lChild is TextView) {
                            lChild.gravity = Gravity.CENTER
                            lChild.foregroundGravity = Gravity.CENTER
                        }
                    }
                }

                lToast.show()
            }
        }

        private fun dispatchReceivedCommand(command: BaseCommand) {
            // App first, so that the screens find the state up to date (server info,
            // character list) when they are told.
            when (command) {
                is AuthenticationCommandResponse -> receiveAuthenticationResponse(command)
                is CharsetCommand -> sServerKeyboard.receive(command)
                is KeyboardStatusCommand ->
                    if (sServerKeyboard.needsCharset(command)) {
                        sendCommandAsync(CharsetRequestCommand())
                    }
            }

            synchronized(sCommandReceivers) {
                for (lReceiver in sCommandReceivers) {
                    lReceiver.receiveCommand(command)
                }
            }
        }

        /**
         * The characters the server can type, or null when unknown (not connected, or a
         * server that does not speak protocol 3): then every key shows normally.
         */
        fun getServerCharset(): Set<Int>? = sServerKeyboard.getCharset()

        /** The key of each character the server can type (evdev), empty when unknown. */
        fun getServerKeys(): Map<Int, Int> = sServerKeyboard.getKeys()

        /** The mode of the PC's input method, CharsetCommand.IME_NONE when it has none. */
        fun getServerImeMode(): Byte = sServerKeyboard.getImeMode()

        private fun receiveAuthenticationResponse(command: AuthenticationCommandResponse) {
            val lServer = command.serverVersion

            sServerKeyboard.reset()
            // its version, for the update notice: also when incompatible, the case it is for
            if (command.status != AuthenticationCommandResponse.STATUS_BAD_PASSWORD) {
                sConnPrefList.used?.let { AppUpdateCheck.recordServer(it.name, lServer) }
            }
            when (command.status) {
                AuthenticationCommandResponse.STATUS_OK -> {
                    sServerInfo = command
                    if (command.protocol >= 3) {
                        sendCommandAsync(CharsetRequestCommand())
                    }
                    showToast(sInstance.getString(R.string.text_connected_server, lServer.toString(),
                        AuthenticationCommandResponse.platformName(command.platform)))
                }
                AuthenticationCommandResponse.STATUS_INCOMPATIBLE ->
                    // Say which side to update: the one whose protocols are all older.
                    showToast(sInstance.getString(
                        if (lServer.protocolMax < VERSION.protocolMin) R.string.text_server_too_old else R.string.text_app_too_old,
                        lServer.toString(), lServer.protocolMin.toString(), lServer.protocolMax.toString(),
                        VERSION.toString(), VERSION.protocolMin.toString(), VERSION.protocolMax.toString()))
                else -> showToast(R.string.text_wrong_password)
            }
        }

        fun debug(e: Exception) {
            if (sPreferences.getBoolean("debug_enabled", false)) {
                Log.d(sInstance.resources.getString(R.string.app_name), null, e)
            }
        }
    }
}
