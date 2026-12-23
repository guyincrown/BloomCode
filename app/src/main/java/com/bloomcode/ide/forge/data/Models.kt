package com.bloomcode.ide.forge.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().take(8)

/** What the project is written in. Decides the generated files, the runtime and how the bot is started. */
enum class Lang(val key: String, val label: String, val short: String) {
    TypeScript("ts", "Node.js · TypeScript", "TS"), JavaScript("js", "Node.js · JavaScript", "JS"), Python("py", "Python", "PY");
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: TypeScript }
}

enum class FlowKind(val key: String, val label: String) {
    Slash("slash", "Slash command"), Prefix("prefix", "Prefix command"), Event("event", "Event");
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: Slash }
}

enum class EventType(val key: String, val label: String) {
    MemberJoin("memberJoin", "On Member Join"), MemberLeave("memberLeave", "On Member Leave"), Message("message", "On Message"), Component("component", "On Button / Select Click");
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: MemberJoin }
}

enum class FieldKind { Text, Multiline, Number, Choice, Switch, EmbedDesign, V2Design }

class Field(
    val key: String, val label: String, val hint: String = "", val kind: FieldKind = FieldKind.Text,
    val options: List<String> = emptyList(), val default: String = "",
)

enum class StepGroup(val label: String) { Check("Check"), Message("Message"), Member("Member"), Data("Data") }

enum class StepType(val key: String, val label: String, val group: StepGroup, val about: String, val fields: List<Field>) {
    Permission("permission", "Require permission", StepGroup.Check, "Stop unless the user has a permission", listOf(
        Field("permission", "Permission", kind = FieldKind.Choice, options = listOf("Administrator", "ManageMessages", "ManageRoles", "KickMembers", "BanMembers", "ModerateMembers", "ManageChannels", "ManageGuild"), default = "Administrator"),
        Field("message", "Message if denied", default = "You don't have permission to do that."))),
    RoleCheck("requireRole", "Require role", StepGroup.Check, "Stop unless the user has a role", listOf(
        Field("role", "Role (ID or exact name)", "Moderator"),
        Field("message", "Message if denied", default = "You need a specific role to do that."))),
    Cooldown("cooldown", "Cooldown", StepGroup.Check, "Limit how often a user can run this", listOf(
        Field("seconds", "Seconds", kind = FieldKind.Number, default = "10"),
        Field("message", "Message while waiting", default = "Slow down! Try again in {tmp.remaining}s."))),
    If("if", "If / Else", StepGroup.Check, "Run different steps depending on a value", listOf(
        Field("left", "Value", "{var.points}", default = "{var.points}"),
        Field("op", "Is", kind = FieldKind.Choice, options = listOf("==", "!=", ">", "<", ">=", "<=", "contains"), default = "=="),
        Field("right", "Compare with", "10"))),
    Send("send", "Send message", StepGroup.Message, "Reply with plain text", listOf(
        Field("text", "Message", "Hello {user}!", FieldKind.Multiline),
        Field("ephemeral", "Only visible to the user (slash commands)", kind = FieldKind.Switch, default = "false"),
        Field("channelId", "Send to channel ID (optional)"))),
    Edit("edit", "Edit message", StepGroup.Message, "Edit the message a button was clicked on", listOf(
        Field("text", "New text", kind = FieldKind.Multiline))),
    Embed("embed", "Send embed", StepGroup.Message, "Send an embed from the Studio", listOf(
        Field("design", "Embed design", kind = FieldKind.EmbedDesign),
        Field("ephemeral", "Only visible to the user (slash commands)", kind = FieldKind.Switch, default = "false"),
        Field("channelId", "Send to channel ID (optional)"))),
    V2("v2", "Send Components v2", StepGroup.Message, "Send a Components v2 layout from the Studio", listOf(
        Field("design", "Components v2 design", kind = FieldKind.V2Design),
        Field("ephemeral", "Only visible to the user (slash commands)", kind = FieldKind.Switch, default = "false"),
        Field("channelId", "Send to channel ID (optional)"))),
    RandomSend("randomSend", "Random reply", StepGroup.Message, "Reply with one line picked at random", listOf(
        Field("lines", "Replies (one per line)", "Heads\nTails", FieldKind.Multiline, default = "Heads\nTails"),
        Field("channelId", "Send to channel ID (optional)"))),
    Wait("wait", "Wait", StepGroup.Message, "Pause before the next step. In slash commands, reply first", listOf(
        Field("seconds", "Seconds (up to 600)", kind = FieldKind.Number, default = "2"))),
    React("react", "Add reaction", StepGroup.Message, "React to the message that started this (prefix commands and On Message)", listOf(
        Field("emoji", "Emoji", "👍", default = "👍"))),
    DeleteMessage("deleteMessage", "Delete message", StepGroup.Message, "Delete the message that started this. Put it last", emptyList()),
    Dm("dm", "DM user", StepGroup.Message, "Send the user a direct message", listOf(
        Field("text", "Message", "Welcome to {server}!", FieldKind.Multiline))),
    AddRole("addRole", "Add role", StepGroup.Member, "Give a role to a member", listOf(
        Field("role", "Role (ID or exact name)"),
        Field("target", "Target option (empty = the user)", "user"))),
    RemoveRole("removeRole", "Remove role", StepGroup.Member, "Take a role from a member", listOf(
        Field("role", "Role (ID or exact name)"),
        Field("target", "Target option (empty = the user)", "user"))),
    Kick("kick", "Kick", StepGroup.Member, "Kick a member", listOf(
        Field("target", "Target option", default = "user"), Field("reason", "Reason", default = "No reason given"))),
    Ban("ban", "Ban", StepGroup.Member, "Ban a member", listOf(
        Field("target", "Target option", default = "user"), Field("reason", "Reason", default = "No reason given"))),
    Timeout("timeout", "Timeout", StepGroup.Member, "Mute a member for a while", listOf(
        Field("target", "Target option", default = "user"), Field("minutes", "Minutes", kind = FieldKind.Number, default = "10"),
        Field("reason", "Reason", default = "No reason given"))),
    SetVar("setVar", "Set variable", StepGroup.Data, "Store or change a value (points, warnings…)", listOf(
        Field("name", "Variable name", "points", default = "points"),
        Field("scope", "Stored per", kind = FieldKind.Choice, options = listOf("user", "global"), default = "user"),
        Field("op", "Action", kind = FieldKind.Choice, options = listOf("set", "add", "subtract"), default = "add"),
        Field("value", "Value", "1", default = "1"),
        Field("target", "Target option (empty = the person running it)"))),
    Http("http", "HTTP request", StepGroup.Data, "Call a web API and keep a value from the answer", listOf(
        Field("url", "URL", "https://api.example.com/data"),
        Field("method", "Method", kind = FieldKind.Choice, options = listOf("GET", "POST"), default = "GET"),
        Field("body", "JSON body (POST)", kind = FieldKind.Multiline),
        Field("path", "Pick from JSON (e.g. data.0.url)"),
        Field("saveAs", "Save as {tmp.NAME}", default = "result")));

    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } }
}

data class Step(
    val id: String = newId(), val type: StepType, val params: Map<String, String> = emptyMap(),
    val then: List<Step> = emptyList(), val otherwise: List<Step> = emptyList(),
) {
    fun p(key: String): String = params[key] ?: type.fields.firstOrNull { it.key == key }?.default.orEmpty()
}

fun newStep(type: StepType) = Step(type = type, params = type.fields.associate { it.key to it.default })

data class Opt(val name: String, val description: String = "", val type: String = "string", val required: Boolean = false)

/**
 * One feature of a project (a slash command, a prefix command or an event).
 * [file] is the source file it is kept in sync with; [custom] means that file's code was edited by hand.
 */
data class Flow(
    val id: String = newId(), val name: String, val kind: FlowKind, val event: EventType = EventType.MemberJoin,
    val customId: String = "", val description: String = "", val options: List<Opt> = emptyList(), val steps: List<Step> = emptyList(),
    val file: String = "", val custom: Boolean = false,
)

/**
 * How the bot appears on Discord once it is running: online status, an activity ("Playing …") and a custom status line.
 * Kept in sync with presence.json in the project.
 */
data class BotPresence(
    val status: String = "online", val type: String = "none", val text: String = "", val url: String = "", val custom: String = "",
) {
    val isDefault: Boolean get() = status == "online" && (type == "none" || text.isBlank()) && custom.isBlank()
}
val PresenceStatuses = listOf("online" to "Online", "idle" to "Idle", "dnd" to "Do not disturb", "invisible" to "Invisible")
val ActivityTypes = listOf("none" to "None", "playing" to "Playing", "streaming" to "Streaming", "listening" to "Listening to", "watching" to "Watching", "competing" to "Competing in")

/**
 * Where this project is pushed on GitHub. Hosts such as Wispbyte can connect to a GitHub repository, so every push from BotForge updates the hosted bot.
 * [repo] is "owner/name"; empty means not linked. With [auto] every change is pushed a few seconds after it is saved.
 */
data class DeployLink(val repo: String = "", val branch: String = "main", val auto: Boolean = false, val lastPush: Long = 0, val lastResult: String = "") {
    val linked: Boolean get() = repo.isNotBlank()
}

/** A project. [name] is the project's name in BotForge; [botName] and [icon] are how the bot itself looks in previews. */
data class Bot(
    val id: String = newId(), val name: String, val prefix: String = "!", val flows: List<Flow> = emptyList(), val updated: Long = System.currentTimeMillis(),
    val lang: Lang = Lang.TypeScript, val botName: String = "", val icon: String = "", val iconColor: Int = 0,
    val presence: BotPresence = BotPresence(), val deploy: DeployLink = DeployLink(),
) {
    val displayBotName: String get() = botName.ifBlank { name }
}

enum class DesignKind(val key: String, val label: String) { Embed("embed", "Embed"), V2("v2", "Components v2") }
data class EmbedField(val name: String = "", val value: String = "", val inline: Boolean = false)
data class EmbedSpec(
    val title: String = "", val description: String = "", val color: Int = NoColor, val author: String = "", val footer: String = "",
    val image: String = "", val thumbnail: String = "", val fields: List<EmbedField> = emptyList(),
)
enum class V2Type(val key: String, val label: String) {
    Text("text", "Text"), Separator("separator", "Separator"), Gallery("gallery", "Media gallery"), Button("button", "Button"), Select("select", "Select menu");
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: Text }
}
val ButtonStyles = listOf("primary", "secondary", "success", "danger", "link")
data class V2Node(
    val id: String = newId(), val type: V2Type, val text: String = "", val url: String = "", val label: String = "",
    val style: String = "primary", val customId: String = "", val options: List<String> = emptyList(),
)
data class V2Spec(val accent: Int = NoColor, val nodes: List<V2Node> = emptyList())
data class Design(
    val id: String = newId(), val name: String, val kind: DesignKind, val embed: EmbedSpec = EmbedSpec(), val v2: V2Spec = V2Spec(),
    val botId: String = "", val file: String = "",
)

// ---------------------------------------------------------------------------------------------------------------- JSON

fun parseColor(s: String?, fallback: Int = NoColor): Int = try {
    val t = (s ?: "").trim().removePrefix("#"); if (t.length == 6) t.toInt(16) else fallback
} catch (_: Exception) { fallback }
/** "No colour": embeds then use Discord's default grey bar, Components v2 containers get no accent bar. */
const val NoColor = -1
fun colorHex(c: Int) = if (c < 0) "none" else "#%06X".format(c and 0xFFFFFF)

private fun JSONObject.str(k: String, d: String = "") = if (has(k) && !isNull(k)) opt(k).toString() else d
private fun JSONObject.arr(k: String): JSONArray = optJSONArray(k) ?: JSONArray()
private fun <T> JSONArray.mapObjs(f: (JSONObject) -> T): List<T> = (0 until length()).mapNotNull { optJSONObject(it) }.map { f(it) }

fun Step.toJson(): JSONObject = JSONObject().put("id", id).put("type", type.key)
    .put("params", JSONObject(params)).put("then", JSONArray(then.map { it.toJson() })).put("else", JSONArray(otherwise.map { it.toJson() }))

fun stepFromJson(o: JSONObject): Step? {
    val t = StepType.of(o.str("type")) ?: return null
    val pj = o.optJSONObject("params") ?: JSONObject()
    val params = t.fields.associate { f -> f.key to (if (pj.has(f.key)) pj.opt(f.key).toString() else f.default) }
    return Step(id = o.str("id", newId()), type = t, params = params, then = o.arr("then").mapObjs { stepFromJson(it) }.filterNotNull(), otherwise = o.arr("else").mapObjs { stepFromJson(it) }.filterNotNull())
}

/** [full] adds the bookkeeping that only lives in BotForge (file link, hand-edited flag). The header inside source files uses full = false. */
fun Flow.toJson(full: Boolean = true): JSONObject = JSONObject().put("id", id).put("name", name).put("kind", kind.key).put("event", event.key).put("customId", customId)
    .put("description", description)
    .put("options", JSONArray(options.map { JSONObject().put("name", it.name).put("description", it.description).put("type", it.type).put("required", it.required) }))
    .put("steps", JSONArray(steps.map { it.toJson() }))
    .also { if (full) it.put("file", file).put("custom", custom) }

fun flowFromJson(o: JSONObject) = Flow(
    id = o.str("id", newId()), name = o.str("name", "command"), file = o.str("file"), custom = o.optBoolean("custom", false), kind = FlowKind.of(o.str("kind")), event = EventType.of(o.str("event")), customId = o.str("customId"),
    description = o.str("description"), steps = o.arr("steps").mapObjs { stepFromJson(it) }.filterNotNull(),
    options = o.arr("options").mapObjs { Opt(it.str("name"), it.str("description"), it.str("type", "string"), it.optBoolean("required", false)) }.filter { it.name.isNotBlank() },
)

fun EmbedSpec.toJson(): JSONObject = JSONObject().put("title", title).put("description", description).put("color", colorHex(color)).put("author", author)
    .put("footer", footer).put("image", image).put("thumbnail", thumbnail)
    .put("fields", JSONArray(fields.map { JSONObject().put("name", it.name).put("value", it.value).put("inline", it.inline) }))

fun embedFromJson(o: JSONObject?) = if (o == null) EmbedSpec() else EmbedSpec(
    o.str("title"), o.str("description"), parseColor(o.str("color")), o.str("author"), o.str("footer"), o.str("image"), o.str("thumbnail"),
    o.arr("fields").mapObjs { EmbedField(it.str("name"), it.str("value"), it.optBoolean("inline", false)) },
)

fun V2Spec.toJson(): JSONObject = JSONObject().put("accent", colorHex(accent)).put("nodes", JSONArray(nodes.map {
    JSONObject().put("id", it.id).put("type", it.type.key).put("text", it.text).put("url", it.url).put("label", it.label)
        .put("style", it.style).put("customId", it.customId).put("options", JSONArray(it.options))
}))

fun v2FromJson(o: JSONObject?) = if (o == null) V2Spec() else V2Spec(parseColor(o.str("accent")), o.arr("nodes").mapObjs { n ->
    V2Node(id = n.str("id", newId()), type = V2Type.of(n.str("type")), text = n.str("text"), url = n.str("url"), label = n.str("label"), style = n.str("style", "primary"),
        customId = n.str("customId"), options = n.arr("options").let { a -> (0 until a.length()).map { a.optString(it) } })
})

fun Design.toJson(full: Boolean = true): JSONObject = JSONObject().put("id", id).put("name", name).put("kind", kind.key).put("embed", embed.toJson()).put("v2", v2.toJson())
    .also { if (full) it.put("botId", botId).put("file", file) }
fun designFromJson(o: JSONObject) = Design(
    id = o.str("id", newId()), name = o.str("name", "Design"), kind = if (o.str("kind") == "v2") DesignKind.V2 else DesignKind.Embed,
    embed = embedFromJson(o.optJSONObject("embed")), v2 = v2FromJson(o.optJSONObject("v2")), botId = o.str("botId"), file = o.str("file"),
)

fun Bot.toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("prefix", prefix).put("updated", updated)
    .put("lang", lang.key).put("botName", botName).put("icon", icon).put("iconColor", iconColor).put("presence", presence.toJson()).put("deploy", deploy.toJson()).put("flows", JSONArray(flows.map { it.toJson() }))
fun DeployLink.toJson(): JSONObject = JSONObject().put("repo", repo).put("branch", branch).put("auto", auto).put("lastPush", lastPush).put("lastResult", lastResult)
fun deployFromJson(o: JSONObject?) = if (o == null) DeployLink() else DeployLink(o.optString("repo"), o.optString("branch", "main").ifBlank { "main" }, o.optBoolean("auto"), o.optLong("lastPush"), o.optString("lastResult"))
fun BotPresence.toJson(): JSONObject = JSONObject().put("status", status).put("type", type).put("text", text).put("url", url).put("custom", custom)
fun presenceFromJson(o: JSONObject?) = if (o == null) BotPresence() else BotPresence(o.optString("status", "online"), o.optString("type", "none"), o.optString("text"), o.optString("url"), o.optString("custom"))

fun botFromJson(o: JSONObject) = Bot(o.str("id", newId()), o.str("name", "Project"), o.str("prefix", "!"),
    o.arr("flows").mapObjs { flowFromJson(it) }, o.optLong("updated", 0),
    lang = Lang.of(o.str("lang")), botName = o.str("botName"), icon = o.str("icon"), iconColor = o.optInt("iconColor", 0), presence = presenceFromJson(o.optJSONObject("presence")), deploy = deployFromJson(o.optJSONObject("deploy")))
