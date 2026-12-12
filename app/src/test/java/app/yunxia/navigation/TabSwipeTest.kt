package app.yunxia.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class TabSwipeTest {
    @Test fun slowSwipeOrDecisiveFlickMovesExactlyOneTab() {
        assertEquals(1, swipeStep(-85f, 18f, 0f, 390f, false))
        assertEquals(-1, swipeStep(30f, 0f, 750f, 390f, false))
        assertEquals(1, swipeStep(-760f, 42f, -2500f, 820f, false))
        assertEquals(-1, swipeStep(-94f, 4f, -300f, 390f, true))
        assertEquals(1, swipeStep(88f, 1f, 0f, 320f, true))
    }

    @Test fun slowShortDiagonalVerticalAndReversedGesturesDoNotNavigate() {
        assertEquals(0, swipeStep(-45f, 0f, 1000f, 390f, false))
        assertEquals(0, swipeStep(48f, 3f, 120f, 390f, false))
        assertEquals(0, swipeStep(12f, 3f, 1300f, 390f, false))
        assertEquals(0, swipeStep(110f, 90f, 1300f, 390f, false))
        assertEquals(0, swipeStep(80f, 240f, 850f, 390f, false))
        assertEquals(0, swipeStep(0f, 0f, 0f, 390f, false))
    }
}
