package app.yunxia.feature.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yunxia.core.designsystem.component.GalleryEase
import app.yunxia.core.designsystem.icon.YunxiaIcons
import app.yunxia.core.oss.Acl
import kotlin.math.abs
import kotlin.math.tanh

/** Keep the bucket switch, usage and actions above the image even while it folds away. */
@Composable
internal fun SkyHeader(
    home: StorageHome,
    actions: BrowserActions,
    compact: Boolean,
    maxArtHeight: Dp,
    expanded: Float,
    onScroll: (Float) -> Unit,
) {
    val bucket = home.spaces[home.index]
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < .5f
    val ink = if (dark) Color.White else Color(0xFF102237)
    val artHeight = maxArtHeight * expanded
    val amount = expanded * expanded * (3 - 2 * expanded) * if (dark) .28f else .84f
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var drag by remember { mutableFloatStateOf(0f) }
    val scroll by rememberUpdatedState(onScroll)
    val switch by rememberUpdatedState(home.onSwitch)
    val count = home.spaces.size
    val isPublic = bucket.acl == Acl.PublicRead || bucket.acl == Acl.PublicReadWrite
    val spaceWidth = LocalWindowInfo.current.containerDpSize.width - 140.dp
    val captionWidth = if (isPublic) 247.dp else 182.dp
    val separateCaption = !compact && spaceWidth < captionWidth * LocalDensity.current.fontScale
    // Keep the number with its unit when a narrow screen or larger text needs a line break.
    val caption = spaceCaption(bucket).split("  ·  ").joinToString("  ·  ") { it.replace(' ', '\u00a0') }
    val pull = animateFloatAsState(tanh(drag / 112f), tween(if (drag == 0f) 390 else 47, easing = GalleryEase))
    val zoom = animateFloatAsState(if (pressed) .025f else 0f, tween(290, easing = GalleryEase))

    Column(
        Modifier.fillMaxWidth()
            .skyLight(scheme.surface, artHeight, amount)
            .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
            .pointerInput(home.index, count) {
                if (count == 1) {
                    // Leave horizontal motion to the page when there is no other space to switch to.
                    detectVerticalDragGestures { _, dy -> scroll(dy) }
                    return@pointerInput
                }
                val velocity = VelocityTracker()
                var horizontal: Boolean? = null
                detectDragGestures(
                    onDragStart = {
                        drag = 0f
                        horizontal = null
                        velocity.resetTracking()
                    },
                    onDragCancel = { drag = 0f },
                    onDragEnd = {
                        val next = spaceAfterDrag(home.index, count, drag, velocity.calculateVelocity().x / density)
                        if (next != home.index) switch(next, drag < 0f)
                        drag = 0f
                    },
                ) { change, delta ->
                    if (horizontal == null) horizontal = abs(delta.x) > abs(delta.y)
                    if (horizontal == true) {
                        velocity.addPosition(change.uptimeMillis, change.position)
                        drag += delta.x / density
                    } else scroll(delta.y)
                }
            },
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (compact || separateCaption) 52.dp else 72.dp)
                .padding(start = 24.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(source, indication = null, role = Role.Button, onClickLabel = "切换空间和账号", onClick = home.onChoose)
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        bucket.ref.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge, fontSize = 20.sp, lineHeight = 26.sp,
                        color = ink, letterSpacing = (-.64).sp,
                    )
                    Icon(YunxiaIcons.ChevronDown, null, Modifier.padding(start = 6.dp).size(16.dp), tint = ink)
                }
                if (!separateCaption && (!compact || isPublic)) Text(
                    if (compact) caption.substringBefore("  ·  ") else caption,
                    color = ink.copy(alpha = .75f), style = MaterialTheme.typography.bodySmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = actions.onSearch) {
                Icon(YunxiaIcons.Search, "搜索当前空间", Modifier.size(24.dp), tint = ink)
            }
            Spacer(Modifier.width(2.dp))
            AddMenu(actions)
        }
        if (separateCaption) {
            Text(
                caption, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = .75f),
            )
        }
        if (maxArtHeight > 0.dp) {
            // Keep the decoded bitmap in composition when collapsed. Avoid a decode on each scroll reversal.
            val clouds = painterResource(R.drawable.clear_sky)
            if (artHeight >= 1.dp) Box(
                Modifier.fillMaxWidth().height(artHeight).clipToBounds()
                    .clickable(source, indication = null, role = Role.Button, onClick = home.onChoose)
                    .semantics { contentDescription = "切换存储空间" },
            ) {
                Image(
                    clouds, null, alignment = BiasAlignment(0f, -.54f), contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val x = pull.value
                        translationX = 10.dp.toPx() * x
                        scaleX = 1f + .062f * abs(x) + zoom.value
                        scaleY = scaleX
                        compositingStrategy = CompositingStrategy.Offscreen
                    }.drawWithCache {
                        val fade = Brush.verticalGradient(
                            0f to Color.Transparent, .17f to Color.Black, .64f to Color.Black,
                            .76f to Color.Black.copy(alpha = .83f), .83f to Color.Black.copy(alpha = .53f),
                            .91f to Color.Black.copy(alpha = .17f), 1f to Color.Transparent,
                        )
                        onDrawWithContent {
                            drawContent()
                            // Fade the photograph into the same surface *before* blending the top edge.
                            // Two independent alpha ramps would leave a pale stripe below the toolbar.
                            drawRect(scheme.surface, alpha = 1f - amount)
                            drawRect(fade, blendMode = BlendMode.DstIn)
                        }
                    },
                )
            }
        }
    }
}

/** The three stops match the top edge of clear_sky.jpg. Continue behind the real status bar. */
private fun Modifier.skyLight(surface: Color, artHeight: Dp, amount: Float) = drawWithCache {
    val photo = artHeight.toPx()
    val bar = (size.height - photo).coerceAtLeast(1f)
    val sky = Brush.horizontalGradient(
        listOf(Color(0xFF9DCBF8), Color(0xFF93C6F4), Color(0xFF88BDF0)).map { lerp(surface, it, amount) },
    )
    val haze = Brush.verticalGradient(
        0f to surface.copy(alpha = .58f), .51f to surface.copy(alpha = .31f),
        .87f to surface.copy(alpha = .04f), 1f to Color.Transparent, endY = bar,
    )
    onDrawBehind {
        if (photo >= 1f && amount > 0f) {
            val top = Size(size.width, bar + photo * .22f)
            drawRect(sky, size = top)
            drawRect(haze, size = top)
        }
    }
}
