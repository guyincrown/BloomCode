package com.bloomcode.ide.hub

import kotlinx.coroutines.flow.MutableStateFlow

/** A request (from a notification) to open a Hub section, optionally a repo and a run. */
class NavRequest(val section: String, val repo: String?, val runId: Long?)

object HubNav {
    val request = MutableStateFlow<NavRequest?>(null)
    fun consume() { request.value = null }
}
