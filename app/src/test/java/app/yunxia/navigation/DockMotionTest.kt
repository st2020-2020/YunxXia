package app.yunxia.navigation

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockMotionTest {
    @Test fun touchTargetsClampAtBothEnds() {
        for (i in 0..2) {
            val fraction = (i + .5f) / 3f
            assertEquals(i, nearestSlot(fraction, 3))
            assertEquals(.5f + (fraction - .5f) * TrayFraction, iconPosition(i, 3), .0001f)
        }
        assertEquals(0, nearestSlot(-.3f, 3))
        assertEquals(2, nearestSlot(1f, 3))
    }

    @Test fun noFramesForIdleFocusRestoreOrPageSwipe() {
        val motion = DockMotion(3, 0)
        val clock = TestClock(60)
        runBlocking(clock) {
            assertEquals(LensFrame(iconPosition(0, 3)), motion.frame())
            motion.select(1, true)
            assertEquals(LensFrame(.5f), motion.frame())
            motion.onClick(2)
            motion.select(2, false)
            motion.select(2, true)
            motion.onClick(2)
            motion.select(2, true)
            assertEquals(LensFrame(iconPosition(2, 3)), motion.frame())
        }
        assertEquals(0, clock.frames)
    }

    @Test fun onlyAnAcceptedClickStretchesTheLensThenStops() {
        for (hz in listOf(30, 60, 90, 120)) {
            val motion = DockMotion(3, 0)
            val samples = mutableListOf<LensFrame>()
            val clock = TestClock(hz) { samples.add(motion.frame()) }
            runBlocking(clock) {
                motion.onClick(1)
                motion.select(2, true)
                assertEquals(0, clock.frames)
                motion.onClick(0)
                motion.select(0, true)
                val frames = clock.frames
                assertTrue(frames in (hz / 4)..(hz / 3 + 3))
                assertTrue(samples.any { it.halfWidth > 46.08f && it.halfHeight < 45.6f })
                assertTrue(samples.zipWithNext().all { (a, b) -> b.position <= a.position + .0001f })
                assertEquals(LensFrame(iconPosition(0, 3)), motion.frame())
                motion.select(1, true)
                assertEquals(frames, clock.frames)
                assertEquals(LensFrame(.5f), motion.frame())
            }
        }
    }

    private class TestClock(private val hz: Int, val sample: () -> Unit = {}) : MonotonicFrameClock {
        var frames = 0
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            check(frames < hz) { "Dock kept requesting frames" }
            return onFrame(++frames * 1_000_000_000L / hz).also { sample() }
        }
    }
}
