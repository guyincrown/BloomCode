@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.bloomcode.ide.ui.components

import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.bloomcode.ide.data.AppUiStyle
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.LocalSettings
import com.bloomcode.ide.ui.theme.LocalUiStyle

/** 1dp hairline in New UI; does nothing in Old UI. */
fun Modifier.hairline(shape: Shape): Modifier = composed {
    if (LocalUiStyle.current == AppUiStyle.NEW) border(1.dp, Bloom.colors.chromeOutline, shape) else this
}

/** Bottom sheet with a second card edge peeking out behind the top, as in the reference. */
@Composable
fun StackedSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val top = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val anim = LocalSettings.current.animations
    val rise = remember { Animatable(if (anim) 1f else 0f) }
    LaunchedEffect(Unit) { rise.animateTo(0f, BloomMotion.sheet()) }
    ModalBottomSheet(
        scrimColor = Color.Black.copy(alpha = 0.65f),
        onDismissRequest = onDismiss, containerColor = Color.Transparent, tonalElevation = 0.dp,
        dragHandle = null, contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.align(Alignment.TopCenter).padding(horizontal = 18.dp).fillMaxWidth().height(40.dp)
                .clip(top).background(Bloom.colors.tileHigh).border(1.dp, Bloom.colors.chromeOutline, top))
            Column(Modifier.graphicsLayer { translationY = rise.value * 32.dp.toPx() }.padding(top = 10.dp).fillMaxWidth().clip(top).background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, Bloom.colors.chromeOutline, top).navigationBarsPadding().imePadding()) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp).size(36.dp, 4.dp)
                    .clip(CircleShape).background(Bloom.colors.placeholder.copy(alpha = 0.5f)))
                content()
            }
        }
    }
}

/** Pill that resizes and cross-fades when its text or icon changes. */
@Composable
fun MorphPill(icon: ImageVector, text: String, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val anim = LocalSettings.current.animations
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val haptics = LocalSettings.current.haptics
    Row(
        modifier.height(48.dp).pressBounce(interaction, 0.94f).clip(CircleShape).background(Bloom.colors.tileHigh).border(1.dp, Bloom.colors.chromeOutline, CircleShape)
            .combinedClickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onLongClick = onHold, onClick = {
                if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            })
            .then(if (anim) Modifier.animateContentSize(BloomMotion.slide()) else Modifier).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(icon to text, transitionSpec = {
            if (anim) fadeIn(tween(180)) togetherWith fadeOut(tween(100)) else EnterTransition.None togetherWith ExitTransition.None
        }, label = "pill") { (i, t) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(i, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(t, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** New UI navigation: bottom pill dock plus a floating slide-over sidebar. Fill the screen with it. */
@Composable
fun NewNavigation(tabs: List<NavTab>, selectedKey: String?, onSelect: (NavTab) -> Unit, showDock: Boolean, touring: Boolean = false) {
    val haptic = LocalHapticFeedback.current
    val haptics = LocalSettings.current.haptics
    if (!showDock) return
    Box(Modifier.fillMaxSize()) {
        val shape = RoundedCornerShape(28.dp)
        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth().height(68.dp)
                .clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Bloom.colors.chromeOutline, shape).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { t ->
                val on = t.key == selectedKey
                val src = remember { MutableInteractionSource() }
                val fg = if (on) MaterialTheme.colorScheme.surface else Bloom.colors.muted
                Column(
                    Modifier.weight(1f).height(56.dp).pressBounce(src, 0.9f).clip(RoundedCornerShape(22.dp))
                        .background(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                        .clickable(src, ripple(), role = Role.Tab) {
                            if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(t)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Icon(if (on) t.selectedIcon else t.icon, t.label, Modifier.size(26.dp), tint = fg)
                    Text(t.label, color = fg, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

/**
 * Shows an official logo if res/drawable-nodpi/logo_<name>.png (or .xml) exists, in full colour.
 * Otherwise a lettered badge.
 */
@Composable
fun BrandLogo(name: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val id = remember(name) { ctx.resources.getIdentifier("logo_" + name.lowercase(), "drawable", ctx.packageName) }
    val m = modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
    if (id != 0) Image(painterResource(id), name, m)
    else Box(m.background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, fontSize = 16.sp)
    }
}

/** Every confirm and input dialog. Old UI passes straight through to Material. */
@Composable
fun BloomAlert(
    onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit, modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null, icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null, text: (@Composable () -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape, containerColor: Color = AlertDialogDefaults.containerColor,
    properties: DialogProperties = DialogProperties(),
) {
    val new = LocalUiStyle.current == AppUiStyle.NEW
    val s = if (new) RoundedCornerShape(28.dp) else shape
    AlertDialog(
        onDismissRequest = onDismissRequest, confirmButton = confirmButton,
        modifier = if (new) modifier.border(1.dp, Bloom.colors.chromeOutline, s) else modifier,
        dismissButton = dismissButton, icon = icon, title = title, text = text, shape = s,
        containerColor = if (new) Bloom.colors.tileHigh else containerColor,
        tonalElevation = if (new) 0.dp else AlertDialogDefaults.TonalElevation, properties = properties,
    )
}

/** Counts consecutive local days the app was opened. */
internal fun dailyStreak(ctx: android.content.Context): Int {
    val prefs = ctx.getSharedPreferences("streak", 0)
    val now = System.currentTimeMillis()
    val today = (now + java.util.TimeZone.getDefault().getOffset(now)) / 86_400_000L
    val last = prefs.getLong("day", -1L)
    val count = when (last) { today -> prefs.getInt("count", 1); today - 1 -> prefs.getInt("count", 0) + 1; else -> 1 }
    prefs.edit().putLong("day", today).putInt("count", count).apply()
    return count
}

@Composable
internal fun StreakPill(days: Int) {
    val orange = Color(0xFFFF9600)
    Row(Modifier.clip(CircleShape).background(orange.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("🔥", fontSize = 16.sp)
        Spacer(Modifier.width(6.dp))
        Text("$days", color = orange, style = MaterialTheme.typography.titleMedium)
    }
}

/** Threads-style burst: a ring and dots fly out once each time [trigger] goes up. */
@Composable
fun BloomBurst(trigger: Int, modifier: Modifier = Modifier) {
    if (!LocalSettings.current.animations) return
    val p = remember { Animatable(1f) }
    LaunchedEffect(trigger) { if (trigger > 0) { p.snapTo(0f); p.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) } }
    val tones = listOf(Color(0xFFFF6B81), Color(0xFFFFC043), Color(0xFF5FD3C4), Color(0xFF8FB4FF), Color(0xFFB79CFF))
    Canvas(modifier) {
        val v = p.value
        if (v < 1f) {
            drawCircle(tones[0].copy(alpha = 1f - v), radius = 60.dp.toPx() * v, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx() * (1f - v)))
            for (i in 0 until 12) {
                val a = i * Math.PI / 6
                val d = 90.dp.toPx() * v
                drawCircle(tones[i % tones.size], 5.dp.toPx() * (1f - v), androidx.compose.ui.geometry.Offset(center.x + (Math.cos(a) * d).toFloat(), center.y + (Math.sin(a) * d).toFloat()))
            }
        }
    }
}
