package app.yunxia

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandIconTest {
    @Test fun launcherKeepsTheCloudOpenInsideTheSafeCircle() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val launcher = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        // Render the full 108dp layer at 4x, before the launcher crops it to its own shape.
        val size = 108 * 4
        val foreground = launcher.foreground.toBitmap(size, size)
        val mask = if (Build.VERSION.SDK_INT >= 33) checkNotNull(launcher.monochrome) else {
            checkNotNull(context.getDrawable(R.drawable.ic_launcher_monochrome))
        }.toBitmap(size, size)
        assertTrue(Color.alpha(foreground.getPixel(size / 2, size / 2)) == 0)
        val alpha = foreground.alphas()
        assertTrue(alpha.count { it == 255 } > 15_000)
        assertTrue(alpha.contentEquals(mask.alphas()))
        for ((i, a) in alpha.withIndex()) {
            if (a == 0) continue
            val x = i % size + .5f - size / 2
            val y = i / size + .5f - size / 2
            assertTrue(x * x + y * y <= 132 * 132)
        }
        assertEquals(Color.WHITE, mask.getPixel(size / 2, size / 2 + 80))
    }

    private fun Bitmap.alphas(): IntArray {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        for (i in pixels.indices) pixels[i] = Color.alpha(pixels[i])
        return pixels
    }
}
