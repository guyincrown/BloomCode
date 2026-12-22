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
import com.bloomcode.ide.ui.components.hairline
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
import androidx.compose.ui.text.style.LineHeightStyle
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

/** Files above this size are shown through a sliding window of lines so typing never lays out the whole file. */
private const val WINDOW_MIN_CHARS = 60_000
private const val WIN_CHUNK = 100     // window moves in steps of this many lines
private const val WIN_BEFORE = 120    // lines kept above the first visible chunk
private const val WIN_AFTER = 220     // lines kept below the viewport

/** Shows only text[start, end); everything outside collapses to the window edges. */
private class WindowMapping(val start: Int, val end: Int) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int = (offset - start).coerceIn(0, end - start)
    override fun transformedToOriginal(offset: Int): Int = (offset + start).coerceIn(start, end)
}

private fun computeLineStarts(t: String): IntArray {
    var n = 1
    var i = t.indexOf('\n')
    while (i >= 0) { n++; i = t.indexOf('\n', i + 1) }
    val out = IntArray(n)
    var k = 1
    i = t.indexOf('\n')
    while (i >= 0) { out[k++] = i + 1; i = t.indexOf('\n', i + 1) }
    return out
}

private fun lineIndexOf(starts: IntArray, offset: Int): Int {
    val i = java.util.Arrays.binarySearch(starts, offset)
    return if (i >= 0) i else (-i - 2).coerceAtLeast(0)
}

@Composable
fun CodeEditor(of: OpenFile, vm: IdeViewModel, settings: AppSettings, focus: FocusRequester, modifier: Modifier = Modifier) {
    val dark = LocalIsDark.current
    val colors = Bloom.colors
    val density = LocalDensity.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val family = remember(settings.editorFont, settings.customFontPath) { editorFontFamily(settings) }
    val lineHeightSp = (settings.fontSize * 1.5f).sp
    val value = of.value
    val text = value.text
    val windowed = text.length > WINDOW_MIN_CHARS
    val wrap = settings.wordWrap && !windowed
    val tooLarge = !windowed && text.length > Highlighter.MAX_CHARS
    val style = remember(family, settings.fontSize, onSurface, windowed) {
        TextStyle(
            color = onSurface, fontFamily = family, fontSize = settings.fontSize.sp, lineHeight = lineHeightSp, letterSpacing = 0.sp,
            // Uniform line boxes so hidden lines can be replaced by spacers of exactly the right height.
            lineHeightStyle = if (windowed) LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None) else null,
        )
    }
    val cache = remember { HighlightCache() }
    val transformation = remember(of.language, dark) {
        VisualTransformation { t -> TransformedText(cache.get(t.text, of.language, dark), OffsetMapping.Identity) }
    }
    var layout by remember(of) { mutableStateOf<TextLayoutResult?>(null) }
    var viewport by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    val lineStarts = remember(text) { computeLineStarts(text) }
    val totalLines = lineStarts.size

    // Measured line height (px) of the monospace layout; used to size the spacers that stand in for hidden lines.
    var lhPx by remember(settings.fontSize) { mutableFloatStateOf(0f) }
    val lh = if (lhPx > 0f) lhPx else kotlin.math.ceil(with(density) { lineHeightSp.toPx() })

    // Which block of lines is currently in the layout (windowed mode only).
    val chunk by remember(lh, windowed) { derivedStateOf { if (windowed && lh > 0f) (of.scroll.value / lh).toInt() / WIN_CHUNK else 0 } }
    val viewportLines = if (lh > 0f && viewport.height > 0) (viewport.height / lh).toInt() + 2 else 60
    val winStartLine = if (windowed) minOf(maxOf(0, chunk * WIN_CHUNK - WIN_BEFORE), totalLines - 1) else 0
    val winEndLine = if (windowed) minOf(totalLines, maxOf(winStartLine + 1, chunk * WIN_CHUNK + viewportLines + WIN_AFTER)) else totalLines
    val winStartOff = if (windowed) lineStarts[winStartLine] else 0
    val winEndOff = if (!windowed || winEndLine >= totalLines) text.length else maxOf(winStartOff, lineStarts[winEndLine] - 1)
    val topSpacerPx = if (windowed) winStartLine * lh else 0f
    val bottomSpacerPx = if (windowed) (totalLines - winEndLine) * lh else 0f

    val windowTransformation = remember(of.language, dark, winStartOff, winEndOff) {
        VisualTransformation { t ->
            val full = t.text
            val st = winStartOff.coerceIn(0, full.length)
            val en = winEndOff.coerceIn(st, full.length)
            val slice = full.substring(st, en)
            val shown = if (of.language.highlighted) cache.get(slice, of.language, dark) else AnnotatedString(slice)
            TransformedText(shown, WindowMapping(st, en))
        }
    }

    val numPaint = remember(settings.fontSize) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.RIGHT; textSize = with(density) { (settings.fontSize * 0.86f).sp.toPx() } }
    }
    val digits = totalLines.toString().length.coerceAtLeast(2)
    val gutterWidth = with(density) { (numPaint.measureText("0") * digits).toDp() + 22.dp }
    val contentHeightPx = if (windowed) totalLines * lh else (layout?.size?.height ?: 0).toFloat()
    val textHeightDp = with(density) { contentHeightPx.toDp() }
    val viewportDp = with(density) { viewport.height.toDp() }
    val viewportWidthDp = with(density) { viewport.width.toDp() }
    val gutterColor = colors.gutter.toArgb()
    val gutterActive = onSurface.toArgb()

    // Keep the caret visible after programmatic edits (find, undo, format, completion).
    LaunchedEffect(of.revealTick) {
        if (of.revealTick == 0) return@LaunchedEffect
        delay(32)
        val sc = of.scroll
        val caret = of.value.selection.start.coerceIn(0, of.value.text.length)
        if (windowed) {
            val top = lineIndexOf(lineStarts, caret) * lh
            val bottom = top + lh
            if (top < sc.value || bottom > sc.value + viewport.height) {
                val dest = (top - viewport.height / 3f).toInt().coerceAtLeast(0)
                if (kotlin.math.abs(dest - sc.value) > viewport.height * 3) sc.scrollTo(dest) else sc.animateScrollTo(dest)
            }
            return@LaunchedEffect
        }
        val l = layout ?: return@LaunchedEffect
        val line = l.getLineForOffset(caret)
        val top = l.getLineTop(line); val bottom = l.getLineBottom(line)
        if (top < sc.value) sc.animateScrollTo((top - viewport.height / 3f).toInt().coerceAtLeast(0))
        else if (bottom > sc.value + viewport.height) sc.animateScrollTo((bottom - viewport.height * 2f / 3f).toInt().coerceAtLeast(0))
    }

    val caretInWindow = !windowed || value.selection.start in winStartOff..winEndOff
    val editorField: @Composable () -> Unit = {
        BasicTextField(
            value = value,
            onValueChange = { vm.onEdit(of, it) },
            textStyle = style,
            cursorBrush = if (caretInWindow) SolidColor(MaterialTheme.colorScheme.primary) else SolidColor(androidx.compose.ui.graphics.Color.Transparent),
            visualTransformation = when {
                windowed -> windowTransformation
                tooLarge || !of.language.highlighted -> VisualTransformation.None
                else -> transformation
            },
            onTextLayout = {
                layout = it
                if (windowed && it.lineCount > 2) {
                    val m = it.getLineTop(2) - it.getLineTop(1)
                    if (m > 0f && kotlin.math.abs(m - lhPx) > 0.25f) lhPx = m
                }
            },
            modifier = Modifier.widthIn(min = (viewportWidthDp - gutterWidth).coerceAtLeast(0.dp))
                .then(if (windowed) Modifier else Modifier.heightIn(min = viewportDp))
                .padding(start = 4.dp, end = 12.dp)
                .focusRequester(focus)
                .editorShortcuts(of, vm, settings)
                .drawBehind { drawEditorOverlays(of, vm, layout, colors, settings, viewport.height, winStartOff, if (windowed) winEndOff else Int.MAX_VALUE, topSpacerPx) },
        )
    }

    Box(modifier.fillMaxSize().background(colors.editorBg).onSizeChanged { viewport = it }) {
        Row(Modifier.fillMaxSize().verticalScroll(of.scroll).heightIn(min = viewportDp)) {
            if (settings.lineNumbers) {
                androidx.compose.foundation.Canvas(Modifier.width(gutterWidth).height(maxOf(textHeightDp, viewportDp))) {
                    val topY = of.scroll.value.toFloat().coerceAtLeast(0f)
                    val x = size.width - 10.dp.toPx()
                    if (windowed) {
                        val l = layout
                        val base = if (l != null && l.lineCount > 1) l.getLineBaseline(1) - l.getLineTop(1) else lh * 0.75f
                        val first = (topY / lh).toInt().coerceIn(0, totalLines - 1)
                        val last = ((topY + viewport.height) / lh).toInt().coerceIn(first, totalLines - 1)
                        val caretLogical = lineIndexOf(lineStarts, of.value.selection.start.coerceIn(0, of.value.text.length))
                        drawIntoCanvas { canvas ->
                            for (idx in first..last) {
                                numPaint.color = if (idx == caretLogical) gutterActive else gutterColor
                                canvas.nativeCanvas.drawText((idx + 1).toString(), x, idx * lh + base, numPaint)
                            }
                        }
                        return@Canvas
                    }
                    val l = layout ?: return@Canvas
                    val firstV = l.getLineForVerticalPosition(topY)
                    val lastV = l.getLineForVerticalPosition(topY + viewport.height)
                    val caretLine = l.getLineForOffset(of.value.selection.start.coerceIn(0, of.value.text.length))
                    val caretLogical = java.util.Arrays.binarySearch(lineStarts, l.getLineStart(caretLine)).let { if (it >= 0) it else -it - 2 }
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
            val scrollMod = if (wrap) Modifier else Modifier.horizontalScroll(of.hScroll)
            Box(Modifier.weight(1f).then(scrollMod)) {
                if (windowed) {
                    Column {
                        Spacer(Modifier.height(with(density) { topSpacerPx.toDp() }))
                        editorField()
                        Spacer(Modifier.height(with(density) { bottomSpacerPx.toDp() }))
                    }
                } else editorField()
            }
        }
    }
}

/** [ws]/[we] are the original-text offsets of the visible window (0..MAX when the whole file is laid out). */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEditorOverlays(
    of: OpenFile, vm: IdeViewModel, l: TextLayoutResult?, c: BloomColors, s: AppSettings, viewportH: Int, ws: Int, we: Int, fieldTop: Float,
) {
    l ?: return
    val v = of.value
    val t = v.text
    val pad = 4.dp.toPx()
    val top = of.scroll.value.toFloat() - fieldTop
    val firstV = l.getLineForVerticalPosition(top.coerceAtLeast(0f))
    val lastV = l.getLineForVerticalPosition((top + viewportH).coerceAtLeast(0f)).coerceAtMost(l.lineCount - 1)
    val visStart = l.getLineStart(firstV) + ws; val visEnd = l.getLineEnd(lastV) + ws
    val shownLen = l.layoutInput.text.length

    // current logical line
    if (s.highlightLine && v.selection.collapsed) {
        val caret = v.selection.start.coerceIn(0, t.length)
        if (caret >= ws && caret <= we) {
            val a = l.getLineForOffset((EditorEngine.lineStart(t, caret) - ws).coerceIn(0, shownLen))
            val b = l.getLineForOffset((EditorEngine.lineEnd(t, caret) - ws).coerceIn(0, shownLen))
            val y0 = l.getLineTop(a); val y1 = l.getLineBottom(b)
            drawRect(c.currentLine, Offset(-pad, y0), Size(size.width + pad * 2, y1 - y0))
        }
    }
    // find matches
    val f = vm.find
    if (f.visible && f.matches.isNotEmpty()) {
        for ((i, m) in f.matches.withIndex()) {
            if (m.last < visStart) continue
            if (m.first > visEnd) break
            val from = maxOf(m.first, ws) - ws
            val end = minOf((m.last + 1).coerceAtMost(t.length), we) - ws
            if (from >= end) continue
            drawPath(l.getPathForRange(from, end.coerceAtMost(shownLen)), if (i == f.index) c.matchCurrent else c.match)
        }
    }
    // matching bracket
    if (v.selection.collapsed && t.length < 400_000) {
        val p = EditorEngine.bracketAtCaret(t, v.selection.start)
        if (p >= 0) {
            val q = EditorEngine.matchBracket(t, p)
            if (q >= 0) for (o in intArrayOf(p, q)) if (o in 0 until t.length && o - ws in 0 until shownLen) {
                val r = l.getBoundingBox(o - ws)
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
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val haptics = com.bloomcode.ide.ui.theme.LocalSettings.current.haptics
    val keyShape = if (newUi) BloomShape.pill else androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    Box(
        Modifier.height(36.dp).widthIn(min = if (wide) 52.dp else 38.dp).pressBounce(interaction, if (newUi) 0.94f else 0.9f).clip(keyShape)
            .background(Bloom.colors.tileHigh).hairline(keyShape).clickable(interaction, androidx.compose.material3.ripple()) {
                if (newUi && haptics) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                onClick()
            }.padding(horizontal = 10.dp),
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
                Modifier.height(36.dp).pressBounce(interaction, 0.92f).clip(BloomShape.pill).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)).hairline(BloomShape.pill)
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
