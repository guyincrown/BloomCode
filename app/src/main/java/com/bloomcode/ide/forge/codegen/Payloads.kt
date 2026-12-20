package com.bloomcode.ide.forge.codegen

import com.bloomcode.ide.forge.data.*
import org.json.JSONArray
import org.json.JSONObject

/** Discord API payloads for a design. Used by the exporter, the webhook preview and "Copy snippet". */
object Payloads {
    fun embed(e: EmbedSpec): JSONObject {
        val o = JSONObject()
        if (e.title.isNotBlank()) o.put("title", e.title)
        if (e.description.isNotBlank()) o.put("description", e.description)
        if (e.color >= 0) o.put("color", e.color and 0xFFFFFF)   // no colour = Discord's default grey bar
        if (e.author.isNotBlank()) o.put("author", JSONObject().put("name", e.author))
        if (e.footer.isNotBlank()) o.put("footer", JSONObject().put("text", e.footer))
        if (e.image.isNotBlank()) o.put("image", JSONObject().put("url", e.image))
        if (e.thumbnail.isNotBlank()) o.put("thumbnail", JSONObject().put("url", e.thumbnail))
        val f = e.fields.filter { it.name.isNotBlank() && it.value.isNotBlank() }
        if (f.isNotEmpty()) o.put("fields", JSONArray(f.map { JSONObject().put("name", it.name).put("value", it.value).put("inline", it.inline) }))
        return o
    }

    private fun style(s: String) = when (s) { "secondary" -> 2; "success" -> 3; "danger" -> 4; "link" -> 5; else -> 1 }

    private fun button(n: V2Node): JSONObject {
        val b = JSONObject().put("type", 2).put("style", style(n.style)).put("label", n.label.ifBlank { "Button" })
        if (n.style == "link") b.put("url", n.url.ifBlank { "https://discord.com" }) else b.put("custom_id", n.customId.ifBlank { "btn_" + n.id })
        return b
    }

    /** Components v2 message body: one Container holding every node. Consecutive buttons share an action row (max 5). */
    fun v2Components(v: V2Spec): JSONArray {
        val inner = JSONArray()
        var i = 0
        while (i < v.nodes.size) {
            val n = v.nodes[i]
            when (n.type) {
                V2Type.Text -> inner.put(JSONObject().put("type", 10).put("content", n.text.ifBlank { " " }))
                V2Type.Separator -> inner.put(JSONObject().put("type", 14).put("divider", true).put("spacing", 1))
                V2Type.Gallery -> {
                    val urls = n.url.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(10)
                    if (urls.isNotEmpty()) inner.put(JSONObject().put("type", 12).put("items", JSONArray(urls.map { JSONObject().put("media", JSONObject().put("url", it)) })))
                }
                V2Type.Button -> {
                    val row = mutableListOf<JSONObject>()
                    while (i < v.nodes.size && v.nodes[i].type == V2Type.Button && row.size < 5) { row.add(button(v.nodes[i])); i++ }
                    i--
                    inner.put(JSONObject().put("type", 1).put("components", JSONArray(row)))
                }
                V2Type.Select -> {
                    val opts = n.options.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("Option") }
                    val menu = JSONObject().put("type", 3).put("custom_id", n.customId.ifBlank { "select_" + n.id })
                        .put("options", JSONArray(opts.take(25).map { JSONObject().put("label", it).put("value", it) }))
                    if (n.label.isNotBlank()) menu.put("placeholder", n.label)
                    inner.put(JSONObject().put("type", 1).put("components", JSONArray().put(menu)))
                }
            }
            i++
        }
        val container = JSONObject().put("type", 17).put("components", inner)
        if (v.accent >= 0) container.put("accent_color", v.accent and 0xFFFFFF)
        return JSONArray().put(container)
    }

    /** Message body as the Discord API (and webhooks) expect it. */
    fun message(d: Design, ephemeral: Boolean = false): JSONObject = when (d.kind) {
        DesignKind.Embed -> JSONObject().put("embeds", JSONArray().put(embed(d.embed))).also { if (ephemeral) it.put("flags", 64) }
        DesignKind.V2 -> JSONObject().put("flags", 32768 or (if (ephemeral) 64 else 0)).put("components", v2Components(d.v2))
    }
}
