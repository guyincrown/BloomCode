@file:OptIn(ExperimentalMaterial3Api::class)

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
    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = Color.Transparent, tonalElevation = 0.dp,
        dragHandle = null, contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.align(Alignment.TopCenter).padding(horizontal = 18.dp).fillMaxWidth().height(40.dp)
                .clip(top).background(Bloom.colors.tileHigh).border(1.dp, Bloom.colors.chromeOutline, top))
            Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(top).background(MaterialTheme.colorScheme.surfaceContainer)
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
fun MorphPill(icon: ImageVector, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val anim = LocalSettings.current.animations
    Row(
        modifier.height(48.dp).clip(CircleShape).background(Bloom.colors.tileHigh).border(1.dp, Bloom.colors.chromeOutline, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (anim) Modifier.animateContentSize(spring(0.75f, 400f)) else Modifier).padding(horizontal = 20.dp),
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
    var open by remember { mutableStateOf(false) }
    val anim = LocalSettings.current.animations
    val index = tabs.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val current = tabs[index]
    BackHandler(open) { open = false }
    Box(Modifier.fillMaxSize()) {
        if (showDock) Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            BloomIconButton(Icons.Rounded.Menu, "Open sidebar", { open = true }, Modifier.hairline(CircleShape), size = 48.dp)
            MorphPill(current.selectedIcon, current.label, if (touring) Modifier.width(172.dp) else Modifier) { open = true }
            val onSettings = current.key == "settings"
            val target = tabs.firstOrNull { it.key == if (onSettings) tabs.first().key else "settings" } ?: tabs.first()
            BloomIconButton(if (onSettings) Icons.Rounded.Home else Icons.Rounded.Settings, target.label, { onSelect(target) }, Modifier.hairline(CircleShape), size = 48.dp)
        }
        AnimatedVisibility(open, enter = if (anim) fadeIn() else EnterTransition.None, exit = if (anim) fadeOut() else ExitTransition.None) {
            Box(Modifier.fillMaxSize().background(Bloom.colors.scrim).clickable(remember { MutableInteractionSource() }, null) { open = false })
        }
        AnimatedVisibility(
            open,
            enter = if (anim) slideInHorizontally(spring(0.8f, 380f)) { -it - 40 } else EnterTransition.None,
            exit = if (anim) slideOutHorizontally(spring(1f, 500f)) { -it - 40 } else ExitTransition.None,
        ) {
            val shape = RoundedCornerShape(24.dp)
            val y by animateDpAsState(52.dp * index, if (anim) spring(0.7f, 400f) else snap(), label = "indicator")
            Column(
                Modifier.statusBarsPadding().navigationBarsPadding().padding(12.dp).width(264.dp).fillMaxHeight()
                    .clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, Bloom.colors.chromeOutline, shape)
                    .clickable(remember { MutableInteractionSource() }, null) {}.verticalScroll(rememberScrollState()).padding(12.dp),
            ) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BloomLogo(32.dp); Spacer(Modifier.width(12.dp)); Text("BloomCode", style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(12.dp))
                Box {
                    Box(Modifier.offset(y = y).fillMaxWidth().height(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        tabs.forEach { t ->
                            val on = t.key == current.key
                            val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            Row(Modifier.fillMaxWidth().height(48.dp).clip(CircleShape).clickable(role = Role.Tab) { onSelect(t); open = false }.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (on) t.selectedIcon else t.icon, null, Modifier.size(22.dp), tint = fg)
                                Spacer(Modifier.width(14.dp)); Text(t.label, color = fg, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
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
