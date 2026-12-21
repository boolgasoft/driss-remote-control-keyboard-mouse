package boolgasoft.driss.security

import org.bouncycastle.crypto.CryptoException
import org.bouncycastle.crypto.agreement.srp.SRP6Client
import org.bouncycastle.crypto.agreement.srp.SRP6Server
import org.bouncycastle.crypto.agreement.srp.SRP6StandardGroups
import org.bouncycastle.crypto.agreement.srp.SRP6VerifierGenerator
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.util.BigIntegers
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The pairing code, proven by SRP-6a (Bouncy Castle, RFC 5054 2048-bit group, SHA-256): each try
 * goes through the server, a man in the middle cannot try the million codes offline.
 *
 * Bound to the TLS session: the SRP identity is made of the two keys' fingerprints as each side
 * saw them. A man in the middle with keys of his own gives each side another identity, and the
 * proofs fail even with the right code.
 */
object PairingSrp {

    private val GROUP = SRP6StandardGroups.rfc5054_2048

    /** Each challenge has a salt of its own. */
    private const val SALT_SIZE = 16

    /** The SRP identity: what both sides must have seen of the two keys. */
    @JvmStatic
    fun identity(phoneFingerprint: ByteArray, serverFingerprint: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").run {
            update("DRISS pairing 1".toByteArray(Charsets.US_ASCII))
            update(phoneFingerprint)
            update(serverFingerprint)
            digest()
        }

    private fun bytes(value: BigInteger): ByteArray = BigIntegers.asUnsignedByteArray(value)

    private fun number(bytes: ByteArray): BigInteger = BigInteger(1, bytes)

    /** The server's side of one try: made from the code it shows. */
    class Server(code: String, identity: ByteArray, random: SecureRandom = SecureRandom()) {
        val salt: ByteArray = ByteArray(SALT_SIZE).also { random.nextBytes(it) }
        private val mSrp = SRP6Server()
        /** B, sent to the phone with the salt. */
        val serverPublic: ByteArray

        init {
            val lGenerator = SRP6VerifierGenerator()
            lGenerator.init(GROUP, SHA256Digest())
            val lVerifier = lGenerator.generateVerifier(salt, identity, code.toByteArray(Charsets.UTF_8))
            mSrp.init(GROUP, lVerifier, SHA256Digest(), random)
            serverPublic = bytes(mSrp.generateServerCredentials())
        }

        /** The server's proof M2 when the phone's proof is right, null otherwise (wrong code). */
        fun verify(clientPublic: ByteArray, clientProof: ByteArray): ByteArray? = try {
            mSrp.calculateSecret(number(clientPublic))
            if (mSrp.verifyClientEvidenceMessage(number(clientProof))) bytes(mSrp.calculateServerEvidenceMessage()) else null
        } catch (e: CryptoException) {
            null    // A invalid (0 modulo N): a failed try, like a wrong code
        }
    }

    /** The phone's side of one try: made from the code typed and the server's challenge. */
    class Client(code: String, identity: ByteArray, salt: ByteArray, serverPublic: ByteArray,
                 random: SecureRandom = SecureRandom()) {
        private val mSrp = SRP6Client()
        /** A, sent with the proof. */
        val clientPublic: ByteArray
        /** M1. */
        val clientProof: ByteArray

        init {
            mSrp.init(GROUP, SHA256Digest(), random)
            clientPublic = bytes(mSrp.generateClientCredentials(salt, identity, code.toByteArray(Charsets.UTF_8)))
            // throws CryptoException when B is invalid (0 modulo N): no server would send it
            mSrp.calculateSecret(number(serverPublic))
            clientProof = bytes(mSrp.calculateClientEvidenceMessage())
        }

        /** True when the server's proof shows it knew the code too: only then keep its key. */
        fun verifyServer(serverProof: ByteArray): Boolean = try {
            serverProof.isNotEmpty() && mSrp.verifyServerEvidenceMessage(number(serverProof))
        } catch (e: CryptoException) {
            false
        }
    }
}
