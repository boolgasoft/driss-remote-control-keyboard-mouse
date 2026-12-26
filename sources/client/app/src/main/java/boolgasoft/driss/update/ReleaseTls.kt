package boolgasoft.driss.update

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import boolgasoft.driss.App
import boolgasoft.driss.R
import java.net.HttpURLConnection
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * GitHub serves the files of a release under a Let's Encrypt certificate, whose root (ISRG Root
 * X1) Android only knows since 7.1.1: before, the app saw an update and could not download it.
 * On those versions, Mozilla's list of authorities (res/raw/cacert.pem, Gradle's
 * updateCaCertificates) is accepted besides Android's own, for the release's files only: all of
 * them, so that an old tablet still updates the day GitHub changes authority.
 * In code: Android 6 has no network security configuration. The host name is still checked, by
 * HttpsURLConnection; and Android checks the APK's signature, wherever it comes from.
 */
object ReleaseTls {

    /** A certificate of the list, without the comments around it. */
    private val CERTIFICATE = Regex("-----BEGIN CERTIFICATE-----[^-]+-----END CERTIFICATE-----")

    @Volatile
    private var mFactory: SSLSocketFactory? = null

    /** Before [connection] connects; its redirections keep it. Nothing to do on newer Androids. */
    fun prepare(context: Context, connection: HttpURLConnection) {
        // 7.1 and 7.1.1 share their API number
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.N_MR1 && connection is HttpsURLConnection) {
            connection.sslSocketFactory = mFactory ?: factory(context).also { mFactory = it }
        }
    }

    private fun factory(context: Context): SSLSocketFactory {
        val lStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
        val lParser = CertificateFactory.getInstance("X.509")
        val lList = context.resources.openRawResource(R.raw.cacert).use { it.readBytes() }.decodeToString()
        // one by one: an old Android may not read them all, the others still serve
        for ((lIndex, lMatch) in CERTIFICATE.findAll(lList).withIndex()) {
            try {
                lStore.setCertificateEntry("ca$lIndex", lParser.generateCertificate(lMatch.value.byteInputStream()))
            } catch (e: GeneralSecurityException) {
                App.debug(e)
            }
        }
        val lTrust = EitherTrust(trustManager(null), trustManager(lStore))
        return SSLContext.getInstance("TLS").apply { init(null, arrayOf(lTrust), null) }.socketFactory
    }

    /** Trusts the roots of [store], Android's own when null. */
    private fun trustManager(store: KeyStore?): X509TrustManager =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()

    /** Android's answer, then [extra]'s when it refuses. Both check the whole chain. */
    @SuppressLint("CustomX509TrustManager")   // accepts nothing on its own
    private class EitherTrust(private val system: X509TrustManager, private val extra: X509TrustManager) : X509TrustManager {

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            try {
                system.checkServerTrusted(chain, authType)
            } catch (e: CertificateException) {
                extra.checkServerTrusted(chain, authType)
            }
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            system.checkClientTrusted(chain, authType)

        override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers + extra.acceptedIssuers
    }
}
