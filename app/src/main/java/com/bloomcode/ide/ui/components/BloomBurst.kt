package com.bloomcode.ide.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.data.AppUiStyle
import com.bloomcode.ide.ui.theme.LocalSettings
import com.bloomcode.ide.ui.theme.LocalUiStyle
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Star toggle that blooms when switched on: the star turns into a daisy, throws a ring of seeds,
 * then settles back as a filled star. Switching off is instant. Old UI and Animations off: plain toggle.
 */
@Composable
fun BloomStar(on: Boolean, label: String, onToggle: () -> Unit) {
    val settings = LocalSettings.current
    val animate = settings.animations && LocalUiStyle.current == AppUiStyle.NEW
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val t = remember { Animatable(1f) }   // 1 = at rest
    val accent = MaterialTheme.colorScheme.primary
    val blooming = on && t.value < 1f

    Box(contentAlignment = Alignment.Center) {
        BloomIconButton(
            if (on) Icons.Rounded.Star else Icons.Rounded.StarBorder, label,
            {
                if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                if (!on && animate) scope.launch { t.snapTo(0f); t.animateTo(1f, tween(1100, easing = LinearEasing)) }
                onToggle()
            },
            tint = when { blooming -> Color.Transparent; on -> accent; else -> MaterialTheme.colorScheme.onSurface },
        )
        if (blooming) Canvas(Modifier.size(24.dp)) {
            val p = t.value
            // Flower: springs open with a little overshoot, holds while turning, then folds away.
            val open = (p / 0.3f).coerceAtMost(1f) - 1f
            val grow = 1f + 2.7f * open * open * open + 1.7f * open * open
            val close = ((1f - p) / 0.2f).coerceAtMost(1f)
            val r = size.minDimension / 2 * grow * close
            rotate(p * 90f) {
                repeat(12) { i ->
                    rotate(i * 30f) {
                        drawOval(Color.White, Offset(center.x - r * 0.18f, center.y - r), Size(r * 0.36f, r))
                        drawOval(Color.Black.copy(alpha = 0.12f), Offset(center.x - r * 0.18f, center.y - r), Size(r * 0.36f, r), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
                    }
                }
                drawCircle(Color(0xFFF2B35C), r * 0.32f)
            }
            // Seeds: fly out and shrink in the first half.
            val s = (p / 0.5f).coerceAtMost(1f)
            if (s < 1f) repeat(8) { i ->
                val a = i * PI.toFloat() / 4f
                val d = size.minDimension * (0.5f + 0.6f * (1f - (1f - s) * (1f - s)))
                drawCircle(accent.copy(alpha = 1f - s), (if (i % 2 == 0) 2.5.dp else 1.5.dp).toPx() * (1f - s), center + Offset(cos(a) * d, sin(a) * d))
            }
        }
    }
}
