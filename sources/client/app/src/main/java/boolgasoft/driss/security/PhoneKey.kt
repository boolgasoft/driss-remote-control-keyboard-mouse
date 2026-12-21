package boolgasoft.driss.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PublicKey
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import javax.security.auth.x500.X500Principal

/**
 * The phone's key: one for every computer, made at the first connection in Android's Keystore,
 * which never lets it out (not even in a backup). A computer knows the phone by its fingerprint.
 * The Keystore makes its certificate itself: its dates mean nothing to DRISS.
 */
object PhoneKey {

    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "driss_phone"

    /** The key, ready for TLS. */
    class Loaded(val keys: SingleKeyManager, val publicKey: PublicKey) {
        val fingerprint: String get() = Fingerprint.of(publicKey)
    }

    /** The phone's key, made the first time. Not on the UI thread: making it takes a moment. */
    @Synchronized
    @JvmStatic
    fun load(): Loaded {
        val lStore = KeyStore.getInstance(STORE).apply { load(null) }
        if (!lStore.containsAlias(ALIAS)) {
            create()
        }
        val lEntry = lStore.getEntry(ALIAS, null) as KeyStore.PrivateKeyEntry
        val lChain = lEntry.certificateChain.map { it as X509Certificate }.toTypedArray()
        return Loaded(SingleKeyManager(lEntry.privateKey, lChain), lChain[0].publicKey)
    }

    private fun create() {
        val lGenerator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE)
        lGenerator.initialize(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            // TLS 1.2 on older Android signs an already computed hash: NONE as well as SHA-2
            .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384,
                KeyProperties.DIGEST_SHA512)
            .setCertificateSubject(X500Principal("CN=DRISS phone"))
            .build())
        lGenerator.generateKeyPair()
    }
}
