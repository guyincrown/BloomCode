package com.bloomcode.ide.rpc

import com.bloomcode.ide.core.Redactor
import com.bloomcode.ide.editor.Language

/** What is finally sent to Discord. All text has passed privacy filtering and redaction. */
data class RpcActivity(
    val details: String,
    val state: String?,
    val largeKey: String,
    val largeText: String,
    val smallKey: String?,
    val smallText: String?,
    val startMillis: Long?,
)

/** Discord Developer Portal asset keys. Upload each image under exactly this name (see docs/DISCORD_RPC.md). */
object RpcAssets {
    const val LARGE = "bloomcode_logo"
    fun smallKey(lang: Language): String? = lang.rpcKey?.let { "lang_$it" }
    val allSmallKeys: List<Pair<String, Language>> = Language.entries.mapNotNull { l -> smallKey(l)?.let { it to l } }

    private const val GITHUB_RAW = "https://raw.githubusercontent.com/guyincrown/BloomCodeassets/main/"

    /** Asset key -> file name in github.com/guyincrown/BloomCodeassets (see docs/DISCORD_RPC.md). */
    private val githubFiles = mapOf(
        "bloomcode_logo" to "IMG_20261211_193218.jpg",
        "lang_html" to "5968267.png",
        "lang_typescript" to "images (16).png",
        "lang_javascript" to "images (18).png",
        "lang_python" to "images (19).png",
        "lang_java" to "images (20).png",
        "lang_cpp" to "images (21).png",
        "lang_c" to "images (40).jpeg",
        "lang_kotlin" to "images (41).jpeg",
    )

    /**
     * Discord accepts an uploaded asset key or a public https image URL. Default: load the images from the GitHub assets
     * repo. RPC_ASSET_BASE_URL=keys uses Developer Portal asset keys instead; any other value is a folder holding
     * <key>.png files.
     */
    fun resolve(key: String): String {
        if (key.isEmpty() || key.startsWith("http")) return key
        val base = com.bloomcode.ide.BuildConfig.RPC_ASSET_BASE_URL.trim().trimEnd('/')
        return when {
            base == "keys" -> key
            base.isNotEmpty() -> "$base/$key.png"
            else -> githubFiles[key]?.let { GITHUB_RAW + java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") } ?: key
        }
    }
}

/**
 * The single place where privacy is enforced. Callers hand it the raw IDE state; it only ever reads project name,
 * file name and language through [Vis], which applies the user's settings and sanitising rules, so no event type
 * can bypass them.
 */
object PresenceComposer {
    const val IDLE_AFTER_MS = 10 * 60_000L
    private const val MAX_NAME = 40

    class Vis(private val s: RpcSettings, private val st: PresenceState, private val category: Category, private val fileOverride: String? = null, private val langOverride: Language? = null) {
        /** True when this whole category is hidden: the caller must emit a generic line. */
        val hiddenCategory: Boolean = when (category) {
            Category.App -> false
            Category.Editing -> !s.shareEditing
            Category.Terminal -> !s.shareTerminal
            Category.Bot -> !s.shareBot
            Category.Git -> !s.shareGit
            Category.Build -> !s.shareBuild
        }
        private val open = !s.privateMode && !hiddenCategory
        val project: String? = if (open && s.showProject) clean(st.project) else null
        val file: String? = if (open && s.showFile) clean(fileOverride ?: st.file)?.takeUnless { Redactor.isSensitiveFileName(it) } else null
        val lang: Language? = if (open && s.showLanguage) (langOverride ?: st.lang)?.takeIf { it != Language.PLAIN } else null
        val elapsed: Boolean = open && s.showElapsed
    }

    private fun clean(raw: String?): String? {
        if (raw == null) return null
        val c = raw.substringAfterLast('/').filter { !it.isISOControl() }.replace(Regex("\\s+"), " ").trim()
        if (c.length < 2) return null
        val r = Redactor.redact(c)
        if (r != c) return null
        if (c.length <= MAX_NAME) return c
        val ext = c.substringAfterLast('.', "").take(5)
        val keep = MAX_NAME - ext.length - 2
        return if (ext.isNotEmpty() && keep > 4) c.take(keep).trimEnd() + "…." + ext else c.take(MAX_NAME - 1).trimEnd() + "…"
    }

    private val priority = mapOf(
        JobKind.BotRun to 100, JobKind.Script to 80, JobKind.Build to 70, JobKind.Test to 70, JobKind.NpmInstall to 60,
        JobKind.BotInstall to 60, JobKind.GitClone to 50, JobKind.GitPush to 50, JobKind.GitPull to 50, JobKind.GitFetch to 45,
        JobKind.GitCommit to 45, JobKind.Command to 20,
    )

    private data class Line(val details: String, val state: String?, val category: Category, val lang: Language?, val start: Long?)

    /** Returns null when presence must not be shown (disabled). */
    fun compose(st: PresenceState, s: RpcSettings, now: Long): RpcActivity? {
        if (!s.enabled) return null
        val line = pick(st, s, now)
        return finish(line, st, s)
    }

    private fun pick(st: PresenceState, s: RpcSettings, now: Long): Line {
        st.flash?.takeIf { now < it.until }?.let { return flashLine(it, st, s) }
        st.jobs.values.maxWithOrNull(compareBy<ActiveJob>({ priority[it.kind] ?: 0 }, { it.startedAt }))?.let { return jobLine(it, st, s) }
        if (st.lastEventAt > 0 && now - st.lastEventAt > IDLE_AFTER_MS) {
            val v = Vis(s, st, Category.App)
            return Line("Taking a break", join(v.project), Category.App, v.lang, if (v.elapsed) startOf(st) else null)
        }
        return baseLine(st, s)
    }

    private fun startOf(st: PresenceState) = if (st.projectStart > 0) st.projectStart else st.sessionStart.takeIf { it > 0 }

    private fun join(vararg parts: String?): String? = parts.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }

    private fun position(project: String?, st: PresenceState) =
        listOfNotNull(project, "Ln${st.cursorLine},Col${st.cursorColumn}").joinToString(" • ")

    private fun generic(cat: Category, st: PresenceState, v: Vis) = Line(
        if (v.hiddenCategory || cat == Category.App) "Working in BloomCode" else "Working in BloomCode", null, cat, null, null,
    )

    private fun baseLine(st: PresenceState, s: RpcSettings): Line {
        if (s.privateMode) return Line("Private activity", "In BloomCode", Category.App, null, null)
        val cat = when (st.section) {
            Section.Terminal -> Category.Terminal
            Section.Bot -> Category.Bot
            Section.Git -> Category.Git
            Section.Code, Section.Projects, Section.Settings -> if (st.section == Section.Settings) Category.App else Category.Editing
        }
        val v = Vis(s, st, cat)
        if (v.hiddenCategory) return Line("Working in BloomCode", null, cat, null, null)
        val start = if (v.elapsed) startOf(st) else null
        return when (st.section) {
            Section.Code -> if (st.editing && st.file != null) {
                val details = when {
                    v.file != null -> "Editing ${v.file}"
                    v.lang != null -> "Writing ${v.lang.label}"
                    else -> "Writing code"
                }
                Line(details, position(v.project, st), cat, v.lang, start)
            } else Line("Browsing project files", join(v.project), cat, v.lang, start)
            Section.Projects -> Line("Browsing projects", join(v.project), cat, v.lang, start)
            Section.Terminal -> Line("Using the terminal", join(v.project), cat, v.lang, start)
            Section.Bot -> Line("Developing a Discord bot", join(v.project), cat, Language.JAVASCRIPT.takeIf { v.lang != null }, start)
            Section.Git -> Line("Managing a Git repository", join(v.project), cat, v.lang, start)
            Section.Settings -> Line("Adjusting settings", null, cat, null, start)
        }
    }

    private fun jobLine(j: ActiveJob, st: PresenceState, s: RpcSettings): Line {
        if (s.privateMode) return Line("Private activity", "In BloomCode", Category.App, null, null)
        val v = Vis(s, st, j.category, fileOverride = j.script, langOverride = j.lang)
        if (v.hiddenCategory) return Line("Working in BloomCode", null, j.category, null, null)
        val start = if (v.elapsed) j.startedAt else null
        val pct = j.percent?.let { " ($it%)" } ?: ""
        val scriptLang = v.lang?.label
        val (details, state) = when (j.kind) {
            JobKind.BotRun -> "Running a Discord.js bot" to join(v.project, "Bot online")
            JobKind.BotInstall -> "Installing discord.js" to join(v.project)
            JobKind.NpmInstall -> "Installing dependencies$pct" to join(v.project)
            JobKind.Script -> (when {
                v.file != null -> "Running ${v.file}"
                scriptLang != null -> "Running a $scriptLang script"
                else -> "Running a script"
            }) to join(v.project)
            JobKind.Build -> "Building project$pct" to join(v.project)
            JobKind.Test -> "Running tests$pct" to join(v.project)
            JobKind.Command -> "Running a command" to join(v.project)
            JobKind.GitClone -> "Cloning a repository" to null
            JobKind.GitCommit -> "Committing changes" to join(v.project)
            JobKind.GitPush -> "Pushing to GitHub" to join(v.project)
            JobKind.GitPull -> "Pulling changes" to join(v.project)
            JobKind.GitFetch -> "Fetching changes" to join(v.project)
        }
        val lang = when (j.kind) { JobKind.BotRun, JobKind.BotInstall -> Language.JAVASCRIPT.takeIf { v.lang != null }; else -> v.lang }
        return Line(details, state, j.category, lang, start)
    }

    private fun flashLine(f: Flash, st: PresenceState, s: RpcSettings): Line {
        if (s.privateMode) return Line("Private activity", "In BloomCode", Category.App, null, null)
        val v = Vis(s, st, f.kind.category, fileOverride = f.subject.takeIf { f.kind.name.startsWith("File") || f.kind.name.startsWith("Folder") })
        if (v.hiddenCategory) return Line("Working in BloomCode", null, f.kind.category, null, null)
        val proj = v.project
        val subj = clean(f.subject)?.takeIf { s.showProject || !f.kind.name.startsWith("Project") }
        val start = if (v.elapsed) startOf(st) else null
        val file = v.file
        val d: String; var state: String? = join(proj)
        when (f.kind) {
            FlashKind.AppLaunched -> { d = "BloomCode just spawned"; state = "Developer mode: activated" }
            FlashKind.ProjectCreated -> { d = "Creating a project"; state = join(proj, "New project, zero bugs (hopefully)") }
            FlashKind.ProjectOpened -> { d = "Opening a project"; state = join(proj) }
            FlashKind.ProjectClosed -> { d = "Closing a project"; state = "Nothing to see here" }
            FlashKind.ProjectSwitched -> { d = "Switching projects"; state = join(proj) }
            FlashKind.ProjectImported -> { d = "Importing a project"; state = join(if (s.showProject && !s.privateMode) subj else null) }
            FlashKind.ProjectExported -> { d = "Exporting a project"; state = join(if (s.showProject && !s.privateMode) subj else null) }
            FlashKind.SectionProjects -> d = "Looking for the next big idea"
            FlashKind.SectionCode -> d = "Entering the code dimension"
            FlashKind.SectionTerminal -> d = "Summoning the command line"
            FlashKind.SectionBot -> d = "Teaching robots new tricks"
            FlashKind.SectionGit -> d = "Negotiating with Git"
            FlashKind.SectionSettings -> d = "Changing the laws of BloomCode"
            FlashKind.FileOpened -> { d = if (file != null) "Opened $file" else "Opened a file"; state = join(proj, "Let's cook") }
            FlashKind.FileSwitched -> { d = if (file != null) "Switched to $file" else "Switched files"; state = join(proj, "New tab, new problems") }
            FlashKind.FileCreated -> d = if (file != null) "Creating $file" else "Creating a file"
            FlashKind.FileSaved -> { d = if (file != null) "Saved $file" else "Saved a file"; state = join(proj, "Ctrl + S = happiness") }
            FlashKind.FileRenamed -> d = if (file != null) "Renaming to $file" else "Renaming a file"
            FlashKind.FileDeleted -> d = "Deleting a file"
            FlashKind.FolderCreated -> d = "Creating a folder"
            FlashKind.FolderRenamed -> d = "Renaming a folder"
            FlashKind.FolderDeleted -> d = "Deleting a folder"
            FlashKind.Searching -> { d = "Searching for the bug"; state = join(proj, "The bug is hiding") }
            FlashKind.Replacing -> { d = "Replacing text"; state = join(proj, "Ctrl + H did its thing") }
            FlashKind.Formatting -> { d = "Formatting code"; state = join(proj, "Clean code, clean mind") }
            FlashKind.LanguageSwitched -> { d = if (v.lang != null) "Switching to ${v.lang.label}" else "Switching language"; state = join(proj) }
            FlashKind.TerminalOpened -> d = "Opening the terminal"
            FlashKind.ProcessStopped -> d = "Stopped a process"
            FlashKind.CommandOk -> d = "Command finished"
            FlashKind.CommandFailed -> { d = "Command failed"; state = join(proj, "It works on my machine") }
            FlashKind.BotProjectCreated -> d = "Creating a Discord bot project"
            FlashKind.BotConfigured -> d = "Configuring a Discord bot"
            FlashKind.BotRestarted -> d = "Restarting a Discord bot"
            FlashKind.BotDebugging -> { d = "Debugging a Discord bot"; state = join(proj, "The bot is under investigation") }
            FlashKind.BotDebugOff -> { d = "Stopped bot debugging"; state = join(proj, "Case closed (probably)") }
            FlashKind.BotStopped -> d = "Stopped a Discord bot"
            FlashKind.BotCrashed -> { d = "Discord bot stopped with an error"; state = join(proj, "The bot rage quit") }
            FlashKind.BotInstalled -> d = "Installed discord.js"
            FlashKind.BotInstallFailed -> d = "discord.js install failed"
            FlashKind.GitInit -> d = "Initializing a Git repository"
            FlashKind.GitBranchCreated -> d = "Creating a Git branch"
            FlashKind.GitBranchSwitched -> d = "Switching Git branches"
            FlashKind.GitDone -> d = when (f.subject) {
                JobKind.GitClone.name -> "Cloned a repository"; JobKind.GitCommit.name -> "Committed changes"
                JobKind.GitPush.name -> "Pushed to GitHub"; JobKind.GitPull.name -> "Pulled changes"; else -> "Fetched changes"
            }
            FlashKind.GitFailed -> { d = "Git operation failed"; state = join(proj, "Git said no") }
            FlashKind.BuildOk -> { d = "Build succeeded"; state = join(proj, "It compiled. That's suspicious.") }
            FlashKind.BuildFailed -> { d = "Build failed"; state = join(proj, "Compiler woke up angry") }
            FlashKind.TestsOk -> { d = "Tests passed"; state = join(proj, "We take those") }
            FlashKind.TestsFailed -> { d = "Tests failed"; state = join(proj, "The tests have opinions") }
        }
        val lang = when (f.kind.category) { Category.Bot -> Language.JAVASCRIPT.takeIf { v.lang != null }; else -> v.lang }
        return Line(d, state, f.kind.category, lang, start)
    }

    private fun finish(l: Line, st: PresenceState, s: RpcSettings): RpcActivity {
        val lang = l.lang.takeIf { !s.privateMode && s.showLanguage }
        val inEditor = !s.privateMode && s.shareEditing && st.jobs.isEmpty() && l.category == Category.Editing &&
            st.section == Section.Code && st.editing && st.file != null
        val state = if (inEditor) position(Vis(s, st, Category.Editing).project, st) else l.state
        val small = lang?.let { RpcAssets.smallKey(it) }
        fun safe(t: String?) = t?.let { Redactor.redact(it).filter { c -> !c.isISOControl() }.take(128) }?.takeIf { it.length >= 2 }
        return RpcActivity(
            details = safe(l.details) ?: "Working in BloomCode",
            state = safe(state),
            largeKey = RpcAssets.LARGE,
            largeText = "BloomCode",
            smallKey = small,
            smallText = if (small != null) lang.label else null,
            startMillis = l.start,
        )
    }

    /** Time at which the composed activity will change by itself (flash expiry, idle). Null = no timed change. */
    fun nextChangeAt(st: PresenceState, now: Long): Long? {
        val times = ArrayList<Long>()
        st.flash?.takeIf { now < it.until }?.let { times += it.until }
        if (st.jobs.isEmpty() && st.lastEventAt > 0 && now - st.lastEventAt <= IDLE_AFTER_MS) times += st.lastEventAt + IDLE_AFTER_MS + 1
        return times.minOrNull()
    }
}
