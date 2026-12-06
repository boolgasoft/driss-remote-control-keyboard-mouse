package boolgasoft.driss.update

import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * The signature of a server package (the Windows installer, later the macOS and Linux
 * archives): Ed25519, by our own key, kept by the person who publishes; its public half is
 * below. The CI holds no secret: the packages are signed by hand, before they go to a Release
 * (Gradle task signServerPackages, which writes the same format).
 *
 * `<file>.sig` holds the signature in Base64, on one line. What is signed is the file's name,
 * a line feed, then the file's bytes: the name carries the version, so an older package
 * cannot pass for a newer one by changing its name.
 */
object PackageSignature {

    /** The public key, X.509 SubjectPublicKeyInfo in Base64 (keystore driss-update.p12). */
    private const val PUBLIC_KEY = "MCowBQYDK2VwAyEAfi0AOKOBY2D3FwsH+ngA1U266rG7IazfvE7LSlL15zE="

    /** True when [signature] (the text of the .sig file) signs [name] and [content]. */
    fun verify(name: String, content: ByteArray, signature: String): Boolean {
        return try {
            val lKey = KeyFactory.getInstance("Ed25519")
                .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY)))
            val lVerifier = Signature.getInstance("Ed25519")
            lVerifier.initVerify(lKey)
            lVerifier.update((name + "\n").toByteArray(Charsets.UTF_8))
            lVerifier.update(content)
            lVerifier.verify(Base64.getDecoder().decode(signature.trim()))
        } catch (e: Exception) {
            // a .sig that is not Base64, or of the wrong length: not signed by us
            System.err.println("signature not checked: $e")
            false
        }
    }
}
