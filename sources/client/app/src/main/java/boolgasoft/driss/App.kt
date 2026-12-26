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
import boolgasoft.driss.protocol.OpenPairingCommand
import boolgasoft.driss.protocol.PairingChallengeCommand
import boolgasoft.driss.protocol.PairingProofCommand
import boolgasoft.driss.protocol.PairingRequestCommand
import boolgasoft.driss.protocol.PairingResultCommand
import boolgasoft.driss.protocol.ProgramVersion
import boolgasoft.driss.protocol.SocketTransport
import boolgasoft.driss.pref.ConnectPref
import boolgasoft.driss.security.Fingerprint
import boolgasoft.driss.security.HandshakeCutException
import boolgasoft.driss.security.PairingSrp
import boolgasoft.driss.security.PhoneKey
import boolgasoft.driss.security.TlsConnection
import boolgasoft.driss.security.UnexpectedKeyException
import boolgasoft.driss.ui.settings.DrissSettings
import boolgasoft.driss.update.AppUpdateCheck
import java.io.EOFException
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import javax.net.ssl.SSLException

class App : Application() {

    override fun onCreate() {
        super.onCreate()

        sInstance = this

        // The file android.preference.PreferenceManager used (deprecated): the settings stay.
        sPreferences = getSharedPreferences(packageName + "_preferences", Context.MODE_PRIVATE)
        DrissSettings.applyDefaults(sPreferences, this)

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

        /** The TLS connection under sCommandConnection: the keys it saw, its version. */
        @Volatile
        private var sTls: TlsConnection? = null

        /** The entry of the computer of the current connection. */
        @Volatile
        private var sConnectedPref: ConnectPref? = null

        /** Pairing: the server's first answer, kept until paired; then its challenge and the try. */
        @Volatile
        private var sPairingAuth: AuthenticationCommandResponse? = null
        @Volatile
        private var sPairingChallenge: PairingChallengeCommand? = null
        @Volatile
        private var sPairingTry: PairingSrp.Client? = null

        /** What to say when the next code is asked (a wrong code...). */
        @Volatile
        private var sPairingNote: String? = null

        /** The screen in front, for what the connection asks of it. */
        @Volatile
        private var sEvents: ConnectionEvents? = null

        /** A thread is trying to connect. */
        private var sConnecting = false

        /** Attempts left to connect, back to CONNECT_TRIES at each return. */
        private var sConnectTriesLeft = 0

        private val sCommandReceivers = HashSet<ICommandReceiver>()

        private val sToastHandler = Handler(Looper.getMainLooper())
        private var sToast: Toast? = null

        private val sCommandsToSend = LinkedBlockingQueue<BaseCommand>()

        fun getPreferences(): SharedPreferences = sPreferences

        fun getContext(): Context = sInstance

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
            sTls = null
            sPairingAuth = null
            sPairingChallenge = null
            sPairingTry = null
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
            // the last attempt: the computer answered, then hung up
            var lCut = false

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
                var lTls: TlsConnection? = null
                try {
                    lTls = lConnPref.connect(PhoneKey.load())
                    lAttempt = CommandConnection(SocketTransport(lTls.socket))
                } catch (e: SSLException) {
                    // the computer answered, TLS failed: trying again will not help
                    debug(e)
                    synchronized(sConnectionLock) {
                        sConnecting = false
                    }
                    tlsFailed(lConnPref, e)
                    return
                } catch (e: IOException) {
                    lCut = e is HandshakeCutException
                    debug(e)
                } catch (e: java.security.GeneralSecurityException) {
                    // the phone's key (Keystore)
                    debug(e)
                    synchronized(sConnectionLock) {
                        sConnecting = false
                    }
                    showToast(sInstance.getString(R.string.text_phone_key_failed, e.toString()))
                    return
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
                            sTls = lTls
                            sConnectedPref = lConnPref
                            lConnection = lAttempt
                        } else if (--sConnectTriesLeft <= 0) {
                            sConnecting = false
                            lGaveUp = true
                        }
                    }
                }
                if (lGaveUp && lCut) {
                    // each time or so: most likely a server from before the encryption
                    showToast(R.string.text_server_tls_failed)
                    return
                }
                if (lGaveUp) {
                    // nothing answered: the computer off, the server stopped, the wrong address
                    showToast(sInstance.getString(R.string.text_server_unreachable, lConnPref.name,
                        lConnPref.address()))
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
                // the password field of the frozen format: empty, the key says who the phone is
                sendCommand(AuthenticationCommand(VERSION, ""))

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
                    sToastHandler.post { sEvents?.connectionLost() }
                }
            }
        }

        private fun isCurrentConnection(connection: CommandConnection): Boolean =
            synchronized(sConnectionLock) { sCommandConnection === connection }

        /** Connects again, if the screen is shown and nothing connects already. */
        fun connectAgain() {
            synchronized(sCommandReceivers) {
                synchronized(sConnectionLock) {
                    if (sCommandReceivers.isNotEmpty() && (sCommandConnection == null) && !sConnecting) {
                        sConnectTriesLeft = CONNECT_TRIES
                        sConnecting = true
                        Thread { connectToServerAndDispatchReceivedCommands() }.start()
                    }
                }
            }
        }

        /** The TLS handshake failed: a changed key, or a computer that does not speak TLS. */
        private fun tlsFailed(entry: ConnectPref, e: SSLException) {
            var lCause: Throwable? = e
            while ((lCause != null) && (lCause !is UnexpectedKeyException)) {
                lCause = lCause.cause
            }
            if (lCause != null) {
                val lEvents = sEvents
                if (lEvents != null) {
                    sToastHandler.post { lEvents.serverKeyChanged(entry) }
                } else {
                    showToast(R.string.text_server_key_changed_title)
                }
            } else {
                showToast(R.string.text_server_tls_failed)
            }
        }

        /** The screen in front, or null when it goes. */
        fun setConnectionEvents(events: ConnectionEvents?) {
            sEvents = events
        }

        /** Forgets the key kept for [entry]: the next connection pairs it again. */
        fun forgetServerKey(entry: ConnectPref) {
            entry.serverKey = null
            sConnPrefList.save()
            connectAgain()
        }

        /** A paired phone opens pairing on the computer, for another phone. */
        fun openPairingForAnotherPhone() {
            if (sServerInfo == null) {
                showToast(R.string.text_add_phone_not_connected)
            } else {
                sendCommandAsync(OpenPairingCommand())
                showToast(R.string.text_add_phone_done)
            }
        }

        /** The code typed: the proof is computed (a moment on an old phone), then sent. */
        fun submitPairingCode(code: String) {
            val lTls = sTls
            val lChallenge = sPairingChallenge ?: return
            if (lTls == null) {
                return
            }
            Thread {
                try {
                    val lTry = PairingSrp.Client(code, PairingSrp.identity(lTls.clientFingerprint, lTls.serverFingerprint),
                        lChallenge.salt, lChallenge.serverPublic)
                    sPairingTry = lTry
                    sendCommandAsync(PairingProofCommand(lTry.clientPublic, lTry.clientProof))
                } catch (e: Exception) {
                    debug(e)
                    showToast(R.string.text_connection_closed)
                    closeCommandConnectionAsync()
                }
            }.start()
        }

        /** The code is not typed: the connection ends. */
        fun cancelPairing() {
            closeCommandConnectionAsync()
        }

        /** Asks the computer for a code (shown on its screen), with the phone's name. */
        private fun requestPairingCode() {
            sendCommandAsync(PairingRequestCommand(deviceName()))
        }

        /** The name the computer shows: the one given to the phone, else its model. */
        private fun deviceName(): String {
            // Settings.Global.DEVICE_NAME, Android 7.1 and later
            val lName = android.provider.Settings.Global.getString(sInstance.contentResolver, "device_name")
            return lName?.takeIf { it.isNotBlank() } ?: Build.MODEL
        }

        /** "TLSv1.3" as people write it: "TLS 1.3". */
        private fun tlsName(version: String?): String = version?.replace("TLSv", "TLS ") ?: "TLS"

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

                // the longest Android allows for a message of several lines: time to read it
                val lLong = message.contains('\n') || message.length > 40
                val lToast = Toast.makeText(sInstance, message, if (lLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT)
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
                is PairingChallengeCommand -> receivePairingChallenge(command)
                is PairingResultCommand -> receivePairingResult(command)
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
            val lEntry = sConnectedPref

            sServerKeyboard.reset()
            // its version, for the update notice: also when incompatible, the case it is for
            lEntry?.let { AppUpdateCheck.recordServer(it.name, lServer) }
            when (command.status) {
                // known, but this entry was not paired (made anew): the computer's key is
                // learnt with a code, never taken on trust
                AuthenticationCommandResponse.STATUS_OK ->
                    if (lEntry?.serverKey == null) startPairing(command) else connected(command, false)
                AuthenticationCommandResponse.STATUS_NOT_PAIRED -> startPairing(command)
                AuthenticationCommandResponse.STATUS_PAIRING_CLOSED -> {
                    showToast(R.string.text_pairing_closed)
                    closeCommandConnectionAsync()
                }
                AuthenticationCommandResponse.STATUS_INCOMPATIBLE -> {
                    // Say which side to update: the one whose protocols are all older.
                    showToast(sInstance.getString(
                        if (lServer.protocolMax < VERSION.protocolMin) R.string.text_server_too_old else R.string.text_app_too_old,
                        lServer.toString(), lServer.protocolMin.toString(), lServer.protocolMax.toString(),
                        VERSION.toString(), VERSION.protocolMin.toString(), VERSION.protocolMax.toString()))
                    // closed here: the server hanging up would say "connection closed" over it
                    closeCommandConnectionAsync()
                }
                else -> {
                    showToast(R.string.text_connection_refused)
                    closeCommandConnectionAsync()
                }
            }
        }

        /** Known and paired: the phone drives the computer. */
        private fun connected(command: AuthenticationCommandResponse, paired: Boolean) {
            val lEntry = sConnectedPref
            val lVersion = sTls?.version
            sServerInfo = command
            if ((lEntry != null) && (lVersion != null) && (lEntry.tlsVersion != lVersion)) {
                lEntry.tlsVersion = lVersion
                sConnPrefList.save()
            }
            if (command.protocol >= 3) {
                sendCommandAsync(CharsetRequestCommand())
            }
            // the entry's name too: with several computers, which one answered
            showToast(sInstance.getString(if (paired) R.string.text_paired_server else R.string.text_connected_server,
                lEntry?.name ?: "", command.serverVersion.toString(),
                AuthenticationCommandResponse.platformName(command.platform), tlsName(lVersion)))
        }

        private fun startPairing(command: AuthenticationCommandResponse) {
            sPairingAuth = command
            sPairingNote = null
            requestPairingCode()
        }

        private fun receivePairingChallenge(command: PairingChallengeCommand) {
            sPairingChallenge = command
            val lEvents = sEvents
            val lName = sConnectedPref?.name ?: ""
            val lNote = sPairingNote
            if (lEvents == null) {
                closeCommandConnectionAsync()
            } else {
                sToastHandler.post { lEvents.askPairingCode(lName, lNote) }
            }
        }

        private fun receivePairingResult(command: PairingResultCommand) {
            when (command.status) {
                PairingResultCommand.STATUS_PAIRED -> {
                    val lTry = sPairingTry
                    val lTls = sTls
                    val lEntry = sConnectedPref
                    val lAuth = sPairingAuth
                    // the computer proves it knew the code too: only then is its key kept
                    if ((lTry != null) && (lTls != null) && (lEntry != null) && (lAuth != null)
                        && lTry.verifyServer(command.serverProof)) {
                        lEntry.serverKey = Fingerprint.hex(lTls.serverFingerprint)
                        sConnPrefList.save()
                        sPairingAuth = null
                        sPairingChallenge = null
                        sPairingTry = null
                        connected(lAuth, true)
                    } else {
                        showToast(R.string.text_pairing_proof_failed)
                        closeCommandConnectionAsync()
                    }
                }
                PairingResultCommand.STATUS_WRONG_CODE -> {
                    sPairingNote = sInstance.getString(R.string.text_pairing_wrong_code, command.triesLeft)
                    requestPairingCode()
                }
                PairingResultCommand.STATUS_CODE_EXHAUSTED, PairingResultCommand.STATUS_CODE_EXPIRED -> {
                    sPairingNote = sInstance.getString(R.string.text_pairing_new_code)
                    requestPairingCode()
                }
                PairingResultCommand.STATUS_BUSY -> {
                    showToast(R.string.text_pairing_busy)
                    closeCommandConnectionAsync()
                }
                else -> {
                    showToast(R.string.text_pairing_closed)
                    closeCommandConnectionAsync()
                }
            }
        }

        fun debug(e: Exception) {
            if (sPreferences.getBoolean("debug_enabled", false)) {
                Log.d(sInstance.resources.getString(R.string.app_name), null, e)
            }
        }
    }
}
