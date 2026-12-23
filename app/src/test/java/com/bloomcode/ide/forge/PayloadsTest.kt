package com.bloomcode.ide.forge

import com.bloomcode.ide.forge.codegen.Payloads
import com.bloomcode.ide.forge.data.*
import org.junit.Assert.*
import org.junit.Test

class PayloadsTest {
    @Test fun emptyEmbedPartsAreLeftOut() {
        val o = Payloads.embed(EmbedSpec(title = "Hi", fields = listOf(EmbedField("name", ""), EmbedField("a", "b", true))))
        assertEquals("Hi", o.getString("title"))
        assertFalse(o.has("description")); assertFalse(o.has("color")); assertFalse(o.has("footer"))
        assertEquals(1, o.getJSONArray("fields").length())
    }

    @Test fun flagsForEmbedAndComponentsV2() {
        val embed = Design(name = "e", kind = DesignKind.Embed, embed = EmbedSpec(title = "t", color = 0x8FB4FF))
        assertFalse(Payloads.message(embed).has("flags"))
        assertEquals(64, Payloads.message(embed, ephemeral = true).getInt("flags"))
        val v2 = Design(name = "v", kind = DesignKind.V2)
        assertEquals(32768, Payloads.message(v2).getInt("flags"))
        assertEquals(32768 or 64, Payloads.message(v2, ephemeral = true).getInt("flags"))
    }

    @Test fun buttonsShareRowsOfFive() {
        val nodes = (1..7).map { V2Node(id = "$it", type = V2Type.Button, label = "B$it") } + V2Node(type = V2Type.Text, text = "end")
        val inner = Payloads.v2Components(V2Spec(nodes = nodes)).getJSONObject(0).getJSONArray("components")
        assertEquals(3, inner.length())
        assertEquals(5, inner.getJSONObject(0).getJSONArray("components").length())
        assertEquals(2, inner.getJSONObject(1).getJSONArray("components").length())
        assertEquals(10, inner.getJSONObject(2).getInt("type"))
    }

    @Test fun linkButtonsUseUrlAndOthersUseCustomId() {
        val nodes = listOf(V2Node(id = "a", type = V2Type.Button, style = "link", url = "https://example.com"), V2Node(id = "b", type = V2Type.Button))
        val row = Payloads.v2Components(V2Spec(nodes = nodes)).getJSONObject(0).getJSONArray("components").getJSONObject(0).getJSONArray("components")
        assertEquals("https://example.com", row.getJSONObject(0).getString("url"))
        assertFalse(row.getJSONObject(0).has("custom_id"))
        assertEquals("btn_b", row.getJSONObject(1).getString("custom_id"))
    }
}
