package boolgasoft.driss.server

import boolgasoft.driss.protocol.MouseButtonCommand
import boolgasoft.driss.protocol.MouseMoveCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeldButtonsTest {

    private var mNow = 0L
    private val mHeld = HeldButtons { mNow }

    private fun send(button: Byte, vararg states: Byte) = states.forEach { mHeld.track(MouseButtonCommand(button, it)) }

    private fun released() = mHeld.releases().map { it.button to it.state }

    @Test
    fun heldButtonsAreReleasedOnce() {
        send(MouseButtonCommand.BUTTON_LEFT, MouseButtonCommand.STATE_DOWN)
        send(MouseButtonCommand.BUTTON_RIGHT, MouseButtonCommand.STATE_DOWN)
        assertEquals(listOf(MouseButtonCommand.BUTTON_LEFT to MouseButtonCommand.STATE_UP,
            MouseButtonCommand.BUTTON_RIGHT to MouseButtonCommand.STATE_UP), released())
        assertEquals(emptyList(), released())
    }

    @Test
    fun nothingAfterAReleaseOrAClick() {
        send(MouseButtonCommand.BUTTON_LEFT, MouseButtonCommand.STATE_DOWN, MouseButtonCommand.STATE_UP)
        send(MouseButtonCommand.BUTTON_RIGHT, MouseButtonCommand.STATE_DOWN, MouseButtonCommand.STATE_CLICK)
        send(MouseButtonCommand.BUTTON_MIDDLE, MouseButtonCommand.STATE_DBLCLICK)
        assertEquals(emptyList(), released())
    }

    @Test
    fun silenceWithAButtonHeldIsAPhoneGone() {
        send(MouseButtonCommand.BUTTON_RIGHT, MouseButtonCommand.STATE_DOWN)
        mHeld.heard(MouseMoveCommand(0, 0))
        mNow += HeldButtons.SILENCE_MS - 1
        assertFalse(mHeld.isAbandoned())
        mHeld.heard(MouseMoveCommand(0, 0))
        mNow += HeldButtons.SILENCE_MS - 1
        assertFalse(mHeld.isAbandoned())
        mNow += 1
        assertTrue(mHeld.isAbandoned())
        released()
        assertFalse(mHeld.isAbandoned())
    }

    @Test
    fun anAppWithoutSignsGetsLonger() {
        send(MouseButtonCommand.BUTTON_LEFT, MouseButtonCommand.STATE_DOWN)
        mHeld.heard(MouseMoveCommand(3, 0))
        mNow += HeldButtons.SILENCE_WITHOUT_SIGNS_MS - 1
        assertFalse(mHeld.isAbandoned())
        mNow += 1
        assertTrue(mHeld.isAbandoned())
    }

    @Test
    fun silenceWithNothingHeldIsNothing() {
        mHeld.heard(MouseMoveCommand(0, 0))
        mNow += 10 * HeldButtons.SILENCE_WITHOUT_SIGNS_MS
        assertFalse(mHeld.isAbandoned())
    }
}
