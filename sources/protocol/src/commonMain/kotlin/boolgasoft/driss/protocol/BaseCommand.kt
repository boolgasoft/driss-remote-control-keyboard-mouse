package boolgasoft.driss.protocol

import kotlin.jvm.JvmStatic

abstract class BaseCommand {

    @Throws(IOException::class)
    abstract fun write(writer: DataWriter)

    companion object {
        // The protocol version is no longer a single constant: each program speaks a range,
        // carried by its ProgramVersion and negotiated in the authentication.

        internal const val AUTHENTICATION: Byte = 0
        internal const val AUTHENTICATION_RESPONSE: Byte = 1
        internal const val MOUSE_MOVE: Byte = 5
        internal const val MOUSE_WHEEL: Byte = 6
        internal const val MOUSE_BUTTON: Byte = 10
        internal const val KEYBOARD: Byte = 15
        internal const val SERVER_UI_VISIBILITY: Byte = 20
        // Protocol 3
        internal const val CHARSET_REQUEST: Byte = 25
        internal const val CHARSET: Byte = 26
        internal const val KEYBOARD_STATUS: Byte = 27
        // Protocol 7: pairing, inside TLS
        internal const val PAIRING_REQUEST: Byte = 30
        internal const val PAIRING_CHALLENGE: Byte = 31
        internal const val PAIRING_PROOF: Byte = 32
        internal const val PAIRING_RESULT: Byte = 33
        internal const val OPEN_PAIRING: Byte = 34

        /** The next command, or null when the stream ends before it (connection lost). */
        @JvmStatic
        @Throws(IOException::class)
        fun parse(reader: DataReader): BaseCommand? {
            val lCmdType: Byte = try {
                reader.readByte()
            } catch (e: EndOfStreamException) {
                return null
            }

            return when (lCmdType) {
                AUTHENTICATION -> AuthenticationCommand.parse(reader)
                AUTHENTICATION_RESPONSE -> AuthenticationCommandResponse.parse(reader)
                MOUSE_MOVE -> MouseMoveCommand.parse(reader)
                MOUSE_WHEEL -> MouseWheelCommand.parse(reader)
                MOUSE_BUTTON -> MouseButtonCommand.parse(reader)
                KEYBOARD -> KeyboardCommand.parse(reader)
                SERVER_UI_VISIBILITY -> ServerUIVisibilityCommand.parse(reader)
                CHARSET_REQUEST -> CharsetRequestCommand.parse(reader)
                CHARSET -> CharsetCommand.parse(reader)
                KEYBOARD_STATUS -> KeyboardStatusCommand.parse(reader)
                PAIRING_REQUEST -> PairingRequestCommand.parse(reader)
                PAIRING_CHALLENGE -> PairingChallengeCommand.parse(reader)
                PAIRING_PROOF -> PairingProofCommand.parse(reader)
                PAIRING_RESULT -> PairingResultCommand.parse(reader)
                OPEN_PAIRING -> OpenPairingCommand.parse(reader)
                else -> throw ProtocolException("Bad command type")
            }
        }
    }
}
