@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package io.xenobox.android.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

internal val LocalSharedLayout = compositionLocalOf<SharedTransitionScope?> { null }
internal val LocalDestinationVisibility = compositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
internal fun Modifier.destinationBounds(route: String?, shape: Shape): Modifier {
    val shared = LocalSharedLayout.current ?: return this
    val visibility = LocalDestinationVisibility.current ?: return this
    if (route == null) return this
    val motion = MaterialTheme.motionScheme
    return with(shared) {
        sharedBounds(
            sharedContentState = rememberSharedContentState(route),
            animatedVisibilityScope = visibility,
            enter = fadeIn(motion.fastEffectsSpec()),
            exit = fadeOut(motion.fastEffectsSpec()),
            boundsTransform = BoundsTransform { _, _ -> motion.defaultSpatialSpec() },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}
