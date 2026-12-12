package app.yunxia.feature.preview.xlsx

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextPaint
import android.text.TextUtils
import android.util.SparseArray
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.animation.PathInterpolator
import android.widget.OverScroller
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withClip
import androidx.core.util.forEach
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import java.util.IdentityHashMap
import kotlin.math.roundToInt

/** Only small navigation values enter saved state. Cell contents stay in the parsed file. */
internal class SheetPosition(
    var x: Float = 0f,
    var y: Float = 0f,
    zoom: Float = 1f,
    selection: Address? = null,
) {
    var zoom by mutableFloatStateOf(zoom)
    var selected by mutableStateOf(selection)

    companion object {
        val Saver = listSaver<SheetPosition, Any>(
            save = { listOf(it.x, it.y, it.zoom, it.selected?.row ?: -1, it.selected?.col ?: -1) },
            restore = {
                val row = it[3] as Int
                SheetPosition(it[0] as Float, it[1] as Float, it[2] as Float, if (row < 0) null else Address(row, it[4] as Int))
            },
        )
    }
}

internal data class GridColors(
    val paper: Int,
    val header: Int,
    val ink: Int,
    val muted: Int,
    val divider: Int,
    val accent: Int,
)

/** Android draws only the visible rectangle. Coordinates in the workbook never change during a pinch. */
@SuppressLint("ViewConstructor") // Constructed by AndroidView with a parsed sheet, never inflated from XML.
internal class SheetGrid(
    context: Context,
    private val sheet: Worksheet,
    private val position: SheetPosition,
    palette: GridColors,
) : View(context) {
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { fontFeatureSettings = "tnum" }
    private val bold = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val paint = Paint()
    private val bounds = RectF()
    private val renderer = GridPainter(palette)
    private val dp = resources.displayMetrics.density
    private val typeScale = resources.configuration.fontScale.coerceIn(.85f, 1.5f)
    private val gutter = dp * (16 + maxOf(3, sheet.rows.count.toString().length) * 6.5f * typeScale)
    private val topBar = 30f * dp * typeScale
    private val unit get() = dp * typeScale * position.zoom
    private val bodyWidth get() = (width - gutter).coerceAtLeast(1f)
    private val bodyHeight get() = (height - topBar).coerceAtLeast(1f)
    private val maxX get() = (sheet.columns.total * unit - bodyWidth).coerceAtLeast(0f)
    private val maxY get() = (sheet.rows.total * unit - bodyHeight).coerceAtLeast(0f)
    private val scroller = OverScroller(context)
    private var zoomAnimator: ValueAnimator? = null
    private val visible = SparseArray<Address>()
    private val accessibility = CellAccessibility()
    private var multiTouch = false
    private var singleTap = false
    private var lastTap: Address? = null

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            scaleAt(position.zoom * detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    }).apply { isQuickScaleEnabled = false }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (multiTouch) return false
            singleTap = true
            lastTap = addressAt(e.x, e.y)
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (!multiTouch) move(position.x + distanceX, position.y + distanceY)
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (multiTouch) return false
            scroller.fling(position.x.toInt(), position.y.toInt(), -velocityX.toInt(), -velocityY.toInt(),
                0, maxX.roundToInt(), 0, maxY.roundToInt())
            postInvalidateOnAnimation()
            return true
        }
    }).apply {
        setIsLongpressEnabled(false)
        setOnDoubleTapListener(null)
    }

    init {
        isClickable = true
        isFocusable = true
        ViewCompat.setAccessibilityDelegate(this, accessibility)
    }

    private var highlight = position.selected

    fun refresh(colors: GridColors, selection: Address?) {
        if (highlight == selection && renderer.colors == colors) return
        highlight = selection
        renderer.colors = colors
        invalidate()
    }

    private val horizontal get() = GridAxis(sheet.columns, sheet.frozenColumns, gutter, bodyWidth, unit, position.x)
    private val vertical get() = GridAxis(sheet.rows, sheet.frozenRows, topBar, bodyHeight, unit, position.y)

    private fun addressAt(x: Float, y: Float): Address? {
        if (x < gutter || y < topBar) return null
        val col = horizontal.index(x)
        val row = vertical.index(y)
        if (col !in 0 until sheet.columns.count || row !in 0 until sheet.rows.count) return null
        return sheet.anchor(Address(row, col))
    }

    private fun move(x: Float, y: Float) {
        position.x = x.coerceIn(0f, maxX)
        position.y = y.coerceIn(0f, maxY)
        postInvalidateOnAnimation()
    }

    private fun scaleAt(scale: Float, focusX: Float, focusY: Float) {
        val original = position.zoom
        val next = scale.coerceIn(.55f, 2.5f)
        if (!next.isFinite() || next == original) return
        val cx = (focusX - gutter).coerceAtLeast(0f)
        val cy = (focusY - topBar).coerceAtLeast(0f)
        position.zoom = next
        move((position.x + cx) * next / original - cx, (position.y + cy) * next / original - cy)
    }

    fun zoomTo(scale: Float?) {
        stop()
        val target = scale ?: (bodyWidth / (sheet.columns.total * dp * typeScale)).coerceIn(.55f, 1.5f)
        zoomAnimator = ValueAnimator.ofFloat(position.zoom, target).apply {
            duration = 210
            interpolator = PathInterpolator(.22f, 1f, .36f, 1f)
            addUpdateListener { scaleAt(it.animatedValue as Float, gutter + bodyWidth / 2, topBar + bodyHeight / 2) }
            start()
        }
    }

    private fun stop() {
        zoomAnimator?.cancel()
        scroller.forceFinished(true)
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) move(scroller.currX.toFloat(), scroller.currY.toFloat())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        move(position.x, position.y)
        if (oldh > h) position.selected?.let { reveal(it) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                stop()
                multiTouch = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent.requestDisallowInterceptTouchEvent(false)
        }
        pinch.onTouchEvent(event)
        gestures.onTouchEvent(event)
        if (singleTap) {
            singleTap = false
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        position.selected = lastTap?.takeIf { it in sheet.cells }
        invalidate()
        return true
    }

    fun reveal(address: Address) {
        stop()
        val last = sheet.merge(address)?.last ?: address
        move(horizontal.offsetToReveal(address.col, last.col), vertical.offsetToReveal(address.row, last.row))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        visible.clear()
        val columns = horizontal.slices()
        val rows = vertical.slices()
        canvas.drawColor(renderer.colors.paper)
        for (xs in columns) {
            for (ys in rows) drawCells(canvas, xs, ys)
            canvas.withClip(xs.from, 0f, xs.until, topBar) {
                for (col in xs.indices) {
                    bounds.set(xs.edge(col), 0f, xs.edge(col + 1), topBar)
                    renderer.heading(canvas, columnName(col), highlight?.col == col, bounds)
                }
            }
        }
        for (ys in rows) {
            canvas.withClip(0f, ys.from, gutter, ys.until) {
                for (row in ys.indices) {
                    bounds.set(0f, ys.edge(row), gutter, ys.edge(row + 1))
                    renderer.heading(canvas, (row + 1).toString(), highlight?.row == row, bounds)
                }
            }
        }
        bounds.set(0f, 0f, gutter, topBar)
        renderer.heading(canvas, "", false, bounds)
        renderer.scrollBars(canvas)
    }

    private fun drawCells(canvas: Canvas, xs: GridAxis.Slice, ys: GridAxis.Slice) {
        canvas.withClip(xs.from, ys.from, xs.until, ys.until) {
            for (row in ys.indices) for (col in xs.indices) {
                val at = Address(row, col)
                val merge = sheet.merge(at)
                if (merge != null && (row != maxOf(ys.indices.first(), merge.first.row) ||
                        col != maxOf(xs.indices.first(), merge.first.col))
                ) continue
                val anchor = merge?.first ?: at
                val last = merge?.last ?: at
                bounds.set(xs.edge(anchor.col), ys.edge(anchor.row), xs.edge(last.col + 1), ys.edge(last.row + 1))
                val cell = sheet.cells[anchor]
                if (cell != null) visible.put(cell.id, anchor)
                renderer.cell(canvas, cell, bounds)
                if (anchor == highlight) renderer.selection(canvas, bounds)
            }
        }
    }

    private class CellColors(val background: Int, val foreground: Int)

    private inner class GridPainter(initial: GridColors) {
        private val resolved = IdentityHashMap<CellFormat, CellColors>()
        var colors = initial
            set(value) {
                if (field != value) resolved.clear()
                field = value
            }

        // All cells using the same workbook style share a palette. No per-frame contrast calculations.
        private fun resolve(style: CellFormat) = resolved.getOrPut(style) {
            val dark = ColorUtils.calculateLuminance(colors.paper) < .5
            val bg = style.fill?.let { if (dark) ColorUtils.blendARGB(colors.paper, it, .13f) else it } ?: colors.paper
            val requested = if (dark) colors.ink else style.ink ?: colors.ink
            val ink = if (ColorUtils.calculateContrast(requested, bg) >= 4.5) requested
                else if (ColorUtils.calculateLuminance(bg) < .18) 0xffffffff.toInt() else 0xff000000.toInt()
            CellColors(bg, ink)
        }

        private fun fill(canvas: Canvas, rect: RectF, color: Int) {
            paint.color = color
            paint.style = Paint.Style.FILL
            canvas.drawRect(rect, paint)
        }

        private fun border(canvas: Canvas, rect: RectF) {
            paint.color = colors.divider
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            canvas.drawRect(rect, paint)
        }

        fun cell(canvas: Canvas, cell: Cell?, rect: RectF) {
            if (cell == null) return border(canvas, rect)
            val style = cell.style
            val palette = resolve(style)
            if (palette.background != colors.paper) fill(canvas, rect, palette.background)
            border(canvas, rect)
            text.color = palette.foreground
            text.typeface = if (style.bold) bold else Typeface.DEFAULT
            text.textSize = (style.size * 1.38f).coerceIn(12f, 20f) * unit
            text.textAlign = when (style.align) {
                Align.Left -> Paint.Align.LEFT
                Align.Right -> Paint.Align.RIGHT
                Align.Center -> Paint.Align.CENTER
                Align.Auto -> if (cell.numeric) Paint.Align.RIGHT else Paint.Align.LEFT
            }
            label(canvas, rect, cell.text, 7f * unit)
        }

        fun heading(canvas: Canvas, title: String, active: Boolean, rect: RectF) {
            if (rect.isEmpty) return
            fill(canvas, rect, if (active) ColorUtils.blendARGB(colors.paper, colors.accent, .11f) else colors.header)
            border(canvas, rect)
            text.color = if (active) colors.accent else colors.muted
            text.typeface = bold
            text.textSize = minOf(11.5f * dp * typeScale, rect.height() * .65f)
            text.textAlign = Paint.Align.CENTER
            label(canvas, rect, title, 1f * dp)
        }

        private fun label(canvas: Canvas, rect: RectF, value: String, padding: Float) {
            if (value.isEmpty() || rect.width() <= 2 * padding) return
            val x = when (text.textAlign) {
                Paint.Align.RIGHT -> rect.right - padding
                Paint.Align.CENTER -> rect.centerX()
                else -> rect.left + padding
            }
            val y = rect.centerY() - (text.ascent() + text.descent()) * .5f
            val line = value.take(256).replace('\n', ' ').replace('\r', ' ').replace('\t', ' ')
            val room = rect.width() - 2 * padding
            val clipped = if (text.measureText(line) <= room) line else TextUtils.ellipsize(line, text, room, TextUtils.TruncateAt.END)
            canvas.drawText(clipped, 0, clipped.length, x, y, text)
        }

        fun selection(canvas: Canvas, rect: RectF) {
            if (!RectF.intersects(rect, RectF(gutter, topBar, width.toFloat(), height.toFloat()))) return
            fill(canvas, rect, ColorUtils.setAlphaComponent(colors.accent, 19))
            paint.style = Paint.Style.STROKE
            paint.color = colors.accent
            paint.strokeWidth = dp * 1.6f
            rect.inset(dp * .8f, dp * .8f)
            canvas.drawRect(rect, paint)
        }

        fun scrollBars(canvas: Canvas) {
            paint.style = Paint.Style.FILL
            paint.color = ColorUtils.setAlphaComponent(colors.muted, 100)
            if (maxX > 1) {
                val length = (bodyWidth * bodyWidth / (bodyWidth + maxX)).coerceAtLeast(16 * dp)
                val left = gutter + (bodyWidth - length) * position.x / maxX
                canvas.drawRoundRect(left, height - dp * 3, left + length, height - dp, dp, dp, paint)
            }
            if (maxY > 1) {
                val length = (bodyHeight * bodyHeight / (bodyHeight + maxY)).coerceAtLeast(16 * dp)
                val top = topBar + (bodyHeight - length) * position.y / maxY
                canvas.drawRoundRect(width - 3 * dp, top, width - dp, top + length, dp, dp, paint)
            }
        }
    }

    override fun dispatchHoverEvent(event: MotionEvent) =
        accessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    override fun dispatchKeyEvent(event: KeyEvent) =
        accessibility.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        accessibility.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
    }

    /** TalkBack traverses the same visible cells as the painter, including the full, untruncated value. */
    private inner class CellAccessibility : ExploreByTouchHelper(this@SheetGrid) {
        override fun getVirtualViewAt(x: Float, y: Float) =
            addressAt(x, y)?.let { sheet.cells[it]?.id } ?: INVALID_ID

        override fun getVisibleVirtualViews(ids: MutableList<Int>) {
            visible.forEach { id, _ -> ids.add(id) }
        }

        // ExploreByTouchHelper needs parent-relative bounds to calculate bounds on screen.
        @Suppress("DEPRECATION")
        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val at = visible[id]
            if (at == null) {
                node.contentDescription = ""
                node.setBoundsInParent(Rect())
                return
            }
            val rect = Rect()
            val last = sheet.merge(at)?.last ?: at
            val x = horizontal
            val y = vertical
            bounds.set(x.edge(at.col, at.col), y.edge(at.row, at.row),
                x.edge(last.col + 1, at.col), y.edge(last.row + 1, at.row))
            bounds.roundOut(rect)
            if (!rect.intersect(gutter.toInt(), topBar.toInt(), width, height)) rect.setEmpty()
            node.setBoundsInParent(rect)
            node.contentDescription = "${at.label}，${sheet.cells[at]?.text.orEmpty()}"
            node.isSelected = position.selected == at
            node.isClickable = true
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            if (position.y < maxY) node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_DOWN)
            if (position.y > 0) node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_UP)
            if (position.x < maxX) node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_RIGHT)
            if (position.x > 0) node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_SCROLL_LEFT)
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, args: Bundle?): Boolean {
            when (action) {
                AccessibilityNodeInfoCompat.ACTION_CLICK -> {
                    lastTap = visible[id] ?: return false
                    performClick()
                    sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED)
                }
                android.R.id.accessibilityActionScrollDown -> move(position.x, position.y + bodyHeight * .8f)
                android.R.id.accessibilityActionScrollUp -> move(position.x, position.y - bodyHeight * .8f)
                android.R.id.accessibilityActionScrollRight -> move(position.x + bodyWidth * .8f, position.y)
                android.R.id.accessibilityActionScrollLeft -> move(position.x - bodyWidth * .8f, position.y)
                else -> return false
            }
            invalidateRoot()
            return true
        }
    }
}
