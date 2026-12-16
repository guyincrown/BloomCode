package com.bloomcode.ide.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bloomcode.ide.ui.components.BloomButton
import com.bloomcode.ide.ui.components.BloomMascot
import com.bloomcode.ide.ui.components.revealOnAppear
import com.bloomcode.ide.ui.theme.Bloom
import kotlinx.coroutines.launch

private class TourStep(val icon: ImageVector?, val title: String, val body: String, val tip: String? = null)

private val Tour = listOf(
    TourStep(null, "Hi, I'm Bloom!", "I'll show you around BloomCode in under a minute. You can skip any time, and replay this later from Settings > About."),
    TourStep(Icons.Rounded.Folder, "Projects", "Start here. Create a new project from a template or open an existing one. Your files stay on this phone.", "Zip files can be extracted right from the file tree."),
    TourStep(Icons.Rounded.Code, "Code", "Your editor. Open files from the tree, edit with syntax highlighting and the symbol bar, and save. Use Run for scripts and Preview for web pages.", "Font size, tab size and word wrap can be changed in Settings."),
    TourStep(Icons.Rounded.Terminal, "Terminal", "A built-in terminal for running commands in your project folder. Run from the editor lands here too.", "Saved commands keep the ones you type often."),
    TourStep(Icons.Rounded.AccountTree, "Git", "See your changes, commit, pull and push without leaving the app. The screen shows how many commits are ahead or behind.", "Set your name and email in Settings first so commits carry them."),
    TourStep(Icons.Rounded.Hub, "Hub", "Your GitHub home. Sign in to browse your repos, watch Actions runs, manage Pages and releases, and edit files on the remote.", "Sign-in uses GitHub's device login: no password is typed in the app."),
    TourStep(Icons.Rounded.Settings, "Settings", "Make it yours: theme, accent colour, editor options, languages and Discord Rich Presence. Back up your profile to your own Google Drive if you like.", "Everything works without an account."),
    TourStep(null, "You're all set!", "Create your first project and start coding. I'll be around in the welcome screen and here if you need a refresher."),
)

/**
 * First-launch guide: a swipeable tour led by Bloom the mascot. Shown once after the welcome sheet on a fresh install,
 * and replayable from Settings > About. [onDone] fires for Skip, Done and the back button alike.
 */
@Composable
fun TutorialOverlay(onDone: () -> Unit) {
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        val pager = rememberPagerState { Tour.size }
        val scope = rememberCoroutineScope()
        val last = pager.currentPage == Tour.lastIndex
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (!last) Text(
                        "Skip", color = Bloom.colors.muted, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clip(CircleShape).clickable { onDone() }.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                    val step = Tour[page]
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 8.dp).revealOnAppear(page),
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BloomMascot(size = if (step.icon == null) 200.dp else 120.dp)
                        Spacer(Modifier.height(24.dp))
                        if (step.icon != null) {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                                Icon(step.icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                        Text(step.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text(step.body, style = MaterialTheme.typography.bodyLarge, color = Bloom.colors.muted, textAlign = TextAlign.Center)
                        if (step.tip != null) {
                            Spacer(Modifier.height(16.dp))
                            Row(
                                Modifier.clip(MaterialTheme.shapes.large).background(Bloom.colors.field).padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Lightbulb, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Text(step.tip, style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
                            }
                        }
                    }
                }
                Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(Tour.size) { i ->
                        val w by animateDpAsState(if (i == pager.currentPage) 22.dp else 8.dp, tween(200), label = "dot")
                        Box(
                            Modifier.height(8.dp).width(w).clip(CircleShape)
                                .background(if (i == pager.currentPage) MaterialTheme.colorScheme.primary else Bloom.colors.placeholder.copy(alpha = 0.5f)),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (pager.currentPage > 0) BloomButton("Back", { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, Modifier.weight(1f), secondary = true)
                    BloomButton(
                        if (last) "Start coding" else if (pager.currentPage == 0) "Show me around" else "Next",
                        { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                        Modifier.weight(if (pager.currentPage > 0) 1f else 2f),
                        icon = if (last) Icons.Rounded.Check else null,
                    )
                }
            }
        }
    }
}
