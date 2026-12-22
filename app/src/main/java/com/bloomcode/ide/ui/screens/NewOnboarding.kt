package com.bloomcode.ide.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.data.Keys
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.*

/** New UI first-run setup. Every choice is saved as it is tapped, so the screen behind it is already the user's. */
@Composable
fun NewOnboarding(vm: IdeViewModel, onDone: () -> Unit) {
    val s = LocalSettings.current
    var page by rememberSaveable { mutableIntStateOf(0) }
    BackHandler { if (page > 0) page-- }
    val titles = listOf("Hey,\nlet’s set up <3", "Pick your\ncolour", "Your\neditor", "How it\nfeels")
    val notes = listOf("four quick steps. change any of it later in settings.", "theme and accent apply right away.", "this preview uses your choices.", "motion and vibration.")
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(Unit) { }
            .systemBarsPadding().padding(24.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (it <= page) Color(0xFFFF5C8A) else Bloom.colors.tileHigh)) }
        }
        AnimatedContent(
            page, Modifier.weight(1f), label = "onboard",
            transitionSpec = {
                if (s.animations) (fadeIn(tween(220)) + slideInHorizontally(BloomMotion.slide()) { it / 5 }) togetherWith fadeOut(tween(100))
                else EnterTransition.None togetherWith ExitTransition.None
            },
        ) { p ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Spacer(Modifier.height(36.dp))
                Text(titles[p], style = MaterialTheme.typography.displaySmall.copy(fontSize = 46.sp, lineHeight = 50.sp))
                Text(notes[p], style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = Bloom.colors.muted)
                Spacer(Modifier.height(10.dp))
                when (p) {
                    0 -> BloomMascot(size = 180.dp, mood = BloomMood.Present)
                    1 -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("System", "Dark", "Light").forEachIndexed { i, n -> BloomChip(n, s.themeMode == i, { vm.set(Keys.themeMode, i) }) }
                        }
                        Accents.indices.chunked(5).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                row.forEach { i ->
                                    val c = if (LocalIsDark.current) Accents[i].dark else Accents[i].light
                                    Box(Modifier.size(52.dp).clip(CircleShape).background(c)
                                        .border(if (s.accent == i) 4.dp else 0.dp, if (s.accent == i) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                        .clickable(onClickLabel = Accents[i].name) { vm.set(Keys.accent, i) })
                                }
                            }
                        }
                    }
                    2 -> {
                        Text("const bot = new Client()\nbot.on('ready', () => console.log('online'))",
                            Modifier.fillMaxWidth().clip(BloomShape.cardLarge).background(Bloom.colors.tile).hairline(BloomShape.cardLarge)
                                .horizontalScroll(rememberScrollState()).padding(20.dp),
                            fontFamily = FontFamily.Monospace, fontSize = s.fontSize.sp, lineHeight = (s.fontSize * 1.6f).sp, softWrap = s.wordWrap)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(12, 14, 16, 18).forEach { n -> BloomChip("$n", s.fontSize == n, { vm.set(Keys.fontSize, n) }) }
                        }
                        Choice("Word wrap", s.wordWrap) { vm.set(Keys.wordWrap, it) }
                        Choice("Symbol bar", s.symbolBar) { vm.set(Keys.symbolBar, it) }
                    }
                    else -> {
                        Choice("Smooth animations", s.animations) { vm.set(Keys.animations, it) }
                        Choice("Haptics", s.haptics) { vm.set(Keys.haptics, it) }
                    }
                }
            }
        }
        BloomButton(if (page == 3) "Start building" else "Next", { if (page == 3) onDone() else page++ }, Modifier.fillMaxWidth())
        TextButton(onDone, Modifier.fillMaxWidth()) { Text("Skip setup", color = Bloom.colors.muted) }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, set: (Boolean) -> Unit) {
    Column {
        HorizontalDivider(color = Bloom.colors.chromeOutline)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            BloomSwitch(on, set)
        }
    }
}
