package boolgasoft.driss.protocol

/**
 * Writes what java.io.DataInputStream reads (the server still reads with it):
 * big-endian numbers, and strings in Java's modified UTF-8.
 */
class DataWriter {

    private var mBytes = ByteArray(32)
    private var mSize = 0

    /** Writes the low eight bits of [value]. */
    fun writeByte(value: Int) {
        if (mSize == mBytes.size) {
            mBytes = mBytes.copyOf(mBytes.size * 2)
        }
        mBytes[mSize++] = value.toByte()
    }

    fun writeBoolean(value: Boolean) = writeByte(if (value) 1 else 0)

    /** Writes the low sixteen bits of [value]. */
    fun writeShort(value: Int) {
        writeByte(value shr 8)
        writeByte(value)
    }

    fun writeInt(value: Int) {
        writeByte(value shr 24)
        writeByte(value shr 16)
        writeByte(value shr 8)
        writeByte(value)
    }

    /** Bytes, after their count on two bytes (at most 65535). */
    fun writeBytes(value: ByteArray) {
        require(value.size <= 0xFFFF) { "Too many bytes: ${value.size}" }
        writeShort(value.size)
        for (lByte in value) {
            writeByte(lByte.toInt())
        }
    }

    /**
     * As DataOutputStream.writeUTF: the length in bytes on two bytes, then Java's modified
     * UTF-8 -- NUL on two bytes, a character outside the basic plane as its two UTF-16
     * halves of three bytes each. The server reads it with readUTF: the same bytes, exactly.
     */
    @Throws(IOException::class)
    fun writeUTF(value: String) {
        var lLength = 0
        for (lChar in value) {
            lLength += when (lChar.code) {
                in 0x0001..0x007F -> 1
                in 0x0000..0x07FF -> 2
                else -> 3
            }
        }
        if (lLength > 0xFFFF) {
            throw ProtocolException("Encoded string too long: $lLength bytes")
        }
        writeShort(lLength)
        for (lChar in value) {
            val lCode = lChar.code
            when (lCode) {
                in 0x0001..0x007F -> writeByte(lCode)
                in 0x0000..0x07FF -> {
                    writeByte(0xC0 or (lCode shr 6))
                    writeByte(0x80 or (lCode and 0x3F))
                }
                else -> {
                    writeByte(0xE0 or (lCode shr 12))
                    writeByte(0x80 or ((lCode shr 6) and 0x3F))
                    writeByte(0x80 or (lCode and 0x3F))
                }
            }
        }
    }

    fun toByteArray(): ByteArray = mBytes.copyOf(mSize)
}
