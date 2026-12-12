package app.yunxia.feature.browser

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import app.yunxia.core.designsystem.component.GalleryEase

/** Both opaque panes share one moving edge so text never dissolves into other text. */
internal fun AnimatedContentTransitionScope<*>.slidePanes(direction: SlideDirection): ContentTransform =
    slideIntoContainer(direction, tween(285, easing = GalleryEase)) togetherWith
        slideOutOfContainer(direction, tween(285, easing = GalleryEase))

/** Keep a small overlap so the surface never flashes between the two layouts. */
internal fun changeLayout(): ContentTransform =
    (fadeIn(tween(190, delayMillis = 15, easing = GalleryEase)) +
        scaleIn(tween(215, easing = GalleryEase), initialScale = .974f)) togetherWith
        fadeOut(tween(165, easing = GalleryEase))
