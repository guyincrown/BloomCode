package com.bloomcode.ide.linux

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

/**
 * A Debian 12 userland run through proot (no root needed). The terminal and the Bots tab both use it, so anything
 * installed with apt-get in one is there in the other. Debian 12 is used on purpose: newer distributions call
 * system calls that many proot builds do not translate on recent Android kernels.
 */
object LinuxRuntime {
    // Third-party proot builds, tried in order. The first is static; the second also needs libtalloc.
    private const val PROOT_URL = "https://github.com/mkalmousli/proot-static-binaries/releases/latest/download/proot-aarch64-musl"
    private const val PROOT_URL2 = "https://raw.githubusercontent.com/codeplugs/proot-rootfs-android/refs/heads/main/proot/aarch64/proot"
    private const val TALLOC_URL2 = "https://raw.githubusercontent.com/codeplugs/proot-rootfs-android/refs/heads/main/proot/aarch64/libtalloc.so.2"
    /** The official Debian root filesystem (the one behind the debian:bookworm-slim Docker image). */
    private const val ROOTFS_URL = "https://github.com/debuerreotype/docker-debian-artifacts/raw/dist-arm64v8/bookworm/slim/oci/blobs/rootfs.tar.gz"
    private const val GUEST_PATH = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

    /** Runs inside Debian. Node.js comes from nodejs.org (Debian's own is out of date) and is checksum-verified. */
    private val SETUP_SCRIPT = listOf(
        "set -e",
        "apt-get update",
        "apt-get install -y --no-install-recommends ca-certificates curl git python3 python3-pip python3-venv procps xz-utils",
        "cd /tmp",
        "base=https://nodejs.org/dist/latest-v24.x",
        "curl -fsSL -o SHASUMS256.txt \"\$base/SHASUMS256.txt\"",
        "f=\$(awk '/linux-arm64\\.tar\\.gz\$/ {print \$2}' SHASUMS256.txt)",
        "curl -fsSL -o \"\$f\" \"\$base/\$f\"",
        "grep \" \$f\$\" SHASUMS256.txt | sha256sum -c -",
        "tar -xzf \"\$f\" -C /usr/local --strip-components=1 --no-same-owner",
        "rm -f \"\$f\" SHASUMS256.txt",
        "node --version && npm --version",
    ).joinToString("\n")

    val setup = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun supported(): Boolean = Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a"
    fun root(c: Context) = File(c.filesDir, "debian")
    private fun proot(c: Context) = File(c.filesDir, "proot")
    fun installed(c: Context) = File(root(c), ".bloom-ready").isFile && proot(c).isFile
    private fun prefs(c: Context) = c.getSharedPreferences("linux", 0)
    fun cwdBroken(c: Context) = prefs(c).getBoolean("cwd_broken", false)

    private fun prootEnv(c: Context, pb: ProcessBuilder, mode: String) {
        val tmp = File(c.filesDir, "tmp").also { it.mkdirs() }
        pb.environment()["PROOT_TMP_DIR"] = tmp.path
        pb.environment()["LD_LIBRARY_PATH"] = File(c.filesDir, "lib").path
        if (mode == "noseccomp") pb.environment()["PROOT_NO_SECCOMP"] = "1"
    }

    /**
     * A process inside Debian. Each entry of [binds] is a host folder, optionally "host:guest".
     * Only those folders (plus /dev, /proc and /sys) are visible from outside the Linux filesystem.
     */
    fun command(
        c: Context, argv: List<String>, binds: List<String>, workDir: String, env: Map<String, String>, mode: String = modeOf(c),
    ): ProcessBuilder {
        val shm = File(c.filesDir, "tmp/shm").also { it.mkdirs() }
        val a = mutableListOf(
            proot(c).path, "--link2symlink", "-0", "--kill-on-exit", "-r", root(c).canonicalPath,
            "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", "${shm.path}:/dev/shm",
        )
        binds.distinct().forEach { a += listOf("-b", it) }
        val vars = LinkedHashMap<String, String>()
        vars["HOME"] = "/root"
        vars["PATH"] = GUEST_PATH
        vars["TERM"] = "dumb"
        vars["LANG"] = "C.UTF-8"
        vars["TMPDIR"] = "/tmp"
        vars["PYTHONUNBUFFERED"] = "1"
        vars["PIP_BREAK_SYSTEM_PACKAGES"] = "1"
        vars["DEBIAN_FRONTEND"] = "noninteractive"
        if (cwdBroken(c)) vars["PYTHONSAFEPATH"] = "1"
        vars.putAll(env)
        a += listOf("-w", workDir, "/usr/bin/env", "-i")
        a += vars.map { "${it.key}=${it.value}" }
        a += argv
        val pb = ProcessBuilder(a).directory(c.filesDir).redirectErrorStream(true)
        prootEnv(c, pb, mode)
        return pb
    }

    /** Some phones break getcwd() under proot. Probe both seccomp modes once and remember the one that works. */
    private fun works(c: Context, mode: String): Boolean = try {
        val p = command(c, listOf("/bin/pwd", "-P"), emptyList(), "/root", emptyMap(), mode).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor() == 0 && out.trim() == "/root"
    } catch (e: Exception) { false }

    private fun modeOf(c: Context): String {
        prefs(c).getString("proot_mode", null)?.let { return it }
        val m = listOf("noseccomp", "seccomp").firstOrNull { works(c, it) }
        prefs(c).edit().putString("proot_mode", m ?: "noseccomp").putBoolean("cwd_broken", m == null).apply()
        return m ?: "noseccomp"
    }

    private fun download(url: String, to: File) {
        val part = File(to.path + ".part")
        val cn = URL(url).openConnection() as HttpURLConnection
        cn.instanceFollowRedirects = true; cn.connectTimeout = 20000; cn.readTimeout = 60000
        check(cn.responseCode == 200) { "HTTP ${cn.responseCode} for $url" }
        cn.inputStream.use { i -> part.outputStream().use { i.copyTo(it) } }
        check(part.renameTo(to)) { "Could not save ${to.name}" }
        to.setReadable(true, false)
    }

    /** Runs [pb], shows each output line as progress and fails with the last lines if it does not succeed. */
    private fun run(pb: ProcessBuilder, step: String) {
        val tail = ArrayDeque<String>()
        val p = pb.start()
        p.outputStream.close()
        p.inputStream.bufferedReader().forEachLine { line ->
            tail.addLast(line)
            if (tail.size > 8) tail.removeFirst()
            setup.value = "$step ${line.take(80)}"
        }
        check(p.waitFor() == 0) { "$step\n" + tail.joinToString("\n") }
    }

    private fun write(root: File, path: String, text: String, executable: Boolean = false) {
        val f = File(root, path)
        f.parentFile?.mkdirs()
        if (Files.isSymbolicLink(f.toPath())) Files.delete(f.toPath())
        f.writeText(text)
        if (executable) f.setExecutable(true, false)
    }

    private fun configure(root: File) {
        write(root, "etc/resolv.conf", "nameserver 8.8.8.8\nnameserver 1.1.1.1\n")
        // apt normally drops to the _apt user, which fails without real root.
        write(root, "etc/apt/apt.conf.d/99bloom", "APT::Sandbox::User \"root\";\n")
        // No init system here: stop packages from trying to start services while they install.
        write(root, "usr/sbin/policy-rc.d", "#!/bin/sh\nexit 101\n", executable = true)
        write(root, "usr/local/bin/sudo", "#!/bin/sh\nwhile [ \"\${1#-}\" != \"\$1\" ]; do shift; done\nexec \"\$@\"\n", executable = true)
        val sources = File(root, "etc/apt/sources.list.d/debian.sources")
        if (sources.isFile) sources.writeText(
            sources.readText().replace(Regex("(?m)^Components: main$"), "Components: main contrib non-free non-free-firmware"),
        )
    }

    /** True if this proot build can change folders inside Debian; remembers the seccomp mode that did. */
    private fun canChdir(c: Context): Boolean {
        val mode = listOf("noseccomp", "seccomp").firstOrNull { mode ->
            try {
                val p = command(c, listOf("/bin/sh", "-c", "cd /tmp && /bin/pwd -P"), emptyList(), "/root", emptyMap(), mode).start()
                val out = p.inputStream.bufferedReader().readText()
                p.waitFor() == 0 && out.trim() == "/tmp"
            } catch (e: Exception) { false }
        } ?: return false
        prefs(c).edit().putString("proot_mode", mode).putBoolean("cwd_broken", false).apply()
        return true
    }

    /** Some kernels only work with one of the two proot builds. */
    private fun pickProot(c: Context) {
        prefs(c).edit().clear().apply()
        if (canChdir(c)) return
        setup.value = "Trying backup proot…"
        download(TALLOC_URL2, File(File(c.filesDir, "lib").also { it.mkdirs() }, "libtalloc.so.2"))
        download(PROOT_URL2, proot(c))
        proot(c).setExecutable(true, false)
        check(canChdir(c)) { "Debian unpacked, but neither proot build can change folders on this phone." }
    }

    fun install(c: Context) {
        val app = c.applicationContext
        synchronized(this) { if (busy.value) return; busy.value = true }
        scope.launch {
            try {
                check(supported()) { "Only 64-bit ARM phones are supported" }
                val base = app.filesDir
                val proot = proot(app)
                if (!proot.exists()) {
                    setup.value = "Downloading proot…"
                    try { download(PROOT_URL, proot) } catch (e: Exception) {
                        setup.value = "Trying backup proot…"
                        download(PROOT_URL2, proot)
                        download(TALLOC_URL2, File(File(base, "lib").also { it.mkdirs() }, "libtalloc.so.2"))
                    }
                }
                proot.setExecutable(true, false)
                check(proot.length() > 100_000) { proot.delete(); "proot download looks wrong" }

                val root = root(app)
                val extracted = File(root, ".bloom-extracted")
                if (!extracted.isFile) {
                    setup.value = "Downloading Debian…"
                    val tgz = File(base, "rootfs.tar.gz")
                    download(ROOTFS_URL, tgz)
                    // rm -rf does not follow symlinks, so a half-extracted filesystem cannot delete anything outside it.
                    run(ProcessBuilder("/system/bin/rm", "-rf", root.path).redirectErrorStream(true), "Cleaning up…")
                    root.mkdirs()
                    setup.value = "Extracting…"
                    RootfsTar.extract(tgz, root) { setup.value = "Extracting… $it files" }
                    check(File(root, "usr/bin/apt-get").exists()) { "Extraction failed" }
                    extracted.writeText("ok")
                    tgz.delete()
                }
                configure(root)
                setup.value = "Testing proot…"
                pickProot(app)
                run(command(app, listOf("/bin/bash", "-c", SETUP_SCRIPT), emptyList(), "/root", emptyMap()), "Installing…")
                File(root, ".bloom-ready").writeText("ok")
                setup.value = "Ready"
            } catch (e: Exception) {
                setup.value = "Failed: ${e.message}"
            } finally {
                busy.value = false
            }
        }
    }
}
