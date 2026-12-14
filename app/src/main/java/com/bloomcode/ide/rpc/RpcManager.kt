package com.bloomcode.ide.rpc

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.bloomcode.ide.BuildConfig
import com.discord.socialsdk.DiscordSocialSdkInit

/** JNI surface implemented in src/main/cpp/discord_bridge.cpp. */
internal object DiscordNative {
    init { System.loadLibrary("bloom_discord") }
    external fun initialize(applicationId: Long): Boolean
    external fun update(details: String, state: String, largeImage: String, largeText: String, smallImage: String, smallText: String, startMillis: Long)
    external fun clear()
    external fun runCallbacks()
    external fun lastResult(): Int
    external fun discordInstalled(): Int
    external fun shutdown()
}

/**
 * Android glue around [RpcEngine]: owns the Discord SDK lifecycle, pumps SDK callbacks, and guarantees that nothing
 * thrown by the SDK or the native library can reach the rest of the app.
 */
object RpcManager {
    private const val TAG = "BloomRpc"
    private val main = Handler(Looper.getMainLooper())
    private var initialized = false
    private var loadFailed = false
    private var pumping = false
    private var statusListener: ((RpcStatus, RpcActivity?) -> Unit)? = null

    @Volatile var status: RpcStatus = if (BuildConfig.DISCORD_APPLICATION_ID == 0L) RpcStatus.NotConfigured else RpcStatus.Waiting
        private set
    @Volatile var shown: RpcActivity? = null
        private set
    /** True when the native Discord library failed to load or initialise. */
    val sdkFailed: Boolean get() = loadFailed

    /** elapsedRealtime is monotonic but Discord needs wall-clock start times; derive them from this offset. */
    private val BOOT_OFFSET = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    private val sink = object : PresenceSink {
        override val available: Boolean get() = BuildConfig.DISCORD_APPLICATION_ID != 0L && initialized && !loadFailed
        override val discordMissing: Boolean get() = safeInt { DiscordNative.discordInstalled() } == 0
        override fun update(activity: RpcActivity): Boolean = safe {
            DiscordNative.update(
                activity.details, activity.state.orEmpty(), RpcAssets.resolve(activity.largeKey), activity.largeText,
                RpcAssets.resolve(activity.smallKey.orEmpty()), activity.smallText.orEmpty(), activity.startMillis ?: 0L,
            )
        }
        override fun clear() { if (initialized) safe { DiscordNative.clear() } }
    }

    private val scheduler = object : Scheduler {
        private val tasks = HashMap<String, Runnable>()
        override fun post(tag: String, delayMs: Long, block: () -> Unit) {
            cancel(tag)
            val r = Runnable { tasks.remove(tag); safe { block() } }
            tasks[tag] = r; main.postDelayed(r, delayMs.coerceAtLeast(0))
        }
        override fun cancel(tag: String) { tasks.remove(tag)?.let { main.removeCallbacks(it) } }
    }

    private val engine = RpcEngine(sink, scheduler, { SystemClock.elapsedRealtime() + BOOT_OFFSET }) { s, a ->
        status = s; shown = a; statusListener?.invoke(s, a)
    }

    fun setStatusListener(l: ((RpcStatus, RpcActivity?) -> Unit)?) { statusListener = l; l?.invoke(status, shown) }

    fun initialize(activity: Activity) {
        if (BuildConfig.DISCORD_APPLICATION_ID == 0L) { status = RpcStatus.NotConfigured; statusListener?.invoke(status, null); return }
        try {
            DiscordSocialSdkInit.setEngineActivity(activity)
            if (!initialized && !loadFailed) initialized = DiscordNative.initialize(BuildConfig.DISCORD_APPLICATION_ID)
            startPump()
        } catch (t: Throwable) {
            loadFailed = true; initialized = false
            Log.w(TAG, "Discord Rich Presence unavailable; BloomCode continues normally (${t.javaClass.simpleName})")
        }
    }

    fun onForeground(activity: Activity) { safe { DiscordSocialSdkInit.setEngineActivity(activity) }; post(IdeEvent.AppResumed) }
    fun onBackground() = post(IdeEvent.AppBackgrounded)

    fun updateSettings(s: RpcSettings) = safe { engine.updateSettings(s) }

    private var lastTouchAt = 0L

    /** Called for every touch on the screen; forwards at most one [IdeEvent.Touched] every 5 s so "Idle" only starts when the user really stopped. */
    fun touch() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTouchAt < 5_000L) return
        lastTouchAt = now
        post(IdeEvent.Touched)
    }

    /** Safe to call from any thread and from anywhere in the IDE. */
    fun post(event: IdeEvent) {
        if (Looper.myLooper() == Looper.getMainLooper()) safe { engine.post(event) } else main.post { safe { engine.post(event) } }
    }

    private fun startPump() {
        if (pumping) return
        pumping = true
        main.post(object : Runnable {
            override fun run() {
                if (!initialized) { pumping = false; return }
                safe { DiscordNative.runCallbacks() }
                when (safeInt { DiscordNative.lastResult() }) { 1 -> safe { engine.onResult(true) }; 2 -> safe { engine.onResult(false) } }
                main.postDelayed(this, 150)
            }
        })
    }

    fun shutdown() {
        safe { engine.shutdown() }
        if (initialized) safe { DiscordNative.shutdown() }
        initialized = false; pumping = false
    }

    private inline fun safe(block: () -> Unit): Boolean = try { block(); true } catch (t: Throwable) {
        Log.w(TAG, "Rich Presence call failed (${t.javaClass.simpleName})"); false
    }
    private inline fun safeInt(block: () -> Int): Int = try { block() } catch (_: Throwable) { -1 }
}
