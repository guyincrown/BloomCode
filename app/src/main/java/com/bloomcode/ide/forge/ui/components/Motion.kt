package com.bloomcode.ide.forge.ui.components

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
import com.bloomcode.ide.forge.ui.theme.LocalSettings
import kotlinx.coroutines.launch

object ForgeMotion {
    const val Short = 180
    const val Medium = 260
    const val Long = 380
    val Emphasized = FastOutSlowInEasing
    val Lead = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
    val Trail = spring<Float>(dampingRatio = 0.82f, stiffness = 320f)
    val Gentle = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)
}

/** Snaps down while pressed, springs back with a slight overshoot. The scale lives in a graphicsLayer: no recomposition. */
@Composable
fun Modifier.pressBounce(interactionSource: InteractionSource, pressedScale: Float = 0.94f): Modifier {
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

private val RevealEase = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** Rows that appear together (a page landing) are staggered 60 ms apart; every key plays its reveal only once. */
private object RevealSeen {
    private val seen = HashSet<Any>()
    private var burstStart = 0L
    private var burstCount = 0
    fun has(k: Any) = k in seen
    fun mark(k: Any) { seen.add(k) }
    fun nextDelay(): Int {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - burstStart > 120L) { burstStart = now; burstCount = 0 }
        return minOf(burstCount++, 6) * 60
    }
}

/** Fades and lifts content in once when it first enters composition. Scrolling it back in or revisiting the screen does not replay it. */
@Composable
fun Modifier.revealOnAppear(key: Any?, delayMs: Int = 0, lift: Int = 18): Modifier {
    if (!LocalSettings.current.animations || key == null) return this
    val already = remember(key) { RevealSeen.has(key) }
    val stagger = remember(key) { if (already) 0 else RevealSeen.nextDelay() + delayMs }
    val progress = remember(key) { Animatable(if (already) 1f else 0f) }
    val liftPx = with(LocalDensity.current) { lift.dp.toPx() }
    LaunchedEffect(key) {
        if (progress.value < 1f) { RevealSeen.mark(key); progress.animateTo(1f, tween(460, stagger, RevealEase)) }
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p; translationY = (1f - p) * liftPx
        val s = 0.97f + 0.03f * p; scaleX = s; scaleY = s
    }
}
