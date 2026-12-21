package com.bloomcode.ide.forge

import android.app.Application
import com.bloomcode.ide.data.ProjectRepository
import com.bloomcode.ide.forge.data.Bot
import com.bloomcode.ide.forge.data.Prefs
import com.bloomcode.ide.forge.data.Store
import com.bloomcode.ide.forge.workspace.Workspace

/**
 * Glue between the BotForge portal and BloomCode. A BotForge project is a normal project folder (filesDir/projects/<id>), so it is
 * simply listed in BloomCode's own project list too: the editor, Git, terminal and Hub work on it like on any other project.
 */
object ForgeBridge {
    /** Project template id BloomCode shows as "BotForge". */
    const val TEMPLATE = "botforge"

    private var repo: ProjectRepository? = null

    fun init(app: Application, projects: ProjectRepository) {
        repo = projects
        Prefs.init(app); Workspace.init(app); Store.init(app); com.bloomcode.ide.forge.workspace.Deploy.init(app)
        Store.pruneWithoutFolder()
        Store.bots.value.forEach { register(it) }
    }

    fun register(bot: Bot) { try { repo?.adopt(bot.id, bot.name, TEMPLATE) } catch (_: Exception) { /* the portal works without the BloomCode list entry */ } }

    fun forget(id: String) { try { repo?.forget(id) } catch (_: Exception) { } }
}
