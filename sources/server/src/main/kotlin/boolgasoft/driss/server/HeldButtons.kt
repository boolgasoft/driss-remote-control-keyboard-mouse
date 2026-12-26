package boolgasoft.driss.server

import boolgasoft.driss.protocol.BaseCommand
import boolgasoft.driss.protocol.MouseButtonCommand
import boolgasoft.driss.protocol.MouseMoveCommand

/**
 * The mouse buttons a phone holds down (a long press, for drag and drop). When its session ends
 * without the release -- the app left, the screen off, the Wi-Fi lost -- they are released here:
 * the computer would otherwise go on dragging with whatever mouse moves.
 *
 * A connection lost without being closed (Wi-Fi lost, battery empty) tells the server nothing.
 * So, while a button is held, the app sends a move of (0, 0) every 3 seconds, and its silence
 * means that it is gone ([isAbandoned]). The app up to 2.4 does not (it never sends such a
 * move): it gets a much longer delay, since it may be there with nothing to say.
 *
 * [clock]: the time in milliseconds, from any origin.
 */
class HeldButtons(private val clock: () -> Long) {

    constructor() : this({ System.nanoTime() / 1_000_000 })

    private val mHeld = sortedSetOf<Byte>()
    private var mLastHeard = clock()
    /** The app sends its sign of life. */
    private var mGivesSigns = false

    /** Each command received, before it is carried out. */
    @Synchronized
    fun heard(command: BaseCommand) {
        mLastHeard = clock()
        if (command is MouseMoveCommand && command.x == 0 && command.y == 0) {
            mGivesSigns = true
        }
    }

    /** A button is held, and the phone has been silent for too long to be still there. */
    @Synchronized
    fun isAbandoned(): Boolean =
        mHeld.isNotEmpty() && clock() - mLastHeard >= (if (mGivesSigns) SILENCE_MS else SILENCE_WITHOUT_SIGNS_MS)

    /** After [command] was carried out: a click ends with the button up, too. */
    @Synchronized
    fun track(command: MouseButtonCommand) {
        if (command.state == MouseButtonCommand.STATE_DOWN) {
            mHeld += command.button
        } else {
            mHeld -= command.button
        }
    }

    /** The releases still owed, each given once. */
    @Synchronized
    fun releases(): List<MouseButtonCommand> {
        val lReleases = mHeld.map { MouseButtonCommand(it, MouseButtonCommand.STATE_UP) }
        mHeld.clear()
        return lReleases
    }

    companion object {
        /** Three signs missed. */
        const val SILENCE_MS = 10_000L
        /** An app that gives no sign. */
        const val SILENCE_WITHOUT_SIGNS_MS = 600_000L
    }
}
