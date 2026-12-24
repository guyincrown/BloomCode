package com.bloomcode.ide

import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.PresenceComposer
import com.bloomcode.ide.rpc.PresenceModel
import com.bloomcode.ide.rpc.PresenceState
import com.bloomcode.ide.rpc.RpcSettings
import com.bloomcode.ide.rpc.Section
import org.junit.Assert.assertEquals
import org.junit.Test

class BotsPresenceTest {
    @Test fun botsTabShowsBotActivity() {
        var st = PresenceModel.reduce(PresenceState(), IdeEvent.SectionChanged(Section.Bot), 1_000)
        val offline = PresenceComposer.compose(st, RpcSettings(), 1_001)!!
        assertEquals("Managing Discord bots", offline.details)
        assertEquals("Offline", offline.state)
        assertEquals("act_bot", offline.smallKey)
        st = PresenceModel.reduce(st, IdeEvent.BotPanel(running = true, web = false), 2_000)
        val online = PresenceComposer.compose(st, RpcSettings(), 20_000)!!
        assertEquals("Hosting a Discord bot", online.details)
        assertEquals("Online", online.state)
    }
}
