package app.yunxia.navigation

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.TextureView
import app.yunxia.R
import kotlin.math.abs

internal data class DockInput(val scene: DockScene, val selected: Int, val pointer: Float?, val durationScale: Float) {
    fun stillLens() = LensFrame(pointer ?: iconPosition(selected, Tab.entries.size), 0f)

    fun frame(motion: DockMotion, now: Long, last: Long): LensFrame {
        val dt = if (durationScale <= 0f || last == 0L) 1f / 60f else (now - last) * 1e-9f / durationScale
        return motion.step(dt, selected, pointer, durationScale > 0f)
    }
}

/** TextureView lets dialogs, keyboard transitions and accessibility controls stay above the GL layer. */
internal class DockTexture(context: Context) :
    TextureView(context), TextureView.SurfaceTextureListener {
    var fallback: () -> Unit = {}
    private var renderer: RenderLoop? = null
    private var input: DockInput? = null
    private var visible = false

    init {
        isOpaque = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isHardwareAccelerated) post { fallback() }
    }

    fun bind(value: DockInput) {
        if (input == value) return
        input = value
        sync()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        sync()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        sync()
    }

    private fun sync() {
        renderer?.update(input, visible && hasWindowFocus())
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        renderer = RenderLoop(surface, context.applicationContext) {
            post { if (surfaceTexture === surface) fallback() }
        }
        sync()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val loop = renderer ?: return true
        renderer = null
        loop.stop()
        // The render thread releases the texture after its last swap. Never block the UI waiting for EGL.
        return false
    }
}

/** Vsync and EGL share one looper. Slow GPU frames cannot build up a queue on the main thread. */
private class RenderLoop(
    private val surface: SurfaceTexture,
    context: Context,
    private val onFailure: () -> Unit,
) : Choreographer.FrameCallback {
    private val thread = HandlerThread("YunxiaDock").apply { start() }
    private val handler = Handler(thread.looper)
    private val gl = DockGl()
    private var motion: DockMotion? = null
    private var input: DockInput? = null
    private var active = false
    private var failed = false
    private var lastNanos = 0L
    private var lastFrame: LensFrame? = null

    init {
        handler.post {
            safely {
                val source = context.resources.openRawResource(R.raw.dock_glass).bufferedReader().use { it.readText() }
                gl.open(surface, source)
            }
        }
    }

    fun update(next: DockInput?, running: Boolean) {
        handler.post {
            if (failed) return@post
            val wake = !active || input?.durationScale == 0f
            if (wake || input?.scene !== next?.scene) lastFrame = null
            input = next
            active = running && next != null
            val clock = Choreographer.getInstance()
            if (!active || wake || next?.durationScale == 0f) {
                clock.removeFrameCallback(this)
                lastNanos = 0L
                if (active) clock.postFrameCallback(this)
            }
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        val state = input ?: return
        if (!active || failed) return
        safely {
            val animator = motion ?: DockMotion(Tab.entries.size, state.selected).also { motion = it }
            val lens = state.frame(animator, frameTimeNanos, lastNanos)
            lastNanos = frameTimeNanos
            // No new buffer is needed during a hold or once the damped motion is sub-pixel.
            val previous = lastFrame
            if (previous == null || abs(previous.position - lens.position) * 640f * state.scene.scale > .04f ||
                abs(previous.velocity - lens.velocity) > .001f
            ) {
                gl.render(state.scene, lens)
                lastFrame = lens
            }
            if (state.durationScale > 0f) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private inline fun safely(block: () -> Unit) {
        try {
            block()
        } catch (failure: RuntimeException) {
            failed = true
            Log.w("YunxiaDock", "Glass unavailable, switching to Canvas", failure)
            onFailure()
        }
    }

    fun stop() {
        handler.post {
            active = false
            Choreographer.getInstance().removeFrameCallback(this)
            gl.close()
            surface.release()
            thread.quitSafely()
        }
    }
}
