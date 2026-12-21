package com.bloomcode.ide.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.theme.Bloom

/** Discord's own colours for the four online statuses. */
object DiscordColors {
    val Online = Color(0xFF23A55A)
    val Idle = Color(0xFFF0B232)
    val Dnd = Color(0xFFF23F43)
    val Invisible = Color(0xFF80848E)
    val Streaming = Color(0xFF593695)
    val Blurple = Color(0xFF5865F2)
}

/** Status key ("online", "idle", "dnd", "invisible") and the label Discord shows for it. */
val DiscordStatuses: List<Pair<String, String>> = listOf(
    "online" to "Online", "idle" to "Idle", "dnd" to "Do Not Disturb", "invisible" to "Invisible",
)

fun discordStatusLabel(status: String): String = DiscordStatuses.firstOrNull { it.first == status }?.second ?: "Online"

/**
 * The status glyph exactly as Discord draws it: a green dot, a yellow crescent (idle), a red dot with a bar (do not disturb) or a grey ring (invisible).
 * The cut-outs are real holes, so the icon works on any background.
 */
@Composable
fun DiscordStatusIcon(status: String, size: Dp, modifier: Modifier = Modifier) {
    val label = discordStatusLabel(status)
    Canvas(modifier.size(size).semantics { contentDescription = label }) {
        val d = this.size.minDimension
        val r = d / 2f
        val c = Offset(r, r)
        val disc = Path().apply { addOval(Rect(Offset.Zero, Size(d, d))) }
        when (status) {
            "idle" -> {
                // A crescent: the disc minus a smaller disc pushed to the upper left.
                val bite = Path().apply { addOval(Rect(Offset(d * 0.02f, d * -0.12f), Size(d * 0.68f, d * 0.68f))) }
                drawPath(Path.combine(PathOperation.Difference, disc, bite), DiscordColors.Idle)
            }
            "dnd" -> {
                val barW = d * 0.62f
                val barH = d * 0.26f
                val bar = Path().apply { addRoundRect(RoundRect(Rect(Offset(c.x - barW / 2f, c.y - barH / 2f), Size(barW, barH)), CornerRadius(barH / 2f))) }
                drawPath(Path.combine(PathOperation.Difference, disc, bar), DiscordColors.Dnd)
            }
            "invisible" -> {
                val hole = Path().apply { addOval(Rect(Offset(d * 0.28f, d * 0.28f), Size(d * 0.44f, d * 0.44f))) }
                drawPath(Path.combine(PathOperation.Difference, disc, hole), DiscordColors.Invisible)
            }
            "streaming" -> drawPath(disc, DiscordColors.Streaming)
            else -> drawPath(disc, DiscordColors.Online)
        }
    }
}

/**
 * Avatar corner badge: the status glyph on a ring in the card colour, like Discord's member list.
 * Put it in a Box with the avatar and align it BottomEnd.
 */
@Composable
fun DiscordStatusBadge(status: String, modifier: Modifier = Modifier, size: Dp = 16.dp, ring: Color = Color(0xFF2B2D31)) {
    Box(modifier.size(size).clip(CircleShape).background(ring), contentAlignment = Alignment.Center) {
        DiscordStatusIcon(status, size * 0.68f)
    }
}

/**
 * The "Change Online Status" list from Discord: one row per status with its glyph and a radio button.
 * Used in BotForge project settings and on the Hub's Bot page, so a status looks the same everywhere.
 */
@Composable
fun DiscordStatusPicker(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Bloom.colors.tile).hairline(RoundedCornerShape(20.dp)).padding(vertical = 4.dp)) {
        DiscordStatuses.forEachIndexed { i, (key, label) ->
            Row(
                Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.RadioButton) { onSelect(key) }.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DiscordStatusIcon(key, 20.dp)
                Spacer(Modifier.width(16.dp))
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else Bloom.colors.placeholder)
                StatusRadio(selected == key)
            }
            if (i < DiscordStatuses.lastIndex) Box(Modifier.padding(start = 56.dp).fillMaxWidth().height(1.dp).background(Bloom.colors.divider))
        }
    }
}

@Composable
private fun StatusRadio(on: Boolean) {
    Box(
        Modifier.size(24.dp).clip(CircleShape).background(if (on) DiscordColors.Blurple else Color.Transparent)
            .border(2.dp, if (on) DiscordColors.Blurple else Bloom.colors.muted, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) Box(Modifier.size(9.dp).clip(CircleShape).background(Color.White)) }
}
