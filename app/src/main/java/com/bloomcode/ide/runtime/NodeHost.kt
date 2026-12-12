package com.bloomcode.ide.runtime

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import java.io.InputStreamReader

/** JNI surface implemented in src/main/cpp/node_bridge.cpp. Only ever loaded inside the ":nodeN" processes. */
object NodeNative {
    init { System.loadLibrary("bloom_node") }
    @JvmStatic external fun isBundled(): Boolean
    @JvmStatic external fun run(argv: Array<String>, cwd: String, env: Array<String>, outFd: Int, errFd: Int): Int
}

object NodeProtocol {
    const val MSG_RUN = 1
    const val MSG_STARTED = 2
    const val MSG_OUT = 3
    const val MSG_EXIT = 4
    const val KEY_ARGV = "argv"; const val KEY_CWD = "cwd"; const val KEY_ENV = "env"; const val KEY_TEXT = "t"
}

/**
 * Hosts exactly one Node.js job in its own process (Node cannot be restarted inside a process). The job's stdout and
 * stderr are pipes read here and forwarded to the IDE process; the process ends when Node exits or is killed.
 */
abstract class NodeHostService : Service() {
    private val thread = HandlerThread("node-host").also { it.start() }
    private lateinit var messenger: Messenger
    @Volatile private var started = false
    @Volatile private var lastRead = 0L

    override fun onCreate() {
        super.onCreate()
        messenger = Messenger(object : Handler(thread.looper) {
            override fun handleMessage(msg: Message) {
                if (msg.what == NodeProtocol.MSG_RUN && !started) { started = true; run(msg) }
            }
        })
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    private fun send(to: Messenger, what: Int, a1: Int = 0, a2: Int = 0, text: String? = null) {
        try {
            val m = Message.obtain(null, what, a1, a2)
            if (text != null) m.data = Bundle().apply { putString(NodeProtocol.KEY_TEXT, text) }
            to.send(m)
        } catch (_: Exception) { /* client is gone */ }
    }

    private fun run(msg: Message) {
        val reply = msg.replyTo ?: return
        val d = msg.data
        val argv = d.getStringArray(NodeProtocol.KEY_ARGV) ?: emptyArray()
        val cwd = d.getString(NodeProtocol.KEY_CWD).orEmpty()
        val env = d.getStringArray(NodeProtocol.KEY_ENV) ?: emptyArray()
        val outPipe = ParcelFileDescriptor.createPipe(); val errPipe = ParcelFileDescriptor.createPipe()
        send(reply, NodeProtocol.MSG_STARTED, Process.myPid())
        fun reader(read: ParcelFileDescriptor, stream: Int) = Thread {
            try {
                InputStreamReader(ParcelFileDescriptor.AutoCloseInputStream(read), Charsets.UTF_8).use { r ->
                    val buf = CharArray(4096)
                    while (true) {
                        val n = r.read(buf); if (n < 0) break
                        lastRead = System.nanoTime()
                        send(reply, NodeProtocol.MSG_OUT, stream, 0, String(buf, 0, n))
                    }
                }
            } catch (_: Exception) {}
        }.apply { isDaemon = true; start() }
        reader(outPipe[0], 1); reader(errPipe[0], 2)
        Thread({
            var code = -1
            try { code = NodeNative.run(argv, cwd, env, outPipe[1].fd, errPipe[1].fd) }
            catch (t: Throwable) { Log.e("NodeHost", "Node failed to start: ${t.javaClass.simpleName}"); send(reply, NodeProtocol.MSG_OUT, 2, 0, "Node.js could not start: ${t.message}\n") }
            // dup2'd descriptors keep the pipes open, so wait until output has been quiet for a moment instead of EOF.
            val deadline = System.nanoTime() + 1_500_000_000L
            while (System.nanoTime() < deadline && System.nanoTime() - lastRead < 200_000_000L) Thread.sleep(40)
            send(reply, NodeProtocol.MSG_EXIT, code, 1)
            Thread.sleep(250)
            Process.killProcess(Process.myPid())
        }, "node-main").apply { stackSize = 8L * 1024 * 1024; start() }
    }
}

class NodeHost0 : NodeHostService()
class NodeHost1 : NodeHostService()
class NodeHost2 : NodeHostService()
class NodeHost3 : NodeHostService()
