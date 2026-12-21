package boolgasoft.driss.security

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PairingSrpTest {

    private val mPhone = ByteArray(32) { 1 }
    private val mServer = ByteArray(32) { 2 }

    private fun attempt(serverCode: String, clientCode: String,
                        serverIdentity: ByteArray, clientIdentity: ByteArray): Pair<PairingSrp.Client, ByteArray?> {
        val lServer = PairingSrp.Server(serverCode, serverIdentity)
        val lClient = PairingSrp.Client(clientCode, clientIdentity, lServer.salt, lServer.serverPublic)
        return lClient to lServer.verify(lClient.clientPublic, lClient.clientProof)
    }

    @Test
    fun rightCodeProvesBothSides() {
        val lIdentity = PairingSrp.identity(mPhone, mServer)
        val (lClient, lProof) = attempt("123456", "123456", lIdentity, lIdentity)
        assertNotNull(lProof)
        assertTrue(lClient.verifyServer(lProof))
    }

    @Test
    fun wrongCodeFails() {
        val lIdentity = PairingSrp.identity(mPhone, mServer)
        assertNull(attempt("123456", "123457", lIdentity, lIdentity).second)
    }

    @Test
    fun otherKeysFailEvenWithTheRightCode() {
        // a man in the middle: each side saw another pair of keys
        val lServerSaw = PairingSrp.identity(ByteArray(32) { 9 }, mServer)
        val lPhoneSaw = PairingSrp.identity(mPhone, ByteArray(32) { 8 })
        assertNull(attempt("123456", "123456", lServerSaw, lPhoneSaw).second)
    }

    @Test
    fun aForgedServerProofIsRefused() {
        val lIdentity = PairingSrp.identity(mPhone, mServer)
        val (lClient, _) = attempt("123456", "123456", lIdentity, lIdentity)
        assertFalse(lClient.verifyServer(ByteArray(32) { 7 }))
        assertFalse(lClient.verifyServer(ByteArray(0)))
    }
}
