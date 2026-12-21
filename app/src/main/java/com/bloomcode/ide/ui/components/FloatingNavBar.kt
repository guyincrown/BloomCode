package com.bloomcode.ide.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.LocalSettings
import kotlinx.coroutines.launch

class NavTab(val key: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

val NavBarHeight = 64.dp
val NavBarClearance = NavBarHeight + 24.dp
private val PillInset = 8.dp
private val PillGap = 4.dp
private const val UnlitAlpha = 0.7f

/**
 * Folio's floating stadium navigation bar: frosted chrome, hairline, soft shadow and a highlight pill whose leading edge
 * springs faster than its trailing edge, so it stretches toward the new tab. Drawn in drawBehind: moving the pill never
 * recomposes the bar.
 */
@Composable
fun FloatingNavBar(tabs: List<NavTab>, selectedKey: String?, onSelect: (NavTab) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val selectedIndex = tabs.indexOfFirst { it.key == selectedKey }
    val anim = LocalSettings.current.animations
    val start = remember { Animatable(selectedIndex.coerceAtLeast(0).toFloat()) }
    val end = remember { Animatable(selectedIndex.coerceAtLeast(0).toFloat()) }
    LaunchedEffect(selectedIndex, anim) {
        if (selectedIndex < 0) return@LaunchedEffect
        val target = selectedIndex.toFloat()
        if (!anim) { start.snapTo(target); end.snapTo(target); return@LaunchedEffect }
        val right = target > (start.value + end.value) / 2f
        launch { start.animateTo(target, if (right) BloomMotion.Trail else BloomMotion.Lead) }
        end.animateTo(target, if (right) BloomMotion.Lead else BloomMotion.Trail)
    }
    val colors = Bloom.colors
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(50)
    // Shrinks on scroll: while the page scrolls down the bar narrows to a small pill and gets shorter; scrolling up brings it back.
    val shrink by animateFloatAsState(if (compact) 1f else 0f, if (anim) tween(260) else tween(0), label = "navShrink")
    Box(
        modifier.fillMaxWidth(1f - 0.38f * shrink).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp).height(NavBarHeight - 14.dp * shrink)
            .shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
            .clip(shape).background(colors.chrome).border(1.dp, colors.chromeOutline, shape),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = PillInset - PillGap / 2).drawBehind {
                if (tabs.isEmpty() || selectedIndex < 0) return@drawBehind
                val slot = size.width / tabs.size
                val half = PillGap.toPx() / 2
                val inset = PillInset.toPx()
                val left = start.value * slot + half
                val right = (end.value + 1f) * slot - half
                val h = size.height - inset * 2
                drawRoundRect(accent.copy(alpha = 0.20f), Offset(left, inset), Size(right - left, h), CornerRadius(h / 2))
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val selected = tab.key == selectedKey
                val lit by animateFloatAsState(if (selected) 1f else 0f, tween(if (anim) 200 else 0), label = "navLit")
                val interaction = remember { MutableInteractionSource() }
                val pop by animateFloatAsState(if (selected) 1f else 0.92f, if (anim) spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium) else tween(0), label = "navPop")
                Box(
                    Modifier.weight(1f).fillMaxHeight().pressBounce(interaction, 0.85f)
                        .clickable(interaction, null, role = Role.Tab) { onSelect(tab) }
                        .semantics { contentDescription = tab.label; this.selected = selected },
                    contentAlignment = Alignment.Center,
                ) {
                    val tint = MaterialTheme.colorScheme.onSurface
                    Icon(tab.icon, null, Modifier.size(24.dp).graphicsLayer { alpha = UnlitAlpha * (1f - lit) }, tint = tint)
                    Icon(tab.selectedIcon, null, Modifier.size(24.dp).graphicsLayer { alpha = lit; val s = 0.9f + 0.1f * lit; scaleX = s * pop; scaleY = s * pop }, tint = accent)
                }
            }
        }
    }
}

/** Tracks scroll direction of whatever scrolls underneath without consuming anything. [compact] is true while the user scrolls down. */
class NavScrollTracker : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    var compact by androidx.compose.runtime.mutableStateOf(false)
        private set
    private var acc = 0f
    override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
        val dy = available.y
        if (dy != 0f) {
            if (acc * dy < 0f) acc = 0f // direction changed
            acc += dy
            if (acc < -48f) compact = true else if (acc > 24f) compact = false
        }
        return Offset.Zero
    }
    fun reset() { compact = false; acc = 0f }
}
