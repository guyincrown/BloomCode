package com.bloomcode.ide.rpc

/** Where finished activities go. The Android implementation talks to the Discord SDK; tests use a fake. */
interface PresenceSink {
    /** False when Rich Presence cannot work at all (no application ID, SDK failed to load). */
    val available: Boolean
    /** True when the Discord app is known to be missing. */
    val discordMissing: Boolean
    fun update(activity: RpcActivity): Boolean
    fun clear()
}

interface Scheduler {
    fun post(tag: String, delayMs: Long, block: () -> Unit)
    fun cancel(tag: String)
}

enum class RpcStatus { Disabled, NotConfigured, DiscordMissing, Waiting, Showing, Retrying }

/**
 * Event-driven presence controller. Pure Kotlin: time and delivery are injected, so debouncing, rate limiting,
 * de-duplication, lifecycle and retry behaviour are unit-tested without Android.
 * All methods must be called from one thread (the main thread in the app).
 */
class RpcEngine(
    private val sink: PresenceSink,
    private val scheduler: Scheduler,
    private val clock: () -> Long,
    private val onStatus: (RpcStatus, RpcActivity?) -> Unit = { _, _ -> },
) {
    companion object {
        const val MIN_INTERVAL_MS = 4_000L        // Discord allows 5 updates per 20 s
        const val EDIT_DEBOUNCE_MS = 2_500L
        const val BACKGROUND_GRACE_MS = 60_000L
        const val NEW_SESSION_AFTER_MS = 30 * 60_000L
        private const val PUBLISH = "publish"
        private const val BG = "background"
        private const val TIMED = "timed"
        private const val RETRY = "retry"
    }

    var settings = RpcSettings()
        private set
    var state = PresenceState()
        private set
    private var foreground = false
    private var backgroundedAt = 0L
    private var lastSent: RpcActivity? = null
    private var lastSentAt = Long.MIN_VALUE / 2
    private var debounceUntil = 0L
    private var awaitingResult = false
    private var retryDelay = 5_000L
    private var publishAt = -1L
    val status: RpcStatus get() = computeStatus()
    var sendCount = 0
        private set

    fun updateSettings(s: RpcSettings) {
        val old = settings
        settings = s
        if (!s.enabled && old.enabled) { scheduler.cancel(PUBLISH); publishAt = -1; sink.clear(); lastSent = null }
        // Any privacy change must take effect immediately, so it bypasses debounce (but not the rate limit).
        if (s != old) { debounceUntil = 0; lastSent = lastSent.takeIf { s.enabled && old.enabled && !privacyChangedVisible(old, s) } }
        report(); schedule()
    }

    private fun privacyChangedVisible(a: RpcSettings, b: RpcSettings) = a.copy(enabled = true) != b.copy(enabled = true)

    fun post(event: IdeEvent) {
        val now = clock()
        when (event) {
            IdeEvent.AppBackgrounded -> { onBackground(); return }
            IdeEvent.AppResumed, IdeEvent.AppOpened -> onForeground(now)
            else -> {}
        }
        state = PresenceModel.reduce(state, event, now)
        if (PresenceModel.isNoisy(event)) debounceUntil = now + EDIT_DEBOUNCE_MS else debounceUntil = 0
        schedule()
    }

    private fun onForeground(now: Long) {
        foreground = true
        scheduler.cancel(BG)
        if (backgroundedAt > 0 && now - backgroundedAt > NEW_SESSION_AFTER_MS) state = state.copy(sessionStart = now, projectStart = if (state.projectStart > 0) now else 0)
        backgroundedAt = 0
        lastSent = null   // re-send after returning: Discord may have dropped it
    }

    private fun onBackground() {
        foreground = false
        backgroundedAt = clock()
        // Leaving the app counts as the last activity, so "Idle" starts exactly 1 minute later (not immediately).
        state = state.copy(lastEventAt = backgroundedAt)
        scheduler.cancel(BG)
        // A running process (e.g. a bot) keeps its presence; everything else is cleared after a short grace period.
        if (settings.keepIdleInBackground) { lastSent = null; schedule(); report(); return }
        if (state.jobs.isEmpty()) scheduler.post(BG, BACKGROUND_GRACE_MS) {
            if (!foreground && state.jobs.isEmpty()) { sink.clear(); lastSent = null; report() }
        }
        report()
    }

    /** Called by the platform layer with the Discord SDK's result of the last update. */
    fun onResult(ok: Boolean) {
        if (!awaitingResult) return
        awaitingResult = false
        if (ok) { retryDelay = 5_000L; report() }
        else {
            lastSent = null
            scheduler.cancel(RETRY)
            scheduler.post(RETRY, retryDelay) { schedule() }
            retryDelay = (retryDelay * 2).coerceAtMost(60_000L)
            report(retrying = true)
        }
    }

    private fun shouldShow(): Boolean = settings.enabled && sink.available && !sink.discordMissing &&
        (foreground || state.jobs.isNotEmpty() || (settings.keepIdleInBackground && backgroundedAt > 0))

    /** In the background the current activity stays for [PresenceComposer.IDLE_AFTER_MS], then switches to "Idle". */
    private fun backgroundIdle() = !foreground && settings.keepIdleInBackground && backgroundedAt > 0 &&
        clock() - backgroundedAt >= PresenceComposer.IDLE_AFTER_MS

    private fun schedule() {
        if (!shouldShow()) { report(); return }
        val now = clock()
        val wanted = PresenceComposer.compose(state, settings, now, backgroundIdle()) ?: return
        if (wanted == lastSent && !awaitingResult) {
            armTimed(now); return
        }
        val at = maxOf(lastSentAt + MIN_INTERVAL_MS, debounceUntil, now)
        if (publishAt >= 0 && publishAt <= at && publishAt >= now) return   // an earlier publish is already queued
        scheduler.cancel(PUBLISH)
        publishAt = at
        scheduler.post(PUBLISH, at - now) { publishAt = -1; publishNow() }
    }

    private fun armTimed(now: Long) {
        scheduler.cancel(TIMED)
        val t = PresenceComposer.nextChangeAt(state, now) ?: return
        scheduler.post(TIMED, (t - now).coerceAtLeast(0)) { schedule() }
    }

    private fun publishNow() {
        if (!shouldShow()) { report(); return }
        val now = clock()
        val a = PresenceComposer.compose(state, settings, now, backgroundIdle()) ?: return
        if (a == lastSent) { armTimed(now); return }
        val ok = try { sink.update(a) } catch (t: Throwable) { false }
        if (ok) {
            lastSent = a; lastSentAt = now; awaitingResult = true; sendCount++
            report(); armTimed(now)
        } else {
            scheduler.cancel(RETRY)
            scheduler.post(RETRY, retryDelay) { schedule() }
            retryDelay = (retryDelay * 2).coerceAtMost(60_000L)
            report(retrying = true)
        }
    }

    private fun computeStatus(retrying: Boolean = false): RpcStatus = when {
        !settings.enabled -> RpcStatus.Disabled
        !sink.available -> RpcStatus.NotConfigured
        sink.discordMissing -> RpcStatus.DiscordMissing
        retrying -> RpcStatus.Retrying
        lastSent != null -> RpcStatus.Showing
        else -> RpcStatus.Waiting
    }

    private fun report(retrying: Boolean = false) = onStatus(computeStatus(retrying), lastSent)

    fun shutdown() {
        scheduler.cancel(PUBLISH); scheduler.cancel(BG); scheduler.cancel(TIMED); scheduler.cancel(RETRY)
        try { sink.clear() } catch (_: Throwable) {}
        lastSent = null
    }
}
