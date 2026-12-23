package com.bloomcode.ide.forge

import com.bloomcode.ide.forge.codegen.DiscordMarkdown
import com.bloomcode.ide.forge.codegen.DiscordMarkdown.Kind
import org.junit.Assert.*
import org.junit.Test

class DiscordMarkdownTest {
    private fun shown(line: DiscordMarkdown.Line) = line.spans.joinToString("") { it.text }

    @Test fun releaseAnnouncementReadsLikeDiscord() {
        val lines = DiscordMarkdown.parse("# **New update: v1.0.3** is here!\n### Downloads\nAndroid: [Download v1.0.3 (.apk)](https://example.com/a_b/App-1.0.3.apk)")
        assertEquals(listOf(Kind.H1, Kind.H3, Kind.Text), lines.map { it.kind })
        assertEquals("New update: v1.0.3 is here!", shown(lines[0]))
        assertTrue(lines[0].spans.first().bold)
        assertEquals("Android: Download v1.0.3 (.apk)", shown(lines[2]))
        assertEquals("https://example.com/a_b/App-1.0.3.apk", lines[2].spans.last().link)
    }

    @Test fun ordinaryTextIsLeftAlone() {
        for (s in listOf("snake_case_name", "2 * 3 * 4", "a ** b", "[not a link]", "#general", "[x](javascript:alert)")) {
            assertEquals(s, shown(DiscordMarkdown.parse(s).single()))
        }
    }

    @Test fun stylesAndBlocks() {
        assertTrue(DiscordMarkdown.inline("__u__").single().underline)
        assertTrue(DiscordMarkdown.inline("~~s~~").single().strike)
        assertTrue(DiscordMarkdown.inline("||s||").single().spoiler)
        assertTrue(DiscordMarkdown.inline("***bi***").single().let { it.bold && it.italic })
        assertEquals("a b", DiscordMarkdown.inline("**a *b***").joinToString("") { it.text })
        assertEquals("https://example.com", DiscordMarkdown.inline("<https://example.com>.").first().link)
        val lines = DiscordMarkdown.parse("> q\n- item\n-# small\n```js\nx = *1*\n```")
        assertEquals(listOf(Kind.Quote, Kind.Bullet, Kind.Subtext, Kind.Code), lines.map { it.kind })
        assertEquals("x = *1*", shown(lines[3]))
    }

    @Test fun titlesHaveNoBlocks() {
        assertEquals("# 1", shown(DiscordMarkdown.parse("# 1", blocks = false).single()))
    }
}
