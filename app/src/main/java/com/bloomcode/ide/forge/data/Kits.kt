package com.bloomcode.ide.forge.data

/**
 * Starter kits: ready-made groups of commands and events, built only from the normal steps, so every one of them is editable in the
 * flow editor and becomes a real file in the project. Picking kits when creating a project gives a working bot in one tap.
 */
class Kit(val key: String, val title: String, val about: String, val build: () -> List<Flow>)

private fun step(t: StepType, vararg p: Pair<String, String>) = newStep(t).let { it.copy(params = it.params + p) }
private fun slash(name: String, about: String, steps: List<Step>, options: List<Opt> = emptyList()) =
    Flow(name = name, kind = FlowKind.Slash, description = about, options = options, steps = steps)

val Kits: List<Kit> = listOf(
    Kit("utility", "Utility", "ping, hello, say") {
        listOf(
            slash("ping", "Check that the bot is alive", listOf(step(StepType.Send, "text" to "Pong!"))),
            slash("hello", "Say hello", listOf(step(StepType.Send, "text" to "Hello {user}! Welcome to {server}."))),
            slash("say", "Make the bot say something", listOf(step(StepType.Permission, "permission" to "ManageMessages"), step(StepType.Send, "text" to "{opt.text}")),
                listOf(Opt("text", "What to say", "string", true))),
        )
    },
    Kit("moderation", "Moderation", "kick, ban, timeout, warn") {
        listOf(
            slash("kick", "Kick a member", listOf(step(StepType.Permission, "permission" to "KickMembers"), step(StepType.Kick), step(StepType.Send, "text" to "Kicked {opt.user}.")),
                listOf(Opt("user", "Who to kick", "user", true), Opt("reason", "Why", "string"))),
            slash("ban", "Ban a member", listOf(step(StepType.Permission, "permission" to "BanMembers"), step(StepType.Ban), step(StepType.Send, "text" to "Banned {opt.user}.")),
                listOf(Opt("user", "Who to ban", "user", true), Opt("reason", "Why", "string"))),
            slash("timeout", "Mute a member for a while", listOf(step(StepType.Permission, "permission" to "ModerateMembers"), step(StepType.Timeout), step(StepType.Send, "text" to "Timed out {opt.user}.")),
                listOf(Opt("user", "Who to mute", "user", true), Opt("minutes", "Minutes", "integer"), Opt("reason", "Why", "string"))),
            slash("warn", "Warn a member and count it", listOf(
                step(StepType.Permission, "permission" to "ModerateMembers"),
                step(StepType.SetVar, "name" to "warnings", "scope" to "user", "op" to "add", "value" to "1", "target" to "user"),
                step(StepType.Send, "text" to "Warned {opt.user}. Reason: {opt.reason}")),
                listOf(Opt("user", "Who to warn", "user", true), Opt("reason", "Why", "string"))),
        )
    },
    Kit("welcome", "Welcome", "greets new members by DM") {
        listOf(Flow(name = "Welcome new members", kind = FlowKind.Event, event = EventType.MemberJoin,
            steps = listOf(step(StepType.Dm, "text" to "Welcome to {server}, {user}! Say hi and have a look around."))))
    },
    Kit("fun", "Fun", "cat, dog, meme pictures") {
        listOf(
            slash("cat", "A random cat picture", listOf(step(StepType.Http, "url" to "https://api.thecatapi.com/v1/images/search", "path" to "0.url", "saveAs" to "result"), step(StepType.Send, "text" to "{tmp.result}"))),
            slash("dog", "A random dog picture", listOf(step(StepType.Http, "url" to "https://dog.ceo/api/breeds/image/random", "path" to "message", "saveAs" to "result"), step(StepType.Send, "text" to "{tmp.result}"))),
            slash("meme", "A random meme", listOf(step(StepType.Http, "url" to "https://meme-api.com/gimme", "path" to "url", "saveAs" to "result"), step(StepType.Send, "text" to "{tmp.result}"))),
        )
    },
    Kit("economy", "Economy", "daily coins and balance") {
        listOf(
            slash("daily", "Claim your daily coins", listOf(
                step(StepType.Cooldown, "seconds" to "86400", "message" to "Come back in {tmp.remaining}s for more coins."),
                step(StepType.SetVar, "name" to "coins", "scope" to "user", "op" to "add", "value" to "100"),
                step(StepType.Send, "text" to "You claimed 100 coins. You now have {var.coins}."))),
            slash("balance", "See your coins", listOf(step(StepType.Send, "text" to "You have {var.coins} coins."))),
        )
    },
    Kit("activity", "Activity", "counts messages per member") {
        listOf(
            Flow(name = "Count messages", kind = FlowKind.Event, event = EventType.Message,
                steps = listOf(step(StepType.SetVar, "name" to "messages", "scope" to "user", "op" to "add", "value" to "1"))),
            slash("messages", "How many messages you sent", listOf(step(StepType.Send, "text" to "You sent {var.messages} messages."))),
        )
    },
    Kit("games", "Games", "coinflip, 8ball, dice") {
        listOf(
            slash("coinflip", "Flip a coin", listOf(step(StepType.RandomSend, "lines" to "Heads\nTails"))),
            slash("8ball", "Ask a question", listOf(step(StepType.RandomSend, "lines" to "Yes\nNo\nMaybe\nAsk again later")),
                listOf(Opt("question", "Your question", "string", true))),
            slash("dice", "Roll a die", listOf(step(StepType.RandomSend, "lines" to "1\n2\n3\n4\n5\n6"))),
        )
    },
    Kit("xp", "XP", "earn XP by chatting, check it with /rank") {
        listOf(
            Flow(name = "Give XP", kind = FlowKind.Event, event = EventType.Message,
                steps = listOf(step(StepType.SetVar, "name" to "xp", "scope" to "user", "op" to "add", "value" to "5"))),
            slash("rank", "See your XP", listOf(step(StepType.Send, "text" to "{user}, you have {var.xp} XP."))),
        )
    },
)
