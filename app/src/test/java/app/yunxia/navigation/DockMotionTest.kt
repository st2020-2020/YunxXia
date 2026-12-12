package app.yunxia.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DockMotionTest {
    @Test fun touchTargetsClampAtBothEnds() {
        assertEquals(.25f, pointerPosition(-1f), 0f)
        assertEquals(.75f, pointerPosition(2f), 0f)
        for (i in 0..2) {
            val fraction = (i + .5f) / 3f
            assertEquals(i, nearestSlot(fraction, 3))
            assertEquals(iconPosition(i, 3), pointerPosition(fraction), .0001f)
        }
        assertEquals(0, nearestSlot(-.3f, 3))
        assertEquals(2, nearestSlot(1f, 3))
    }

    @Test fun patrolStartsOnActiveSlotAndWrapsContinuously() {
        for (start in 0..2) {
            val motion = DockMotion(3, start)
            for (i in 0..3) {
                val phase = i / 3f
                val frame = motion.patrol(phase)
                assertEquals(iconPosition((start + i) % 3, 3), frame.position, .0001f)
                assertEquals(0f, frame.velocity, .0001f)
                assertEquals(frame.position, motion.patrol(phase + .07f).position, .0001f)
            }
            for (i in 0..1000) {
                val frame = motion.patrol(i / 1000f)
                assertTrue(frame.position in .25f.. .75f)
                assertTrue(abs(frame.velocity) <= 1f)
            }
        }
    }

    @Test fun tapWithoutAMoveEventStretchesThenReversesInPlace() {
        val motion = DockMotion(3, 0)
        val initial = motion.step(.016f, 0, null, true)
        val right = motion.step(.016f, 2, null, true)
        assertTrue(right.position > initial.position)
        assertTrue(right.halfWidth > initial.halfWidth)
        assertTrue(right.halfHeight < initial.halfHeight)
        val reverse = motion.step(.016f, 0, null, true)
        assertTrue(reverse.position in initial.position..right.position)
        repeat(30) { motion.step(.016f, 1, null, true) }
        val center = motion.step(.016f, 1, null, true)
        assertEquals(.5f, center.position, .001f)
        assertEquals(0f, center.velocity, .007f)
    }

    @Test fun idleCycleIsFiveSecondsAcrossRefreshRates() {
        for (hz in listOf(30, 60, 90, 120)) {
            val motion = DockMotion(3, 0)
            fun cycle(): Float {
                var x = 0f
                repeat(hz * 5) { x = motion.step(1f / hz, 0, null, true).position }
                return x
            }
            assertEquals(cycle(), cycle(), .001f)
            repeat(hz) { motion.step(1f / hz, 0, .73f, true) }
            assertEquals(.73f, motion.step(1f / hz, 0, .73f, true).position, .001f)
        }
    }

    @Test fun reducedMotionDoesNotDriftOrContinueAfterCancel() {
        val motion = DockMotion(3, 0)
        motion.step(.016f, 0, .74f, true)
        assertEquals(LensFrame(.6f, 0f), motion.step(.016f, 0, .6f, false))
        repeat(400) { assertEquals(LensFrame(.5f, 0f), motion.step(.016f, 1, null, false)) }
    }
}
