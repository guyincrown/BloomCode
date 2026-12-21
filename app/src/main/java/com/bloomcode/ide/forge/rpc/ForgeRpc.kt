package com.bloomcode.ide.forge.rpc

import com.bloomcode.ide.forge.data.DesignKind
import com.bloomcode.ide.forge.data.FlowKind
import com.bloomcode.ide.forge.data.Lang
import com.bloomcode.ide.rpc.ForgeSpot
import com.bloomcode.ide.rpc.IdeEvent

/** What the user is doing in BotForge mode. Translated into BloomCode's own Rich Presence events (Discord keeps showing BloomCode). */
sealed interface ForgeEvent {
    data class Home(val projects: Int) : ForgeEvent
    data class Project(val name: String, val lang: Lang, val tab: String, val features: Int, val files: Int) : ForgeEvent
    data class Feature(val project: String, val lang: Lang, val kind: FlowKind, val label: String, val steps: Int, val custom: Boolean) : ForgeEvent
    data class Studio(val projects: Int, val designs: Int) : ForgeEvent
    data class DesignEdit(val project: String, val lang: Lang, val kind: DesignKind, val name: String, val summary: String, val blocks: Int) : ForgeEvent
    data class Exporting(val project: String, val lang: Lang) : ForgeEvent
    data class Hosting(val project: String, val lang: Lang) : ForgeEvent
    /** Watching a connected bot on the Live tab. Never carries the bot's name or token. */
    data class Live(val hosting: Boolean) : ForgeEvent
    /** Pushing a project to its GitHub repository (Wispbyte and other hosts pull from there). */
    data class Deploy(val project: String, val lang: Lang) : ForgeEvent
    data class Kits(val project: String) : ForgeEvent
    data class Settings(val page: String) : ForgeEvent
    data object About : ForgeEvent
}

/** Same call sites as before the merge; the events now go to BloomCode's Rich Presence engine, which applies the user's privacy settings. */
object RpcManager {
    fun post(e: ForgeEvent) {
        val event = when (e) {
            is ForgeEvent.Home -> IdeEvent.ForgeAt(ForgeSpot.Home, null, detail = plural(e.projects, "project"))
            is ForgeEvent.Project -> IdeEvent.ForgeAt(ForgeSpot.Project, e.name, detail = e.tab + " · " + plural(e.features, "feature"), lang = lang(e.lang))
            is ForgeEvent.Feature -> IdeEvent.ForgeAt(
                if (e.kind == FlowKind.Event) ForgeSpot.Event else ForgeSpot.Command, e.project, e.label,
                detail = e.kind.label + " · " + plural(e.steps, "step"), lang = lang(e.lang),
            )
            is ForgeEvent.Studio -> IdeEvent.ForgeAt(ForgeSpot.Studio, null, detail = plural(e.designs, "design"))
            is ForgeEvent.DesignEdit -> IdeEvent.ForgeAt(
                if (e.kind == DesignKind.V2) ForgeSpot.DesignV2 else ForgeSpot.Design, e.project, e.name, detail = plural(e.blocks, "block").takeIf { e.kind == DesignKind.V2 }, lang = lang(e.lang),
            )
            is ForgeEvent.Exporting -> IdeEvent.ForgeAt(ForgeSpot.Exporting, e.project, lang = lang(e.lang))
            is ForgeEvent.Hosting -> IdeEvent.ForgeAt(ForgeSpot.Hosting, e.project, lang = lang(e.lang))
            is ForgeEvent.Live -> IdeEvent.ForgeAt(ForgeSpot.Live, null, detail = if (e.hosting) "Hosting" else "Bot status")
            is ForgeEvent.Deploy -> IdeEvent.ForgeAt(ForgeSpot.Deploy, e.project, detail = "GitHub", lang = lang(e.lang))
            is ForgeEvent.Kits -> IdeEvent.ForgeAt(ForgeSpot.Kits, e.project)
            is ForgeEvent.Settings -> IdeEvent.ForgeAt(ForgeSpot.Settings, null, detail = e.page)
            ForgeEvent.About -> IdeEvent.ForgeAt(ForgeSpot.About, null)
        }
        com.bloomcode.ide.rpc.RpcManager.post(event)
    }

    private fun lang(l: Lang) = when (l) {
        Lang.TypeScript -> com.bloomcode.ide.editor.Language.TYPESCRIPT
        Lang.JavaScript -> com.bloomcode.ide.editor.Language.JAVASCRIPT
        Lang.Python -> com.bloomcode.ide.editor.Language.PYTHON
    }

    private fun plural(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"
}
