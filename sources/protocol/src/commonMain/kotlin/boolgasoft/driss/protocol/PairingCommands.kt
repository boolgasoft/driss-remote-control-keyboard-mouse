package boolgasoft.driss.protocol

import kotlin.jvm.JvmStatic

// Pairing (protocol 7), inside the TLS connection, after an AuthenticationCommandResponse with
// STATUS_NOT_PAIRED: the server shows a code, the phone's user types it, both sides prove they
// know it with SRP-6a, bound to the two keys seen in the TLS session. See PairingSrp.

/** The largest SRP value exchanged (2048-bit group: 256 bytes), with room to spare. */
internal const val MAX_SRP_BYTES = 1024

/**
 * Phone to server: asks for a code (shown on the computer, with [phoneName]), then a challenge.
 * Sent again after a wrong code: the same code, a new challenge.
 */
class PairingRequestCommand(val phoneName: String) : BaseCommand() {

    override fun write(writer: DataWriter) {
        writer.writeByte(PAIRING_REQUEST.toInt())
        writer.writeUTF(phoneName)
    }

    companion object {
        @JvmStatic
        @Throws(IOException::class)
        fun parse(reader: DataReader): PairingRequestCommand = PairingRequestCommand(reader.readUTF())
    }
}

/** Server to phone: the SRP salt and the server's public value B, for the code shown. */
class PairingChallengeCommand(val salt: ByteArray, val serverPublic: ByteArray) : BaseCommand() {

    override fun write(writer: DataWriter) {
        writer.writeByte(PAIRING_CHALLENGE.toInt())
        writer.writeBytes(salt)
        writer.writeBytes(serverPublic)
    }

    companion object {
        @JvmStatic
        @Throws(IOException::class)
        fun parse(reader: DataReader): PairingChallengeCommand =
            PairingChallengeCommand(reader.readBytes(MAX_SRP_BYTES), reader.readBytes(MAX_SRP_BYTES))
    }
}

/** Phone to server: the phone's public value A and its proof M1, computed from the typed code. */
class PairingProofCommand(val clientPublic: ByteArray, val clientProof: ByteArray) : BaseCommand() {

    override fun write(writer: DataWriter) {
        writer.writeByte(PAIRING_PROOF.toInt())
        writer.writeBytes(clientPublic)
        writer.writeBytes(clientProof)
    }

    companion object {
        @JvmStatic
        @Throws(IOException::class)
        fun parse(reader: DataReader): PairingProofCommand =
            PairingProofCommand(reader.readBytes(MAX_SRP_BYTES), reader.readBytes(MAX_SRP_BYTES))
    }
}

/** Server to phone: the outcome of a pairing request or proof. */
class PairingResultCommand(
    val status: Byte,
    /** STATUS_PAIRED: the server's proof M2, which the phone checks before keeping its key. */
    val serverProof: ByteArray,
    /** STATUS_WRONG_CODE: the tries left with this code. */
    val triesLeft: Int,
) : BaseCommand() {

    override fun write(writer: DataWriter) {
        writer.writeByte(PAIRING_RESULT.toInt())
        writer.writeByte(status.toInt())
        writer.writeBytes(serverProof)
        writer.writeInt(triesLeft)
    }

    companion object {
        /** Paired: the phone checks [serverProof], then keeps the server's key. */
        const val STATUS_PAIRED: Byte = 0
        /** Wrong code; [triesLeft] more with the same code (a new PairingRequest first). */
        const val STATUS_WRONG_CODE: Byte = 1
        /** The code was wrong too many times: a new PairingRequest shows a new code. */
        const val STATUS_CODE_EXHAUSTED: Byte = 2
        /** The code is no longer valid (2 minutes): a new PairingRequest shows a new one. */
        const val STATUS_CODE_EXPIRED: Byte = 3
        /** Pairing is closed on this computer: a paired phone, or its window, opens it. */
        const val STATUS_CLOSED: Byte = 4
        /** Another phone is pairing right now. */
        const val STATUS_BUSY: Byte = 5

        @JvmStatic
        @Throws(IOException::class)
        fun parse(reader: DataReader): PairingResultCommand =
            PairingResultCommand(reader.readByte(), reader.readBytes(MAX_SRP_BYTES), reader.readInt())
    }
}

/** Paired phone to server: opens pairing for a few minutes, so that another phone may pair. */
class OpenPairingCommand : BaseCommand() {

    override fun write(writer: DataWriter) {
        writer.writeByte(OPEN_PAIRING.toInt())
    }

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun parse(reader: DataReader): OpenPairingCommand = OpenPairingCommand()
    }
}
