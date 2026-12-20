package com.bloomcode.ide.forge.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.bloomcode.ide.R
import com.bloomcode.ide.forge.data.Bot
import com.bloomcode.ide.forge.data.BotIcons
import com.bloomcode.ide.forge.rpc.ForgeEvent
import com.bloomcode.ide.forge.rpc.RpcManager
import com.bloomcode.ide.forge.ui.theme.ForgeIcons
import com.bloomcode.ide.forge.ui.theme.Forge
import com.bloomcode.ide.forge.ui.theme.ForgeShape
import com.bloomcode.ide.forge.ui.theme.MonoFamily
import com.bloomcode.ide.forge.ui.theme.LocalSettings
import kotlinx.coroutines.launch

/** The mascot, shown whole and centered (ContentScale.Fit): never cropped, never zoomed. */
@Composable
fun ForgeLogo(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.24f)).background(Color.Black), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.forge_logo), "BotForge", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}

@Composable
fun ForgeIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) {
    val i = remember { MutableInteractionSource() }
    Box(
        modifier.size(44.dp).pressBounce(i, 0.88f).clip(ForgeShape.control).clickable(i, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable
fun ForgeTopBar(title: String, modifier: Modifier = Modifier, subtitle: String? = null, large: Boolean = false, onBack: (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null, badge: @Composable (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (large) 12.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) ForgeIconButton(ForgeIcons.Back, "Back", onBack) else if (leading != null) { Spacer(Modifier.width(8.dp)); leading(); Spacer(Modifier.width(4.dp)) } else Spacer(Modifier.width(8.dp))
            if (badge != null) { badge(); Spacer(Modifier.width(4.dp)) }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(title, style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFamily, fontSize = 11.sp), color = Forge.colors.muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            actions()
        }
        if (!large) Box(Modifier.fillMaxWidth().height(1.dp).background(Forge.colors.divider))
    }
}

@Composable
fun ForgeButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, secondary: Boolean = false, destructive: Boolean = false) {
    val i = remember { MutableInteractionSource() }
    val primary = !secondary && !destructive && enabled
    val bg = when { !enabled -> Forge.colors.tileHigh; destructive -> Color.Transparent; secondary -> Color.Transparent; else -> MaterialTheme.colorScheme.primary }
    val fg = when { !enabled -> Forge.colors.placeholder; destructive -> MaterialTheme.colorScheme.error; secondary -> MaterialTheme.colorScheme.onSurface; else -> MaterialTheme.colorScheme.onPrimary }
    val border = when { primary || !enabled -> Color.Transparent; destructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f); else -> Forge.colors.divider }
    Row(
        modifier.height(46.dp).pressBounce(i).clip(ForgeShape.control).background(bg).border(1.dp, border, ForgeShape.control)
            .clickable(i, null, enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(19.dp), tint = fg); Spacer(Modifier.width(8.dp)) }
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun ForgeChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: ImageVector? = null) {
    val i = remember { MutableInteractionSource() }
    val accent = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(if (selected) accent.copy(alpha = 0.13f) else Color.Transparent, tween(160), label = "chip")
    val fg = if (selected) accent else MaterialTheme.colorScheme.onSurface
    Row(
        modifier.height(34.dp).pressBounce(i, 0.94f).clip(ForgeShape.control).background(bg)
            .border(1.dp, if (selected) accent.copy(alpha = 0.7f) else Forge.colors.divider, ForgeShape.control)
            .clickable(i, null, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (leading != null) { Icon(leading, null, Modifier.size(16.dp), tint = fg); Spacer(Modifier.width(6.dp)) }
        Text(label, color = fg, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun ForgeTextField(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, placeholder: String = "",
    singleLine: Boolean = true, minLines: Int = 1, mono: Boolean = false, number: Boolean = false, enabled: Boolean = true, secret: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    TextField(
        value = value, onValueChange = onChange, interactionSource = source, enabled = enabled, singleLine = singleLine,
        modifier = modifier.fillMaxWidth().border(1.dp, if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f) else Forge.colors.divider, ForgeShape.tile),
        minLines = if (singleLine) 1 else minLines, maxLines = if (singleLine) 1 else 12,
        label = { Text(label) }, placeholder = if (placeholder.isEmpty()) null else ({ Text(placeholder, color = Forge.colors.placeholder) }),
        textStyle = MaterialTheme.typography.bodyLarge.let { if (mono) it.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal) else it },
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else if (secret) KeyboardType.Password else KeyboardType.Text),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        shape = ForgeShape.tile,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Forge.colors.fieldFocused, unfocusedContainerColor = Forge.colors.field, disabledContainerColor = Forge.colors.field,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
            focusedLabelColor = MaterialTheme.colorScheme.primary, unfocusedLabelColor = Forge.colors.muted, cursorColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

@Composable
fun ForgeCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val i = remember { MutableInteractionSource() }
    val m = modifier.fillMaxWidth().let { if (onClick != null) it.pressBounce(i, 0.985f) else it }.clip(ForgeShape.card).background(Forge.colors.tile)
        .border(1.dp, Forge.colors.divider, ForgeShape.card).let { if (onClick != null) it.clickable(i, null, role = Role.Button, onClick = onClick) else it }
    Column(m.padding(14.dp), content = content)
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 2.dp, top = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 0.09.em, fontWeight = FontWeight.Medium), color = Forge.colors.muted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Forge.colors.divider))
    }
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = Forge.colors.muted) {
    Text(text, modifier.clip(RoundedCornerShape(5.dp)).background(color.copy(alpha = 0.12f)).border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
        style = TextStyle(fontFamily = MonoFamily, fontSize = 10.5.sp, fontWeight = FontWeight.Medium), color = color, maxLines = 1)
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(ForgeShape.tile).background(Forge.colors.tileHigh).border(1.dp, Forge.colors.divider, ForgeShape.tile), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.54f), tint = tint) }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        IconBadge(icon, size = 64.dp)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Forge.colors.muted, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) { Spacer(Modifier.height(4.dp)); ForgeButton(actionLabel, onAction) }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss, shape = ForgeShape.cardLarge, containerColor = Forge.colors.tileHigh,
        title = { Text(title) }, text = { Text(text, color = Forge.colors.muted) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Forge.colors.muted) } },
    )
}

@Composable
fun InputDialog(title: String, label: String, initial: String = "", confirmLabel: String = "Save", onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, shape = ForgeShape.cardLarge, containerColor = Forge.colors.tileHigh,
        title = { Text(title) }, text = { ForgeTextField(text, { text = it }, label) },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) { Text(confirmLabel, color = MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Forge.colors.muted) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForgeSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss, shape = ForgeShape.sheet, containerColor = Forge.colors.tile,
        dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Forge.colors.divider)) },
    ) { Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp), content = content) }
}

@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(ForgeShape.card).background(Forge.colors.tile).border(1.dp, Forge.colors.divider, ForgeShape.card), content = content)
}

@Composable
fun SettingsRow(icon: ImageVector, title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    val i = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().let { if (onClick != null) it.clickable(i, null, onClick = onClick) else it }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(icon, size = 34.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
        }
        trailing?.invoke()
    }
}

@Composable
fun ForgeSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Switch(
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary, checkedTrackColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = Forge.colors.muted, uncheckedTrackColor = Forge.colors.tileHigh, uncheckedBorderColor = Forge.colors.divider,
        ),
    )
}

@Composable
fun SwitchRow(icon: ImageVector, title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    SettingsRow(icon, title, subtitle, onClick = if (enabled) ({ onChange(!checked) }) else null, trailing = { ForgeSwitch(checked, onChange, enabled) })
}

@Composable
fun Divider() { Box(Modifier.fillMaxWidth().height(1.dp).background(Forge.colors.divider)) }

class NavTab(val key: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

val NavBarHeight = 60.dp
val NavBarClearance = NavBarHeight + 24.dp

/** Flat, labelled tab bar: hairline on top, an accent marker over the active tab. The icons are the original ones. */
@Composable
fun FloatingNavBar(tabs: List<NavTab>, selectedKey: String?, onSelect: (NavTab) -> Unit, modifier: Modifier = Modifier) {
    val anim = LocalSettings.current.animations
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Forge.colors.divider))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(NavBarHeight)) {
            tabs.forEach { tab ->
                val selected = tab.key == selectedKey
                val lit by animateFloatAsState(if (selected) 1f else 0f, tween(if (anim) 180 else 0), label = "navLit")
                val interaction = remember { MutableInteractionSource() }
                Column(
                    Modifier.weight(1f).fillMaxHeight().pressBounce(interaction, 0.92f)
                        .clickable(interaction, null, role = Role.Tab) { onSelect(tab) }
                        .semantics { contentDescription = tab.label; this.selected = selected },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.width(28.dp).height(2.dp).graphicsLayer { alpha = lit; scaleX = 0.4f + 0.6f * lit }.background(accent, RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp)))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                        Icon(tab.icon, null, Modifier.size(24.dp).graphicsLayer { alpha = 0.65f * (1f - lit) }, tint = MaterialTheme.colorScheme.onSurface)
                        Icon(tab.selectedIcon, null, Modifier.size(24.dp).graphicsLayer { alpha = lit }, tint = accent)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(tab.label, style = MaterialTheme.typography.labelSmall, color = if (selected) accent else Forge.colors.muted, maxLines = 1)
                }
            }
        }
    }
}

/** The bot's avatar: the picture chosen in project settings, or its first letter on a colour. Used in lists, headers and previews. */
@Composable
fun BotAvatar(bot: Bot?, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val file = remember(bot?.icon) { if (bot != null && bot.icon.isNotEmpty()) BotIcons.file(ctx, bot.icon).takeIf { it.exists() } else null }
    val letter = (bot?.displayBotName?.trim()?.firstOrNull() ?: 'B').uppercaseChar().toString()
    Box(modifier.size(size).clip(CircleShape).background(Color(0xFF000000.toInt() or BotIcons.colorOf(bot))), contentAlignment = Alignment.Center) {
        if (file != null) AsyncImage(file, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(letter, color = Color.White, style = TextStyle(fontWeight = FontWeight.Bold, fontSize = (size.value * 0.44f).sp))
    }
}

/** Tells Discord Rich Presence what this screen is showing. Re-sent whenever one of [keys] changes (merged and rate-limited by RpcManager). */
@Composable
fun PresenceEffect(vararg keys: Any?, event: () -> ForgeEvent) {
    LaunchedEffect(*keys) { RpcManager.post(event()) }
}

/** The language logos (TypeScript, JavaScript, Python) used when creating a project and in lists. */
fun com.bloomcode.ide.forge.data.Lang.iconRes(): Int = when (this) {
    com.bloomcode.ide.forge.data.Lang.TypeScript -> R.drawable.forge_lang_ts
    com.bloomcode.ide.forge.data.Lang.JavaScript -> R.drawable.forge_lang_js
    com.bloomcode.ide.forge.data.Lang.Python -> R.drawable.forge_lang_py
}

@Composable
fun LangLogo(lang: com.bloomcode.ide.forge.data.Lang, size: Dp, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(lang.iconRes()), lang.label, modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(size / 5)), contentScale = ContentScale.Fit)
}

private class FileKind(val label: String, val color: Long)

private val FileKinds = mapOf(
    "json" to FileKind("{}", 0xFFF5C542), "md" to FileKind("MD", 0xFF5B9BFF), "txt" to FileKind("TXT", 0xFF9A9AA2), "env" to FileKind("ENV", 0xFF59C77A),
    "html" to FileKind("HTML", 0xFFE8663D), "css" to FileKind("CSS", 0xFF4C8DF6), "yml" to FileKind("YML", 0xFFE5534B), "yaml" to FileKind("YML", 0xFFE5534B),
    "sh" to FileKind("SH", 0xFF59C77A), "lock" to FileKind("LOCK", 0xFF9A9AA2), "toml" to FileKind("TOML", 0xFFB07D4F), "log" to FileKind("LOG", 0xFF9A9AA2),
    "tsx" to FileKind("TSX", 0xFF3B82D6), "jsx" to FileKind("JSX", 0xFFE5C94B), "mjs" to FileKind("MJS", 0xFFE5C94B), "cjs" to FileKind("CJS", 0xFFE5C94B),
    "csv" to FileKind("CSV", 0xFF59C77A), "xml" to FileKind("XML", 0xFFE8663D), "ini" to FileKind("INI", 0xFF9A9AA2), "gitignore" to FileKind("GIT", 0xFFE8663D),
)
private val ImageExt = setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "ico")
private val ArchiveExt = setOf("zip", "tar", "gz", "7z", "rar")
private val SpecialFolders = setOf("src", "commands", "prefix", "events", "designs", "lib")

/** The file-type badge: language logos for TS/JS/Python, a coloured label for other known types, and folder/image/archive glyphs. */
@Composable
fun FileTypeIcon(name: String, dir: Boolean, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    val shape = ForgeShape.tile
    val ext = if (name.startsWith(".") && name.count { it == '.' } == 1) name.removePrefix(".").lowercase() else name.substringAfterLast('.', "").lowercase()
    val box = modifier.size(size).clip(shape)
    when {
        dir -> {
            val special = name in SpecialFolders
            val tint = if (special) MaterialTheme.colorScheme.primary else Forge.colors.muted
            Box(box.background(Forge.colors.tileHigh).border(1.dp, if (special) tint.copy(alpha = 0.45f) else Forge.colors.divider, shape), contentAlignment = Alignment.Center) {
                Icon(ForgeIcons.Folder, null, Modifier.size(size * 0.58f), tint = tint)
            }
        }
        ext == "ts" || ext == "js" || ext == "py" -> {
            val res = when (ext) { "ts" -> R.drawable.forge_lang_ts; "js" -> R.drawable.forge_lang_js; else -> R.drawable.forge_lang_py }
            Box(box.background(Forge.colors.tileHigh).border(1.dp, Forge.colors.divider, shape), contentAlignment = Alignment.Center) {
                Image(painterResource(res), name, Modifier.size(size * 0.62f), contentScale = ContentScale.Fit)
            }
        }
        ext in ImageExt || ext in ArchiveExt -> {
            val c = if (ext in ImageExt) Color(0xFF59C77A) else Color(0xFFE5A94B)
            Box(box.background(c.copy(alpha = 0.14f)).border(1.dp, c.copy(alpha = 0.35f), shape), contentAlignment = Alignment.Center) {
                Icon(if (ext in ImageExt) ForgeIcons.Image else ForgeIcons.Zip, null, Modifier.size(size * 0.55f), tint = c)
            }
        }
        else -> {
            val kind = FileKinds[ext]
            val c = Color(kind?.color ?: 0xFF8E8E95)
            Box(box.background(c.copy(alpha = 0.14f)).border(1.dp, c.copy(alpha = 0.35f), shape), contentAlignment = Alignment.Center) {
                if (kind != null || ext.isNotEmpty()) Text((kind?.label ?: ext.take(4).uppercase()), color = c, maxLines = 1,
                    style = TextStyle(fontFamily = MonoFamily, fontSize = (size.value * (if ((kind?.label ?: ext).length > 3) 0.25f else 0.32f)).sp, fontWeight = FontWeight.Bold))
                else Icon(ForgeIcons.File, null, Modifier.size(size * 0.55f), tint = c)
            }
        }
    }
}
