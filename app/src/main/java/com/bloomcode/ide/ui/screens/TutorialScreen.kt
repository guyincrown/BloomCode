package com.bloomcode.ide.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.components.BloomButton
import com.bloomcode.ide.ui.components.BloomMascot
import com.bloomcode.ide.ui.components.BloomMood
import com.bloomcode.ide.ui.theme.BloomShape
import com.bloomcode.ide.ui.components.NavBarHeight
import com.bloomcode.ide.ui.theme.Bloom
import kotlinx.coroutines.flow.MutableStateFlow

/** Lets any screen (Settings > App tour) ask AppRoot to replay the tour. */
object TourState {
    val request = MutableStateFlow(false)
    fun replay() { request.value = true }
}

private class TourStep(val tab: String, val mood: BloomMood, val title: String, val body: String)

/** One entry per bubble. Several steps can sit on the same page; the real page is shown behind the tour each time. */
private val Tour = listOf(
    TourStep("projects", BloomMood.Wave, "Hi, I'm Bloom!", "Welcome to BloomCode. I'll walk you through every page, one by one. Tap Next, or Skip if you'd rather explore yourself."),
    TourStep("projects", BloomMood.Present, "Projects", "This is home base. Create a new project from a template or open an existing one. Everything stays on your phone."),
    TourStep("code", BloomMood.Talk, "Code", "Your editor. Open files from the file tree, type with syntax highlighting, and use the symbol bar for brackets and quotes."),
    TourStep("code", BloomMood.Present, "Run and Preview", "Hit Run to execute a script in the Terminal, or Preview to open a web page right inside the app. Don't forget to save!"),
    TourStep("terminal", BloomMood.Think, "Terminal", "A built-in terminal that opens in your project folder. Commands you use often can be saved so you never retype them."),
    TourStep("git", BloomMood.Nod, "Git", "Check your changes, commit, pull and push from here. It shows how many commits you're ahead or behind. Set your name and email in Settings first."),
    TourStep("hub", BloomMood.Talk, "Hub", "Your GitHub home. Sign in to browse your repositories, watch Actions runs, manage Pages and releases, and edit files on the remote."),
    TourStep("settings", BloomMood.Present, "Settings", "Make BloomCode yours: theme, accent colour, editor font and options, and language icons."),
    TourStep("settings", BloomMood.Wink, "Profile and Discord", "Back up your profile to your own Google Drive, and show what you're building with Discord Rich Presence. Both are optional."),
    TourStep("projects", BloomMood.Wave, "You're ready!", "That's everything. Create your first project and start coding. You can replay this tour any time from Settings > About > App tour."),
)

/**
 * Guided tour led by Bloom. It runs on top of the real app: each step switches to the page it talks about ([onTab]),
 * dims the rest, ringed around that page's tab in the nav bar, and shows Bloom with a speech cloud and a Next button.
 * [onDone] fires for Skip, the last step and the back button alike.
 */
@Composable
fun TutorialOverlay(tabKeys: List<String>, navBottom: Dp, onTab: (String) -> Unit, onDone: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val step = Tour[index]
    val last = index == Tour.lastIndex
    LaunchedEffect(index) { onTab(step.tab) }
    BackHandler { onDone() }
    val voice = com.bloomcode.ide.ui.components.rememberBloomVoice()
    var muted by remember { mutableStateOf(false) }
    LaunchedEffect(index, muted, voice.ready) {
        if (muted) voice.stop() else voice.say("${step.title}. ${step.body}")
    }

    val accent = MaterialTheme.colorScheme.primary
    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    val tabIndex = tabKeys.indexOf(step.tab)

    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val navSidePad = 20.dp
        val slotW = (maxWidth - navSidePad * 2) / tabKeys.size
        val ringBottom = navBottom + 8.dp
        // Dim scrim with a hole over the current tab. It also swallows every touch, so the page behind can't be poked mid-tour.
        Canvas(
            Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            drawRect(Color.Black.copy(alpha = 0.82f))
            if (tabIndex >= 0) {
                val h = if (newUi) 60.dp.toPx() else NavBarHeight.toPx() - 16.dp.toPx()
                val w = if (newUi) size.width / tabKeys.size else slotW.toPx() - 8.dp.toPx()
                val top = if (newUi) size.height - navBottom.toPx() - 4.dp.toPx() - h else size.height - ringBottom.toPx() - NavBarHeight.toPx() + 8.dp.toPx()
                val left = if (newUi) w * tabIndex else navSidePad.toPx() + slotW.toPx() * tabIndex + 4.dp.toPx()
                drawRoundRect(Color.Black, Offset(left, top), Size(w, h), CornerRadius(h / 2), blendMode = BlendMode.Clear)
                val grow = 3.dp.toPx() * pulse
                drawRoundRect(accent, Offset(left - grow, top - grow), Size(w + grow * 2, h + grow * 2), CornerRadius(if (newUi) 14.dp.toPx() else h / 2 + grow), style = Stroke(2.5.dp.toPx()))
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(bottom = navBottom + NavBarHeight + 28.dp).padding(horizontal = 16.dp),
        ) {
            // Bloom, bottom-left of the cloud, in a different mood for each step.
            BloomMascot(Modifier.padding(start = 8.dp), size = 118.dp, mood = step.mood, calm = true, talking = voice.speaking)
            Spacer(Modifier.height(6.dp))
            Cloud(accent) {
                AnimatedContent(index, transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(120)) }, label = "bubble") { i ->
                    val s = Tour[i]
                    Column(Modifier.fillMaxWidth()) {
                        if (newUi) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Tour.indices.forEach { n -> Box(Modifier.weight(1f).height(4.dp).clip(BloomShape.pill).background(if (n <= i) Color(0xFFFF5C8A) else Bloom.colors.tileHigh)) }
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                        Text(s.title, style = if (newUi) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(s.body, style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            // Next sits right under the cloud; Skip stays within thumb reach on the left.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!last) Text(
                    "Skip", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(BloomShape.pill).clickable(remember { MutableInteractionSource() }, null) { onDone() }.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.IconButton(onClick = { muted = !muted }) {
                    androidx.compose.material3.Icon(
                        if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        if (muted) "Turn voice on" else "Turn voice off", tint = Color.White,
                    )
                }
                Text("${index + 1} / ${Tour.size}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(12.dp))
                BloomButton(if (last) "Start coding" else "Next", { if (last) onDone() else index++ }, icon = if (last) Icons.Rounded.Check else null)
            }
        }
    }
}

/** Speech cloud: rounded card with a tail pointing up at Bloom. */
@Composable
private fun Cloud(accent: Color, content: @Composable () -> Unit) {
    val newUi = com.bloomcode.ide.ui.theme.LocalUiStyle.current == com.bloomcode.ide.data.AppUiStyle.NEW
    val fill = if (newUi) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val edge = if (newUi) Bloom.colors.chromeOutline else accent.copy(alpha = 0.35f)
    Box(
        Modifier.fillMaxWidth()
            .drawBehind {
                val tailX = 64.dp.toPx()
                val tail = Path().apply {
                    moveTo(tailX - 12.dp.toPx(), 1f); lineTo(tailX, -14.dp.toPx()); lineTo(tailX + 12.dp.toPx(), 1f); close()
                }
                drawPath(tail, fill)
            }
            .clip(BloomShape.cardLarge).background(fill)
            .border(1.dp, edge, BloomShape.cardLarge)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) { content() }
}
