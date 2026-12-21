package boolgasoft.driss.pairing

import boolgasoft.driss.security.DrissTls
import boolgasoft.driss.security.Fingerprint
import boolgasoft.driss.security.KeyTrust
import boolgasoft.driss.security.SingleKeyManager
import boolgasoft.driss.tools.Environnment
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.SSLContext

/**
 * The computer's key: one for the machine, not for each account (the phone is the machine's
 * keyboard; two accounts must not show the phone two keys). Made at the first start, kept in
 * [folder] as a PKCS12 keystore. Its fingerprint is what a paired phone checks.
 *
 * The keystore's password protects nothing: what protects the key is the folder's permissions.
 */
class MachineIdentity private constructor(
    /** Where the key and the list of phones are. */
    val folder: File,
    private val mKey: PrivateKey,
    private val mCertificate: X509Certificate,
) {
    /** The key's fingerprint, in hexadecimal. */
    val fingerprint: String = Fingerprint.of(mCertificate.publicKey)

    val fingerprintBytes: ByteArray = Fingerprint.bytes(mCertificate.publicKey)

    /** What the server presents. */
    val keyManager: SingleKeyManager get() = SingleKeyManager(mKey, arrayOf(mCertificate))

    /** The server's TLS: this key, and any phone's key accepted at the handshake (checked after). */
    fun serverContext(): SSLContext = DrissTls.context(keyManager, KeyTrust(null))

    /** The server's own key, for the self test (a client on this computer). */
    val publicKey get() = mCertificate.publicKey

    companion object {
        private const val FILE = "server-key.p12"
        private val PASSWORD = "driss".toCharArray()

        /**
         * The folder of the machine's key and of its phones: made by the installer where there is
         * one, by the server otherwise.
         * - Windows: %ProgramData%\DRISS (the server makes it if missing; the installer opens it to
         *   every local account);
         * - Linux: /var/lib/driss/pairing, made by the installer; without it (zip, sources),
         *   ~/.local/share/driss;
         * - macOS: no installer with administrator rights: the account's own folder.
         */
        @JvmStatic
        fun defaultFolder(): File {
            val lHome = System.getProperty("user.home")
            return when (Environnment.getOsFamily()) {
                Environnment.OsFamily.WINDOWS ->
                    File(System.getenv("ProgramData") ?: "C:\\ProgramData", "DRISS")
                Environnment.OsFamily.LINUX -> File("/var/lib/driss/pairing").takeIf { it.isDirectory }
                    ?: File(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotEmpty() } ?: "$lHome/.local/share", "driss")
                Environnment.OsFamily.MACINTOSH -> File(lHome, "Library/Application Support/DRISS")
                else -> File(lHome, ".driss")
            }
        }

        /** The key kept in [folder], made there the first time. */
        @JvmStatic
        fun load(folder: File): MachineIdentity {
            val lFile = File(folder, FILE)
            if (!lFile.isFile) {
                create(folder, lFile)
            }
            val lStore = KeyStore.getInstance("PKCS12")
            lFile.inputStream().use { lStore.load(it, PASSWORD) }
            val lKey = lStore.getKey(ALIAS, PASSWORD) as PrivateKey
            val lCertificate = lStore.getCertificate(ALIAS) as X509Certificate
            return MachineIdentity(folder, lKey, lCertificate)
        }

        /** As DrissTls presents it: the alias does not matter outside this file. */
        private const val ALIAS = "driss"

        /** An EC P-256 key and its self-signed certificate (no name, no meaningful dates). */
        private fun create(folder: File, file: File) {
            if (!folder.isDirectory && !folder.mkdirs()) {
                throw java.io.IOException("Cannot make $folder")
            }
            val lGenerator = KeyPairGenerator.getInstance("EC")
            lGenerator.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
            val lPair = lGenerator.generateKeyPair()
            val lName = X500Name("CN=DRISS")
            val lNow = System.currentTimeMillis()
            // the dates are ignored by both sides (KeyTrust): wide, for tools that read them
            val lHolder = JcaX509v3CertificateBuilder(lName, BigInteger(64, SecureRandom()),
                Date(lNow - 86_400_000L), Date(lNow + 100L * 365 * 86_400_000L), lName, lPair.public)
                .build(JcaContentSignerBuilder("SHA256withECDSA").build(lPair.private))
            val lCertificate = JcaX509CertificateConverter().getCertificate(lHolder)
            val lStore = KeyStore.getInstance("PKCS12")
            lStore.load(null, null)
            lStore.setKeyEntry(ALIAS, lPair.private, PASSWORD, arrayOf(lCertificate))
            // written aside, then moved: a server stopped halfway leaves no broken key
            val lTemp = File(folder, "$FILE.tmp")
            lTemp.outputStream().use { lStore.store(it, PASSWORD) }
            Files.move(lTemp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
            println("pairing: machine key made in $file, " + Fingerprint.short(Fingerprint.of(lPair.public)))
        }
    }
}
