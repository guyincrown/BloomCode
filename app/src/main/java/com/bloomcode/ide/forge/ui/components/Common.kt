package com.bloomcode.ide.forge.ui.components

import com.bloomcode.ide.ui.components.hairline
import com.bloomcode.ide.ui.components.BloomAlert
import androidx.compose.foundation.border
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
fun ForgeIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface, filled: Boolean = false, enabled: Boolean = true) {
    val i = remember { MutableInteractionSource() }
    Box(
        modifier.size(40.dp).pressBounce(i, 0.86f).clip(CircleShape).background(if (filled) Forge.colors.field else Color.Transparent)
            .clickable(i, ripple(bounded = true), enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = if (enabled) tint else tint.copy(alpha = 0.38f), modifier = Modifier.size(20.dp)) }
}

/** Same header as BloomCode: logo or back button, big semibold title, small muted subtitle, round action buttons. */
@Composable
fun ForgeTopBar(title: String, modifier: Modifier = Modifier, subtitle: String? = null, large: Boolean = false, onBack: (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null, badge: @Composable (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val band = onBack == null && isNewUi()
    Column {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(start = if (onBack == null) 20.dp else 12.dp, end = 14.dp, top = 10.dp, bottom = 10.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) { ForgeIconButton(ForgeIcons.Back, "Back", onBack, filled = true); Spacer(Modifier.width(12.dp)) }
        else if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        if (badge != null) { badge(); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.Center) {
            Text(title, style = if (band) MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold) else if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.labelMedium.let { if (band) it.copy(fontFamily = FontFamily.Monospace) else it }, color = Forge.colors.muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
    if (band) com.bloomcode.ide.ui.components.TopBand(title)
    }
}

@Composable
private fun isNewUi() = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW

/** List entry: a flat hairline row in New UI (like BloomCode's Projects), a card in Old UI. */
@Composable
fun ForgeRow(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (!isNewUi()) { ForgeCard(modifier, onClick, content); return }
    val i = remember { MutableInteractionSource() }
    val line = Forge.colors.chromeOutline
    Column(
        modifier.fillMaxWidth().pressBounce(i, 0.97f).drawBehind { drawRect(line, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
            .clickable(i, ripple(), role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 20.dp),
        content = content,
    )
}

@Composable
fun ForgeButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, secondary: Boolean = false, destructive: Boolean = false) {
    val i = remember { MutableInteractionSource() }
    val new = isNewUi()
    val bg = when { !enabled -> Forge.colors.field; destructive -> MaterialTheme.colorScheme.error; new && !secondary -> MaterialTheme.colorScheme.onSurface; secondary -> Forge.colors.field; else -> MaterialTheme.colorScheme.primary }
    val fg = when { !enabled -> Forge.colors.placeholder; destructive -> MaterialTheme.colorScheme.surface; new && !secondary -> MaterialTheme.colorScheme.surface; secondary -> MaterialTheme.colorScheme.onSurface; else -> MaterialTheme.colorScheme.onPrimary }
    Row(
        modifier.heightIn(min = 48.dp).pressBounce(i, 0.94f).clip(ForgeShape.pill).background(bg)
            .clickable(i, ripple(), enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(19.dp), tint = fg); Spacer(Modifier.width(8.dp)) }
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun ForgeChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: ImageVector? = null) {
    val i = remember { MutableInteractionSource() }
    val new = isNewUi()
    val bg by animateColorAsState(if (selected) { if (new) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary } else Forge.colors.field, tween(200), label = "chipBg")
    val fg by animateColorAsState(if (selected) { if (new) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onPrimary } else MaterialTheme.colorScheme.onSurface, tween(200), label = "chipFg")
    Row(
        modifier.pressBounce(i, 0.92f).clip(ForgeShape.pill).background(bg).clickable(i, ripple(), role = Role.Tab, onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (leading != null) { Icon(leading, null, Modifier.size(16.dp), tint = fg); Spacer(Modifier.width(6.dp)) }
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun ForgeTextField(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, placeholder: String = "",
    singleLine: Boolean = true, minLines: Int = 1, mono: Boolean = false, number: Boolean = false, enabled: Boolean = true, secret: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val container by animateColorAsState(if (focused) Forge.colors.fieldFocused else Forge.colors.field, tween(200), label = "field")
    TextField(
        value = value, onValueChange = onChange, interactionSource = source, enabled = enabled, singleLine = singleLine,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        minLines = if (singleLine) 1 else minLines, maxLines = if (singleLine) 1 else 12,
        label = { Text(label) }, placeholder = if (placeholder.isEmpty()) null else ({ Text(placeholder, color = Forge.colors.placeholder) }),
        textStyle = MaterialTheme.typography.bodyLarge.let { if (mono) it.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal) else it },
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else if (secret) KeyboardType.Password else KeyboardType.Text, autoCorrectEnabled = false),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        shape = if (singleLine) ForgeShape.pill else ForgeShape.card,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container, unfocusedContainerColor = container, disabledContainerColor = container, errorContainerColor = container,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
            focusedLabelColor = Forge.colors.muted, unfocusedLabelColor = Forge.colors.muted, cursorColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

@Composable
fun ForgeCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val i = remember { MutableInteractionSource() }
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    val shape = if (newUi) com.bloomcode.ide.ui.theme.BloomShape.cardLarge else ForgeShape.card
    val m = modifier.fillMaxWidth().let { if (onClick != null) it.pressBounce(i, 0.97f) else it }.clip(shape).background(Forge.colors.field).hairline(shape)
        .let { if (onClick != null) it.clickable(i, ripple(), role = Role.Button, onClick = onClick) else it }
    Column(m.padding(if (newUi) 20.dp else 16.dp), content = content)
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth().padding(start = 4.dp, top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = if (com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW) MaterialTheme.colorScheme.primary else Forge.colors.muted)
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = Forge.colors.muted) {
    Text(text, modifier.clip(RoundedCornerShape(8.dp)).background(Forge.colors.tileHigh).padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary, size: Dp = 36.dp) {
    val new = (com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW)
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(if (new) Color.Transparent else Forge.colors.tileHigh), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), tint = if (new && tint == MaterialTheme.colorScheme.primary) MaterialTheme.colorScheme.onSurface else tint) }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(80.dp).clip(CircleShape).background(Forge.colors.field).hairline(CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(34.dp), tint = Forge.colors.muted) }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Forge.colors.muted, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) { Spacer(Modifier.height(24.dp)); ForgeButton(actionLabel, onAction) }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false) {
    BloomAlert(
        onDismissRequest = onDismiss, shape = ForgeShape.cardLarge, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(text, color = Forge.colors.muted)
                if (destructive) com.bloomcode.ide.ui.components.HoldToConfirmButton("Hold to $confirmLabel".replaceFirstChar { it.uppercase() }, onConfirm, Modifier.padding(top = 16.dp))
            }
        },
        confirmButton = { if (!destructive) TextButton(onClick = onConfirm, shape = ForgeShape.pill) { Text(confirmLabel, color = MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onClick = onDismiss, shape = ForgeShape.pill) { Text("Cancel", color = Forge.colors.muted) } },
    )
}

@Composable
fun InputDialog(title: String, label: String, initial: String = "", confirmLabel: String = "Save", onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    BloomAlert(
        onDismissRequest = onDismiss, shape = ForgeShape.cardLarge, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) }, text = { ForgeTextField(text, { text = it }, label) },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }, shape = ForgeShape.pill) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss, shape = ForgeShape.pill) { Text("Cancel", color = Forge.colors.muted) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForgeSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW) com.bloomcode.ide.ui.components.StackedSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp), content = content)
    }
    else ModalBottomSheet(
        onDismissRequest = onDismiss, shape = ForgeShape.sheet, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp).clip(ForgeShape.pill).background(Forge.colors.placeholder.copy(alpha = 0.5f))) },
    ) { Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp), content = content) }
}

@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(ForgeShape.cardLarge).background(Forge.colors.field).then(if (com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW) Modifier.border(1.dp, Forge.colors.chromeOutline, ForgeShape.cardLarge) else Modifier).padding(vertical = 6.dp), content = content)
}

@Composable
fun SettingsRow(icon: ImageVector, title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null, destructive: Boolean = false) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 6.dp).clip(RoundedCornerShape(22.dp)).let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Forge.colors.muted)
        }
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
    }
}

@Composable
fun ForgeSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) = com.bloomcode.ide.ui.components.SquashSwitch(checked, onChange, enabled)

@Composable
fun SwitchRow(icon: ImageVector, title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    SettingsRow(icon, title, subtitle, onClick = if (enabled) ({ onChange(!checked) }) else null, trailing = { ForgeSwitch(checked, onChange, enabled) })
}

/** BloomCode lists have no divider lines: rows sit inside one rounded card. Kept so existing call sites compile. */
@Composable
fun Divider() { }

class NavTab(val key: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

val NavBarHeight = com.bloomcode.ide.ui.components.NavBarHeight
val NavBarClearance = com.bloomcode.ide.ui.components.NavBarClearance

/** BloomCode's own floating tab bar, so the portal and the rest of the app navigate the same way. */
@Composable
fun FloatingNavBar(tabs: List<NavTab>, selectedKey: String?, onSelect: (NavTab) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    com.bloomcode.ide.ui.components.FloatingNavBar(
        tabs.map { com.bloomcode.ide.ui.components.NavTab(it.key, it.label, it.icon, it.selectedIcon) }, selectedKey,
        { t -> tabs.firstOrNull { it.key == t.key }?.let(onSelect) }, modifier, compact,
    )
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
