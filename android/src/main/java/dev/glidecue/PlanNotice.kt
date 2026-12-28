package dev.glidecue

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal fun planLimited(message: String) = message.startsWith("Usage limit reached", ignoreCase = true)

@Composable internal fun PlanNotice() {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(340)) }
    Text("Gemini limit reached\nTry again later. You can still use phone shortcuts.",
        Modifier.padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite }.graphicsLayer {
            alpha = reveal.value
            translationY = 12.dp.toPx() * (1f - reveal.value)
        }, style = MaterialTheme.typography.titleMedium)
}
