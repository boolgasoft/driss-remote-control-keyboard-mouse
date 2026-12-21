package boolgasoft.driss.protocol

import kotlin.jvm.JvmStatic

/**
 * Answer to [AuthenticationCommand], server to client.
 *
 * FROZEN FORMAT, like AuthenticationCommand: it carries what the client needs before
 * anything else (status, server version, negotiated protocol, server platform).
 */
class AuthenticationCommandResponse(
    val status: Byte,
    val serverVersion: ProgramVersion,
    /** The negotiated protocol, 0 when the ranges do not overlap. */
    val protocol: Int,
    val platform: Byte,
) : BaseCommand() {

    val isAuthenticated: Boolean
        get() = status == STATUS_OK

    override fun write(writer: DataWriter) {
        writer.writeByte(AUTHENTICATION_RESPONSE.toInt())
        writer.writeByte(status.toInt())
        serverVersion.write(writer)
        writer.writeInt(protocol)
        writer.writeByte(platform.toInt())
    }

    companion object {
        const val STATUS_OK: Byte = 0
        /** Protocols 1 to 6 only: the password was wrong. */
        const val STATUS_BAD_PASSWORD: Byte = 1
        /** The protocol ranges do not overlap: one side must be updated. */
        const val STATUS_INCOMPATIBLE: Byte = 2
        /**
         * Protocol 7: this phone's key is unknown, and pairing is open: a PairingRequestCommand
         * follows. The other fields are filled as for STATUS_OK.
         */
        const val STATUS_NOT_PAIRED: Byte = 3
        /** Protocol 7: this phone's key is unknown, and pairing is closed; the server hangs up. */
        const val STATUS_PAIRING_CLOSED: Byte = 4

        const val PLATFORM_OTHER: Byte = 0
        const val PLATFORM_WINDOWS: Byte = 1
        const val PLATFORM_MACINTOSH: Byte = 2
        const val PLATFORM_LINUX: Byte = 3

        @JvmStatic
        fun platformName(platform: Byte): String = when (platform) {
            PLATFORM_WINDOWS -> "Windows"
            PLATFORM_MACINTOSH -> "macOS"
            PLATFORM_LINUX -> "Linux"
            else -> "other"
        }

        @JvmStatic
        @Throws(IOException::class)
        fun parse(reader: DataReader): AuthenticationCommandResponse {
            val lStatus = reader.readByte()
            val lServerVersion = ProgramVersion.parse(reader)
            val lProtocol = reader.readInt()
            val lPlatform = reader.readByte()

            return AuthenticationCommandResponse(lStatus, lServerVersion, lProtocol, lPlatform)
        }
    }
}
