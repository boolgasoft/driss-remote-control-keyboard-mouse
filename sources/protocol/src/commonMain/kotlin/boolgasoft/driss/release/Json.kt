package boolgasoft.driss.release

/**
 * A small JSON reader, for what GitHub says of a release (its API, versions.json): objects as
 * maps, arrays as lists, strings, numbers as Double, booleans and null. Enough for a release,
 * without a library; shared by the client and the server.
 */
class Json private constructor(private val mText: String) {

    private var mPos = 0

    companion object {
        /** The value of [text]; IllegalArgumentException when it is not JSON. */
        fun parse(text: String): Any? {
            val lJson = Json(text)
            val lValue = lJson.value()
            lJson.skipSpaces()
            require(lJson.mPos == text.length) { "JSON: text after the value at ${lJson.mPos}" }
            return lValue
        }
    }

    private fun value(): Any? {
        skipSpaces()
        require(mPos < mText.length) { "JSON: unexpected end" }
        return when (val lChar = mText[mPos]) {
            '{' -> obj()
            '[' -> array()
            '"' -> string()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            else -> if (lChar == '-' || lChar.isDigit()) number() else
                throw IllegalArgumentException("JSON: unexpected '$lChar' at $mPos")
        }
    }

    private fun obj(): Map<String, Any?> {
        val lMap = LinkedHashMap<String, Any?>()
        mPos++
        skipSpaces()
        if (peek() == '}') {
            mPos++
            return lMap
        }
        while (true) {
            skipSpaces()
            require(peek() == '"') { "JSON: key expected at $mPos" }
            val lKey = string()
            skipSpaces()
            expect(':')
            lMap[lKey] = value()
            skipSpaces()
            when (peek()) {
                ',' -> mPos++
                '}' -> { mPos++; return lMap }
                else -> throw IllegalArgumentException("JSON: ',' or '}' expected at $mPos")
            }
        }
    }

    private fun array(): List<Any?> {
        val lList = ArrayList<Any?>()
        mPos++
        skipSpaces()
        if (peek() == ']') {
            mPos++
            return lList
        }
        while (true) {
            lList.add(value())
            skipSpaces()
            when (peek()) {
                ',' -> mPos++
                ']' -> { mPos++; return lList }
                else -> throw IllegalArgumentException("JSON: ',' or ']' expected at $mPos")
            }
        }
    }

    private fun string(): String {
        val lOut = StringBuilder()
        mPos++
        while (true) {
            require(mPos < mText.length) { "JSON: unterminated string" }
            val lChar = mText[mPos++]
            when (lChar) {
                '"' -> return lOut.toString()
                '\\' -> {
                    require(mPos < mText.length) { "JSON: unterminated string" }
                    when (val lEscape = mText[mPos++]) {
                        '"', '\\', '/' -> lOut.append(lEscape)
                        'b' -> lOut.append('\b')
                        'f' -> lOut.append('\u000C')
                        'n' -> lOut.append('\n')
                        'r' -> lOut.append('\r')
                        't' -> lOut.append('\t')
                        'u' -> {
                            require(mPos + 4 <= mText.length) { "JSON: bad \\u escape" }
                            lOut.append(mText.substring(mPos, mPos + 4).toInt(16).toChar())
                            mPos += 4
                        }
                        else -> throw IllegalArgumentException("JSON: bad escape '\\$lEscape'")
                    }
                }
                else -> lOut.append(lChar)
            }
        }
    }

    private fun number(): Double {
        val lStart = mPos
        while (mPos < mText.length && mText[mPos] in "+-0123456789.eE") {
            mPos++
        }
        return mText.substring(lStart, mPos).toDouble()
    }

    private fun literal(word: String, value: Any?): Any? {
        require(mText.startsWith(word, mPos)) { "JSON: '$word' expected at $mPos" }
        mPos += word.length
        return value
    }

    private fun peek(): Char? = if (mPos < mText.length) mText[mPos] else null

    private fun expect(char: Char) {
        require(peek() == char) { "JSON: '$char' expected at $mPos" }
        mPos++
    }

    private fun skipSpaces() {
        while (mPos < mText.length && mText[mPos].isWhitespace()) {
            mPos++
        }
    }
}
