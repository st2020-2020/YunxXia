package app.yunxia.navigation

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.TextureView
import app.yunxia.R
import java.util.concurrent.atomic.AtomicReference

internal data class DockInput(val scene: DockScene, val frame: LensFrame)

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
        renderer?.update(input.takeIf { visible && hasWindowFocus() })
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        renderer = RenderLoop(surface, context.applicationContext) {
            post { if (surfaceTexture === surface) fallback() }
        }
        sync()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = sync()
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val loop = renderer ?: return true
        renderer = null
        loop.stop()
        // The render thread releases the texture after its last swap. Never block the UI waiting for EGL.
        return false
    }
}

/** Draw on demand. If EGL is behind, keep only the newest Compose frame. */
private class RenderLoop(
    private val surface: SurfaceTexture,
    context: Context,
    private val onFailure: () -> Unit,
) {
    private val thread = HandlerThread("YunxiaDock").apply { start() }
    private val handler = Handler(thread.looper)
    private val gl = DockGl()
    private val pending = AtomicReference<DockInput?>()
    private var failed = false
    private val draw = Runnable {
        val state = pending.getAndSet(null) ?: return@Runnable
        if (!failed) safely { gl.render(state.scene, state.frame) }
    }

    init {
        handler.post {
            safely {
                val source = context.resources.openRawResource(R.raw.dock_glass).bufferedReader().use { it.readText() }
                gl.open(surface, source)
            }
        }
    }

    fun update(next: DockInput?) {
        if (pending.getAndSet(next) == null && next != null) handler.post(draw)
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
        pending.set(null)
        handler.post {
            gl.close()
            surface.release()
            thread.quitSafely()
        }
    }
}
