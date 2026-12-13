package com.bloomcode.ide.hub

/** One file in a remote commit. [op] is "edit", "new" or "delete"; [sha] is the blob sha the edit was based on; [content] null = delete. */
class PendingFile(val path: String, val op: String, val sha: String, val content: ByteArray?)
class CommitOutcome(val summary: String, val shas: Map<String, String>, val dest: String, val prUrl: String?)

/**
 * Sends a set of changes to GitHub as ONE commit. Shared by the commit sheet and the offline-queue flush. The secret guard
 * is NOT run here (callers run it before, so a blocked commit can never reach the queue).
 */
object CommitRunner {
    fun execute(token: String?, repo: String, target: String, newBranch: String?, openPr: Boolean, message: String, files: List<PendingFile>): CommitOutcome {
        val msg = message.trim()
        var work = files
        if (files.size > 1) {
            // The Git Data API has no sha check, so it would silently overwrite newer work. Check every file first.
            val kept = ArrayList<PendingFile>()
            for (f in files) {
                val cur = GhMisc.fileSha(token, repo, f.path, target)
                when (f.op) {
                    "edit" -> if (cur != f.sha) throw ConflictException(if (cur == null) "${f.path} was deleted on GitHub." else "${f.path} changed on GitHub since you opened it.")
                    "new" -> if (cur != null) throw ConflictException("${f.path} already exists on GitHub.")
                    "delete" -> { if (cur == null) continue; if (cur != f.sha) throw ConflictException("${f.path} changed on GitHub since you opened it.") }
                }
                kept += f
            }
            work = kept
            if (work.isEmpty()) return CommitOutcome("Nothing to commit: the files were already deleted on GitHub.", emptyMap(), target, null)
        }
        val dest = newBranch ?: target
        if (newBranch != null) GhRepos.createBranch(token, repo, newBranch, target)
        val shas = HashMap<String, String>()
        if (work.size == 1) {
            val f = work[0]
            if (f.content == null) GhRepos.deleteFile(token, repo, f.path, f.sha, msg, dest)
            else shas[f.path] = GhRepos.putFile(token, repo, f.path, String(f.content, Charsets.UTF_8), f.sha.takeIf { f.op == "edit" && it.isNotEmpty() }, msg, dest)
        } else {
            shas.putAll(GhRepos.commitFiles(token, repo, dest, msg, work.map { ChangeSpec(it.path, it.content) }))
        }
        val pr = if (newBranch != null && openPr) GhRepos.createPr(token, repo, msg.lines().first(), newBranch, target) else null
        val n = work.size
        return CommitOutcome("Committed $n file${if (n == 1) "" else "s"} to $dest" + (if (pr != null && pr.isNotEmpty()) "\nPull request: $pr" else ""), shas, dest, pr)
    }
}
