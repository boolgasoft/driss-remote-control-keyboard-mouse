package boolgasoft.driss.pairing

import boolgasoft.driss.security.KeyTrust
import java.net.Socket
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedTrustManager

/**
 * The server facing a phone: any key passes the handshake ([KeyTrust]), what to trust is decided
 * after it. The extended trust manager, on purpose: given a plain one, Java adds its own checks
 * on the certificate (algorithms), made by the phone's Keystore, which means nothing to DRISS.
 */
object PhoneTrust : X509ExtendedTrustManager() {

    private val mTrust = KeyTrust(null)

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = mTrust.checkClientTrusted(chain, authType)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = mTrust.checkServerTrusted(chain, authType)
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = mTrust.checkClientTrusted(chain, authType)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = mTrust.checkServerTrusted(chain, authType)
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = mTrust.checkClientTrusted(chain, authType)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = mTrust.checkServerTrusted(chain, authType)
    override fun getAcceptedIssuers(): Array<X509Certificate> = mTrust.acceptedIssuers
}
