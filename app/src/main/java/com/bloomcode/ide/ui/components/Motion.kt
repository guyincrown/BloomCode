package com.bloomcode.ide.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.theme.LocalSettings
import kotlinx.coroutines.launch

/** Motion constants shared by every screen (values from Folio / Mochy-Music). */
object BloomMotion {
    const val Short = 180
    const val Medium = 260
    const val Long = 380
    // Mochy-Music springs (generic, so they work for size and offset too)
    fun <T> sheet() = spring<T>(dampingRatio = 0.85f, stiffness = 500f)
    fun <T> slide() = spring<T>(dampingRatio = 0.75f, stiffness = 600f)
    val Emphasized = FastOutSlowInEasing
    val Lead = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
    val Trail = spring<Float>(dampingRatio = 0.82f, stiffness = 320f)
    val Bouncy = spring<Float>(dampingRatio = 0.55f, stiffness = 420f)
    val Gentle = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)
}

/** Snaps down while pressed, springs back with a slight overshoot. The scale lives in a graphicsLayer: no recomposition. */
@Composable
fun Modifier.pressBounce(interactionSource: InteractionSource, pressedScale: Float = 0.92f): Modifier {
    if (!LocalSettings.current.animations) return this
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource, pressedScale) {
        var pressed = 0
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> { pressed++; launch { scale.animateTo(pressedScale, spring(dampingRatio = 1f, stiffness = 1600f)) } }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    pressed = (pressed - 1).coerceAtLeast(0)
                    if (pressed == 0) launch {
                        if (scale.value > pressedScale + 0.03f) scale.animateTo(pressedScale, tween(70))
                        scale.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
                    }
                }
            }
        }
    }
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/** Fades and lifts content in once when it first enters composition. Draw-phase only; never replays while scrolling. */
@Composable
fun Modifier.revealOnAppear(key: Any?, delayMs: Int = 0, lift: Int = 12, enabled: Boolean = true): Modifier {
    if (!enabled || !LocalSettings.current.animations) return this
    val progress = remember(key) { Animatable(0f) }
    val liftPx = with(LocalDensity.current) { lift.dp.toPx() }
    LaunchedEffect(key) { if (progress.value < 1f) progress.animateTo(1f, tween(BloomMotion.Medium, delayMs, BloomMotion.Emphasized)) }
    return graphicsLayer {
        val p = progress.value
        alpha = p; translationY = (1f - p) * liftPx
        val s = 0.96f + 0.04f * p; scaleX = s; scaleY = s
    }
}
