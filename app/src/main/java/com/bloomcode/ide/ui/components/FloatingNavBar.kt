package com.bloomcode.ide.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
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
fun FloatingNavBar(tabs: List<NavTab>, selectedKey: String?, onSelect: (NavTab) -> Unit, modifier: Modifier = Modifier) {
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
    Box(
        modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp).height(NavBarHeight)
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
                Box(
                    Modifier.weight(1f).fillMaxHeight().pressBounce(interaction, 0.85f)
                        .clickable(interaction, null, role = Role.Tab) { onSelect(tab) }
                        .semantics { contentDescription = tab.label; this.selected = selected },
                    contentAlignment = Alignment.Center,
                ) {
                    val tint = MaterialTheme.colorScheme.onSurface
                    Icon(tab.icon, null, Modifier.size(24.dp).graphicsLayer { alpha = UnlitAlpha * (1f - lit) }, tint = tint)
                    Icon(tab.selectedIcon, null, Modifier.size(24.dp).graphicsLayer { alpha = lit; val s = 0.9f + 0.1f * lit; scaleX = s; scaleY = s }, tint = accent)
                }
            }
        }
    }
}
