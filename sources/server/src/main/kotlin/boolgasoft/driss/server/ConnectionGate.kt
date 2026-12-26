package boolgasoft.driss.server

import boolgasoft.driss.App
import boolgasoft.driss.pairing.ServerSecurity
import boolgasoft.driss.protocol.AuthenticationCommand
import boolgasoft.driss.protocol.AuthenticationCommandResponse
import boolgasoft.driss.protocol.CommandConnection
import boolgasoft.driss.protocol.DataReader
import boolgasoft.driss.protocol.DataWriter
import boolgasoft.driss.protocol.SocketTransport
import boolgasoft.driss.security.DrissTls
import boolgasoft.driss.security.Fingerprint
import boolgasoft.driss.security.TlsConnection
import java.io.ByteArrayInputStream
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.ssl.SSLSocket

/**
 * What comes in on the port, sorted by its first byte (one port, nothing to change in the
 * firewall):
 * - 0x16, a TLS ClientHello: the app of protocol 7 and later; TLS, the phone's key required;
 * - 0x00, the frozen AuthenticationCommand in clear text: an app from before TLS. It is told,
 *   in clear text and in the frozen format, that the protocols do not match: its password is
 *   read with the command but never checked, nothing else is accepted. The old app says so and
 *   offers its update; the connection is held until it leaves (see answerOldApp);
 * - anything else, or nothing within a few seconds: closed.
 */
class ConnectionGate(private val security: ServerSecurity, private val platform: Byte) {

    /** A phone through TLS: its connection, and its key as the handshake proved it. */
    class Admitted(val connection: CommandConnection, val phoneFingerprint: String, val tlsVersion: String)

    private val mContext by lazy { security.identity.serverContext() }

    /** Null when the connection was answered and closed here (old app, unknown bytes, silence). */
    fun admit(socket: Socket): Admitted? {
        val lAddress = socket.inetAddress.hostAddress
        try {
            // a phone gone without closing, and never back: the system finds out in the end (its
            // own delay, two hours by default), and the session ends
            socket.keepAlive = true
            socket.soTimeout = FIRST_BYTE_MS
            val lInput = socket.getInputStream()
            when (val lFirst = lInput.read()) {
                TLS_HANDSHAKE -> {
                    val lSocket = mContext.socketFactory.createSocket(socket, ByteArrayInputStream(byteArrayOf(lFirst.toByte())),
                        true) as SSLSocket
                    lSocket.useClientMode = false
                    DrissTls.configure(lSocket)
                    lSocket.needClientAuth = true
                    lSocket.soTimeout = TlsConnection.HANDSHAKE_TIMEOUT_MS
                    lSocket.startHandshake()
                    lSocket.soTimeout = 0
                    val lPhone = Fingerprint.of(DrissTls.peerKey(lSocket))
                    println("client $lAddress: ${DrissTls.version(lSocket)}, key " + Fingerprint.short(lPhone))
                    return Admitted(CommandConnection(SocketTransport(lSocket)), lPhone, DrissTls.version(lSocket))
                }
                CLEAR_AUTHENTICATION -> {
                    answerOldApp(socket, lAddress)
                }
                -1 -> {
                    close(socket)
                }
                else -> {
                    println("client $lAddress: neither TLS nor DRISS (first byte $lFirst), closed")
                    close(socket)
                }
            }
        } catch (e: SocketTimeoutException) {
            println("client $lAddress: silent, closed")
            close(socket)
        } catch (e: Exception) {
            println("client $lAddress: refused, $e")
            close(socket)
        }
        return null
    }

    /** An app from before TLS: "update", in its own format, then the end. */
    private fun answerOldApp(socket: Socket, address: String) {
        val lInput = socket.getInputStream()
        // the rest of the command read, so that closing does not reset the connection before
        // the answer arrives (unread bytes make TCP send a reset)
        val lCommand = AuthenticationCommand.parse(DataReader { lInput.read() })
        println("client ${lCommand.clientVersion} from $address: clear text, from before TLS, told to update")
        val lWriter = DataWriter()
        AuthenticationCommandResponse(AuthenticationCommandResponse.STATUS_INCOMPATIBLE, App.VERSION, 0, platform)
            .write(lWriter)
        socket.getOutputStream().write(lWriter.toByteArray())
        socket.getOutputStream().flush()
        // kept open: the app before TLS shows "connection closed" as soon as the server hangs up,
        // and that message replaced its "update the app" at once. It goes when the app leaves;
        // whatever it sends meanwhile (the touchpad) is read and ignored
        val lEnd = System.currentTimeMillis() + OLD_APP_HOLD_MS
        try {
            socket.soTimeout = 1_000
            while (System.currentTimeMillis() < lEnd) {
                try {
                    if (lInput.read() < 0) {
                        break
                    }
                } catch (e: SocketTimeoutException) {
                    // nothing sent: still waiting
                }
            }
        } catch (ignored: Exception) {
        }
        close(socket)
    }

    private fun close(socket: Socket) {
        try {
            socket.close()
        } catch (ignored: Exception) {
        }
    }

    companion object {
        /** A TLS record of type handshake: the ClientHello. */
        private const val TLS_HANDSHAKE = 0x16
        /** The frozen AuthenticationCommand's type. */
        private const val CLEAR_AUTHENTICATION = 0x00
        /** The time a connection has to say what it is. */
        private const val FIRST_BYTE_MS = 5_000
        /** How long an app from before TLS is kept, reading its message, before the end. */
        private const val OLD_APP_HOLD_MS = 60_000L
    }
}
