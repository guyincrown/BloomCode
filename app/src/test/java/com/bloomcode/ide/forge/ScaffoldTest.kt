package com.bloomcode.ide.forge

import com.bloomcode.ide.forge.data.Bot
import com.bloomcode.ide.forge.data.Lang
import com.bloomcode.ide.forge.workspace.Scaffold
import org.junit.Assert.*
import org.junit.Test

class ScaffoldTest {
    @Test fun oldEntryPointsGetTheLeaveHandlerAndKeepUserEdits() {
        for (lang in Lang.entries) {
            val files = Scaffold.files(Bot(name = "Test", lang = lang))
            val path = Scaffold.entryPoints.single { it in files }
            val current = files.getValue(path)
            val py = lang == Lang.Python
            val from = current.indexOf(if (py) "@client.event\nasync def on_member_remove" else "client.on(Events.GuildMemberRemove")
            val to = current.indexOf(if (py) "@client.event\nasync def on_member_join" else "client.on(Events.GuildMemberAdd")
            var old = current.removeRange(from, to)
            if (!py) old = old.replace("  partials: [Partials.GuildMember],\n", "").replace(", Partials }", " }")
            val mine = if (py) "# my own line\n" else "// my own line\n"

            val upgraded = Scaffold.upgrade(path, mine + old)!!
            assertEquals(mine + current, upgraded)
            assertNull("running it twice changes nothing", Scaffold.upgrade(path, upgraded))
        }
        assertNull(Scaffold.upgrade("main.py", "print('my own bot')"))
    }
}
