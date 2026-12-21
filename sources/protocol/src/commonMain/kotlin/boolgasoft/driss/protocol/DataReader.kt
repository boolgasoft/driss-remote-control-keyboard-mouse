package boolgasoft.driss.protocol

/** A source of bytes, read one at a time. */
fun interface ByteSource {
    /** The next byte, 0 to 255, or -1 at the end of the stream; blocks until there is one. */
    @Throws(IOException::class)
    fun read(): Int
}

/**
 * Reads what java.io.DataOutputStream writes (the protocol was written with it,
 * and the server still is): big-endian numbers, and strings in Java's modified UTF-8.
 */
class DataReader(private val source: ByteSource) {

    @Throws(IOException::class)
    fun readUnsignedByte(): Int {
        val lByte = source.read()
        if (lByte < 0) {
            throw EndOfStreamException()
        }
        return lByte
    }

    @Throws(IOException::class)
    fun readByte(): Byte = readUnsignedByte().toByte()

    @Throws(IOException::class)
    fun readBoolean(): Boolean = readUnsignedByte() != 0

    @Throws(IOException::class)
    fun readUnsignedShort(): Int = (readUnsignedByte() shl 8) or readUnsignedByte()

    @Throws(IOException::class)
    fun readInt(): Int = (readUnsignedByte() shl 24) or (readUnsignedByte() shl 16) or
            (readUnsignedByte() shl 8) or readUnsignedByte()

    /** Bytes as DataWriter.writeBytes writes them; more than [maxSize] is refused. */
    @Throws(IOException::class)
    fun readBytes(maxSize: Int): ByteArray {
        val lSize = readUnsignedShort()
        if (lSize > maxSize) {
            throw ProtocolException("Too many bytes: $lSize, at most $maxSize")
        }
        return ByteArray(lSize) { readUnsignedByte().toByte() }
    }

    /**
     * A string as DataOutputStream.writeUTF writes it: its length in bytes on two bytes,
     * then Java's modified UTF-8 -- NUL on two bytes, a character outside the basic plane
     * as its two UTF-16 halves of three bytes each.
     */
    @Throws(IOException::class)
    fun readUTF(): String {
        val lLength = readUnsignedShort()
        val lBytes = IntArray(lLength) { readUnsignedByte() }
        val lChars = StringBuilder(lLength)
        var lIdx = 0
        while (lIdx < lLength) {
            val lFirst = lBytes[lIdx]
            when (lFirst shr 4) {
                in 0..7 -> {
                    lChars.append(lFirst.toChar())
                    lIdx += 1
                }
                12, 13 -> {
                    if (lIdx + 1 >= lLength) {
                        throw ProtocolException("Malformed string: partial character at end")
                    }
                    val lSecond = continuation(lBytes[lIdx + 1])
                    lChars.append((((lFirst and 0x1F) shl 6) or lSecond).toChar())
                    lIdx += 2
                }
                14 -> {
                    if (lIdx + 2 >= lLength) {
                        throw ProtocolException("Malformed string: partial character at end")
                    }
                    val lSecond = continuation(lBytes[lIdx + 1])
                    val lThird = continuation(lBytes[lIdx + 2])
                    lChars.append((((lFirst and 0x0F) shl 12) or (lSecond shl 6) or lThird).toChar())
                    lIdx += 3
                }
                else -> throw ProtocolException("Malformed string: bad byte $lFirst")
            }
        }
        return lChars.toString()
    }

    private fun continuation(pByte: Int): Int {
        if ((pByte and 0xC0) != 0x80) {
            throw ProtocolException("Malformed string: bad continuation byte $pByte")
        }
        return pByte and 0x3F
    }
}
