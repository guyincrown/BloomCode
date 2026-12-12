package com.bloomcode.ide.runtime

import android.os.Build
import android.os.Process
import java.io.File
import java.io.InputStreamReader

class ShellHandle(private val proc: java.lang.Process) {
    @Volatile var stopRequested = false
    private fun pid(): Int? = try {
        if (Build.VERSION.SDK_INT >= 33) proc.pid().toInt()
        else proc.javaClass.getDeclaredField("pid").apply { isAccessible = true }.getInt(proc)
    } catch (_: Throwable) { null }

    fun stop() {
        stopRequested = true
        val p = pid()
        // Best effort: end children of the shell first (toybox pkill), then the shell itself.
        if (p != null) try { Runtime.getRuntime().exec(arrayOf("/system/bin/sh", "-c", "pkill -P $p")).waitFor() } catch (_: Throwable) {}
        proc.destroyForcibly()
        if (p != null) try { Process.killProcess(p) } catch (_: Throwable) {}
    }
}

/** Runs a command line through the Android system shell (/system/bin/sh + toybox). */
object ShellRunner {
    fun start(line: String, cwd: File, env: Map<String, String>, listener: NodeJobListener): ShellHandle? {
        val pb = ProcessBuilder("/system/bin/sh", "-c", line).directory(cwd)
        pb.environment().apply { clear(); putAll(env) }
        val proc = try { pb.start() } catch (e: Exception) { listener.onOutput(true, "Could not start the shell: ${e.message}\n"); listener.onExit(ExitInfo(127, false)); return null }
        val h = ShellHandle(proc)
        fun pump(stream: java.io.InputStream, err: Boolean) = Thread {
            try { InputStreamReader(stream, Charsets.UTF_8).use { r -> val b = CharArray(4096); while (true) { val n = r.read(b); if (n < 0) break; listener.onOutput(err, String(b, 0, n)) } } } catch (_: Exception) {}
        }.apply { isDaemon = true; start() }
        val t1 = pump(proc.inputStream, false); val t2 = pump(proc.errorStream, true)
        proc.outputStream.close()
        Thread {
            val code = try { proc.waitFor() } catch (_: InterruptedException) { -1 }
            t1.join(1000); t2.join(1000)
            listener.onExit(ExitInfo(if (h.stopRequested) null else code, h.stopRequested))
        }.apply { isDaemon = true; start() }
        return h
    }
}
