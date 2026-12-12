package app.yunxia.navigation

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import kotlin.math.max

/** The icon texture is rasterized once at the device's pixel density, never once per animation frame. */
internal class DockScene(
    width: Int,
    height: Int,
    trayPixels: Float,
    val dark: Boolean,
    private val rtl: Boolean,
) {
    val bitmap = createBitmap(width, height)
    val image = bitmap.asImageBitmap()
    val scale = trayPixels / TrayWidth

    fun lensX(position: Float): Float =
        bitmap.width * .5f + (position - .5f) * scale * if (rtl) -640f else 640f

    init {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = width * .5f
        val cy = height * .5f
        canvas.drawColor(if (dark) 0xff101011.toInt() else Color.WHITE)
        paint.shader = RadialGradient(
            cx, cy, 230.4f * scale, if (dark) 0x1138bdf8 else 0x1738bdf8, 0x0038bdf8, Shader.TileMode.CLAMP,
        )
        canvas.drawPaint(paint)
        paint.shader = null
        val half = trayPixels * .5f
        val r = TrayHeight * scale * .5f
        paint.color = if (dark) 0x16ffffff else 0x090b0c10
        canvas.drawRoundRect(cx - half, cy - r, cx + half, cy + r, r, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, 1.15f * scale)
        paint.color = if (dark) 0x28ffffff else 0x120b0c10
        canvas.drawRoundRect(cx - half, cy - r, cx + half, cy + r, r, r, paint)

        // The app's three tab vectors all use round-ended strokes in a 24-unit viewport.
        paint.color = if (dark) 0xfff5f5f7.toInt() else 0xff0b0c10.toInt()
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        val unit = scale * 1.63f
        paint.strokeWidth = max(1.5f, 2.6f * scale) / unit
        Tab.entries.forEach { tab ->
            canvas.withTranslation(lensX(iconPosition(tab.ordinal, Tab.entries.size)), cy) {
                scale(unit, unit)
                translate(-12f, -12f)
                for (path in tab.icon.root) {
                    if (path is VectorPath) drawPath(path.pathData.toPath().asAndroidPath(), paint)
                }
            }
        }
    }
}
