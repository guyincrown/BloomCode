package com.bloomcode.ide.forge.rpc

import com.bloomcode.ide.forge.data.DesignKind
import com.bloomcode.ide.forge.data.FlowKind
import com.bloomcode.ide.forge.data.Lang
import com.bloomcode.ide.rpc.ForgeSpot
import com.bloomcode.ide.rpc.IdeEvent

/** What the user is doing in the BotForge portal. Translated into BloomCode's own Rich Presence events (Discord keeps showing BloomCode). */
sealed interface ForgeEvent {
    data class Home(val projects: Int) : ForgeEvent
    data class Project(val name: String, val lang: Lang, val tab: String, val features: Int, val files: Int) : ForgeEvent
    data class Feature(val project: String, val lang: Lang, val kind: FlowKind, val label: String, val steps: Int, val custom: Boolean) : ForgeEvent
    data class Studio(val projects: Int, val designs: Int) : ForgeEvent
    data class DesignEdit(val project: String, val lang: Lang, val kind: DesignKind, val name: String, val summary: String, val blocks: Int) : ForgeEvent
    data class Exporting(val project: String, val lang: Lang) : ForgeEvent
    data class Hosting(val project: String, val lang: Lang) : ForgeEvent
}

/** Same call sites as before the merge; the events now go to BloomCode's Rich Presence engine, which applies the user's privacy settings. */
object RpcManager {
    fun post(e: ForgeEvent) {
        val event = when (e) {
            is ForgeEvent.Home -> IdeEvent.ForgeAt(ForgeSpot.Home, null)
            is ForgeEvent.Project -> IdeEvent.ForgeAt(ForgeSpot.Project, e.name)
            is ForgeEvent.Feature -> IdeEvent.ForgeAt(if (e.kind == FlowKind.Event) ForgeSpot.Event else ForgeSpot.Command, e.project, e.label)
            is ForgeEvent.Studio -> IdeEvent.ForgeAt(ForgeSpot.Studio, null)
            is ForgeEvent.DesignEdit -> IdeEvent.ForgeAt(ForgeSpot.Design, e.project, e.name)
            is ForgeEvent.Exporting -> IdeEvent.ForgeAt(ForgeSpot.Exporting, e.project)
            is ForgeEvent.Hosting -> IdeEvent.ForgeAt(ForgeSpot.Hosting, e.project)
        }
        com.bloomcode.ide.rpc.RpcManager.post(event)
    }
}
