package app.yunxia.navigation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

// Coordinates are relative to the 640-unit scene, not the width of the phone.
internal const val TrayFraction = .64f
internal const val TrayWidth = 640f * TrayFraction
internal const val TrayHeight = 102f

internal fun iconPosition(slot: Int, count: Int): Float =
    .5f + ((slot + .5f) / count - .5f) * TrayFraction

internal fun pointerPosition(fraction: Float): Float =
    (.5f + (fraction - .5f) * TrayFraction).coerceIn(.25f, .75f)

internal fun nearestSlot(fraction: Float, count: Int): Int =
    (fraction * count).toInt().coerceIn(0, count - 1)

internal data class LensFrame(val position: Float, val velocity: Float) {
    val halfWidth get() = 46.08f * (1f + .22f * abs(velocity))
    val halfHeight get() = 45.60f * (1f - .07f * abs(velocity))
}

/** The decorative lens has no authority to select a destination. Only taps and completed drags do. */
internal class DockMotion(private val count: Int, initial: Int) {
    private var anchor = initial
    private var idle = 0f
    private var blend = 0f
    private var frame = LensFrame(iconPosition(anchor, count), 0f)

    fun step(seconds: Float, selected: Int, pointer: Float?, animate: Boolean): LensFrame {
        val dt = seconds.coerceIn(.001f, .05f)
        if (anchor != selected || pointer != null || !animate) idle = 0f else idle += dt
        // Keep sub-frame precision even if the same screen stays open for hours.
        if (idle >= Settle + Period) idle -= Period
        anchor = selected
        if (!animate) {
            blend = 0f
            frame = LensFrame(pointer ?: iconPosition(selected, count), 0f)
            return frame
        }

        // Let the lens settle on the newly opened page before restarting the five-second loop.
        val auto = patrol((idle - Settle).coerceAtLeast(0f) / Period)
        blend = mix(blend, if (pointer != null) 1f else 0f, damping(8.5f, dt))
        val target = mix(auto.position, pointer ?: auto.position, blend)
        val follow = damping(16f, dt)
        val x = mix(frame.position, target, follow)
        val speed = ((x - frame.position) / dt.coerceAtLeast(.004f) * .45f).coerceIn(-1f, 1f)
        // A tap can begin and end between two vsyncs. Its committed movement still has velocity.
        val velocity = if (idle < .5f) speed else mix(auto.velocity, speed, blend)
        frame = LensFrame(x, mix(frame.velocity, velocity, follow))
        return frame
    }

    internal fun patrol(phase: Float): LensFrame {
        val progress = phase * count
        val segment = progress.toInt()
        val from = iconPosition((anchor + segment) % count, count)
        val to = iconPosition((anchor + segment + 1) % count, count)
        val t = ((progress - segment - .22f) / .78f).coerceIn(0f, 1f)
        val smooth = t * t * t * (t * (t * 6f - 15f) + 10f)
        val bump = (sin(PI * t) * sin(2 * PI * t) * .055 * (1 - t)).toFloat()
        val derivative = 30f * t * t * (t - 1f) * (t - 1f)
        return LensFrame(mix(from, to, smooth + bump), (to - from) * derivative * 1.15f)
    }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun damping(rate: Float, dt: Float) = 1f - exp(-rate * dt)

    private companion object {
        const val Settle = 1.25f
        const val Period = 5f
    }
}
