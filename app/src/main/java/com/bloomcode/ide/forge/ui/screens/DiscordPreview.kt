package com.bloomcode.ide.forge.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.bloomcode.ide.forge.data.*
import com.bloomcode.ide.forge.ui.components.BotAvatar
import com.bloomcode.ide.forge.ui.theme.ForgeIcons
import com.bloomcode.ide.forge.ui.theme.Inter

// Discord's dark theme palette.
private val DcBg = Color(0xFF313338)
private val DcCard = Color(0xFF2B2D31)
private val DcText = Color(0xFFDBDEE1)
private val DcMuted = Color(0xFF949BA4)
private val DcLink = Color(0xFF00A8FC)
private val DcBlurple = Color(0xFF5865F2)
private val DcLine = Color(0xFF3F4147)
private val DcBody = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp, color = DcText)

/** Tiny Discord-markdown subset: **bold**, *italic*, `code`. */
fun discordMd(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) && text.indexOf("**", i + 2) > 0 -> {
                val e = text.indexOf("**", i + 2); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, e)) }; i = e + 2
            }
            text[i] == '`' && text.indexOf('`', i + 1) > 0 -> {
                val e = text.indexOf('`', i + 1)
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF1E1F22))) { append(text.substring(i + 1, e)) }; i = e + 1
            }
            text[i] == '*' && text.indexOf('*', i + 1) > 0 -> {
                val e = text.indexOf('*', i + 1); withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, e)) }; i = e + 1
            }
            else -> { append(text[i]); i++ }
        }
    }
}

@Composable
fun DiscordMessageFrame(bot: Bot?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DcBg).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BotAvatar(bot, 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(bot?.displayBotName ?: "BotForge", style = DcBody.copy(fontWeight = FontWeight.SemiBold, color = Color.White))
                Text("BOT", Modifier.clip(RoundedCornerShape(4.dp)).background(DcBlurple).padding(horizontal = 4.dp), style = DcBody.copy(fontSize = 10.sp, lineHeight = 14.sp, color = Color.White, fontWeight = FontWeight.Bold))
                Text("Today at 12:00", style = DcBody.copy(fontSize = 11.sp, color = DcMuted))
            }
            content()
        }
    }
}

@Composable
private fun Img(url: String, modifier: Modifier) {
    if (url.startsWith("http")) AsyncImage(url, null, modifier.clip(RoundedCornerShape(6.dp)).background(DcLine), contentScale = ContentScale.Crop)
    else Box(modifier.clip(RoundedCornerShape(6.dp)).background(DcLine))
}

@Composable
fun EmbedPreview(e: EmbedSpec) {
    Row(Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(6.dp)).background(DcCard).height(IntrinsicSize.Min)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(if (e.color < 0) Color(0xFF4E5058) else Color(0xFF000000.toInt() or (e.color and 0xFFFFFF))))
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (e.author.isNotBlank()) Text(e.author, style = DcBody.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White))
                    if (e.title.isNotBlank()) Text(discordMd(e.title), style = DcBody.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, color = Color.White))
                    if (e.description.isNotBlank()) Text(discordMd(e.description), style = DcBody)
                }
                if (e.thumbnail.isNotBlank()) { Spacer(Modifier.width(10.dp)); Img(e.thumbnail, Modifier.size(64.dp)) }
            }
            // Inline fields sit side by side (up to 3 per row); the others take the full width.
            var i = 0
            val fields = e.fields.filter { it.name.isNotBlank() || it.value.isNotBlank() }
            while (i < fields.size) {
                if (fields[i].inline) {
                    val row = mutableListOf<EmbedField>()
                    while (i < fields.size && fields[i].inline && row.size < 3) { row.add(fields[i]); i++ }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { Box(Modifier.weight(1f)) { FieldView(it) } } }
                } else { FieldView(fields[i]); i++ }
            }
            if (e.image.isNotBlank()) Img(e.image, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            if (e.footer.isNotBlank()) Text(e.footer, style = DcBody.copy(fontSize = 12.sp, lineHeight = 16.sp, color = DcMuted))
        }
    }
}

@Composable
private fun FieldView(f: EmbedField) {
    Column {
        Text(discordMd(f.name), style = DcBody.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White))
        Text(discordMd(f.value), style = DcBody.copy(fontSize = 13.sp))
    }
}

private fun buttonColor(s: String) = when (s) { "success" -> Color(0xFF248046); "danger" -> Color(0xFFDA373C); "secondary", "link" -> Color(0xFF4E5058); else -> DcBlurple }

@Composable
fun V2Preview(v: V2Spec) {
    Row(Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(8.dp)).background(DcCard).height(IntrinsicSize.Min)) {
        if (v.accent >= 0) Box(Modifier.width(4.dp).fillMaxHeight().background(Color(0xFF000000.toInt() or (v.accent and 0xFFFFFF))))
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var i = 0
            while (i < v.nodes.size) {
                val n = v.nodes[i]
                when (n.type) {
                    V2Type.Text -> Text(discordMd(n.text.ifBlank { "Text" }), style = DcBody)
                    V2Type.Separator -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(DcLine))
                    V2Type.Gallery -> {
                        val urls = n.url.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(3)
                        if (urls.isEmpty()) Img("", Modifier.fillMaxWidth().height(90.dp))
                        else Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { urls.forEach { Img(it, Modifier.weight(1f).aspectRatio(1f)) } }
                    }
                    V2Type.Button -> {
                        val row = mutableListOf<V2Node>()
                        while (i < v.nodes.size && v.nodes[i].type == V2Type.Button && row.size < 5) { row.add(v.nodes[i]); i++ }
                        i--
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { b ->
                                Text(b.label.ifBlank { "Button" } + (if (b.style == "link") " ↗" else ""), Modifier.clip(RoundedCornerShape(4.dp)).background(buttonColor(b.style)).padding(horizontal = 14.dp, vertical = 7.dp),
                                    style = DcBody.copy(fontWeight = FontWeight.Medium, color = Color.White, fontSize = 13.sp))
                            }
                        }
                    }
                    V2Type.Select -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(Color(0xFF1E1F22)).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(n.label.ifBlank { "Make a selection" }, Modifier.weight(1f), style = DcBody.copy(color = DcMuted))
                        Icon(ForgeIcons.Down, null, tint = DcMuted)
                    }
                }
                i++
            }
            if (v.nodes.isEmpty()) Text("Add a block below", style = DcBody.copy(color = DcMuted))
        }
    }
}

@Composable
fun DesignPreview(d: Design, bot: Bot?) = DiscordMessageFrame(bot) { if (d.kind == DesignKind.Embed) EmbedPreview(d.embed) else V2Preview(d.v2) }
