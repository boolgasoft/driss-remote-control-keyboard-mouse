package boolgasoft.driss.pairing

import boolgasoft.driss.protocol.AuthenticationCommandResponse
import boolgasoft.driss.protocol.CommandConnection
import boolgasoft.driss.protocol.OpenPairingCommand
import boolgasoft.driss.protocol.PairingChallengeCommand
import boolgasoft.driss.protocol.PairingProofCommand
import boolgasoft.driss.protocol.PairingRequestCommand
import boolgasoft.driss.protocol.PairingResultCommand
import boolgasoft.driss.security.Fingerprint
import boolgasoft.driss.security.PairingSrp
import java.io.File

/** What the server knows of trust: its key, the phones it accepts, and when a new one may pair. */
class ServerSecurity(
    val identity: MachineIdentity,
    val phones: PhoneList,
    val window: PairingWindow,
) {
    /**
     * The status of a phone whose key is [phoneFingerprint], at authentication: known (STATUS_OK),
     * unknown with pairing open (STATUS_NOT_PAIRED), unknown with pairing closed.
     * The server's own key is known: the self test uses it.
     */
    fun statusOf(phoneFingerprint: String): Byte = when {
        phoneFingerprint == identity.fingerprint -> AuthenticationCommandResponse.STATUS_OK
        phones.find(phoneFingerprint) != null -> {
            phones.seen(phoneFingerprint)
            AuthenticationCommandResponse.STATUS_OK
        }
        window.isOpen(phones.isEmpty()) -> AuthenticationCommandResponse.STATUS_NOT_PAIRED
        else -> AuthenticationCommandResponse.STATUS_PAIRING_CLOSED
    }

    companion object {
        /** The machine's key and phones in [folder], made there if missing. */
        @JvmStatic
        fun open(folder: File, display: PairingDisplay): ServerSecurity {
            val lIdentity = MachineIdentity.load(folder)
            println("pairing: machine key in $folder, " + Fingerprint.short(lIdentity.fingerprint))
            return ServerSecurity(lIdentity, PhoneList(File(folder, PhoneList.FILE)), PairingWindow(display))
        }
    }
}

/**
 * The pairing of one unknown phone, in its session: requests, challenges, proofs. The session
 * gives it the commands it receives before the phone is known.
 */
class PairingExchange @JvmOverloads constructor(
    private val security: ServerSecurity,
    private val connection: CommandConnection,
    /** The phone's key, as seen in the TLS session. */
    private val phoneFingerprint: String,
    /**
     * The phone is already in the list: it asks again for the computer's key (its entry in the
     * app was made anew), whether pairing is open or not.
     */
    private val known: Boolean = false,
) {
    private var mName = "?"
    private var mTry: PairingSrp.Server? = null

    /** A code is asked for: a challenge, or a refusal. Writes the answers itself. */
    fun request(command: PairingRequestCommand): Answer {
        mName = PhoneName.clean(command.phoneName)
        return when (val lRequest = security.window.request(this, mName, security.phones.isEmpty(), known)) {
            is PairingWindow.Request.Busy -> result(PairingResultCommand.STATUS_BUSY, Answer.HANG_UP)
            is PairingWindow.Request.Closed -> result(PairingResultCommand.STATUS_CLOSED, Answer.HANG_UP)
            is PairingWindow.Request.Code -> {
                val lTry = PairingSrp.Server(lRequest.code, identity())
                mTry = lTry
                connection.write(PairingChallengeCommand(lTry.salt, lTry.serverPublic))
                Answer.GO_ON
            }
        }
    }

    fun proof(command: PairingProofCommand): Answer {
        val lTry = mTry ?: return result(PairingResultCommand.STATUS_CODE_EXPIRED, Answer.GO_ON)
        mTry = null     // one proof per challenge
        if (security.window.codeOf(this) == null) {
            return result(PairingResultCommand.STATUS_CODE_EXPIRED, Answer.GO_ON)
        }
        val lServerProof = lTry.verify(command.clientPublic, command.clientProof)
        if (lServerProof != null) {
            security.phones.add(phoneFingerprint, mName)
            security.window.succeeded(this, known)
            println("pairing: $mName paired, " + Fingerprint.short(phoneFingerprint))
            connection.write(PairingResultCommand(PairingResultCommand.STATUS_PAIRED, lServerProof, 0))
            return Answer.PAIRED
        }
        val (lFailure, lLeft) = security.window.failed(this)
        println("pairing: wrong code from $mName ($lFailure)")
        return when (lFailure) {
            PairingWindow.Failure.WRONG_CODE -> {
                connection.write(PairingResultCommand(PairingResultCommand.STATUS_WRONG_CODE, ByteArray(0), lLeft))
                Answer.GO_ON
            }
            PairingWindow.Failure.CODE_EXHAUSTED -> result(PairingResultCommand.STATUS_CODE_EXHAUSTED, Answer.GO_ON)
            PairingWindow.Failure.CLOSED -> result(PairingResultCommand.STATUS_CLOSED, Answer.HANG_UP)
        }
    }

    /** The session ends: a code still shown for this phone goes. */
    fun close() {
        security.window.abandon(this)
    }

    private fun identity(): ByteArray =
        PairingSrp.identity(Fingerprint.parse(phoneFingerprint), security.identity.fingerprintBytes)

    private fun result(status: Byte, answer: Answer): Answer {
        connection.write(PairingResultCommand(status, ByteArray(0), 0))
        return answer
    }

    enum class Answer { GO_ON, PAIRED, HANG_UP }

    companion object {
        /** A paired phone opens pairing for another one. */
        @JvmStatic
        fun open(security: ServerSecurity, @Suppress("UNUSED_PARAMETER") command: OpenPairingCommand) {
            security.window.open()
        }
    }
}
