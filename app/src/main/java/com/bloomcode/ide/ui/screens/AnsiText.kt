package com.bloomcode.ide.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private val Escape = Regex("\u001B\\[([0-9;]*)m|\u001B\\[[0-9;?]*[ -/]*[@-~]|\u001B")

private val Base = listOf(
    0xFF6E7681, 0xFFE5534B, 0xFF3FB950, 0xFFD29922, 0xFF4C8EDA, 0xFFB76BD9, 0xFF2BB3C0, 0xFF9AA4AE,
    0xFF8B949E, 0xFFFF7B72, 0xFF56D364, 0xFFE3B341, 0xFF79C0FF, 0xFFD2A8FF, 0xFF56D4DD, 0xFFB1BAC4,
).map { Color(it) }

private fun indexed(n: Int): Color = when {
    n < 16 -> Base[n.coerceAtLeast(0)]
    n < 232 -> {
        val v = n - 16
        fun level(x: Int) = if (x == 0) 0 else 55 + x * 40
        Color(level(v / 36), level(v / 6 % 6), level(v % 6))
    }
    else -> (8 + (n.coerceAtMost(255) - 232) * 10).let { Color(it, it, it) }
}

/** Turns terminal colour codes into styled text. Other escape codes are dropped. */
fun ansiText(raw: String): AnnotatedString = buildAnnotatedString {
    var color = Color.Unspecified
    var bold = false
    var last = 0
    fun emit(end: Int) {
        if (end <= last) return
        withStyle(SpanStyle(color = color, fontWeight = if (bold) FontWeight.Bold else null)) { append(raw.substring(last, end)) }
    }
    for (m in Escape.findAll(raw)) {
        emit(m.range.first)
        last = m.range.last + 1
        if (!m.value.endsWith("m")) continue
        val codes = m.groupValues[1].split(';').map { it.toIntOrNull() ?: 0 }
        var i = 0
        while (i < codes.size) {
            when (val c = codes[i]) {
                0 -> { color = Color.Unspecified; bold = false }
                1 -> bold = true
                22 -> bold = false
                in 30..37 -> color = Base[c - 30]
                in 90..97 -> color = Base[c - 90 + 8]
                39 -> color = Color.Unspecified
                38, 48 -> {
                    val kind = codes.getOrNull(i + 1)
                    if (kind == 5) {
                        if (c == 38) color = indexed(codes.getOrElse(i + 2) { 7 })
                        i += 2
                    } else if (kind == 2) {
                        if (c == 38) color = Color(
                            codes.getOrElse(i + 2) { 0 }.coerceIn(0, 255),
                            codes.getOrElse(i + 3) { 0 }.coerceIn(0, 255),
                            codes.getOrElse(i + 4) { 0 }.coerceIn(0, 255),
                        )
                        i += 4
                    }
                }
            }
            i++
        }
    }
    emit(raw.length)
}
