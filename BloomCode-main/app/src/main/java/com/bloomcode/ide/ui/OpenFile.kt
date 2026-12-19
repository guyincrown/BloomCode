package com.bloomcode.ide.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bloomcode.ide.editor.EditState
import com.bloomcode.ide.editor.Language
import com.bloomcode.ide.editor.UndoStack
import java.io.File

class OpenFile(val file: File, val rel: String, text: String, lang: Language) {
    var value by mutableStateOf(TextFieldValue(text))
    var savedText: String = text
    var dirty by mutableStateOf(false)
    var language by mutableStateOf(lang)
    var rev by mutableIntStateOf(0)
    /** Incremented to ask the editor to scroll the caret into view (find, undo, format). */
    var revealTick by mutableIntStateOf(0)
    val undo = UndoStack()
    val scroll = ScrollState(0)
    val hScroll = ScrollState(0)
    val name: String get() = file.name

    fun state() = EditState(value.text, value.selection.start, value.selection.end)
    fun set(s: EditState) { value = TextFieldValue(s.text, TextRange(s.selStart.coerceIn(0, s.text.length), s.selEnd.coerceIn(0, s.text.length))) }
}

class FindState {
    var visible by mutableStateOf(false)
    var showReplace by mutableStateOf(false)
    var query by mutableStateOf("")
    var replacement by mutableStateOf("")
    var caseSensitive by mutableStateOf(false)
    var regex by mutableStateOf(false)
    var wholeWord by mutableStateOf(false)
    var matches by mutableStateOf<List<IntRange>>(emptyList())
    var index by mutableIntStateOf(0)
    var error by mutableStateOf<String?>(null)
}
