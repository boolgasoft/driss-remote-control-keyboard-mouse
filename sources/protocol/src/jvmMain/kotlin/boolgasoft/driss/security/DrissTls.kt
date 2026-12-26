package boolgasoft.driss.security

import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * The TLS of DRISS, the same on both sides (server, Android): TLS 1.3 when both have it, else
 * TLS 1.2 (Android 6 to 9) restricted to ECDHE-ECDSA with an AEAD cipher. No certificate
 * authority, no name, no dates: each side knows the other by the fingerprint of its key.
 */
object DrissTls {

    /** In order of preference: TLS 1.3 is chosen whenever both sides speak it. */
    private val PROTOCOLS = arrayOf("TLSv1.3", "TLSv1.2")

    /**
     * TLS 1.3's AEAD suites, then TLS 1.2's: ECDHE (forward secrecy), ECDSA (the keys are EC
     * P-256), AES-GCM or ChaCha20-Poly1305. No CBC, no RSA key exchange.
     */
    private val CIPHER_SUITES = arrayOf(
        "TLS_AES_128_GCM_SHA256",
        "TLS_AES_256_GCM_SHA384",
        "TLS_CHACHA20_POLY1305_SHA256",
        "TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256",
        "TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384",
        "TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256",
    )

    /** The alias of the one key each side presents. */
    internal const val ALIAS = "driss"

    /** A context presenting [keys] and checking the other side with [trust]. */
    @JvmStatic
    fun context(keys: X509ExtendedKeyManager, trust: X509TrustManager): SSLContext =
        SSLContext.getInstance("TLS").apply { init(arrayOf(keys), arrayOf(trust), SecureRandom()) }

    /**
     * Restricts [socket] to DRISS's versions and suites, those this Java (or Android) has: on
     * Android 6 to 9, TLS 1.2 only. Before the handshake.
     */
    @JvmStatic
    fun configure(socket: SSLSocket) {
        val lProtocols = PROTOCOLS.filter { it in socket.supportedProtocols }
        val lSuites = CIPHER_SUITES.filter { it in socket.supportedCipherSuites }
        if (lProtocols.isEmpty() || lSuites.isEmpty()) {
            throw javax.net.ssl.SSLException("No TLS version or cipher suite in common with DRISS")
        }
        socket.enabledProtocols = lProtocols.toTypedArray()
        socket.enabledCipherSuites = lSuites.toTypedArray()
    }

    /** The other side's key, once the handshake is done. */
    @JvmStatic
    fun peerKey(socket: SSLSocket): PublicKey = socket.session.peerCertificates[0].publicKey

    /** "TLSv1.3", "TLSv1.2": the version negotiated. */
    @JvmStatic
    fun version(socket: SSLSocket): String = socket.session.protocol
}

/**
 * A key's fingerprint: SHA-256 of its encoded public key (SubjectPublicKeyInfo), in lowercase
 * hexadecimal. Of the key, not of the certificate: a certificate made again for the same key
 * (Android does it) keeps it.
 */
object Fingerprint {

    @JvmStatic
    fun bytes(key: PublicKey): ByteArray = MessageDigest.getInstance("SHA-256").digest(key.encoded)

    @JvmStatic
    fun of(key: PublicKey): String = hex(bytes(key))

    @JvmStatic
    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    @JvmStatic
    fun parse(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "Odd length: $hex" }
        return ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /** "1a2b 3c4d …": the first 16 hexadecimal digits, by four, for a person to compare. */
    @JvmStatic
    fun short(hex: String): String = hex.take(16).chunked(4).joinToString(" ")
}

/** Presents one key, whatever the other side asks for: DRISS has no authority to match. */
class SingleKeyManager(
    private val key: PrivateKey,
    private val chain: Array<X509Certificate>,
) : X509ExtendedKeyManager() {

    private val mAlgorithm = chain[0].publicKey.algorithm   // "EC"

    private fun aliasFor(keyType: String?): String? = if (keyType == null || keyType == mAlgorithm) DrissTls.ALIAS else null

    // Android names some client key types "EC_EC", "EC_RSA" (the key, then the signer)
    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out java.security.Principal>?, socket: Socket?): String? =
        if (keyType == null || keyType.any { it == mAlgorithm || it.startsWith(mAlgorithm + "_") }) DrissTls.ALIAS else null

    override fun chooseServerAlias(keyType: String?, issuers: Array<out java.security.Principal>?, socket: Socket?): String? =
        aliasFor(keyType)

    override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out java.security.Principal>?, engine: SSLEngine?): String? =
        chooseClientAlias(keyType, issuers, null)

    override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out java.security.Principal>?, engine: SSLEngine?): String? =
        aliasFor(keyType)

    override fun getClientAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String>? =
        aliasFor(keyType)?.let { arrayOf(it) }

    override fun getServerAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String>? =
        aliasFor(keyType)?.let { arrayOf(it) }

    override fun getCertificateChain(alias: String?): Array<X509Certificate>? = if (alias == DrissTls.ALIAS) chain else null

    override fun getPrivateKey(alias: String?): PrivateKey? = if (alias == DrissTls.ALIAS) key else null
}

/**
 * Checks the other side by its key's fingerprint, nothing else. With [expected], only that key
 * passes (a paired peer); without, any key passes (pairing, or the server facing an unknown
 * phone): what to trust is decided after the handshake, by the fingerprint (and, for pairing,
 * by SRP, which binds both fingerprints).
 *
 * The certificate's dates are not checked, on purpose: no authority signs them, and the
 * certificate Android makes for a Keystore key has an end date that would one day lock a paired
 * phone out. The handshake itself proves that the other side holds the private key.
 *
 * An X509TrustManager, not the extended one, which Android 6 does not have (API 24): the app
 * could not connect there. The server wraps it in an extended one (PhoneTrust).
 */
class KeyTrust(private val expected: String?) : X509TrustManager {

    private fun check(chain: Array<out X509Certificate>?) {
        if (chain.isNullOrEmpty()) {
            throw CertificateException("No certificate")
        }
        if (expected != null) {
            val lSeen = Fingerprint.of(chain[0].publicKey)
            if (lSeen != expected) {
                throw UnexpectedKeyException(lSeen)
            }
        }
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
}

/** The other side presented another key than the one kept at pairing. */
class UnexpectedKeyException(val fingerprint: String) : CertificateException("Unexpected key $fingerprint")

/**
 * The computer answered, then hung up during the handshake: a server before 2.4, which takes
 * TLS for a bad command, or the network lost just then.
 */
class HandshakeCutException(cause: IOException) : IOException("Connection cut during the TLS handshake", cause)

/** A TLS connection to a DRISS server, its handshake done. */
class TlsConnection(
    val socket: SSLSocket,
    /** The server's key, as seen in this connection. */
    val serverFingerprint: ByteArray,
    /** This side's key. */
    val clientFingerprint: ByteArray,
) {
    val version: String get() = DrissTls.version(socket)

    companion object {
        /**
         * Connects to [host]:[port] presenting [keys] (the phone's key) and expecting the
         * server's key [serverKey] (null: any, for pairing). An unexpected key fails the
         * handshake with an SSLHandshakeException whose cause chain holds an
         * UnexpectedKeyException; a computer that hangs up, with a [HandshakeCutException].
         */
        @JvmStatic
        fun connect(host: String, port: Int, keys: SingleKeyManager, clientKey: PublicKey, serverKey: String?,
                    timeoutMs: Int = 1000): TlsConnection {
            val lPlain = Socket()
            lPlain.connect(InetSocketAddress(host, port), timeoutMs)
            try {
                val lContext = DrissTls.context(keys, KeyTrust(serverKey))
                val lSocket = lContext.socketFactory.createSocket(lPlain, host, port, true) as SSLSocket
                DrissTls.configure(lSocket)
                lSocket.soTimeout = HANDSHAKE_TIMEOUT_MS
                try {
                    lSocket.startHandshake()
                } catch (e: SocketException) {
                    throw HandshakeCutException(e)
                } catch (e: EOFException) {
                    throw HandshakeCutException(e)
                }
                lSocket.soTimeout = 0
                return TlsConnection(lSocket, Fingerprint.bytes(DrissTls.peerKey(lSocket)), Fingerprint.bytes(clientKey))
            } catch (e: Exception) {
                try { lPlain.close() } catch (ignored: Exception) {}
                throw e
            }
        }

        /** Beyond this, a silent peer is given up. */
        const val HANDSHAKE_TIMEOUT_MS = 10_000
    }
}
