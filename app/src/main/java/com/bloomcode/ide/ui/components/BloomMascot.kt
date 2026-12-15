package com.bloomcode.ide.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.R
import com.bloomcode.ide.ui.theme.LocalSettings
import kotlin.math.PI
import kotlin.math.sin

/**
 * Bloom, the BloomCode mascot. Four flat vector layers (base, blink lids, arm, hand) that share one 240x240 viewport,
 * so every animation is a pure graphicsLayer transform: no recomposition and no re-rasterising per frame.
 * Waves in short bursts, blinks every few seconds, breathes gently. Static when Settings > animations is off.
 */
@Composable
fun BloomMascot(modifier: Modifier = Modifier, size: Dp = 160.dp) {
    if (LocalSettings.current.animations) LiveMascot(modifier, size)
    else MascotLayers(modifier, size, { 0f }, { 0f }, { 0f })
}

@Composable
private fun LiveMascot(modifier: Modifier, size: Dp) {
    val clock = rememberInfiniteTransition(label = "bloom-mascot")
    val wave = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(4600, easing = LinearEasing)), label = "wave")
    val bob = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(3400, easing = LinearEasing)), label = "bob")
    val blink = clock.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes { durationMillis = 4200; 0f at 0; 0f at 3880; 1f at 3980; 1f at 4030; 0f at 4150 }),
        label = "blink",
    )
    // Only the lambdas read the State, and only inside graphicsLayer blocks: frames touch the render layer, never composition.
    MascotLayers(modifier, size, { wave.value }, { bob.value }, { blink.value })
}

/** 0..1 progress -> -1..1 swing: three smooth waves in the first 60% of the cycle, then rest. */
private fun waveSwing(p: Float): Float {
    val burst = 0.6f
    if (p < 0f || p >= burst) return 0f
    val u = p / burst
    val pi = PI.toFloat()
    return sin(pi * u) * sin(6f * pi * u)
}

@Composable
private fun MascotLayers(modifier: Modifier, size: Dp, wave: () -> Float, bob: () -> Float, blink: () -> Float) {
    Box(modifier.size(size).graphicsLayer { translationY = sin(bob() * 2f * PI.toFloat()) * 2.5f * density }) {
        Image(painterResource(R.drawable.bloom_mascot_base), "Bloom, the BloomCode mascot", Modifier.fillMaxSize())
        // Eyelids close from the top of the eyes (y = 101 of 240).
        Image(
            painterResource(R.drawable.bloom_mascot_blink), null,
            Modifier.fillMaxSize().graphicsLayer { transformOrigin = TransformOrigin(0.5f, 101f / 240f); scaleY = blink() },
        )
        // Arm sways a little around the shoulder (176,196); the hand flicks around the wrist (207,148) and is tucked under the cuff.
        Box(Modifier.fillMaxSize().graphicsLayer { transformOrigin = TransformOrigin(176f / 240f, 196f / 240f); rotationZ = 3.5f * waveSwing(wave() - 0.012f) }) {
            Image(
                painterResource(R.drawable.bloom_mascot_hand), null,
                Modifier.fillMaxSize().graphicsLayer { transformOrigin = TransformOrigin(207f / 240f, 148f / 240f); rotationZ = 17f * waveSwing(wave()) },
            )
            Image(painterResource(R.drawable.bloom_mascot_arm), null, Modifier.fillMaxSize())
        }
    }
}
