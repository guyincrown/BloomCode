package com.bloomcode.ide.git

import com.bloomcode.ide.data.IdeException
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.MergeResult
import org.eclipse.jgit.lib.ProgressMonitor
import org.eclipse.jgit.transport.CredentialsProvider
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.eclipse.jgit.treewalk.CanonicalTreeParser
import org.eclipse.jgit.treewalk.FileTreeIterator
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.lib.Constants
import java.io.ByteArrayOutputStream
import java.io.File

enum class ChangeKind { Added, Modified, Removed, Untracked, Conflict, Missing }
class FileChange(val path: String, val kind: ChangeKind, val staged: Boolean)
class BranchInfo(val name: String, val current: Boolean, val remote: Boolean)
class CommitInfo(val id: String, val message: String, val author: String, val time: Long)
class GitStatus(val branch: String?, val changes: List<FileChange>, val ahead: Int, val behind: Int, val hasRemote: Boolean, val remoteUrl: String?, val detached: Boolean, val merging: Boolean = false)

/** Practical Git on top of JGit (pure Java; no git binary exists on Android). All calls block: run them off the main thread. */
class GitManager(private val token: () -> String?, private val identity: () -> Pair<String, String>, private val guardOn: () -> Boolean = { true }) {

    /** Set by the UI for exactly one commit after the user chose "Commit anyway" in the secret guard dialog. */
    @Volatile var allowSecretsOnce = false

    /** Branch name for new repositories (comes from the active profile). */
    @Volatile var defaultBranch: () -> String = { "main" }

    /** Hooks for Hub notifications. Called on the calling (background) thread; they must not throw. */
    @Volatile var onPushed: ((File) -> Unit)? = null
    @Volatile var onPushRejected: ((String) -> Unit)? = null
    @Volatile var onBlocked: ((List<String>) -> Unit)? = null

    private fun open(dir: File): Git {
        if (!File(dir, ".git").exists()) throw IdeException("This project is not a Git repository yet")
        return Git.open(dir)
    }

    private fun creds(): CredentialsProvider? = token()?.let { UsernamePasswordCredentialsProvider("x-access-token", it) }

    private fun passThrough(e: Exception) {
        if (e is IdeException || e is com.bloomcode.ide.hub.SecretBlockedException || e is kotlinx.coroutines.CancellationException) throw e
    }

    /** JGit wraps the real problem ("Exception caught during execution of add command"); the useful text is in the cause chain. */
    private fun rootMessage(e: Throwable): String {
        val msgs = generateSequence(e) { it.cause }.take(8).mapNotNull { it.message?.takeIf { m -> m.isNotBlank() } }.toList()
        return msgs.lastOrNull { !it.startsWith("Exception caught during execution") } ?: msgs.firstOrNull().orEmpty()
    }

    /** A killed or interrupted Git call can leave a stale .git/index.lock behind. Removes it (only if idle for a few seconds) and reports whether it did. */
    private fun clearStaleLock(e: Exception): Boolean {
        val lock = generateSequence<Throwable>(e) { it.cause }.take(8).filterIsInstance<org.eclipse.jgit.errors.LockFailedException>().firstOrNull() ?: return false
        val f = lock.file ?: return false
        return f.name.endsWith(".lock") && f.exists() && System.currentTimeMillis() - f.lastModified() > 5000 && f.delete()
    }

    private fun <T> guard(block: () -> T): T {
        try { return block() } catch (e: Exception) {
            passThrough(e)
            if (clearStaleLock(e)) {
                try { return block() } catch (e2: Exception) { passThrough(e2); throw IdeException(friendly(e2)) }
            }
            throw IdeException(friendly(e))
        }
    }

    private fun friendly(e: Exception): String {
        val m = rootMessage(e)
        return when {
            "Cannot lock" in m || "index.lock" in m -> "Git is busy or a lock file is stuck (.git/index.lock). Wait a few seconds and try again; if it keeps happening, delete .git/index.lock from the file tree."
            "not authorized" in m || "Authentication is required" in m || "401" in m || "403" in m ->
                "Authentication failed. Sign in with GitHub in Hub > GitHub, or add a token in Git > More > GitHub setup."
            "UnknownHost" in e.toString() || "Unable to resolve" in m || "connect" in m.lowercase() && "timed out" in m.lowercase() -> "Network error: could not reach the remote."
            "rejected" in m || "REJECTED" in m -> "Push rejected: pull the latest changes first."
            else -> m.ifBlank { e.javaClass.simpleName }
        }
    }

    /** Commits reachable from HEAD, or 0 when there are none. */
    fun commitCount(dir: File): Int = runCatching { open(dir).use { git -> git.log().call().count() } }.getOrDefault(0)

    fun isRepo(dir: File) = File(dir, ".git").exists()

    fun init(dir: File) = guard { Git.init().setDirectory(dir).setInitialBranch(defaultBranch().ifBlank { "main" }).call().close() }

    fun clone(url: String, dir: File, onProgress: (String, Int) -> Unit) = guard {
        val pm = object : ProgressMonitor {
            var total = 0; var done = 0; var title = ""
            override fun start(totalTasks: Int) {}
            override fun beginTask(t: String?, w: Int) { title = t.orEmpty(); total = w; done = 0; onProgress(title, 0) }
            override fun update(c: Int) { done += c; if (total > 0) onProgress(title, (done * 100L / total).toInt().coerceIn(0, 100)) }
            override fun endTask() {}
            override fun isCancelled() = false
        }
        Git.cloneRepository().setURI(url).setDirectory(dir).setCredentialsProvider(creds()).setProgressMonitor(pm).call().close()
    }

    fun status(dir: File): GitStatus = guard {
        open(dir).use { git ->
            val repo = git.repository
            val st = git.status().call()
            val ch = ArrayList<FileChange>()
            st.added.forEach { ch += FileChange(it, ChangeKind.Added, true) }
            st.changed.forEach { ch += FileChange(it, ChangeKind.Modified, true) }
            st.removed.forEach { ch += FileChange(it, ChangeKind.Removed, true) }
            st.modified.forEach { ch += FileChange(it, ChangeKind.Modified, false) }
            st.missing.forEach { ch += FileChange(it, ChangeKind.Missing, false) }
            st.untracked.forEach { ch += FileChange(it, ChangeKind.Untracked, false) }
            st.conflicting.forEach { ch += FileChange(it, ChangeKind.Conflict, false) }
            val branch = repo.branch
            val head = repo.resolve(Constants.HEAD)
            val detached = head != null && repo.fullBranch?.startsWith("refs/heads/") != true
            var ahead = 0; var behind = 0
            try { org.eclipse.jgit.lib.BranchTrackingStatus.of(repo, repo.branch)?.let { ahead = it.aheadCount; behind = it.behindCount } } catch (_: Exception) {}
            val url = repo.config.getString("remote", "origin", "url")
            val merging = repo.repositoryState.let { it == org.eclipse.jgit.lib.RepositoryState.MERGING || it == org.eclipse.jgit.lib.RepositoryState.MERGING_RESOLVED }
            GitStatus(if (head == null && !detached) "$branch (no commits yet)" else branch, ch.sortedBy { it.path }, ahead, behind, url != null, url, detached, merging)
        }
    }

    fun stage(dir: File, paths: List<String>) = guard {
        open(dir).use { git ->
            for (p in paths) {
                if (File(dir, p).exists()) git.add().addFilepattern(p).call()
                else git.rm().addFilepattern(p).call()
            }
        }
    }

    fun stageAll(dir: File) = guard { open(dir).use { git -> git.add().addFilepattern(".").call(); git.add().setUpdate(true).addFilepattern(".").call() } }

    fun unstage(dir: File, paths: List<String>) = guard {
        open(dir).use { git ->
            val hasHead = git.repository.resolve(Constants.HEAD) != null
            if (hasHead) git.reset().setRef(Constants.HEAD).apply { paths.forEach { addPath(it) } }.call()
            else git.rm().setCached(true).apply { paths.forEach { addFilepattern(it) } }.call()
        }
    }

    /** Discards working-tree changes of tracked files; deletes untracked ones. */
    fun discard(dir: File, change: FileChange) = guard {
        open(dir).use { git ->
            if (change.kind == ChangeKind.Untracked) File(dir, change.path).deleteRecursively()
            else git.checkout().addPath(change.path).call()
        }
    }

    /** Restores every tracked file to the last commit and deletes untracked files (ignored files are kept). */
    fun discardAll(dir: File) = guard {
        open(dir).use { git ->
            if (git.repository.resolve(Constants.HEAD) == null) throw IdeException("Nothing to go back to yet. Make a first commit before using Discard all.")
            git.reset().setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD).setRef(Constants.HEAD).call()
            git.clean().setCleanDirectories(true).call()
        }
    }

    fun commit(dir: File, message: String): String = guard {
        if (message.isBlank()) throw IdeException("Enter a commit message")
        val (name, email) = identity()
        if (name.isBlank() || email.isBlank()) throw IdeException("Set your name and email in Git > More > GitHub setup.")
        open(dir).use { git ->
            val st = git.status().call()
            val merging = git.repository.repositoryState == org.eclipse.jgit.lib.RepositoryState.MERGING_RESOLVED
            if (st.conflicting.isNotEmpty()) throw IdeException("Resolve the conflicts first: " + st.conflicting.take(3).joinToString())
            if (!merging && st.added.isEmpty() && st.changed.isEmpty() && st.removed.isEmpty()) throw IdeException("Nothing is staged")
            val allow = allowSecretsOnce; allowSecretsOnce = false
            if (guardOn() && !allow) {
                // Scans the working-tree copy of every staged file (added or changed).
                val found = (st.added + st.changed).flatMap { com.bloomcode.ide.hub.SecretGuard.scanFile(dir, it) }
                if (found.isNotEmpty()) {
                    runCatching { onBlocked?.invoke(found.map { it.file }.distinct()) }
                    throw com.bloomcode.ide.hub.SecretBlockedException(found)
                }
            }
            git.commit().setMessage(message.trim()).setAuthor(name, email).setCommitter(name, email).call().name.take(7)
        }
    }

    /** Throws away an unfinished merge (conflicts or "resolved but not committed") and goes back to the last commit. */
    fun abortMerge(dir: File) = guard {
        open(dir).use { git ->
            git.reset().setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD).setRef(Constants.HEAD).call()
        }
    }

    fun diff(dir: File, change: FileChange): String = guard {
        open(dir).use { git ->
            val repo = git.repository
            if (change.kind == ChangeKind.Untracked) {
                val f = File(dir, change.path)
                if (f.isFile && f.length() < 200_000) "new file: ${change.path}\n" + f.readLines().joinToString("\n") { "+$it" } else "new file: ${change.path}"
            } else {
                val out = ByteArrayOutputStream()
                DiffFormatter(out).use { df ->
                    df.setRepository(repo)
                    df.setPathFilter(org.eclipse.jgit.treewalk.filter.PathFilter.create(change.path))
                    val headTree = repo.resolve("HEAD^{tree}")
                    val oldTree = CanonicalTreeParser()
                    if (headTree != null) repo.newObjectReader().use { oldTree.reset(it, headTree) }
                    if (change.staged) {
                        val newTree = org.eclipse.jgit.dircache.DirCacheIterator(repo.readDirCache())
                        df.format(if (headTree != null) oldTree else org.eclipse.jgit.treewalk.EmptyTreeIterator(), newTree)
                    } else {
                        val index = org.eclipse.jgit.dircache.DirCacheIterator(repo.readDirCache())
                        df.format(index, FileTreeIterator(repo))
                    }
                }
                out.toString("UTF-8").ifBlank { "No textual changes" }
            }
        }
    }

    fun branches(dir: File): List<BranchInfo> = guard {
        open(dir).use { git ->
            val cur = git.repository.branch
            val local = git.branchList().call().map { BranchInfo(it.name.removePrefix("refs/heads/"), it.name.removePrefix("refs/heads/") == cur, false) }
            val remote = git.branchList().setListMode(org.eclipse.jgit.api.ListBranchCommand.ListMode.REMOTE).call()
                .map { it.name.removePrefix("refs/remotes/") }.filter { !it.endsWith("/HEAD") }.map { BranchInfo(it, false, true) }
            local + remote
        }
    }

    fun createBranch(dir: File, name: String, checkout: Boolean) = guard {
        val n = name.trim()
        if (n.isEmpty() || n.any { it.isWhitespace() || it in "~^:?*[\\" } || n.startsWith("-") || ".." in n) throw IdeException("Invalid branch name")
        open(dir).use { git ->
            if (git.repository.resolve(Constants.HEAD) == null) throw IdeException("Make a first commit before creating branches")
            git.branchCreate().setName(n).call()
            if (checkout) git.checkout().setName(n).call()
        }
    }

    fun checkout(dir: File, name: String) = guard {
        open(dir).use { git ->
            if (name.contains('/') && git.branchList().call().none { it.name == "refs/heads/$name" }) {
                val local = name.substringAfter('/')
                git.checkout().setCreateBranch(true).setName(local).setStartPoint(name).call()
            } else git.checkout().setName(name).call()
        }
    }

    fun deleteBranch(dir: File, name: String) = guard { open(dir).use { it.branchDelete().setBranchNames(name).setForce(false).call() } }

    fun log(dir: File, limit: Int = 50): List<CommitInfo> = guard {
        open(dir).use { git ->
            if (git.repository.resolve(Constants.HEAD) == null) emptyList()
            else git.log().setMaxCount(limit).call().map { CommitInfo(it.name.take(7), it.shortMessage, it.authorIdent.name, it.commitTime * 1000L) }
        }
    }

    fun setRemote(dir: File, url: String) = guard {
        open(dir).use { git ->
            val cfg = git.repository.config
            cfg.setString("remote", "origin", "url", url.trim())
            cfg.setString("remote", "origin", "fetch", "+refs/heads/*:refs/remotes/origin/*")
            cfg.save()
        }
    }

    fun fetch(dir: File): String = guard {
        open(dir).use { git ->
            val r = git.fetch().setCredentialsProvider(creds()).setRemoveDeletedRefs(true).call()
            if (r.trackingRefUpdates.isEmpty()) "Already up to date" else "Fetched ${r.trackingRefUpdates.size} update(s)"
        }
    }

    fun pull(dir: File): String = guard {
        open(dir).use { git ->
            if (git.repository.config.getString("remote", "origin", "url") == null) throw IdeException("No remote is configured")
            when (git.repository.repositoryState) {
                org.eclipse.jgit.lib.RepositoryState.MERGING_RESOLVED -> {
                    // Conflicts are already resolved; the merge only needs its commit. Finish it, then pull.
                    val (name, email) = identity()
                    if (name.isBlank() || email.isBlank()) throw IdeException("Set your name and email in Git > More > GitHub setup.")
                    git.add().addFilepattern(".").call()
                    git.commit().setAuthor(name, email).setCommitter(name, email).call()
                }
                org.eclipse.jgit.lib.RepositoryState.MERGING -> throw IdeException("A merge is still in progress. Resolve the conflicts and commit, or tap Abort merge.")
                else -> {}
            }
            val r = git.pull().setCredentialsProvider(creds()).call()
            if (!r.isSuccessful) {
                val merge = r.mergeResult
                if (merge?.mergeStatus == MergeResult.MergeStatus.CONFLICTING) throw IdeException("Merge conflicts in: ${merge.conflicts?.keys?.joinToString() ?: "files"}. Resolve them in the editor, stage, and commit.")
                throw IdeException("Pull failed: ${r.toString().take(200)}")
            }
            if (r.mergeResult?.mergeStatus == MergeResult.MergeStatus.ALREADY_UP_TO_DATE) "Already up to date" else "Pulled changes"
        }
    }

    fun push(dir: File): String {
        try {
            val r = pushInner(dir)
            runCatching { onPushed?.invoke(dir) }
            return r
        } catch (e: IdeException) {
            if (e.message.orEmpty().startsWith("Push rejected")) runCatching { onPushRejected?.invoke(e.message.orEmpty()) }
            throw e
        }
    }

    private fun pushInner(dir: File): String = guard {
        open(dir).use { git ->
            if (git.repository.config.getString("remote", "origin", "url") == null) throw IdeException("No remote is configured. Add one first.")
            if (token() == null) throw IdeException("Sign in with GitHub in Hub > GitHub, or add a token in Git > More > GitHub setup.")
            val branch = git.repository.branch
            if (git.repository.resolve(Constants.HEAD) == null) throw IdeException("Nothing to push yet: make your first commit.")
            val results = git.push().setRemote("origin").add(branch).setCredentialsProvider(creds()).call()
            val bad = results.flatMap { it.remoteUpdates }.firstOrNull { it.status.name !in setOf("OK", "UP_TO_DATE") }
            if (bad != null) throw IdeException(when (bad.status.name) {
                "REJECTED_NONFASTFORWARD", "REJECTED_REMOTE_CHANGED" -> "Push rejected: pull the latest changes first."
                "REJECTED_OTHER_REASON" -> "Push rejected: ${bad.message ?: "the remote refused it"}"
                else -> "Push failed: ${bad.status}"
            })
            // Remember the upstream so "to push" / "to pull" counts work.
            val cfg = git.repository.config
            cfg.setString("branch", branch, "remote", "origin")
            cfg.setString("branch", branch, "merge", "refs/heads/$branch")
            cfg.save()
            "Pushed $branch to origin"
        }
    }
}
