package io.yomzan.app.ui.splash

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

private const val INITIAL_SCALE = 1.25f
private const val CIRCLE = 50
private const val ICON_CORNERS = 24

/** The measured wrapper stays put. Only its child moves from the window centre to the welcome slot. */
@Composable
internal fun SplashMark(progress: Float, logo: @Composable () -> Unit) {
    var offset by remember { mutableFloatStateOf(0f) }
    Box(Modifier.size(96.dp).onGloballyPositioned { slot ->
        if (progress < 1f) {
            val center = slot.findRootCoordinates().size.height / 2f
            offset = (center - slot.positionInRoot().y - slot.size.height / 2f).coerceAtLeast(0f)
        }
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val remaining = 1f - progress
            translationY = offset * remaining
            scaleX = 1f + (INITIAL_SCALE - 1f) * remaining
            scaleY = scaleX
            shape = RoundedCornerShape(ICON_CORNERS + ((CIRCLE - ICON_CORNERS) * remaining).toInt())
            clip = true
        }) { logo() }
    }
}
