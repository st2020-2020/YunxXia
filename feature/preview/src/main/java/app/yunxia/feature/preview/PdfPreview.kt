package app.yunxia.feature.preview

import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.yunxia.core.designsystem.format.formatBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** PdfRenderer allows one open page at a time, so access is serialised. */
internal class PdfDoc private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    private val lock = Mutex()
    private var closed = false
    val pageCount: Int = renderer.pageCount

    suspend fun aspects(): List<Float> = lock.withLock {
        withContext(Dispatchers.IO) {
            (0 until pageCount).map { i ->
                if (closed) return@map DEFAULT_ASPECT
                renderer.openPage(i).use { p -> p.width.toFloat() / p.height.coerceAtLeast(1) }
            }
        }
    }

    suspend fun render(index: Int, widthPx: Int): ImageBitmap? = lock.withLock {
        if (closed) return@withLock null
        withContext(Dispatchers.Default) {
            renderer.openPage(index).use { page ->
                val h = (widthPx.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(AColor.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp.asImageBitmap()
            }
        }
    }

    fun close() {
        CoroutineScope(Dispatchers.IO).launch(NonCancellable) {
            lock.withLock {
                closed = true
                runCatching { renderer.close() }
                runCatching { pfd.close() }
            }
        }
    }

    companion object {
        const val DEFAULT_ASPECT = 1f / 1.414f

        fun open(file: File): PdfDoc? = try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                PdfDoc(pfd, PdfRenderer(pfd))
            } catch (e: Exception) {
                pfd.close()
                null
            }
        } catch (e: Exception) {
            null
        }
    }
}

@Composable
internal fun PdfDownloadingPane(done: Long, total: Long, modifier: Modifier = Modifier) {
    val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(
        modifier.fillMaxSize().padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth(),
            color = Color.White, trackColor = Color(0x33FFFFFF),
        )
        Text(
            "正在加载 PDF · ${(fraction * 100).toInt()}% · ${formatBytes(done)} / ${formatBytes(total)}",
            color = PreviewColors.Muted, style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** Pages in a vertical list; pinch/double-tap zoom with horizontal pan, the list keeps scrolling. */
@Composable
internal fun PdfPane(
    path: String,
    topInset: Dp,
    bottomInset: Dp,
    onTap: () -> Unit,
    onOpenFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val doc = remember(path) { PdfDoc.open(File(path)) }
    if (doc == null) {
        Column(
            modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Text("无法打开这个 PDF", color = PreviewColors.OnBackground, style = MaterialTheme.typography.titleMedium)
            Text("文件可能已损坏或设有密码。可以下载后用其他应用打开。", color = PreviewColors.Muted, style = MaterialTheme.typography.bodyMedium)
            androidx.compose.material3.OutlinedButton(onClick = onOpenFailed) { Text("重试") }
        }
        return
    }
    DisposableEffect(doc) { onDispose { doc.close() } }

    val aspects by produceState<List<Float>>(emptyList(), doc) { value = doc.aspects() }
    val zoom = rememberZoomState()
    val listState = rememberLazyListState()
    val currentPage by remember(doc.pageCount) {
        derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceIn(1, doc.pageCount.coerceAtLeast(1)) }
    }
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val targetPx = with(density) { (maxWidth * 1.5f).roundToPx() }.coerceIn(480, 1800)
        Box(
            Modifier.fillMaxSize().zoomable(zoom, onTap, onVerticalPan = { dy -> listState.dispatchRawDelta(-dy / zoom.scale) }),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = topInset + 8.dp, bottom = bottomInset + 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(doc.pageCount) { index ->
                    PdfPage(doc, index, aspects.getOrNull(index) ?: PdfDoc.DEFAULT_ASPECT, targetPx)
                }
            }
        }
        if (doc.pageCount > 1) {
            Text(
                text = "$currentPage / ${doc.pageCount}",
                color = PreviewColors.OnBackground,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topInset + 8.dp, end = 16.dp)
                    .background(PreviewColors.Pill, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun PdfPage(doc: PdfDoc, index: Int, aspect: Float, widthPx: Int) {
    val bitmap by produceState<ImageBitmap?>(null, doc, index, widthPx) { value = doc.render(index, widthPx) }
    Box(Modifier.fillMaxWidth().aspectRatio(aspect).background(Color.White), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp == null) {
            CircularProgressIndicator(Modifier.padding(8.dp), color = Color(0xFF757885), strokeWidth = 2.dp)
        } else {
            Image(bmp, contentDescription = "第 ${index + 1} 页", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxSize())
        }
    }
}
