package com.bloomcode.ide.rpc

/** User privacy choices. Enforced in exactly one place: PresenceComposer. */
data class RpcSettings(
    val enabled: Boolean = true,
    /** Replaces every activity with a generic line. */
    val privateMode: Boolean = false,
    val showProject: Boolean = true,
    val showFile: Boolean = true,
    val showLanguage: Boolean = true,
    val showElapsed: Boolean = true,
    val shareEditing: Boolean = true,
    val shareTerminal: Boolean = true,
    val shareBot: Boolean = true,
    val shareGit: Boolean = true,
    val shareBuild: Boolean = true,
    /** Keep showing "Idle" while BloomCode is in the background (needs the small foreground service to keep the process alive). */
    /** Show profile-page activity (and your GitHub avatar as the small image) while you are on the Profile page. */
    val shareProfile: Boolean = true,
    val keepIdleInBackground: Boolean = true,
)
