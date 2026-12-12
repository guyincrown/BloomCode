@file:OptIn(ExperimentalLayoutApi::class)

package com.bloomcode.ide.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.data.AppSettings
import com.bloomcode.ide.editor.*
import com.bloomcode.ide.ui.components.Tag
import com.bloomcode.ide.ui.components.pressBounce
import com.bloomcode.ide.ui.theme.*
import kotlinx.coroutines.delay

/** Remembers the last highlighted text so selection-only changes never re-lex the file. */
class HighlightCache {
    private var text: String? = null
    private var lang: Language? = null
    private var dark = true
    private var result = AnnotatedString("")

    fun get(t: String, l: Language, d: Boolean): AnnotatedString {
        if (t == text && l == lang && d == dark) return result
        val spans = Highlighter.highlight(t, l)
        result = if (spans.isEmpty()) AnnotatedString(t) else buildAnnotatedString {
            append(t)
            for (s in spans) if (s.end <= t.length && s.start < s.end) addStyle(SpanStyle(color = syntaxColor(s.kind, d)), s.start, s.end)
        }
        text = t; lang = l; dark = d
        return result
    }
}

@Composable
fun CodeEditor(of: OpenFile, vm: IdeViewModel, settings: AppSettings, focus: FocusRequester, modifier: Modifier = Modifier) {
    val dark = LocalIsDark.current
    val colors = Bloom.colors
    val density = LocalDensity.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val family = remember(settings.editorFont, settings.customFontPath) { editorFontFamily(settings) }
    val lineHeightSp = (settings.fontSize * 1.5f).sp
    val style = remember(family, settings.fontSize, onSurface) { TextStyle(color = onSurface, fontFamily = family, fontSize = settings.fontSize.sp, lineHeight = lineHeightSp, letterSpacing = 0.sp) }
    val cache = remember { HighlightCache() }
    val transformation = remember(of.language, dark) {
        VisualTransformation { t -> TransformedText(cache.get(t.text, of.language, dark), OffsetMapping.Identity) }
    }
    var layout by remember(of) { mutableStateOf<TextLayoutResult?>(null) }
    var viewport by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val value = of.value
    val text = value.text
    val tooLarge = text.length > Highlighter.MAX_CHARS

    val lineStarts = remember(of.rev, of.file) {
        val out = ArrayList<Int>(); out.add(0)
        for (i in text.indices) if (text[i] == '\n') out.add(i + 1)
        out.toIntArray()
    }

    val numPaint = remember(settings.fontSize) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.RIGHT; textSize = with(density) { (settings.fontSize * 0.86f).sp.toPx() } }
    }
    val digits = lineStarts.size.toString().length.coerceAtLeast(2)
    val gutterWidth = with(density) { (numPaint.measureText("0") * digits).toDp() + 22.dp }
    val textHeightDp = with(density) { (layout?.size?.height ?: 0).toDp() }
    val viewportDp = with(density) { viewport.height.toDp() }
    val viewportWidthDp = with(density) { viewport.width.toDp() }
    val gutterColor = colors.gutter.toArgb()
    val gutterActive = onSurface.toArgb()

    // Keep the caret visible after programmatic edits (find, undo, format, completion).
    LaunchedEffect(of.revealTick) {
        if (of.revealTick == 0) return@LaunchedEffect
        delay(32)
        val l = layout ?: return@LaunchedEffect
        val caret = of.value.selection.start.coerceIn(0, of.value.text.length)
        val line = l.getLineForOffset(caret)
        val top = l.getLineTop(line); val bottom = l.getLineBottom(line)
        val sc = of.scroll
        if (top < sc.value) sc.animateScrollTo((top - viewport.height / 3f).toInt().coerceAtLeast(0))
        else if (bottom > sc.value + viewport.height) sc.animateScrollTo((bottom - viewport.height * 2f / 3f).toInt().coerceAtLeast(0))
    }

    Box(modifier.fillMaxSize().background(colors.editorBg).onSizeChanged { viewport = it }) {
        Row(Modifier.fillMaxSize().verticalScroll(of.scroll).heightIn(min = viewportDp)) {
            if (settings.lineNumbers) {
                androidx.compose.foundation.Canvas(Modifier.width(gutterWidth).height(maxOf(textHeightDp, viewportDp))) {
                    val l = layout ?: return@Canvas
                    val topY = of.scroll.value.toFloat().coerceAtLeast(0f)
                    val firstV = l.getLineForVerticalPosition(topY)
                    val lastV = l.getLineForVerticalPosition(topY + viewport.height)
                    val caretLine = l.getLineForOffset(of.value.selection.start.coerceIn(0, of.value.text.length))
                    val caretLogical = java.util.Arrays.binarySearch(lineStarts, l.getLineStart(caretLine)).let { if (it >= 0) it else -it - 2 }
                    val x = size.width - 10.dp.toPx()
                    drawIntoCanvas { canvas ->
                        for (v in firstV..lastV.coerceAtMost(l.lineCount - 1)) {
                            val start = l.getLineStart(v)
                            if (start != 0 && start - 1 < text.length && text[start - 1] != '\n') continue  // wrapped continuation
                            val idx = java.util.Arrays.binarySearch(lineStarts, start).let { if (it >= 0) it else -it - 2 }
                            numPaint.color = if (idx == caretLogical) gutterActive else gutterColor
                            canvas.nativeCanvas.drawText((idx + 1).toString(), x, l.getLineBaseline(v), numPaint)
                        }
                    }
                }
            }
            val scrollMod = if (settings.wordWrap) Modifier else Modifier.horizontalScroll(of.hScroll)
            Box(Modifier.weight(1f).then(scrollMod)) {
                BasicTextField(
                    value = value,
                    onValueChange = { vm.onEdit(of, it) },
                    textStyle = style,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    visualTransformation = if (tooLarge || !of.language.highlighted) VisualTransformation.None else transformation,
                    softWrap = settings.wordWrap,
                    onTextLayout = { layout = it },
                    modifier = Modifier.widthIn(min = (viewportWidthDp - gutterWidth).coerceAtLeast(0.dp)).heightIn(min = viewportDp)
                        .padding(start = 4.dp, end = 12.dp)
                        .focusRequester(focus)
                        .editorShortcuts(of, vm, settings)
                        .drawBehind { drawEditorOverlays(of, vm, layout, colors, settings, viewport.height) },
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEditorOverlays(of: OpenFile, vm: IdeViewModel, l: TextLayoutResult?, c: BloomColors, s: AppSettings, viewportH: Int) {
    l ?: return
    val v = of.value
    val t = v.text
    val pad = 4.dp.toPx()
    val top = of.scroll.value.toFloat()
    val firstV = l.getLineForVerticalPosition(top.coerceAtLeast(0f))
    val lastV = l.getLineForVerticalPosition(top + viewportH).coerceAtMost(l.lineCount - 1)
    val visStart = l.getLineStart(firstV); val visEnd = l.getLineEnd(lastV)

    // current logical line
    if (s.highlightLine && v.selection.collapsed) {
        val caret = v.selection.start.coerceIn(0, t.length)
        val a = l.getLineForOffset(EditorEngine.lineStart(t, caret)); val b = l.getLineForOffset(EditorEngine.lineEnd(t, caret))
        val y0 = l.getLineTop(a); val y1 = l.getLineBottom(b)
        drawRect(c.currentLine, Offset(-pad, y0), Size(size.width + pad * 2, y1 - y0))
    }
    // find matches
    val f = vm.find
    if (f.visible && f.matches.isNotEmpty()) {
        for ((i, m) in f.matches.withIndex()) {
            if (m.last < visStart) continue
            if (m.first > visEnd) break
            val end = (m.last + 1).coerceAtMost(t.length)
            if (m.first >= end) continue
            drawPath(l.getPathForRange(m.first, end), if (i == f.index) c.matchCurrent else c.match)
        }
    }
    // matching bracket
    if (v.selection.collapsed && t.length < 400_000) {
        val p = EditorEngine.bracketAtCaret(t, v.selection.start)
        if (p >= 0) {
            val q = EditorEngine.matchBracket(t, p)
            if (q >= 0) for (o in intArrayOf(p, q)) if (o in 0 until t.length) {
                val r = l.getBoundingBox(o)
                drawRect(c.bracket, Offset(r.left, r.top), Size(r.width.coerceAtLeast(6f), r.height))
            }
        }
    }
}

/** Hardware-keyboard shortcuts. Touch users get the same actions from the toolbar and symbol bar. */
private fun Modifier.editorShortcuts(of: OpenFile, vm: IdeViewModel, s: AppSettings): Modifier = onPreviewKeyEvent { e ->
    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when {
        e.key == Key.Tab && !e.isCtrlPressed -> {
            val st = of.state()
            if (st.collapsed && !e.isShiftPressed) insertAtCaret(vm, of, s.indentUnit)
            else vm.applyEdit(of, EditorEngine.indentSelection(st, s.indentUnit, e.isShiftPressed))
            true
        }
        e.isCtrlPressed && e.key == Key.S -> { vm.save(of); true }
        e.isCtrlPressed && e.key == Key.Z -> { if (e.isShiftPressed) vm.redo(of) else vm.undo(of); true }
        e.isCtrlPressed && e.key == Key.Y -> { vm.redo(of); true }
        e.isCtrlPressed && e.key == Key.F -> { vm.openFind(false); true }
        e.isCtrlPressed && e.key == Key.H -> { vm.openFind(true); true }
        e.isCtrlPressed && e.key == Key.Slash -> { vm.applyEdit(of, EditorEngine.toggleComment(of.state(), of.language)); true }
        else -> false
    }
}

/** Inserts [text] at the caret (replacing a selection) and puts the caret [back] characters from the end. */
fun insertAtCaret(vm: IdeViewModel, of: OpenFile, text: String, back: Int = 0) {
    val st = of.state()
    val a = minOf(st.selStart, st.selEnd); val b = maxOf(st.selStart, st.selEnd)
    val nt = st.text.substring(0, a) + text + st.text.substring(b)
    vm.applyEdit(of, EditState(nt, a + text.length - back))
}

private val symbolKeys = listOf("{}" to 1, "()" to 1, "[]" to 1, "<>" to 1, "\"\"" to 1, "'" to 0, "`" to 0, ";" to 0, ":" to 0, "=" to 0, "/" to 0, "\\" to 0, "|" to 0, "&" to 0, "!" to 0, "_" to 0, "#" to 0, "$" to 0, "%" to 0, "*" to 0, "+" to 0, "-" to 0, "." to 0, "," to 0, "?" to 0)

@Composable
fun SymbolBar(of: OpenFile, vm: IdeViewModel, settings: AppSettings) {
    val colors = Bloom.colors
    Row(Modifier.fillMaxWidth().background(colors.field).horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SymbolKey("Tab", wide = true) { insertAtCaret(vm, of, settings.indentUnit) }
        for ((s, back) in symbolKeys) SymbolKey(if (s.length == 2 && s != "\"\"") s else s) {
            if (back == 1 && !settings.autoClose) insertAtCaret(vm, of, s.substring(0, 1)) else insertAtCaret(vm, of, s, back)
        }
    }
}

@Composable
private fun SymbolKey(label: String, wide: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.height(36.dp).widthIn(min = if (wide) 52.dp else 38.dp).pressBounce(interaction, 0.9f).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .background(Bloom.colors.tileHigh).clickable(interaction, androidx.compose.material3.ripple(), onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)) }
}

@Composable
fun SuggestionStrip(of: OpenFile, vm: IdeViewModel) {
    val v = of.value
    val result = remember(of.rev, v.selection.start, of.language) {
        if (!v.selection.collapsed) Completion.Result("", emptyList()) else Completion.suggest(v.text, v.selection.start, of.language)
    }
    if (result.items.isEmpty()) return
    Row(Modifier.fillMaxWidth().background(Bloom.colors.field).horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (s in result.items) {
            val interaction = remember { MutableInteractionSource() }
            Row(
                Modifier.height(36.dp).pressBounce(interaction, 0.92f).clip(BloomShape.pill).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                    .clickable(interaction, androidx.compose.material3.ripple()) { vm.applySuggestion(of, result.prefix, s) }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(s.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                Text(s.detail, style = MaterialTheme.typography.labelSmall, color = Bloom.colors.muted, maxLines = 1)
            }
        }
    }
}
