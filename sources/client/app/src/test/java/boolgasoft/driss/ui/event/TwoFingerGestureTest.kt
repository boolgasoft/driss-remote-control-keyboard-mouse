package boolgasoft.driss.ui.event

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoFingerGestureTest {

    private val mGesture = TwoFingerGesture()

    /** The first finger at (100, 200), the second at (300, 220) [gap] ms later. */
    private fun land(gap: Long = 50): Float? {
        mGesture.begin(100f, 200f, 1000)
        return mGesture.secondDown(100f, 200f, 300f, 220f, 1000 + gap)
    }

    @Test
    fun oneFingerIsNotItsGesture() {
        mGesture.begin(100f, 200f, 1000)
        assertFalse(mGesture.isActive)
        assertFalse(mGesture.end(1050))
    }

    @Test
    fun aQuickStillTapOfBothIsATap() {
        land()
        assertNull(mGesture.move(102f, 201f, 299f, 218f))
        mGesture.fingerUp()
        assertTrue(mGesture.isActive)
        assertTrue(mGesture.end(1200))
        assertFalse(mGesture.isActive)
    }

    @Test
    fun aSecondFingerTooLateIsNotATap() {
        land(gap = TwoFingerGesture.MAX_LANDING_GAP_MS + 1)
        assertFalse(mGesture.end(1200))
    }

    @Test
    fun fingersThatStayAreNotATap() {
        land()
        assertFalse(mGesture.end(1000 + TwoFingerGesture.MAX_TAP_MS + 1))
    }

    @Test
    fun aFirstFingerThatWasMovingIsNotATap() {
        mGesture.begin(100f, 200f, 1000)
        mGesture.secondDown(100f, 230f, 300f, 220f, 1050)
        assertFalse(mGesture.end(1200))
    }

    @Test
    fun slidingTurnsTheWheelByTheMiddleOfBoth() {
        assertEquals(210f, land()!!, 0f)
        assertEquals(240f, mGesture.move(100f, 230f, 300f, 250f)!!, 0f)
        // back where they were: still the wheel, no longer a tap
        assertEquals(210f, mGesture.move(100f, 200f, 300f, 220f)!!, 0f)
        assertFalse(mGesture.end(1200))
    }

    @Test
    fun aFingerLeftAloneDoesNothing() {
        land()
        mGesture.move(100f, 230f, 300f, 250f)
        mGesture.fingerUp()
        assertTrue(mGesture.isActive)
        assertNull(mGesture.move(100f, 400f, 100f, 400f))
        assertFalse(mGesture.end(1200))
    }

    @Test
    fun landingAgainTurnsTheWheelFromThere() {
        land()
        mGesture.move(100f, 230f, 300f, 250f)
        mGesture.fingerUp()
        assertEquals(300f, mGesture.secondDown(100f, 250f, 300f, 350f, 1100)!!, 0f)
        assertEquals(310f, mGesture.move(100f, 260f, 300f, 360f)!!, 0f)
        assertFalse(mGesture.end(1200))
    }

    @Test
    fun aThirdFingerStopsAll() {
        land()
        mGesture.thirdDown()
        assertNull(mGesture.move(100f, 260f, 300f, 280f))
        assertFalse(mGesture.end(1200))
    }

    @Test
    fun withAWheelAreaTheyOnlyTap() {
        mGesture.turnsWheel = false
        land()
        assertNull(mGesture.move(100f, 260f, 300f, 280f))
        assertFalse(mGesture.end(1200))
        land()
        assertTrue(mGesture.end(1200))
    }

    @Test
    fun withAWheelAreaALateFingerChangesNothing() {
        mGesture.turnsWheel = false
        assertNull(land(gap = 500))
        assertFalse(mGesture.isActive)
        assertNull(mGesture.move(100f, 260f, 300f, 280f))
        assertFalse(mGesture.end(1600))
    }

    @Test
    fun theNextGestureStartsAfresh() {
        land()
        mGesture.thirdDown()
        mGesture.end(1200)
        land()
        assertTrue(mGesture.end(1200))
    }
}
