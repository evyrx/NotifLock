package dev.evyrx.NotifLock

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** False when the person has turned animations off in Android's settings. */
@Composable
private fun animationsOn(): Boolean = remember { ValueAnimator.areAnimatorsEnabled() }

/**
 * Entry effect for list rows: when a list opens (and is not being scrolled) the first rows slide up one
 * after another and fade in. Rows that appear while scrolling get no effect.
 */
@Composable
fun Modifier.staggerIn(index: Int, listState: ScrollableState): Modifier {
    val on = animationsOn()
    // Decided once, when the row first appears. Reading the scroll state without observing it keeps
    // every row from recomposing each time scrolling starts or stops.
    val animate = remember { on && !Snapshot.withoutReadObservation { listState.isScrollInProgress } }
    val entry = remember { Animatable(if (animate) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (animate) {
            if (index < 8) delay(index * 25L)
            entry.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 300f))
        }
    }
    return this.graphicsLayer {
        val e = entry.value
        if (e != 0f) {
            translationY = e * 26.dp.toPx()
            alpha = 1f - e.coerceIn(0f, 1f) * 0.8f
        }
    }
}

/** Springy shrink while a row is pressed. */
@Composable
fun Modifier.pressScale(source: InteractionSource, pressedScale: Float = 0.96f): Modifier {
    val on = animationsOn()
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(
        targetValue = if (pressed && on) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    return this.graphicsLayer {
        scaleX = s
        scaleY = s
    }
}
