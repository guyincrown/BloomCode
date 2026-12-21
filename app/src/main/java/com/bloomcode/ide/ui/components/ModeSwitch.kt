package com.bloomcode.ide.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.ui.theme.Bloom

/** The BloomCode | BotForge switch. Shown at the top of both modes so BotForge is a place you switch to, not a screen you exit. */
@Composable
fun ModeSwitch(forge: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(CircleShape).background(Bloom.colors.field).hairline(CircleShape).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Segment("BloomCode", !forge) { if (forge) onChange(false) }
        Segment("BotForge", forge) { if (!forge) onChange(true) }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, tween(220), label = "seg-bg")
    val fg by animateColorAsState(if (selected) MaterialTheme.colorScheme.onPrimary else Bloom.colors.muted, tween(220), label = "seg-fg")
    Text(
        label, Modifier.clip(CircleShape).background(bg).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
        style = MaterialTheme.typography.labelLarge, color = fg,
    )
}
