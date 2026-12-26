package boolgasoft.driss.pairing

import boolgasoft.driss.protocol.AuthenticationCommand
import boolgasoft.driss.protocol.AuthenticationCommandResponse
import boolgasoft.driss.protocol.CommandConnection
import boolgasoft.driss.protocol.DataReader
import boolgasoft.driss.protocol.DataWriter
import boolgasoft.driss.protocol.OpenPairingCommand
import boolgasoft.driss.protocol.PairingChallengeCommand
import boolgasoft.driss.protocol.PairingProofCommand
import boolgasoft.driss.protocol.PairingRequestCommand
import boolgasoft.driss.protocol.PairingResultCommand
import boolgasoft.driss.protocol.ProgramVersion
import boolgasoft.driss.protocol.SocketTransport
import boolgasoft.driss.security.DrissTls
import boolgasoft.driss.security.Fingerprint
import boolgasoft.driss.security.KeyTrust
import boolgasoft.driss.security.PairingSrp
import boolgasoft.driss.security.SingleKeyManager
import boolgasoft.driss.security.TlsConnection
import boolgasoft.driss.server.ServerConnection
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.SSLException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A real server on this computer, phones made of JVM keys: what pairing lets through. */
class PairingEndToEndTest {

    /** What the server's screen would show. */
    private class Screen : PairingDisplay {
        @Volatile var code: String? = null
        @Volatile var shown = 0
        @Volatile var closed = false
        override fun showCode(phoneName: String, code: String) { this.code = code; shown++ }
        override fun hideCode() {}
        override fun paired(phoneName: String) {}
        override fun closedAfterFailures() { closed = true }
    }

    /** A phone's key, as the Keystore would make it. */
    private class Phone {
        val keys: SingleKeyManager
        val publicKey: PublicKey

        init {
            val lGenerator = KeyPairGenerator.getInstance("EC")
            lGenerator.initialize(ECGenParameterSpec("secp256r1"))
            val lPair = lGenerator.generateKeyPair()
            val lName = X500Name("CN=phone")
            val lCertificate = JcaX509CertificateConverter().getCertificate(
                JcaX509v3CertificateBuilder(lName, BigInteger.ONE, Date(0), Date(0), lName, lPair.public)
                    .build(JcaContentSignerBuilder("SHA256withECDSA").build(lPair.private)))
            // dates long past, on purpose: nobody checks them
            keys = SingleKeyManager(lPair.private, arrayOf(lCertificate))
            publicKey = lPair.public
        }
    }

    /** A phone connected, through TLS, and authenticated (or not). */
    private class Session(val tls: TlsConnection) {
        val connection = CommandConnection(SocketTransport(tls.socket))
        lateinit var status: AuthenticationCommandResponse

        fun authenticate(): Byte {
            connection.write(AuthenticationCommand(ProgramVersion(2, 4, 7, 7), ""))
            status = connection.read() as AuthenticationCommandResponse
            return status.status
        }

        /** One try with the code shown, as [typed] changes it; the server's answer. */
        fun tryCode(screen: Screen, typed: (String) -> String = { it }): PairingResultCommand {
            connection.write(PairingRequestCommand("Test phone"))
            val lAnswer = connection.read()
            if (lAnswer is PairingResultCommand) {
                return lAnswer
            }
            val lChallenge = lAnswer as PairingChallengeCommand
            val lClient = PairingSrp.Client(typed(screen.code!!),
                PairingSrp.identity(tls.clientFingerprint, tls.serverFingerprint), lChallenge.salt, lChallenge.serverPublic)
            connection.write(PairingProofCommand(lClient.clientPublic, lClient.clientProof))
            val lResult = connection.read() as PairingResultCommand
            if (lResult.status == PairingResultCommand.STATUS_PAIRED) {
                assertTrue(lClient.verifyServer(lResult.serverProof), "the server proves it knew the code")
            }
            return lResult
        }

        fun close() = connection.close()
    }

    private lateinit var mFolder: File
    private lateinit var mScreen: Screen
    private lateinit var mSecurity: ServerSecurity
    private lateinit var mServer: ServerConnection
    private val mServerKey get() = mSecurity.identity.fingerprint

    @BeforeTest
    fun start() {
        mFolder = Files.createTempDirectory("driss-pairing").toFile()
        mScreen = Screen()
        mSecurity = ServerSecurity.open(mFolder, mScreen)
        mServer = ServerConnection(0, mSecurity, AuthenticationCommandResponse.PLATFORM_WINDOWS)
        mServer.startAsync()
    }

    @AfterTest
    fun stop() {
        mServer.close()
        mFolder.deleteRecursively()
    }

    private fun connect(phone: Phone, serverKey: String? = null, port: Int = mServer.localPort): Session =
        Session(TlsConnection.connect("127.0.0.1", port, phone.keys, phone.publicKey, serverKey, 2000))

    /** Pairs [phone] while pairing is open. */
    private fun pair(phone: Phone) {
        val lSession = connect(phone)
        assertEquals(AuthenticationCommandResponse.STATUS_NOT_PAIRED, lSession.authenticate())
        assertEquals(PairingResultCommand.STATUS_PAIRED, lSession.tryCode(mScreen).status)
        lSession.close()
    }

    private fun wrong(code: String): String = code.map { if (it == '9') '0' else it + 1 }.joinToString("")

    @Test
    fun theFirstPhonePairsThenComesBackKnown() {
        val lPhone = Phone()
        pair(lPhone)
        // again, the server's key now expected: known at once
        val lSession = connect(lPhone, mServerKey)
        assertEquals(AuthenticationCommandResponse.STATUS_OK, lSession.authenticate())
        assertTrue(lSession.status.isAuthenticated)
        lSession.close()
    }

    @Test
    fun aPhoneBackEndsTheSessionItLeftBehind() {
        val lPhone = Phone()
        // while pairing is open: it may stay connected
        val lOtherSession = connect(Phone())
        assertEquals(AuthenticationCommandResponse.STATUS_NOT_PAIRED, lOtherSession.authenticate())
        pair(lPhone)
        // never closed by the phone, as when the Wi-Fi is lost
        val lLeft = connect(lPhone, mServerKey)
        assertEquals(AuthenticationCommandResponse.STATUS_OK, lLeft.authenticate())
        val lBack = connect(lPhone, mServerKey)
        assertEquals(AuthenticationCommandResponse.STATUS_OK, lBack.authenticate())
        lLeft.tls.socket.soTimeout = 5_000
        // the end of the connection, not a time-out
        val lEnd = runCatching { lLeft.tls.socket.inputStream.read() }
        assertTrue(lEnd.getOrNull() == -1 || lEnd.exceptionOrNull().let { it != null && it !is java.net.SocketTimeoutException },
            "the session left behind is closed: $lEnd")
        // the new one goes on, another phone's too
        assertEquals(PairingResultCommand.STATUS_PAIRED, lBack.tryCode(mScreen).status)
        lOtherSession.tls.socket.soTimeout = 300
        assertFailsWith<java.net.SocketTimeoutException> { lOtherSession.tls.socket.inputStream.read() }
        lBack.close()
        lLeft.close()
        lOtherSession.close()
    }

    @Test
    fun aWrongCodeLeavesTwoTriesWithTheSameCode() {
        val lSession = connect(Phone())
        lSession.authenticate()
        val lResult = lSession.tryCode(mScreen) { wrong(it) }
        assertEquals(PairingResultCommand.STATUS_WRONG_CODE, lResult.status)
        assertEquals(2, lResult.triesLeft)
        val lShown = mScreen.shown
        assertEquals(PairingResultCommand.STATUS_PAIRED, lSession.tryCode(mScreen).status)
        assertEquals(lShown, mScreen.shown, "the same code, not shown again")
        lSession.close()
    }

    @Test
    fun aKnownPhoneLearnsTheServerKeyAgainWhilePairingIsClosed() {
        // its entry for this computer made anew in the app: no server key kept
        val lPhone = Phone()
        pair(lPhone)
        val lSession = connect(lPhone)
        assertEquals(AuthenticationCommandResponse.STATUS_OK, lSession.authenticate())
        assertEquals(PairingResultCommand.STATUS_PAIRED, lSession.tryCode(mScreen).status)
        lSession.close()
        // and pairing is still closed to strangers
        val lStranger = connect(Phone())
        assertEquals(AuthenticationCommandResponse.STATUS_PAIRING_CLOSED, lStranger.authenticate())
        lStranger.close()
    }

    @Test
    fun anUnknownPhoneIsRefusedOnceAPhoneIsPaired() {
        pair(Phone())
        val lStranger = connect(Phone())
        assertEquals(AuthenticationCommandResponse.STATUS_PAIRING_CLOSED, lStranger.authenticate())
        lStranger.close()
    }

    @Test
    fun aPairedPhoneOpensPairingForAnother() {
        val lFirst = Phone()
        pair(lFirst)
        val lKnown = connect(lFirst, mServerKey)
        lKnown.authenticate()
        lKnown.connection.write(OpenPairingCommand())
        // the next command is read once the first is done: a round of pairing from the second
        val lSecond = Phone()
        var lStatus: Byte = -1
        for (i in 0 until 50) {
            val lTry = connect(lSecond)
            lStatus = lTry.authenticate()
            if (lStatus == AuthenticationCommandResponse.STATUS_NOT_PAIRED) {
                assertEquals(PairingResultCommand.STATUS_PAIRED, lTry.tryCode(mScreen).status)
                lTry.close()
                break
            }
            lTry.close()
            Thread.sleep(20)
        }
        assertEquals(AuthenticationCommandResponse.STATUS_NOT_PAIRED, lStatus)
        lKnown.close()
        // pairing closed again once that phone paired
        val lThird = connect(Phone())
        assertEquals(AuthenticationCommandResponse.STATUS_PAIRING_CLOSED, lThird.authenticate())
        lThird.close()
    }

    @Test
    fun anotherPhoneWaitsWhileOneIsPairing() {
        val lFirst = connect(Phone())
        lFirst.authenticate()
        lFirst.connection.write(PairingRequestCommand("First"))
        lFirst.connection.read() as PairingChallengeCommand
        val lSecond = connect(Phone())
        lSecond.authenticate()
        assertEquals(PairingResultCommand.STATUS_BUSY, lSecond.tryCode(mScreen).status)
        lSecond.close()
        lFirst.close()
    }

    @Test
    fun nineWrongCodesClosePairing() {
        val lSession = connect(Phone())
        lSession.authenticate()
        val lStatuses = mutableListOf<Byte>()
        for (i in 0 until 9) {
            // the code shown may change after three tries: the wrong one follows it
            lStatuses += lSession.tryCode(mScreen) { wrong(it) }.status
        }
        assertEquals(listOf<Byte>(1, 1, 2, 1, 1, 2, 1, 1, 4), lStatuses)
        assertTrue(mScreen.closed)
        lSession.close()
        val lLater = connect(Phone())
        assertEquals(AuthenticationCommandResponse.STATUS_PAIRING_CLOSED, lLater.authenticate())
        lLater.close()
    }

    @Test
    fun aManInTheMiddleFailsEvenWithTheRightCode() {
        // a relay with keys of its own: the phone talks TLS to it, it talks TLS to the server
        val lRelayKeys = Phone()
        val lRelayContext = DrissTls.context(lRelayKeys.keys, KeyTrust(null))
        val lListener = lRelayContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        lListener.needClientAuth = true
        Thread {
            val lFromPhone = lListener.accept() as SSLSocket
            DrissTls.configure(lFromPhone)
            lFromPhone.startHandshake()
            val lToServer = TlsConnection.connect("127.0.0.1", mServer.localPort, lRelayKeys.keys, lRelayKeys.publicKey, null).socket
            relay(lFromPhone, lToServer)
            relay(lToServer, lFromPhone)
        }.start()

        val lPhone = Phone()
        val lSession = connect(lPhone, null, lListener.localPort)
        assertEquals(AuthenticationCommandResponse.STATUS_NOT_PAIRED, lSession.authenticate())
        assertNotEquals(mServerKey, Fingerprint.hex(lSession.tls.serverFingerprint), "the phone sees the relay's key")
        // the code the server shows, typed right: the proof still fails
        assertEquals(PairingResultCommand.STATUS_WRONG_CODE, lSession.tryCode(mScreen).status)
        lSession.close()
        lListener.close()
        assertTrue(mSecurity.phones.isEmpty(), "nothing kept")
    }

    @Test
    fun theServerKeyIsChecked() {
        pair(Phone())
        // a phone that kept another key for this server: refused at the handshake
        assertFailsWith<SSLException> { connect(Phone(), "00".repeat(32)) }
    }

    @Test
    fun anAppFromBeforeTlsIsToldToUpdate() {
        Socket("127.0.0.1", mServer.localPort).use { lSocket ->
            val lWriter = DataWriter()
            AuthenticationCommand(ProgramVersion(2, 3, 6, 6), "azerty").write(lWriter)
            lSocket.getOutputStream().write(lWriter.toByteArray())
            val lInput = lSocket.getInputStream()
            val lReader = DataReader { lInput.read() }
            assertEquals(1, lReader.readByte().toInt(), "AUTHENTICATION_RESPONSE")
            val lAnswer = AuthenticationCommandResponse.parse(lReader)
            assertEquals(AuthenticationCommandResponse.STATUS_INCOMPATIBLE, lAnswer.status)
            assertEquals(0, lAnswer.protocol)
            // then held open, so that the old app shows its message: nothing more comes
            lSocket.soTimeout = 500
            assertFailsWith<java.net.SocketTimeoutException> { lInput.read() }
        }
    }

    @Test
    fun anythingElseIsClosed() {
        Socket("127.0.0.1", mServer.localPort).use { lSocket ->
            lSocket.getOutputStream().write("GET / HTTP/1.0\r\n\r\n".toByteArray())
            assertEquals(-1, lSocket.getInputStream().read())
        }
    }

    @Test
    fun aPhoneNameIsCleaned() {
        assertEquals("Pixel 7", PhoneName.clean("  Pixel\t7\n"))
        assertEquals("<html>x", PhoneName.clean("<html>\u202Ex"))
        assertEquals("?", PhoneName.clean("\u0000\u200B"))
        assertEquals(PhoneName.MAX, PhoneName.clean("a".repeat(100)).length)
    }

    private fun relay(from: Socket, to: Socket) {
        Thread {
            try {
                from.getInputStream().copyTo(to.getOutputStream().let { lOut ->
                    object : java.io.OutputStream() {
                        override fun write(b: Int) { lOut.write(b) }
                        override fun write(b: ByteArray, off: Int, len: Int) { lOut.write(b, off, len); lOut.flush() }
                    }
                })
            } catch (ignored: Exception) {
            } finally {
                try { to.close() } catch (ignored: Exception) {}
            }
        }.start()
    }
}
