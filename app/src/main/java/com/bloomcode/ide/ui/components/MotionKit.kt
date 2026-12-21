package com.bloomcode.ide.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.LocalSettings
import kotlinx.coroutines.launch

// Small motion pieces. Each one respects Settings > Animations: with animations off they switch instantly.

/**
 * Switch whose knob stretches while it slides and lands round again.
 * Drawn on one Canvas, so it costs one draw call per frame.
 */
@Composable
fun SquashSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val anim = LocalSettings.current.animations
    val haptic = LocalHapticFeedback.current
    val haptics = LocalSettings.current.haptics
    val p by animateFloatAsState(if (checked) 1f else 0f, if (anim) tween(260) else tween(0), label = "squash")
    val on = MaterialTheme.colorScheme.primary
    val off = Bloom.colors.tileHigh
    val knobOn = MaterialTheme.colorScheme.onPrimary
    val knobOff = Bloom.colors.muted
    Canvas(
        Modifier.size(width = 52.dp, height = 32.dp)
            .toggleable(checked, enabled, Role.Switch) {
                if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onChange(it)
            },
    ) {
        val alpha = if (enabled) 1f else 0.4f
        val h = size.height; val w = size.width
        drawRoundRect(lerpColor(off, on, p).copy(alpha = alpha), cornerRadius = CornerRadius(h / 2))
        val pad = 4.dp.toPx()
        val base = h - pad * 2
        val stretch = 4f * p * (1f - p)                   // 0 at both ends, 1 half way
        val kw = base * (1f + 0.55f * stretch)
        val kh = base * (1f - 0.12f * stretch)
        val x = pad + p * (w - pad * 2 - kw)
        drawRoundRect(lerpColor(knobOff, knobOn, p).copy(alpha = alpha), Offset(x, (h - kh) / 2), Size(kw, kh), CornerRadius(kh / 2))
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

/** Press and hold to confirm. Fills while pressed, drains back if let go early, fires once when full. */
@Composable
fun HoldToConfirmButton(label: String, onConfirm: () -> Unit, modifier: Modifier = Modifier, holdMs: Int = 1200, destructive: Boolean = true) {
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    val anim = LocalSettings.current.animations
    val tone = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(50)
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(tone.copy(alpha = 0.14f))
            .drawWithContent {
                drawRoundRect(tone.copy(alpha = 0.9f), size = Size(size.width * fill.value, size.height), cornerRadius = CornerRadius(size.height / 2))
                drawContent()
            }
            .pointerInput(holdMs, anim) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        fill.animateTo(1f, tween(if (anim) holdMs else 250, easing = LinearEasing))
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onConfirm()
                        fill.snapTo(0f)
                    }
                    tryAwaitRelease()
                    if (fill.value < 1f) { job.cancel(); scope.launch { fill.animateTo(0f, tween(if (anim) 380 else 0)) } }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (fill.value > 0.02f && fill.value < 1f) "Keep holding..." else label, style = MaterialTheme.typography.labelLarge, color = if (fill.value > 0.5f) MaterialTheme.colorScheme.onError.takeIf { destructive } ?: MaterialTheme.colorScheme.onPrimary else tone)
    }
}

/**
 * A button that turns into a progress bar while [busy], then back. Idle: a pill with a label. Busy: the pill shrinks to a slim bar with a
 * sweeping highlight and a small caption, so the action reads as "working" without a spinner.
 */
@Composable
fun ProgressButton(label: String, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busyLabel: String = "Working...") {
    val anim = LocalSettings.current.animations
    val barH by animateDpAsState(if (busy) 10.dp else 52.dp, if (anim) spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow) else tween(0), label = "pb")
    val sweep by rememberInfiniteTransition(label = "sweep").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "s")
    val tone = MaterialTheme.colorScheme.primary
    // Instant feedback: the moment the work finishes the bar turns back into a button that says "Done" for a second.
    var done by remember { mutableStateOf(false) }
    var wasBusy by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (wasBusy && !busy) { done = true; kotlinx.coroutines.delay(1300); done = false }
        wasBusy = busy
    }
    Column(modifier.fillMaxWidth().heightIn(min = 52.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.fillMaxWidth().height(barH).clip(RoundedCornerShape(50))
                .background(if (done) Color(0xFF23A55A) else if (enabled || busy) tone else tone.copy(alpha = 0.35f))
                .drawWithContent {
                    drawContent()
                    if (busy) {
                        val x = (sweep * 1.6f - 0.3f) * size.width
                        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.5f), Color.Transparent), x - size.width * 0.15f, x + size.width * 0.15f))
                    }
                }
                .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { if (!busy && barH > 40.dp) Text(if (done) "Done" else label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary) }
        if (busy) Text(busyLabel, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = Bloom.colors.muted)
    }
}

/**
 * Skeleton handoff: while [loading], a shimmer block fills the slot; when data arrives the shimmer fades out and the content fades in
 * in the same place, so nothing jumps.
 */
@Composable
fun Skeleton(loading: Boolean, modifier: Modifier = Modifier, height: Dp = 20.dp, content: @Composable () -> Unit) {
    val anim = LocalSettings.current.animations
    val shown by animateFloatAsState(if (loading) 0f else 1f, tween(if (anim) 320 else 0), label = "handoff")
    val x by rememberInfiniteTransition(label = "shimmer").animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "x")
    Box(modifier) {
        Box(Modifier.graphicsLayer { alpha = shown }) { content() }
        if (shown < 1f) Box(
            Modifier.fillMaxWidth().height(height).graphicsLayer { alpha = 1f - shown }.clip(RoundedCornerShape(8.dp)).background(Bloom.colors.tileHigh)
                .drawWithContent {
                    drawContent()
                    val cx = x * size.width
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.3f), Color.Transparent), cx - size.width * 0.25f, cx + size.width * 0.25f))
                },
        )
    }
}

/**
 * Search expand: a round magnifier button that unrolls into a full text field, sliding toward the left as it opens.
 * Closing it (the cross) clears the text and rolls it back up.
 */
@Composable
fun ExpandingSearch(query: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, onOpenChange: (Boolean) -> Unit = {}) {
    val anim = LocalSettings.current.animations
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    val f by animateFloatAsState(if (open) 1f else 0f, if (anim) spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow) else tween(0), label = "searchOpen")
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        val w = 48.dp + (maxWidth - 48.dp) * f
        androidx.compose.foundation.layout.Row(
            Modifier.width(w).height(48.dp).clip(CircleShape).background(Bloom.colors.field).hairline(CircleShape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Rounded.Search, "Search",
                Modifier.size(48.dp).clickable { if (!open) open = true }.padding(12.dp), tint = Bloom.colors.muted,
            )
            if (f > 0.4f) {
                Box(Modifier.weight(1f).graphicsLayer { alpha = ((f - 0.4f) / 0.6f).coerceIn(0f, 1f) }) {
                    if (query.isEmpty()) Text(placeholder, color = Bloom.colors.placeholder, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    androidx.compose.foundation.text.BasicTextField(
                        query, onChange, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                    )
                }
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Rounded.Close, "Close search",
                    Modifier.size(48.dp).clickable { onChange(""); open = false }.padding(12.dp), tint = Bloom.colors.muted,
                )
            }
        }
    }
    LaunchedEffect(open) { onOpenChange(open); if (open && query.isEmpty()) try { focus.requestFocus() } catch (_: Exception) { } }
}
