package com.bloomcode.ide.forge

import com.bloomcode.ide.forge.data.*
import com.bloomcode.ide.forge.workspace.Codegen
import org.junit.Assert.*
import org.junit.Test

/**
 * The expected bodies live in src/test/resources/golden. desktop/test/runtime.test.js runs those same files against the
 * starter runtimes, so a passing test here means the code that was run there is the code Codegen writes.
 */
class CodegenTest {
    private fun s(type: StepType, vararg p: Pair<String, String>) = newStep(type).let { it.copy(params = it.params + p) }
    private val missing = s(StepType.Embed, "design" to "missing")

    private val flows = mapOf(
        "warn" to Flow(name = "warn", kind = FlowKind.Slash, description = "Warn a member", options = listOf(Opt("user", "Who", "user", true)), steps = listOf(
            s(StepType.RandomSend, "lines" to "Heads\nTails"),
            s(StepType.Wait, "seconds" to "1"),
            s(StepType.SetVar, "name" to "warnings", "op" to "add", "value" to "1", "target" to "user"),
            s(StepType.Send, "text" to "Warned {opt.user}"),
        )),
        "tidy" to Flow(name = "tidy", kind = FlowKind.Prefix, steps = listOf(s(StepType.React), s(StepType.DeleteMessage))),
        "leave" to Flow(name = "leave", kind = FlowKind.Event, event = EventType.MemberLeave, steps = listOf(
            s(StepType.Send, "text" to "{username} left {server}", "channelId" to "123456789012345678"))),
        "xp" to Flow(name = "xp", kind = FlowKind.Event, event = EventType.Message, steps = listOf(
            s(StepType.SetVar, "name" to "xp", "op" to "add", "value" to "5"))),
        "nodesign" to Flow(name = "nodesign", kind = FlowKind.Prefix, steps = listOf(
            missing, s(StepType.If, "left" to "1", "right" to "2").copy(then = listOf(missing), otherwise = listOf(missing)))),
    )

    private fun golden(path: String) = javaClass.getResource("/golden/$path")!!.readText()

    @Test fun generatedBodiesMatchGoldenFiles() {
        for (lang in listOf(Lang.TypeScript, Lang.Python)) for ((name, flow) in flows) {
            val e = Codegen.ext(lang)
            val parsed = Codegen.parse(Codegen.flowFile(Bot(name = "Test", lang = lang), flow, emptyList()))!!
            assertEquals("$name.$e", golden("$e/$name.$e"), parsed.body)
            assertEquals(Codegen.hash(parsed.body), parsed.hash)
        }
    }

    @Test fun headerRoundTripsTheFeature() {
        for (lang in Lang.entries) for (flow in flows.values) {
            val back = flowFromJson(Codegen.parse(Codegen.flowFile(Bot(name = "Test", lang = lang), flow, emptyList()))!!.json)
            assertEquals(flow.kind, back.kind)
            assertEquals(flow.event, back.event)
            assertEquals(flow.steps, back.steps)
        }
    }

    @Test fun userTextCannotBreakOutOfAStringOrTheHeader() {
        assertEquals("\"a\\\"b\\\\c\\nd\\u2028\"", Codegen.q("a\"b\\c\nd\u2028"))
        val flow = Flow(name = "x", kind = FlowKind.Slash, steps = listOf(s(StepType.Send, "text" to "*/ process.exit() /*")))
        val text = Codegen.flowFile(Bot(name = "Test"), flow, emptyList())
        assertEquals(1, Regex.fromLiteral("*/").findAll(text.substringBefore("botforge-hash")).count())
    }
}
