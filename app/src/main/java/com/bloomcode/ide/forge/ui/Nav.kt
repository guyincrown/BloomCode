package com.bloomcode.ide.forge.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import com.bloomcode.ide.forge.data.Prefs
import com.bloomcode.ide.forge.data.Store

sealed interface Route {
    data object Bots : Route
    data object Studio : Route
    data object Live : Route
    data object Settings : Route
    data object About : Route
    data class Bot(val id: String) : Route
    data class Flow(val botId: String, val flowId: String) : Route
    data class Design(val id: String) : Route
}

/** Remembers which tab each project was left on, so coming back from an editor lands in the same place. */
object ProjectUi {
    val tab = mutableStateMapOf<String, Int>()
}

/** What the portal needs from BloomCode. Set by the portal when it opens; the editor itself is always BloomCode's. */
object ForgeHost {
    /** Opens the project (and optionally one file, project-relative) in BloomCode's code editor. */
    var openInCode: (botId: String, rel: String?) -> Unit = { _, _ -> }
    /** Opens the project in BloomCode's terminal. */
    var openTerminal: (botId: String) -> Unit = { _ -> }
    /** Switches back to BloomCode mode. */
    var exit: () -> Unit = { }
}

object Nav {
    val stack = mutableStateListOf<Route>(Route.Bots)
    val current: Route get() = stack.last()
    fun push(r: Route) { if (current != r) stack.add(r) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun tab(r: Route) { stack.clear(); stack.add(r) }
}
