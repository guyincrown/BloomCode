package com.bloomcode.ide.ui.components

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Bloom's voice, using the phone's text-to-speech engine. [speaking] drives the mouth. */
class BloomVoice {
    internal var tts: TextToSpeech? = null
    var ready by mutableStateOf(false)
        internal set
    var speaking by mutableStateOf(false)
        internal set
    @Volatile private var current = ""

    fun say(text: String) {
        if (!ready) return
        current = "bloom-${System.nanoTime()}"
        speaking = false
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, current)
    }

    fun stop() { current = ""; tts?.stop(); speaking = false }

    internal val listener = object : UtteranceProgressListener() {
        override fun onStart(id: String?) { if (id == current) speaking = true }
        override fun onDone(id: String?) { if (id == current) speaking = false }
        @Deprecated("Deprecated in Java")
        override fun onError(id: String?) { if (id == current) speaking = false }
        override fun onStop(id: String?, interrupted: Boolean) { if (id == current) speaking = false }
    }
}

@Composable
fun rememberBloomVoice(): BloomVoice {
    val context = LocalContext.current.applicationContext
    val voice = remember { BloomVoice() }
    DisposableEffect(Unit) {
        voice.tts = TextToSpeech(context) { status ->
            val t = voice.tts
            if (status == TextToSpeech.SUCCESS && t != null) {
                t.language = Locale.US
                t.setPitch(1.15f)
                t.setOnUtteranceProgressListener(voice.listener)
                voice.ready = true
            }
        }
        onDispose { voice.stop(); voice.tts?.shutdown(); voice.tts = null }
    }
    return voice
}
