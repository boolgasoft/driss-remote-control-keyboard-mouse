package boolgasoft.driss.pairing

import java.security.SecureRandom

/**
 * When a new phone may pair, and the code it must type.
 *
 * Pairing is open while no phone is paired, or for a few minutes after a paired phone (or the
 * server's window) asks for it. Outside of that, an unknown phone is refused without anything
 * shown: nobody on the network can try codes, nor make the code pop up on the screen. Nothing
 * here depends on the server's start: a server restarted after a crash opens nothing.
 *
 * Inside: one request at a time; a code of 6 digits, valid 2 minutes, 3 tries; after 9 wrong
 * tries in all (3 codes), pairing closes until the server starts again, or a paired phone opens
 * it again. The tries are counted in all, not per code: a phone that gives up and asks again
 * gets a new code, not new tries.
 */
class PairingWindow(
    private val display: PairingDisplay,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
) {
    private class Pending(val owner: Any, val name: String, val code: String, val expires: Long, var triesLeft: Int)

    private var mOpenUntil = 0L
    private var mClosedAfterFailures = false
    private var mWrongTries = 0
    private var mPending: Pending? = null

    /** What a request gets. */
    sealed class Request {
        /** A code is shown; the phone proves it knows [code]. */
        class Code(val code: String) : Request()
        object Busy : Request()
        object Closed : Request()
    }

    /** What a proof gets, when it fails. */
    enum class Failure { WRONG_CODE, CODE_EXHAUSTED, CLOSED }

    @Synchronized
    fun isOpen(noPhone: Boolean): Boolean = !mClosedAfterFailures && (noPhone || clock() < mOpenUntil)

    /** A paired phone, or the server's window, opens pairing for OPEN_MS. */
    @Synchronized
    fun open() {
        mClosedAfterFailures = false
        mWrongTries = 0
        mOpenUntil = clock() + OPEN_MS
        println("pairing: open for ${OPEN_MS / 60_000} minutes")
    }

    /**
     * [owner] (a session) asks for a code, for the phone [name]: the code it has if still valid,
     * else a new one, shown on the computer. A [known] phone (its key already in the list) may
     * always ask: it only learns the computer's key again (its entry in the app was made anew),
     * and only the holder of a key already allowed can make the code show.
     */
    @Synchronized
    fun request(owner: Any, name: String, noPhone: Boolean, known: Boolean = false): Request {
        val lNow = clock()
        mPending?.let { if (it.expires <= lNow) drop() }
        val lPending = mPending
        if (lPending != null && lPending.owner !== owner) {
            return Request.Busy
        }
        if (!known && !isOpen(noPhone)) {
            return Request.Closed
        }
        if (lPending != null) {
            return Request.Code(lPending.code)
        }
        val lCode = (random.nextInt(1_000_000)).toString().padStart(6, '0')
        mPending = Pending(owner, name, lCode, lNow + CODE_MS, TRIES_PER_CODE)
        display.showCode(name, lCode)
        return Request.Code(lCode)
    }

    /** The code [owner] must prove, null when it has none any more (expired, dropped). */
    @Synchronized
    fun codeOf(owner: Any): String? {
        val lPending = mPending ?: return null
        if (lPending.owner !== owner) {
            return null
        }
        if (lPending.expires <= clock()) {
            drop()
            return null
        }
        return lPending.code
    }

    /**
     * [owner] proved the code: paired. Pairing closes (it opened for one phone), unless this was
     * a [known] phone learning the computer's key again.
     */
    @Synchronized
    fun succeeded(owner: Any, known: Boolean = false) {
        if (mPending?.owner === owner) {
            val lName = mPending!!.name
            mPending = null
            display.paired(lName)
        }
        if (!known) {
            mOpenUntil = 0
            mWrongTries = 0
        }
    }

    /** [owner] gave a wrong code: what it may do now. */
    @Synchronized
    fun failed(owner: Any): Pair<Failure, Int> {
        val lPending = mPending
        mWrongTries++
        if (mWrongTries >= TRIES_PER_CODE * CODES) {
            mClosedAfterFailures = true
            mOpenUntil = 0
            mPending = null
            println("pairing: closed after $mWrongTries wrong codes")
            display.closedAfterFailures()
            return Failure.CLOSED to 0
        }
        if (lPending == null || lPending.owner !== owner) {
            return Failure.CODE_EXHAUSTED to 0
        }
        lPending.triesLeft--
        if (lPending.triesLeft <= 0) {
            drop()
            return Failure.CODE_EXHAUSTED to 0
        }
        return Failure.WRONG_CODE to lPending.triesLeft
    }

    /** [owner] went away (disconnected): its code is no longer shown. */
    @Synchronized
    fun abandon(owner: Any) {
        if (mPending?.owner === owner) {
            drop()
        }
    }

    private fun drop() {
        mPending = null
        display.hideCode()
    }

    companion object {
        /** How long pairing stays open when a paired phone asks for it. */
        const val OPEN_MS = 5 * 60_000L
        /** How long a code is valid. */
        const val CODE_MS = 2 * 60_000L
        const val TRIES_PER_CODE = 3
        /** Codes with all their tries wrong before pairing closes. */
        const val CODES = 3
    }
}

/** What the computer shows of pairing: the code to type, then the outcome. */
interface PairingDisplay {
    /** [phoneName] (cleaned: [PhoneName.clean]) asks to pair: [code] is shown. */
    fun showCode(phoneName: String, code: String)
    /** The code is no longer valid (expired, phone gone, tries used up). */
    fun hideCode()
    fun paired(phoneName: String)
    /** Too many wrong codes: pairing is closed. */
    fun closedAfterFailures()

    /** Shows nothing: tests, and a server without a screen. */
    object None : PairingDisplay {
        override fun showCode(phoneName: String, code: String) {}
        override fun hideCode() {}
        override fun paired(phoneName: String) {}
        override fun closedAfterFailures() {}
    }
}

/**
 * A phone's name, as the phone gives it: anyone on the network may send any text. Kept short,
 * without control or formatting characters (bidirectional overrides included); shown as plain
 * text, never as HTML.
 */
object PhoneName {
    const val MAX = 40

    @JvmStatic
    fun clean(raw: String): String {
        val lText = buildString {
            for (lChar in raw) {
                // tab, new line: a space, the spaces then reduced to one
                if (Character.isWhitespace(lChar)) {
                    append(' ')
                    continue
                }
                val lType = Character.getType(lChar)
                if (lType == Character.CONTROL.toInt() || lType == Character.FORMAT.toInt()
                    || lType == Character.LINE_SEPARATOR.toInt() || lType == Character.PARAGRAPH_SEPARATOR.toInt()
                    || lType == Character.UNASSIGNED.toInt() || lType == Character.PRIVATE_USE.toInt()) {
                    continue
                }
                append(lChar)
            }
        }.trim().replace(Regex("\\s+"), " ")
        // not in the middle of a surrogate pair
        var lEnd = minOf(lText.length, MAX)
        if (lEnd < lText.length && lEnd > 0 && Character.isHighSurrogate(lText[lEnd - 1])) {
            lEnd--
        }
        return lText.substring(0, lEnd).ifEmpty { "?" }
    }
}
