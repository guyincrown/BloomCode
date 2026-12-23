package com.bloomcode.ide.forge.workspace

import com.bloomcode.ide.forge.codegen.Payloads
import com.bloomcode.ide.forge.data.*
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Turns features into source files. Each feature file starts with a header block holding the feature as JSON
 * (that is what makes editing from both sides possible) followed by a checksum of the generated code below it.
 * If the checksum no longer matches, the code was edited by hand and BotForge stops overwriting it.
 */
object Codegen {
    private const val BEGIN = "BOTFORGE:BEGIN"
    private const val END = "BOTFORGE:END"
    private const val HASH = "botforge-hash:"

    // ------------------------------------------------------------------------------------------------- naming

    fun cmdName(s: String) = s.lowercase().replace(Regex("\\s+"), "-").replace(Regex("[^a-z0-9_-]"), "").take(32).ifEmpty { "command" }
    private fun prefixName(s: String) = s.lowercase().replace(Regex("\\s+"), "").ifEmpty { "command" }
    private fun optType(t: String) = when (t) { "integer" -> 4; "boolean" -> 5; "user" -> 6; "channel" -> 7; "role" -> 8; else -> 3 }

    /** A string literal that is valid in both JavaScript and Python. */
    fun q(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when {
            c == '\\' -> sb.append("\\\\")
            c == '"' -> sb.append("\\\"")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c.code < 0x20 || c.code == 0x2028 || c.code == 0x2029 -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        return sb.append('"').toString()
    }

    // ------------------------------------------------------------------------------------------------- paths

    private fun root(l: Lang) = if (l == Lang.Python) "" else "src/"
    fun ext(l: Lang) = when (l) { Lang.TypeScript -> "ts"; Lang.JavaScript -> "js"; Lang.Python -> "py" }
    fun flowDir(l: Lang, k: FlowKind) = root(l) + when (k) { FlowKind.Slash -> "commands"; FlowKind.Prefix -> "prefix"; FlowKind.Event -> "events" }
    fun designDir(l: Lang) = root(l) + "designs"

    /** [n] = 1 is the plain name; higher numbers are used when the name is taken. */
    fun flowPath(l: Lang, f: Flow, n: Int = 1): String =
        flowDir(l, f.kind) + "/" + cmdName(f.name) + (if (n > 1) "-$n" else "") + "." + ext(l)

    fun designPath(l: Lang, d: Design, n: Int = 1): String =
        designDir(l) + "/" + cmdName(d.name) + (if (n > 1) "-$n" else "") + ".json"

    /** Which kind of feature lives in this file? Null when the path is not inside a feature folder. */
    fun flowKindOf(l: Lang, rel: String): FlowKind? {
        if (!rel.endsWith("." + ext(l))) return null
        for (k in FlowKind.entries) {
            val d = flowDir(l, k) + "/"
            if (rel.startsWith(d) && !rel.removePrefix(d).contains('/')) return k
        }
        return null
    }

    fun isDesignFile(l: Lang, rel: String): Boolean {
        val d = designDir(l) + "/"
        return rel.startsWith(d) && rel.endsWith(".json") && !rel.removePrefix(d).contains('/')
    }

    // ------------------------------------------------------------------------------------------ header / hash

    fun hash(body: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(body.replace("\r\n", "\n").trimEnd().toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }.take(12)
    }

    private fun headerBlock(l: Lang, what: String, json: JSONObject): String {
        val text = json.toString(2).replace("*/", "*\\/")
        return if (l != Lang.Python)
            "/* $BEGIN · $what. Edit this JSON or use the BotForge app: both stay in sync.\n$text\n$END */"
        else
            "# $BEGIN · $what. Edit this JSON or use the BotForge app: both stay in sync.\n" +
                text.lines().joinToString("\n") { "# $it" } + "\n# $END"
    }

    private fun hashLine(l: Lang, h: String) = (if (l != Lang.Python) "// " else "# ") + HASH + " " + h

    class Parsed(val json: JSONObject, val before: Int, val afterEnd: Int, val hash: String?, val body: String)

    /** Reads the header of a feature file. Returns null when there is no (valid) header. [text] must use \n line ends. */
    fun parse(text: String): Parsed? {
        val b = text.indexOf(BEGIN)
        if (b < 0) return null
        val lineStart = text.lastIndexOf('\n', b) + 1
        val e = text.indexOf(END, b)
        val firstNl = text.indexOf('\n', b)
        if (e < 0 || firstNl < 0 || firstNl > e) return null
        val raw = text.substring(firstNl + 1, e).lines().joinToString("\n") { line ->
            val t = line.trimStart()
            if (t.startsWith("#")) t.removePrefix("#").removePrefix(" ") else line
        }
        val json = try { JSONObject(raw.trim()) } catch (_: Exception) { return null }
        val nl = text.indexOf('\n', e)
        val afterEnd = if (nl < 0) text.length else nl
        val rest = if (nl < 0) "" else text.substring(nl + 1)
        val n2 = rest.indexOf('\n')
        val first = if (n2 < 0) rest else rest.substring(0, n2)
        return if (first.contains(HASH)) Parsed(json, lineStart, afterEnd, first.substringAfter(HASH).trim(), if (n2 < 0) "" else rest.substring(n2 + 1))
        else Parsed(json, lineStart, afterEnd, null, rest)
    }

    private fun what(f: Flow) = "linked to the ${f.kind.label.lowercase()} “${f.name}”"

    /** Full generated file for a feature. */
    fun flowFile(bot: Bot, f: Flow, designs: List<Design>): String {
        val body = flowBody(bot.lang, f, designs)
        return headerBlock(bot.lang, what(f), f.toJson(false)) + "\n" + hashLine(bot.lang, hash(body)) + "\n" + body
    }

    /** For features edited in code: refresh only the header (the feature) and keep every line of the user's code. */
    fun replaceHeader(l: Lang, existing: String, f: Flow): String {
        val t = existing.replace("\r\n", "\n")
        val p = parse(t)
        val head = headerBlock(l, what(f), f.toJson(false))
        return if (p == null) head + "\n" + t else t.substring(0, p.before) + head + t.substring(p.afterEnd)
    }

    /** Designs are plain JSON: the spec BotForge edits plus the ready-to-send Discord payload the bot loads. */
    fun designFile(d: Design): String =
        JSONObject().put("botforge", d.toJson(false)).put("payload", Payloads.message(d)).toString(2) + "\n"

    /** presence.json: what the running bot shows on Discord. Only exists while a status/activity is set. */
    fun presenceFile(p: BotPresence): String = JSONObject().put("botforge", "presence").put("status", p.status)
        .put("activity", JSONObject().put("type", p.type).put("name", p.text).put("url", p.url)).put("customStatus", p.custom).toString(2) + "\n"

    fun presenceFromFile(root: JSONObject): BotPresence? {
        if (!root.has("status") && !root.has("activity") && !root.has("customStatus")) return null
        val a = root.optJSONObject("activity")
        val status = root.optString("status", "online").lowercase().let { s -> if (PresenceStatuses.any { it.first == s }) s else "online" }
        val type = (a?.optString("type") ?: "none").lowercase().let { t -> if (ActivityTypes.any { it.first == t }) t else "none" }
        return BotPresence(status, type, a?.optString("name").orEmpty(), a?.optString("url").orEmpty(), root.optString("customStatus"))
    }

    // ------------------------------------------------------------------------- adopting files BotForge didn't write

    private fun firstMatch(text: String, vararg patterns: Regex): String? {
        for (p in patterns) p.find(text)?.groupValues?.get(1)?.let { return it }
        return null
    }

    /**
     * A feature file that was uploaded (or written by hand) and has no BotForge header still becomes a feature: its name and
     * description are read from the code when they can be found, and the code itself is kept untouched ("edited in code").
     */
    fun adoptFlow(l: Lang, kind: FlowKind, rel: String, text: String): Flow {
        val stem = rel.substringAfterLast('/').substringBeforeLast('.')
        val name = if (kind == FlowKind.Event) stem else firstMatch(
            text, Regex("""setName\(\s*["'`]([\w -]{1,32})["'`]"""), Regex("""\bname\s*[:=]\s*["']([\w-]{1,32})["']"""), Regex("""\bNAME\s*=\s*["']([\w-]{1,32})["']"""),
        ) ?: stem
        val desc = firstMatch(text, Regex("""setDescription\(\s*["'`]([^"'`]{1,100})["'`]"""), Regex("""\bdescription\s*[:=]\s*["']([^"']{1,100})["']""")) ?: ""
        val event = when {
            Regex("GuildMemberRemove|member_remove|memberLeave").containsMatchIn(text) -> EventType.MemberLeave
            Regex("GuildMemberAdd|member_join|memberAdd|memberJoin").containsMatchIn(text) -> EventType.MemberJoin
            Regex("MessageCreate|on_message|\"message\"").containsMatchIn(text) -> EventType.Message
            Regex("InteractionCreate|isButton|component").containsMatchIn(text) -> EventType.Component
            else -> EventType.MemberJoin
        }
        return Flow(name = name, kind = kind, event = event, description = desc, file = rel, custom = true)
    }

    /** A plain Discord embed / message JSON (as used by webhooks and embed builders) becomes an Embed design. Null if it isn't one. */
    fun adoptDesign(botId: String, rel: String, root: JSONObject): Design? {
        val e = root.optJSONArray("embeds")?.optJSONObject(0) ?: if (root.has("title") || root.has("description") || root.has("fields")) root else return null
        fun url(k: String) = e.optJSONObject(k)?.optString("url").orEmpty()
        val fields = e.optJSONArray("fields")
        val spec = EmbedSpec(
            title = e.optString("title"), description = e.optString("description"), color = if (e.has("color")) e.optInt("color") and 0xFFFFFF else NoColor,
            author = e.optJSONObject("author")?.optString("name").orEmpty(), footer = e.optJSONObject("footer")?.optString("text").orEmpty(),
            image = url("image"), thumbnail = url("thumbnail"),
            fields = (0 until (fields?.length() ?: 0)).mapNotNull { fields?.optJSONObject(it) }.map { EmbedField(it.optString("name"), it.optString("value"), it.optBoolean("inline", false)) },
        )
        val name = rel.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Embed" }
        return Design(name = name, kind = DesignKind.Embed, embed = spec, botId = botId, file = rel)
    }

    /** Just the body of a feature, for “Copy snippet”. */
    fun snippet(l: Lang, f: Flow, designs: List<Design>): String = steps(l, f.steps, designs, 0, f.id)

    // --------------------------------------------------------------------------------------------- flow bodies

    private fun flowBody(l: Lang, f: Flow, designs: List<Design>): String = if (l == Lang.Python) pyBody(f, designs) else jsBody(l, f, designs)

    private fun jsBody(l: Lang, f: Flow, designs: List<Design>): String {
        val tsMode = l == Lang.TypeScript
        val code = steps(l, f.steps, designs, 2, f.id)
        val defs = f.options.joinToString(", ") { "{ name: ${q(cmdName(it.name))}, type: ${q(it.type)} }" }
        val head = (if (tsMode) "import * as rt from \"../lib/runtime\";\n" else "const rt = require(\"../lib/runtime\");\n") + "const { fmt, fmtDeep } = rt;\n\n" + (if (tsMode) "export default {\n" else "module.exports = {\n")
        return head + when (f.kind) {
            FlowKind.Slash -> {
                val opts = f.options.sortedByDescending { it.required }.joinToString(",\n      ") {
                    "{ name: ${q(cmdName(it.name))}, description: ${q(it.description.ifBlank { it.name })}, type: ${optType(it.type)}, required: ${it.required} }"
                }
                "  options: [$defs],\n  data: {\n    name: ${q(cmdName(f.name))},\n    description: ${q(f.description.ifBlank { f.name })},\n    options: [\n      $opts\n    ],\n  },\n"
            }
            FlowKind.Prefix -> "  prefix: ${q(prefixName(f.name))},\n  options: [$defs],\n"
            FlowKind.Event -> "  event: ${q(f.event.key)},\n  customId: ${q(f.customId)},\n"
        } + (if (tsMode) "  async run(ctx: any) {\n" else "  async run(ctx) {\n") + code + "  },\n};\n"
    }

    private fun pyBody(f: Flow, designs: List<Design>): String {
        val code = steps(Lang.Python, f.steps, designs, 1, f.id).ifEmpty { "    pass\n" }
        val defs = f.options.joinToString(", ") { "{\"name\": ${q(cmdName(it.name))}, \"type\": ${q(it.type)}}" }
        val head = "import bf_runtime as rt\n\nfmt = rt.fmt\nfmt_deep = rt.fmt_deep\n\n"
        return head + when (f.kind) {
            FlowKind.Slash -> {
                val opts = f.options.sortedByDescending { it.required }.joinToString(",\n        ") {
                    "{\"name\": ${q(cmdName(it.name))}, \"description\": ${q(it.description.ifBlank { it.name })}, \"type\": ${optType(it.type)}, \"required\": ${if (it.required) "True" else "False"}}"
                }
                "OPTIONS = [$defs]\n\nDATA = {\n    \"name\": ${q(cmdName(f.name))},\n    \"description\": ${q(f.description.ifBlank { f.name })},\n    \"options\": [\n        $opts\n    ],\n}\n"
            }
            FlowKind.Prefix -> "NAME = ${q(prefixName(f.name))}\nOPTIONS = [$defs]\n"
            FlowKind.Event -> "EVENT = ${q(f.event.key)}\nCUSTOM_ID = ${q(f.customId)}\n"
        } + "\n\nasync def run(ctx):\n" + code
    }

    // ------------------------------------------------------------------------------------------------ steps

    private fun steps(l: Lang, list: List<Step>, designs: List<Design>, depth: Int, flowId: String): String {
        val sb = StringBuilder()
        for (s in list) sb.append(step(l, s, designs, depth, flowId))
        return sb.toString()
    }

    private fun step(l: Lang, s: Step, designs: List<Design>, depth: Int, flowId: String): String {
        val ts = l != Lang.Python
        val pad = (if (ts) "  " else "    ").repeat(depth)
        val inner = pad + (if (ts) "  " else "    ")
        fun p(k: String) = s.p(k)
        fun f(k: String) = "fmt(ctx, ${q(p(k))})"
        fun out(vararg lines: String) = lines.joinToString("") { pad + it + "\n" }
        val eph = p("ephemeral") == "true"
        val none = if (ts) "undefined" else "None"
        val ch = p("channelId").trim().let { if (it.isEmpty()) none else q(it) }
        fun msg(vararg kv: Pair<String, String>): String =
            if (ts) kv.joinToString(", ", "{ ", " }") { "${it.first}: ${it.second}" } else kv.joinToString(", ", "{", "}") { "\"${it.first}\": ${it.second}" }
        val deny: (String) -> String = { text -> msg("content" to text, "flags" to "64") }
        val tgt = q(p("target"))

        return when (s.type) {
            StepType.Permission ->
                if (ts) out("if (!rt.hasPerm(ctx, ${q(p("permission"))})) { await ctx.send(${deny(f("message"))}); return; }")
                else out("if not rt.has_perm(ctx, ${q(p("permission"))}):", "    await ctx.send(${deny(f("message"))})", "    return")
            StepType.RoleCheck ->
                if (ts) out("if (!rt.hasRole(ctx, fmt(ctx, ${q(p("role"))}))) { await ctx.send(${deny(f("message"))}); return; }")
                else out("if not rt.has_role(ctx, fmt(ctx, ${q(p("role"))})):", "    await ctx.send(${deny(f("message"))})", "    return")
            StepType.Cooldown -> {
                val secs = p("seconds").toDoubleOrNull() ?: 10.0
                if (ts) out("{ const left = rt.cooldown(${q(flowId)}, ctx.user.id, $secs); if (left) { ctx.tmp.remaining = left; await ctx.send(${deny(f("message"))}); return; } }")
                else out("left = rt.cooldown(${q(flowId)}, ctx.user.id, $secs)", "if left:", "    ctx.tmp[\"remaining\"] = left", "    await ctx.send(${deny(f("message"))})", "    return")
            }
            StepType.If -> {
                val thenCode = steps(l, s.then, designs, depth + 1, flowId)
                val elseCode = steps(l, s.otherwise, designs, depth + 1, flowId)
                if (ts) buildString {
                    append("${pad}if (rt.cmp(${f("left")}, ${q(p("op"))}, ${f("right")})) {\n").append(thenCode)
                    if (elseCode.isNotEmpty()) append("$pad} else {\n").append(elseCode)
                    append("$pad}\n")
                } else buildString {
                    append("${pad}if rt.cmp(${f("left")}, ${q(p("op"))}, ${f("right")}):\n").append(thenCode.ifEmpty { "${inner}pass\n" })
                    if (elseCode.isNotEmpty()) append("${pad}else:\n").append(elseCode)
                }
            }
            StepType.Send -> out("await ctx.send(" + msg("content" to f("text")).let { if (eph) msg("content" to f("text"), "flags" to "64") else it } + ", $ch)" + if (ts) ";" else "")
            StepType.RandomSend -> {
                val items = p("lines").lines().filter { it.isNotBlank() }.ifEmpty { listOf("...") }.joinToString(", ") { "fmt(ctx, ${q(it)})" }
                val pick = if (ts) "[$items][Math.floor(Math.random() * [$items].length)]" else "__import__(\"random\").choice([$items])"
                out("await ctx.send(" + msg("content" to pick) + ", $ch)" + if (ts) ";" else "")
            }
            StepType.Wait -> {
                val n = (p("seconds").trim().toIntOrNull() ?: 2).coerceIn(1, 600)
                out(if (ts) "await new Promise((r) => setTimeout(r, ${n * 1000}));" else "await __import__(\"asyncio\").sleep($n)")
            }
            StepType.React ->
                if (ts) out("if (ctx.kind === \"message\") await ctx.raw.react(${f("emoji")});")
                else out("if ctx.kind == \"message\":", "    await ctx.raw.add_reaction(${f("emoji")})")
            StepType.DeleteMessage ->
                if (ts) out("if (ctx.kind === \"message\") await ctx.raw.delete();")
                else out("if ctx.kind == \"message\":", "    await ctx.raw.delete()")
            StepType.Edit -> out("await ctx.edit(" + msg("content" to f("text")) + ")" + if (ts) ";" else "")
            StepType.Embed, StepType.V2 -> {
                val d = designs.firstOrNull { it.id == p("design") }
                if (d == null) out(if (ts) "// (design not found — pick one in BotForge)" else "pass  # (design not found — pick one in BotForge)")
                else if (ts) out("await ctx.send(fmtDeep(ctx, rt.design(${q(d.id)}, $eph)), $ch);")
                else out("await ctx.send(fmt_deep(ctx, rt.design(${q(d.id)}, ${if (eph) "True" else "False"})), $ch)")
            }
            StepType.Dm ->
                if (ts) out("try { await ctx.user.send({ content: ${f("text")} }); } catch (e) {}") else out("await rt.dm(ctx, ${f("text")})")
            StepType.AddRole ->
                if (ts) out("{ const t = await ctx.target($tgt); const r = rt.findRole(ctx, fmt(ctx, ${q(p("role"))})); if (t && r) await t.roles.add(r); }")
                else out("await rt.add_role(ctx, $tgt, fmt(ctx, ${q(p("role"))}))")
            StepType.RemoveRole ->
                if (ts) out("{ const t = await ctx.target($tgt); const r = rt.findRole(ctx, fmt(ctx, ${q(p("role"))})); if (t && r) await t.roles.remove(r); }")
                else out("await rt.remove_role(ctx, $tgt, fmt(ctx, ${q(p("role"))}))")
            StepType.Kick ->
                if (ts) out("{ const t = await ctx.target($tgt); if (t) await t.kick(${f("reason")}); }") else out("await rt.kick(ctx, $tgt, ${f("reason")})")
            StepType.Ban ->
                if (ts) out("{ const t = await ctx.target($tgt); if (t) await t.ban({ reason: ${f("reason")} }); }") else out("await rt.ban(ctx, $tgt, ${f("reason")})")
            StepType.Timeout -> {
                val min = p("minutes").toDoubleOrNull() ?: 10.0
                if (ts) out("{ const t = await ctx.target($tgt); if (t) await t.timeout($min * 60 * 1000, ${f("reason")}); }")
                else out("await rt.timeout(ctx, $tgt, $min, ${f("reason")})")
            }
            StepType.SetVar -> {
                val scope = q(p("scope")); val name = q(p("name"))
                val who = p("target").trim().takeIf { it.isNotEmpty() && p("scope") == "user" }
                val uid = when {
                    who == null -> if (ts) "ctx.user && ctx.user.id" else "ctx.user.id if ctx.user else None"
                    ts -> "ctx.ids[${q(who)}]"
                    else -> "ctx.ids.get(${q(who)})"
                }
                val cur = "rt.num(rt.vars.get($scope, $name, $uid))"
                val value = when (p("op")) {
                    "add" -> "$cur + rt.num(${f("value")})"
                    "subtract" -> "$cur - rt.num(${f("value")})"
                    else -> "rt.coerce(${f("value")})"
                }
                // With a target that was not given, store nothing.
                val guard = if (who == null) "" else if (ts) "if ($uid) " else "if $uid: "
                out(guard + "rt.vars.set($scope, $name, $uid, $value)" + if (ts) ";" else "")
            }
            StepType.Http -> {
                val save = q(p("saveAs").ifBlank { "result" })
                out("await rt.http(ctx, ${f("url")}, ${q(p("method"))}, ${f("body")}, ${q(p("path"))}, $save)" + if (ts) ";" else "")
            }
        }
    }
}
