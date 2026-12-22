@file:OptIn(ExperimentalMaterial3Api::class)

package com.bloomcode.ide.ui.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.R
import com.bloomcode.ide.data.AppUiStyle
import com.bloomcode.ide.ui.theme.LocalUiStyle
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.ui.theme.Bloom
import com.bloomcode.ide.ui.theme.BloomShape
import com.bloomcode.ide.ui.theme.LocalSettings
import kotlinx.coroutines.delay

@Composable
fun BloomLogo(size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.bloom_logo), "BloomCode", modifier.size(size).clip(RoundedCornerShape(size * 0.28f)))
}

@Composable
fun BloomIconButton(
    icon: ImageVector, contentDescription: String?, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, filled: Boolean = true, tint: Color = MaterialTheme.colorScheme.onSurface, size: Dp = 40.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val settings = LocalSettings.current
    Box(
        modifier.size(size).pressBounce(interaction, 0.86f).clip(CircleShape)
            .background(if (filled) Bloom.colors.field else Color.Transparent)
            .clickable(interaction, ripple(bounded = true), enabled = enabled, role = Role.Button) {
                if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription, Modifier.size(size * 0.5f), tint = if (enabled) tint else tint.copy(alpha = 0.38f)) }
}

/** Large editorial title with round actions; back is a round button (Folio TopBar). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TopBand(title: String) {
    val move = if (LocalSettings.current.animations) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier
    val dot = MaterialTheme.colorScheme.primary
    val words = androidx.compose.ui.text.buildAnnotatedString {
        repeat(8) {
            for (w in listOf(title.uppercase(), "BLOOMCODE")) {
                append(w)
                pushStyle(androidx.compose.ui.text.SpanStyle(color = dot)); append("     •     "); pop()
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        androidx.compose.material3.HorizontalDivider(color = Bloom.colors.chromeOutline)
        Text(words, Modifier.fillMaxWidth().then(move).padding(vertical = 10.dp), color = Bloom.colors.muted,
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp), maxLines = 1, softWrap = false)
        androidx.compose.material3.HorizontalDivider(color = Bloom.colors.chromeOutline)
    }
}

@Composable
fun BloomTopBar(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val band = onBack == null && LocalUiStyle.current == AppUiStyle.NEW
    Column {
    Row(
        modifier.fillMaxWidth().statusBarsPadding()
            .padding(start = if (onBack == null) 20.dp else 12.dp, end = 14.dp, top = 10.dp, bottom = 10.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) { BloomIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack); Spacer(Modifier.width(12.dp)) }
        else { BloomLogo(30.dp); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.Center) {
            Text(title, style = if (band) MaterialTheme.typography.displaySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold) else if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                AnimatedContent(subtitle, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "subtitle") { s ->
                    Text(s, style = if (band) MaterialTheme.typography.labelMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, letterSpacing = 0.sp) else MaterialTheme.typography.labelMedium, color = Bloom.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
    if (band) TopBand(title)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null, mood: BloomMood? = null) {
    Column(
        modifier.fillMaxSize().padding(horizontal = 36.dp).revealOnAppear(title),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (mood != null) BloomSpot(mood, size = 132.dp) else Box(Modifier.size(80.dp).clip(CircleShape).background(Bloom.colors.field).hairline(CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(34.dp), tint = Bloom.colors.muted)
        }
        Spacer(Modifier.height(if (mood != null) 4.dp else 20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) { Spacer(Modifier.height(24.dp)); BloomButton(actionLabel, onAction) }
    }
}

/** Skeleton rows that only appear if loading takes longer than a moment, so fast loads never flash. Replaces a spinner: the layout is already there. */
@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(220); show = true }
    Column(modifier.fillMaxSize().clipToBounds().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedVisibility(show, enter = fadeIn(tween(240))) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(6) { i -> Skeleton(true, Modifier.fillMaxWidth(if (i % 3 == 2) 0.7f else 1f), 56.dp) { } }
            }
        }
    }
}

@Composable
fun BloomButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, secondary: Boolean = false, destructive: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val settings = LocalSettings.current
    val newUi = LocalUiStyle.current == AppUiStyle.NEW
    // New UI primary CTA: high-contrast pill (white on black in dark themes).
    val bg = when { newUi && !secondary && !destructive -> MaterialTheme.colorScheme.onSurface; destructive -> MaterialTheme.colorScheme.error; secondary -> if (newUi) Color.Transparent else Bloom.colors.field; else -> MaterialTheme.colorScheme.primary }
    val fg = when { newUi && !secondary && !destructive -> MaterialTheme.colorScheme.surface; destructive -> MaterialTheme.colorScheme.surface; secondary -> MaterialTheme.colorScheme.onSurface; else -> MaterialTheme.colorScheme.onPrimary }
    val new = !newUi // the raised 3D edge is Old UI only
    val down by interaction.collectIsPressedAsState()
    val drop by animateDpAsState(if (down && settings.animations) 4.dp else 0.dp, tween(70), label = "drop")
    val edge = androidx.compose.ui.graphics.lerp(bg, Color.Black, 0.28f)
    Button(
        onClick = {
            if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }, enabled = enabled, interactionSource = interaction,
        modifier = if (!new || !enabled) modifier.heightIn(min = if (newUi) 56.dp else 48.dp).pressBounce(interaction, 0.94f) else modifier.padding(bottom = 4.dp).heightIn(min = 48.dp)
            .graphicsLayer { translationY = drop.toPx() }
            .drawBehind {
                val inset = 4.dp.toPx() // Material adds touch padding around the 40-48dp pill
                val d = 4.dp.toPx() - drop.toPx()
                drawRoundRect(edge, androidx.compose.ui.geometry.Offset(0f, d), androidx.compose.ui.geometry.Size(size.width, size.height), androidx.compose.ui.geometry.CornerRadius(inset * 6))
            }, shape = BloomShape.pill,
        border = if (newUi && secondary) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)) else null,
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg, disabledContainerColor = Bloom.colors.field, disabledContentColor = Bloom.colors.placeholder),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun BloomChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: ImageVector? = null) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val settings = LocalSettings.current
    val newUi = LocalUiStyle.current == AppUiStyle.NEW
    val on = if (newUi) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(if (selected) on else if (newUi) Color.Transparent else Bloom.colors.field, tween(if (settings.animations) 200 else 0), label = "chipBg")
    val fg by animateColorAsState(if (!selected) MaterialTheme.colorScheme.onSurface else if (newUi) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onPrimary, tween(if (settings.animations) 200 else 0), label = "chipFg")
    Row(
        modifier.pressBounce(interaction, if (newUi) 0.94f else 0.92f).clip(BloomShape.pill).background(bg).hairline(BloomShape.pill)
            .clickable(interaction, ripple(), role = Role.Tab) {
                if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }.padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { Icon(leading, null, Modifier.size(16.dp), tint = fg); Spacer(Modifier.width(6.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

@Composable
fun BloomTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "", label: String? = null,
    singleLine: Boolean = true, secret: Boolean = false, keyboardType: KeyboardType = KeyboardType.Text, imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {}, leading: ImageVector? = null, error: Boolean = false, minLines: Int = 1, focusRequester: FocusRequester? = null,
    monospace: Boolean = false, fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val container by animateColorAsState(if (focused) Bloom.colors.fieldFocused else Bloom.colors.field, tween(200), label = "field")
    TextField(
        value = value, onValueChange = onValueChange, singleLine = singleLine, minLines = minLines,
        label = label?.let { { Text(it) } },
        placeholder = { Text(placeholder, color = Bloom.colors.placeholder) },
        leadingIcon = leading?.let { { Icon(it, null, tint = Bloom.colors.muted) } },
        isError = error,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        textStyle = if (monospace) MaterialTheme.typography.bodyMedium.copy(fontFamily = fontFamily ?: androidx.compose.ui.text.font.FontFamily.Monospace) else MaterialTheme.typography.bodyLarge,
        modifier = modifier.fillMaxWidth().heightIn(min = if (LocalUiStyle.current == AppUiStyle.NEW) 60.dp else 52.dp).onFocusChanged { focused = it.isFocused }.let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
        shape = if (singleLine) BloomShape.pill else BloomShape.card,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent, cursorColor = MaterialTheme.colorScheme.primary, focusedContainerColor = container, unfocusedContainerColor = container, errorContainerColor = container,
        ),
        keyboardOptions = KeyboardOptions(imeAction = imeAction, keyboardType = if (secret) KeyboardType.Password else keyboardType, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { onImeAction() }, onSearch = { onImeAction() }, onGo = { onImeAction() }, onNext = { onImeAction() }),
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false, extra: (@Composable () -> Unit)? = null) {
    BloomAlert(
        onDismissRequest = onDismiss, shape = BloomShape.cardLarge, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(text, style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted); extra?.invoke()
                // Destructive actions are confirmed by holding the button, so a stray tap cannot delete anything.
                if (destructive) HoldToConfirmButton("Hold to $confirmLabel".replaceFirstChar { it.uppercase() }, onConfirm, Modifier.padding(top = 16.dp))
            }
        },
        confirmButton = { if (!destructive) TextButton(onClick = onConfirm, shape = BloomShape.pill) { Text(confirmLabel, color = MaterialTheme.colorScheme.onSurface) } },
        dismissButton = { TextButton(onClick = onDismiss, shape = BloomShape.pill) { Text("Cancel", color = Bloom.colors.muted) } },
    )
}

/** Three-way dialog for unsaved changes. */
@Composable
fun UnsavedDialog(name: String, onSave: () -> Unit, onDiscard: () -> Unit, onCancel: () -> Unit) {
    BloomAlert(
        onDismissRequest = onCancel, shape = BloomShape.cardLarge, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Unsaved changes", style = MaterialTheme.typography.titleLarge) },
        text = { Text("\"$name\" has changes that are not saved.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted) },
        confirmButton = { TextButton(onClick = onSave, shape = BloomShape.pill) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = onCancel, shape = BloomShape.pill) { Text("Cancel", color = Bloom.colors.muted) }
                TextButton(onClick = onDiscard, shape = BloomShape.pill) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            }
        },
    )
}

/** Text prompt. [validate] returns an error message to keep the dialog open, or null to accept. */
@Composable
fun InputDialog(
    title: String, initial: String, confirmLabel: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit,
    placeholder: String = "Name", message: String? = null, secret: Boolean = false, validate: (String) -> String? = { null },
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun submit() { val e = validate(text.trim()); if (e == null) onConfirm(text.trim()) else error = e }
    BloomAlert(
        onDismissRequest = onDismiss, shape = BloomShape.cardLarge, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                if (message != null) { Text(message, style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted); Spacer(Modifier.height(12.dp)) }
                BloomTextField(text, { text = it; error = null }, placeholder = placeholder, secret = secret, error = error != null, onImeAction = ::submit, focusRequester = focus)
                AnimatedVisibility(error != null) { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 16.dp, top = 6.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = ::submit, shape = BloomShape.pill) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss, shape = BloomShape.pill) { Text("Cancel", color = Bloom.colors.muted) } },
    )
}

@Composable
fun BloomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (LocalUiStyle.current == AppUiStyle.NEW) StackedSheet(onDismiss, content)
    else ModalBottomSheet(
        onDismissRequest = onDismiss, shape = BloomShape.sheet, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp).clip(BloomShape.pill).background(Bloom.colors.placeholder.copy(alpha = 0.5f))) },
        content = content,
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val newUi = LocalUiStyle.current == AppUiStyle.NEW
    Text(text, modifier.padding(start = 24.dp, end = 24.dp, top = if (newUi) 20.dp else 14.dp, bottom = if (newUi) 8.dp else 6.dp),
        style = if (newUi) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge, color = if (newUi) MaterialTheme.colorScheme.primary else Bloom.colors.muted)
}

@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(BloomShape.cardLarge).background(Bloom.colors.field).hairline(BloomShape.cardLarge).padding(vertical = 4.dp), content = content)
}

/** iOS system colours for the square behind a row icon, stable per row title. */
private fun iosTint(title: String, destructive: Boolean): Color =
    if (destructive) Color(0xFFFF3B30)
    else listOf(0xFF007AFF, 0xFF34C759, 0xFFFF9500, 0xFFAF52DE, 0xFFFF2D55, 0xFF5856D6, 0xFF8E8E93)
        .let { Color(it[title.hashCode().mod(it.size)]) }

@Composable
fun SettingsRow(icon: ImageVector, title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null, destructive: Boolean = false) {
    val haptic = LocalHapticFeedback.current
    val settings = LocalSettings.current
    val newUi = LocalUiStyle.current == AppUiStyle.NEW
    Row(
        modifier.fillMaxWidth().padding(horizontal = 6.dp).clip(RoundedCornerShape(22.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button) {
                if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            } else Modifier)
            .padding(horizontal = 10.dp, vertical = if (newUi) 14.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) leading()
        else if (newUi) Box(Modifier.size(44.dp).clip(BloomShape.pill).background(Bloom.colors.tileHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
        else Box(Modifier.size(if (BloomShape.ios) 30.dp else 36.dp).clip(RoundedCornerShape(if (BloomShape.ios) 7.dp else 12.dp)).background(if (LocalUiStyle.current == AppUiStyle.NEW) iosTint(title, destructive) else Bloom.colors.tileHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (destructive && !BloomShape.ios) MaterialTheme.colorScheme.error else if (LocalUiStyle.current == AppUiStyle.NEW) Color.White else MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
        }
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
    }
}

@Composable
fun BloomSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) = SquashSwitch(checked, onChange, enabled)

@Composable
fun SwitchRow(icon: ImageVector, title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    SettingsRow(icon, title, subtitle, onClick = if (enabled) ({ onChange(!checked) }) else null, trailing = { BloomSwitch(checked, onChange, enabled) })
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = Bloom.colors.muted) {
    Text(text, modifier.clip(RoundedCornerShape(8.dp)).background(Bloom.colors.tileHigh).padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = color)
}

/** Small coloured mark for a language (HT, JS, PY...). Replaces the generic code icon so languages are recognisable. */
@Composable
fun LangBadge(lang: Language, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    // Real artwork: bundled icons, or any res/drawable-nodpi/lang_<name>.png added later (lang_kotlin.png, lang_html.png...).
    val context = androidx.compose.ui.platform.LocalContext.current
    val art = when (lang) {
        Language.PYTHON -> com.bloomcode.ide.R.drawable.forge_lang_py
        Language.JAVASCRIPT -> com.bloomcode.ide.R.drawable.forge_lang_js
        Language.TYPESCRIPT -> com.bloomcode.ide.R.drawable.forge_lang_ts
        else -> remember(lang) { context.resources.getIdentifier("lang_" + lang.name.lowercase(), "drawable", context.packageName) }
    }
    if (art != 0) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(art), lang.label, modifier.size(size).clip(RoundedCornerShape(size * 0.23f)), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        return
    }
    val fg = if (lang == Language.JAVASCRIPT) Color(0xFF1A1A1A) else Color.White
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Color(lang.badgeColor)), contentAlignment = Alignment.Center) {
        Text(lang.badge, color = fg, fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
