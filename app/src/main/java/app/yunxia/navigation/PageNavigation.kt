package app.yunxia.navigation

import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import app.yunxia.core.designsystem.component.GalleryEase

/** Push a detail above the parent. Reverse the same two paths on toolbar or system back. */
@Composable
internal fun PageNavigation(
    nav: NavHostController,
    start: Any,
    modifier: Modifier = Modifier,
    graph: NavGraphBuilder.() -> Unit,
) {
    NavHost(
        navController = nav,
        startDestination = start,
        modifier = modifier,
        enterTransition = { slideIntoContainer(SlideDirection.Start, tween(320, easing = GalleryEase)) },
        exitTransition = { slideOutOfContainer(SlideDirection.Start, tween(320, easing = GalleryEase)) { it / 4 } },
        popEnterTransition = { slideIntoContainer(SlideDirection.End, tween(290, easing = GalleryEase)) { it / 4 } },
        popExitTransition = { slideOutOfContainer(SlideDirection.End, tween(290, easing = GalleryEase)) },
        builder = graph,
    )
}
