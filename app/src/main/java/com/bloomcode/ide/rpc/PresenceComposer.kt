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
    /** Small image shown while the user is inside the BotForge portal. Hosted in this repo (docs/rpc) so it does not depend on any other repository. */
    const val FORGE = "forge_bots"
    /** Large image while the user is inside the BotForge portal. */
    const val FORGE_LARGE = "botforge_large"
    /**
     * Every BotForge image lives in the same public repo as the BloomCode ones: github.com/guyincrown/BloomCodeassets (branch main).
     * (They used to point at a separate "BotForgeAssets" repo that does not exist, which is why the small images never showed.)
     */
    private const val FORGE_RAW = "https://raw.githubusercontent.com/guyincrown/BloomCodeassets/main/"
    /** Asset key -> file name in github.com/guyincrown/BloomCodeassets (see docs/DISCORD_RPC.md). Also holds the Python icon. */
    private val forgeFiles = mapOf(
        FORGE_LARGE to "IMG_20261218_234849.jpg", "lang_python" to "forge_lang_py.png",
        "forge_bots" to "forge_logo.png", "forge_workflow" to "act_workflow.png", "forge_command" to "act_command.png", "forge_event" to "act_event.png",
        "forge_embed" to "act_embed.png", "forge_components" to "act_components.png", "forge_export" to "act_export.png", "forge_host" to "act_host.png",
        "forge_idle" to "act_idle.png", "forge_ai" to "act_ai.png", "forge_overlay" to "act_overlay.png", "forge_settings" to "act_settings.png",
        "forge_variables" to "act_variables.png", "forge_webhook" to "act_webhook.png",
    )
    /** Public https image for the small icon on the Profile page (the GitHub avatar when signed in). Set by the app. */
    @Volatile var profileImageUrl: String? = null
    /** Shown on the Profile page when no GitHub account is signed in. */
    const val PROFILE_FALLBACK_URL = "https://raw.githubusercontent.com/guyincrown/BloomCodeassets/main/profile-icon-design-free-vector.jpg"
    fun smallKey(lang: Language): String? = lang.rpcKey?.let { "lang_$it" }
    val allSmallKeys: List<Pair<String, Language>> = Language.entries.mapNotNull { l -> smallKey(l)?.let { it to l } }

    private const val GITHUB_RAW = "https://raw.githubusercontent.com/guyincrown/BloomCodeassets/main/"

    /** Asset key -> file name in github.com/guyincrown/BloomCodeassets (see docs/DISCORD_RPC.md). */
    private val githubFiles = mapOf(
        "bloomcode_logo" to "IMG_20261211_193218.jpg",
        "idle_rpc" to "act_idle.png",
        "lang_html" to "5968267.png",
        "lang_typescript" to "images (16).png",
        "lang_javascript" to "images (18).png",
        "lang_python" to "images (19).png",
        "lang_java" to "images (20).png",
        "lang_cpp" to "images (21).png",
        "lang_c" to "images (40).jpeg",
        "lang_kotlin" to "images (41).jpeg",
        "lang_css" to "lang_css.png", "lang_json" to "lang_json.png", "lang_markdown" to "lang_markdown.png",
        "lang_php" to "lang_php.png", "lang_go" to "lang_go.png", "lang_rust" to "lang_rust.png",
        "lang_sql" to "lang_sql.png", "lang_shell" to "lang_shell.png", "lang_yaml" to "lang_yaml.png",
        "act_editing" to "act_editing.png", "act_terminal" to "act_terminal.png", "act_termux" to "act_termux.png",
        "act_git" to "act_git.png", "act_build" to "act_build.png", "act_bot" to "act_bot.png",
        "act_search" to "act_search.png", "act_profile" to "act_profile.png", "act_idle" to "act_idle.png",
    )

    /** Small-image tooltip for each activity icon. */
    val actLabels = mapOf(
        "act_editing" to "Editing", "act_terminal" to "Terminal", "act_termux" to "Termux", "act_git" to "Git",
        "act_build" to "Building", "act_bot" to "Discord bot", "act_search" to "Searching", "act_idle" to "Idle", "act_profile" to "Profile", "forge_workflow" to "BotForge project", "forge_command" to "BotForge command", "forge_event" to "BotForge event",
        "forge_embed" to "BotForge embed", "forge_components" to "BotForge Components v2", "forge_export" to "BotForge export", "forge_host" to "BotForge hosting",
        "forge_idle" to "BotForge idle", FORGE to "BotForge", "forge_ai" to "BotForge starter kits", "forge_overlay" to "BotForge live",
        "forge_settings" to "BotForge settings", "forge_variables" to "BotForge variables", "forge_webhook" to "BotForge webhook",
    )

    /** Languages BloomCode has no editor mode for, recognised by file extension only (the name itself is never sent). */
    private val extLangs = mapOf(
        "php" to ("lang_php" to "PHP"), "go" to ("lang_go" to "Go"), "rs" to ("lang_rust" to "Rust"), "sql" to ("lang_sql" to "SQL"),
        "sh" to ("lang_shell" to "Shell"), "bash" to ("lang_shell" to "Shell"), "yaml" to ("lang_yaml" to "YAML"), "yml" to ("lang_yaml" to "YAML"),
    )
    fun extLanguage(fileName: String?): Pair<String, String>? = fileName?.substringAfterLast('.', "")?.lowercase()?.let { extLangs[it] }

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
            else -> forgeFiles[key]?.let { FORGE_RAW + java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                ?: githubFiles[key]?.let { GITHUB_RAW + java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") } ?: key
        }
    }
}

/**
 * The single place where privacy is enforced. Callers hand it the raw IDE state; it only ever reads project name,
 * file name and language through [Vis], which applies the user's settings and sanitising rules, so no event type
 * can bypass them.
 */
object PresenceComposer {
    /**
     * Idle after this long without any activity. Activity is any IDE event (typing, saving, opening things) AND any touch on
     * the screen (see [IdeEvent.Touched]), so reading code, scrolling logs or browsing the Hub never counts as idle.
     */
    const val IDLE_AFTER_MS = 60_000L

    @Suppress("UNUSED_PARAMETER")
    fun idleAfter(st: PresenceState): Long = IDLE_AFTER_MS
    private const val MAX_NAME = 40
    /** The state line while the user is inside the BotForge portal. */
    private const val FORGE_STATE = "Inside BotForge"

    class Vis(private val s: RpcSettings, private val st: PresenceState, private val category: Category, private val fileOverride: String? = null, private val langOverride: Language? = null) {
        /** True when this whole category is hidden: the caller must emit a generic line. */
        val hiddenCategory: Boolean = when (category) {
            Category.App -> false
            Category.Editing -> !s.shareEditing
            Category.Terminal -> !s.shareTerminal
            Category.Bot -> !s.shareBot
            Category.Git, Category.GitHub -> !s.shareGit
            Category.Build -> !s.shareBuild
            Category.Profile -> !s.shareProfile
        }
        private val open = !s.privateMode && !hiddenCategory
        val project: String? = if (open && s.showProject) clean(st.project) else null
        val file: String? = if (open && s.showFile) clean(fileOverride ?: st.file)?.takeUnless { Redactor.isSensitiveFileName(it) } else null
        val lang: Language? = if (open && s.showLanguage) (langOverride ?: st.lang)?.takeIf { it != Language.PLAIN } else null
        val elapsed: Boolean = open && s.showElapsed
        /** Name (without owner) of the GitHub repo the Hub is working on. Never shown for private repos or while their visibility is unknown. */
        val repo: String? = if (open && s.showProject && !st.hubRepoPrivate) clean(st.hubRepo) else null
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

    private data class Line(val details: String, val state: String?, val category: Category, val lang: Language?, val start: Long?, val icon: String? = null, val forge: Boolean = false)

    /** Returns null when presence must not be shown (disabled). */
    fun compose(st: PresenceState, s: RpcSettings, now: Long, forceIdle: Boolean = false): RpcActivity? {
        if (!s.enabled) return null
        val line = pick(st, s, now, forceIdle)
        return finish(line, st, s)
    }

    private fun pick(st: PresenceState, s: RpcSettings, now: Long, forceIdle: Boolean = false): Line {
        if (forceIdle && st.jobs.isEmpty()) return idleLine(st, s)
        st.flash?.takeIf { now < it.until }?.let { return flashLine(it, st, s) }
        st.jobs.values.maxWithOrNull(compareBy<ActiveJob>({ priority[it.kind] ?: 0 }, { it.startedAt }))?.let { return jobLine(it, st, s) }
        if (st.lastEventAt > 0 && now - st.lastEventAt > idleAfter(st)) return idleLine(st, s)
        return baseLine(st, s)
    }

    /** "Idle" keeps the context the user was in: the GitHub repo on a Hub page, the local project everywhere else. */
    private fun idleLine(st: PresenceState, s: RpcSettings): Line {
        if (st.section == Section.Forge && !s.privateMode) {
            val fv = Vis(s, st, Category.Bot)
            if (!fv.hiddenCategory) return Line(FORGE_STATE, "Idle", Category.Bot, null, if (fv.elapsed) startOf(st) else null, icon = "forge_idle", forge = true)
        }
        val onHub = st.section == Section.Hub
        val v = Vis(s, st, if (onHub) Category.GitHub else Category.App)
        return Line("Idle", join(if (onHub) v.repo else v.project), Category.App, null, if (v.elapsed) startOf(st) else null, icon = "act_idle")
    }

    private fun startOf(st: PresenceState) = if (st.projectStart > 0) st.projectStart else st.sessionStart.takeIf { it > 0 }

    private fun join(vararg parts: String?): String? = parts.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }

    private fun position(project: String?, st: PresenceState) =
        listOfNotNull(project, "Ln${st.cursorLine},Col${st.cursorColumn}").joinToString(" • ")

    private fun baseLine(st: PresenceState, s: RpcSettings): Line {
        if (s.privateMode) return Line("Private activity", "In BloomCode", Category.App, null, null)
        val cat = when (st.section) {
            Section.Terminal -> Category.Terminal
            Section.Bot, Section.Forge -> Category.Bot
            Section.Git -> Category.Git
            Section.Hub -> if (st.hubPage == HubPage.Bot) Category.Bot else Category.GitHub
            Section.Profile -> Category.Profile
            Section.Settings -> Category.App
            Section.Code, Section.Projects -> Category.Editing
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
                Line(details, position(v.project, st), cat, v.lang, start, icon = "act_editing")
            } else Line("Browsing project files", join(v.project), cat, v.lang, start, icon = "act_editing")
            Section.Projects -> Line("Browsing projects", join(v.project), cat, v.lang, start)
            Section.Terminal -> Line("Using the terminal", join(v.project), cat, null, start, icon = "act_terminal")
            Section.Bot -> Line(botDetails(st), botState(st, v.project), cat, null, start, icon = "act_bot")
            Section.Git -> Line("Managing a Git repository", join(v.project), cat, null, start, icon = "act_git")
            Section.Hub -> hubLine(st, v, cat, start)
            Section.Forge -> forgeLine(st, s, v, cat, start)
            Section.Settings -> Line("Adjusting settings", null, cat, null, start)
            Section.Profile -> Line("Managing a profile", null, cat, null, start, icon = "act_profile")
        }
    }

    /** The two lines shown on the Bots tab, shared by the tab-change flash and the steady activity so they match. */
    private fun botDetails(st: PresenceState) = when {
        !st.botRunning -> "Managing Discord bots"
        st.botWeb -> "Hosting a local website"
        else -> "Hosting a Discord bot"
    }

    private fun botState(st: PresenceState, project: String?) = join(project, if (st.botRunning) "Online" else "Offline")

    /**
     * The BotForge portal. Discord keeps showing BloomCode; the state line says the user is inside BotForge (plus the bot project when
     * project names are shown) and the small image is the BotForge logo. Command, event and design names follow the "file names" setting.
     */
    private fun forgeLine(st: PresenceState, s: RpcSettings, v: Vis, cat: Category, start: Long?): Line {
        val f = st.forge
        val item = if (v.file != null) clean(f?.item) else null
        val project = if (v.project != null) clean(f?.project) else null
        // A short, harmless descriptor ("Slash command", "5 steps", "Embed"). Never a name, a token or a message.
        val detail = f?.detail?.filter { !it.isISOControl() }?.take(40)?.takeIf { it.length >= 2 }
        val details = when (f?.spot) {
            ForgeSpot.Project -> "Building a Discord bot"
            ForgeSpot.Command -> if (item != null) "Editing command $item" else "Editing a bot command"
            ForgeSpot.Event -> if (item != null) "Editing event $item" else "Editing a bot event"
            ForgeSpot.Studio -> "Browsing the Studio"
            ForgeSpot.Design -> if (item != null) "Designing embed $item" else "Designing an embed"
            ForgeSpot.DesignV2 -> if (item != null) "Designing layout $item" else "Designing a Components v2 layout"
            ForgeSpot.Exporting -> "Exporting a bot project"
            ForgeSpot.Hosting -> "Hosting a Discord bot"
            ForgeSpot.Live -> "Monitoring a live Discord bot"
            ForgeSpot.Deploy -> "Syncing a bot to GitHub"
            ForgeSpot.Kits -> "Picking bot starter kits"
            ForgeSpot.Settings -> "Tuning BotForge settings"
            ForgeSpot.About -> "Reading about BotForge"
            ForgeSpot.Home, null -> "Browsing bot projects"
        }
        val icon = when (f?.spot) {
            ForgeSpot.Project -> "forge_workflow"; ForgeSpot.Command -> "forge_command"; ForgeSpot.Event -> "forge_event"
            ForgeSpot.Studio, ForgeSpot.Design -> "forge_embed"; ForgeSpot.DesignV2 -> "forge_components"; ForgeSpot.Exporting -> "forge_export"
            ForgeSpot.Hosting -> "forge_host"; ForgeSpot.Live -> "forge_overlay"; ForgeSpot.Deploy -> "forge_export"
            ForgeSpot.Kits -> "forge_ai"; ForgeSpot.Settings -> "forge_settings"; ForgeSpot.About -> RpcAssets.FORGE
            ForgeSpot.Home, null -> RpcAssets.FORGE
        }
        // First line is always "Inside BotForge"; the second says what is being done. The small image is the project's language.
        // Discord cuts the second line at roughly 34 characters, so drop the least important parts until it fits.
        val max = 34
        val state = listOf(join(details, project, detail), join(details, project), join(details, detail), details)
            .firstOrNull { it != null && it.length <= max } ?: details.take(max - 1) + "…"
        return Line(FORGE_STATE, state, cat, f?.lang, start, icon = icon, forge = true)
    }

    /** One line per Hub page. The state line is the GitHub repo when it may be shown, otherwise the name of the page. */
    private fun hubLine(st: PresenceState, v: Vis, cat: Category, start: Long?): Line {
        val page = st.hubPage ?: HubPage.Repos
        val chosen = st.hubRepo != null          // a repo is open, even if its name is hidden
        val (details, label, icon) = when (page) {
            HubPage.Account -> Triple("Managing a GitHub account", "GitHub account", "act_git")
            HubPage.Repos -> Triple(if (chosen) "Managing a GitHub repository" else "Browsing GitHub repositories", "GitHub repositories", "act_git")
            HubPage.Actions -> Triple(if (chosen) "Watching GitHub Actions" else "Choosing a repository", "GitHub Actions", "act_build")
            HubPage.Pages -> Triple(if (chosen) "Managing GitHub Pages" else "Choosing a repository", "GitHub Pages", "act_git")
            HubPage.Releases -> Triple(if (chosen) "Managing releases" else "Choosing a repository", "GitHub releases", "act_git")
            HubPage.Secrets -> Triple(if (chosen) "Managing repository secrets" else "Choosing a repository", "GitHub secrets", "act_git")
            HubPage.Search -> Triple("Searching GitHub code", "GitHub code search", "act_search")
            HubPage.Bot -> Triple("Managing a Discord bot", "Hub · Bot", "act_bot")
            HubPage.Server -> Triple("Managing a server", "Hub · Server", "act_terminal")
            HubPage.Settings -> Triple("Adjusting Hub settings", "Hub settings", null)
            HubPage.Profile -> Triple("Managing a profile", "Profile", "act_profile")
        }
        return Line(details, v.repo ?: label, cat, null, start, icon = icon)
    }

    private fun jobLine(j: ActiveJob, st: PresenceState, s: RpcSettings): Line {
        if (s.privateMode) return Line("Private activity", "In BloomCode", Category.App, null, null)
        val v = Vis(s, st, j.category, fileOverride = j.script, langOverride = j.lang)
        if (v.hiddenCategory) return Line("Working in BloomCode", null, j.category, null, null)
        val start = if (v.elapsed) j.startedAt else null
        val pct = j.percent?.let { " ($it%)" } ?: ""
        val scriptLang = v.lang?.label
        val (details, state) = when (j.kind) {
            JobKind.BotRun -> "Running a Discord.js bot" to join(v.project, "Bot running")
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
            JobKind.GitCommit -> "Committing changes" to join(v.project, j.commit?.let { "Commit #$it" })
            JobKind.GitPush -> "Pushing to GitHub" to join(v.project, j.commit?.let { "Commit #$it" })
            JobKind.GitPull -> "Pulling changes" to join(v.project)
            JobKind.GitFetch -> "Fetching changes" to join(v.project)
        }
        val lang = when (j.kind) { JobKind.BotRun, JobKind.BotInstall -> Language.JAVASCRIPT.takeIf { v.lang != null }; else -> v.lang }
        return Line(details, state, j.category, if (j.category == Category.Terminal || j.category == Category.Build || j.category == Category.Git) null else lang, start, icon = iconFor(j.category))
    }

    private fun iconFor(c: Category): String? = when (c) {
        Category.Terminal -> "act_terminal"; Category.Build -> "act_build"; Category.Bot -> "act_bot"; Category.Git -> "act_git"; Category.Editing -> "act_editing"; Category.Profile -> "act_profile"; Category.GitHub -> "act_git"; Category.App -> null
    }

    private fun flashLine(f: Flash, st: PresenceState, s: RpcSettings): Line {
        if (s.privateMode) return Line("Private activity", "In BloomCode", Category.App, null, null)
        val v = Vis(s, st, f.kind.category, fileOverride = f.subject.takeIf { f.kind.name.startsWith("File") || f.kind.name.startsWith("Folder") })
        if (v.hiddenCategory) return Line("Working in BloomCode", null, f.kind.category, null, null)
        val proj = v.project
        val subj = clean(f.subject)?.takeIf { s.showProject || !f.kind.name.startsWith("Project") }
        val start = if (v.elapsed) startOf(st) else null
        val file = v.file
        val d: String
        // Hub flashes talk about the GitHub repo, never the local project.
        var state: String? = if (f.kind.category == Category.GitHub) join(v.repo) else join(proj)
        when (f.kind) {
            FlashKind.AppLaunched -> { d = "BloomCode started"; state = "IDE session started" }
            FlashKind.ProjectCreated -> { d = "Creating a project"; state = join(proj, "Project created") }
            FlashKind.ProjectOpened -> { d = "Opening a project"; state = join(proj) }
            FlashKind.ProjectClosed -> { d = "Closing a project"; state = "Project closed" }
            FlashKind.ProjectSwitched -> { d = "Switching projects"; state = join(proj) }
            FlashKind.ProjectImported -> { d = "Importing a project"; state = join(if (s.showProject && !s.privateMode) subj else null) }
            FlashKind.ProjectExported -> { d = "Exporting a project"; state = join(if (s.showProject && !s.privateMode) subj else null) }
            FlashKind.SectionProjects -> d = "Browsing projects"
            FlashKind.SectionCode -> d = "Using the code editor"
            FlashKind.SectionTerminal -> d = "Using the terminal"
            FlashKind.SectionBot -> { d = botDetails(st); state = botState(st, proj) }
            FlashKind.SectionForge -> { d = "Entering BotForge"; state = FORGE_STATE }
            FlashKind.SectionGit -> d = "Managing Git repository"
            FlashKind.SectionHub -> { d = "Using the GitHub Hub"; state = null }
            FlashKind.SectionSettings -> d = "Viewing settings"
            FlashKind.SectionProfile -> d = "Viewing a profile"
            FlashKind.ProfileSwitched -> d = "Switching profiles"
            FlashKind.ProfileCreated -> d = "Creating a profile"
            FlashKind.ProfileEdited -> d = "Editing a profile"
            FlashKind.ProfilePhotoChanged -> d = "Changing profile picture"
            FlashKind.ProfilePhotoRemoved -> d = "Removing profile picture"
            FlashKind.ProfileSignedIn -> d = "Signed in with Google"
            FlashKind.ProfileBackedUp -> d = "Backed up to the cloud"
            FlashKind.ProfileRestored -> d = "Restored a backup"
            FlashKind.ProfileExported -> d = "Exporting a profile"
            FlashKind.ProfileImported -> d = "Importing a profile"
            FlashKind.ProfileDeleted -> d = "Deleting a profile"
            FlashKind.ProfileBackupFile -> d = "Creating a backup file"
            FlashKind.FileOpened -> { d = if (file != null) "Opened $file" else "Opened a file"; state = join(proj, "File opened") }
            FlashKind.FileSwitched -> { d = if (file != null) "Switched to $file" else "Switched files"; state = join(proj, "File switched") }
            FlashKind.FileCreated -> d = if (file != null) "Creating $file" else "Creating a file"
            FlashKind.FileSaved -> { d = if (file != null) "Saved $file" else "Saved a file"; state = join(proj, "File saved") }
            FlashKind.FileRenamed -> d = if (file != null) "Renaming to $file" else "Renaming a file"
            FlashKind.FileDeleted -> d = "Deleting a file"
            FlashKind.FolderCreated -> d = "Creating a folder"
            FlashKind.FolderRenamed -> d = "Renaming a folder"
            FlashKind.FolderDeleted -> d = "Deleting a folder"
            FlashKind.Searching -> { d = "Searching files"; state = join(proj, "Search in progress") }
            FlashKind.Replacing -> { d = "Replacing text"; state = join(proj, "Text replacement") }
            FlashKind.Formatting -> { d = "Formatting code"; state = join(proj, "Code formatted") }
            FlashKind.LanguageSwitched -> { d = if (v.lang != null) "Switching to ${v.lang.label}" else "Switching language"; state = join(proj) }
            FlashKind.TermuxRun -> { d = "Running in Termux"; state = join(proj) }
            FlashKind.TerminalOpened -> d = "Opening the terminal"
            FlashKind.ProcessStopped -> d = "Stopped a process"
            FlashKind.CommandOk -> d = "Command finished"
            FlashKind.CommandFailed -> { d = "Command failed"; state = join(proj, "Command completed") }
            FlashKind.BotProjectCreated -> d = "Creating a Discord bot project"
            FlashKind.BotConfigured -> d = "Configuring a Discord bot"
            FlashKind.BotRestarted -> d = "Restarting a Discord bot"
            FlashKind.BotDebugging -> { d = "Debugging a Discord bot"; state = join(proj, "Debugging in progress") }
            FlashKind.BotDebugOff -> { d = "Stopped bot debugging"; state = join(proj, "Debugging stopped") }
            FlashKind.BotStopped -> d = "Stopped a Discord bot"
            FlashKind.BotCrashed -> { d = "Discord bot stopped with an error"; state = join(proj, "Process terminated unexpectedly") }
            FlashKind.BotInstalled -> d = "Installed discord.js"
            FlashKind.BotInstallFailed -> d = "discord.js install failed"
            FlashKind.GitInit -> d = "Initializing a Git repository"
            FlashKind.GitBranchCreated -> d = "Creating a Git branch"
            FlashKind.GitBranchSwitched -> d = "Switching Git branches"
            FlashKind.GitDone -> { state = join(proj, f.commit?.let { "Commit #$it" }); d = when (f.subject) {
                JobKind.GitClone.name -> "Cloned a repository"; JobKind.GitCommit.name -> "Committed changes"
                JobKind.GitPush.name -> "Pushed to GitHub"; JobKind.GitPull.name -> "Pulled changes"; else -> "Fetched changes"
            } }
            FlashKind.GitFailed -> { d = "Git operation failed"; state = join(proj, "Operation unsuccessful") }
            FlashKind.HubCommitted -> d = "Committed to GitHub"
            FlashKind.HubPullRequest -> d = "Opened a pull request"
            FlashKind.HubRunRerun -> d = "Re-running failed jobs"
            FlashKind.HubRunCancelled -> d = "Cancelled a workflow run"
            FlashKind.HubPagesOn -> d = "Enabled GitHub Pages"
            FlashKind.HubPagesOff -> d = "Disabled GitHub Pages"
            FlashKind.HubReleased -> d = "Created a release"
            FlashKind.HubSecretSaved -> d = "Updated a repository secret"
            FlashKind.HubSecretDeleted -> d = "Removed a repository secret"
            FlashKind.HubSearched -> { d = "Searching GitHub code"; state = "GitHub code search" }
            FlashKind.HubSignedIn -> { d = "Signed in to GitHub"; state = null }
            FlashKind.HubSignedOut -> { d = "Signed out of GitHub"; state = null }
            FlashKind.BuildOk -> { d = "Build succeeded"; state = join(proj, "Build completed successfully") }
            FlashKind.BuildFailed -> { d = "Build failed"; state = join(proj, "Build failed") }
            FlashKind.TestsOk -> { d = "Tests passed"; state = join(proj, "All tests passed") }
            FlashKind.TestsFailed -> { d = "Tests failed"; state = join(proj, "Some tests failed") }
        }
        val lang = when (f.kind.category) { Category.Bot -> null; Category.Terminal, Category.Build, Category.Git, Category.GitHub, Category.Profile -> null; else -> v.lang }
        val icon = when (f.kind) {
            FlashKind.Searching, FlashKind.Replacing -> "act_search"
            FlashKind.TermuxRun -> "act_termux"
            FlashKind.HubSearched -> "act_search"
            FlashKind.HubRunRerun, FlashKind.HubRunCancelled -> "act_build"
            else -> iconFor(f.kind.category)
        }
        return Line(d, state, f.kind.category, lang, start, icon = icon)
    }

    private fun finish(l: Line, st: PresenceState, s: RpcSettings): RpcActivity {
        val lang = l.lang.takeIf { !s.privateMode && s.showLanguage }
        val inEditor = !s.privateMode && s.shareEditing && st.jobs.isEmpty() && l.category == Category.Editing &&
            st.section == Section.Code && st.editing && st.file != null
        val state = if (inEditor) position(Vis(s, st, Category.Editing).project, st) else l.state
        val ext = if (lang == null && !s.privateMode && s.showLanguage && s.shareEditing && l.category == Category.Editing) RpcAssets.extLanguage(st.file) else null
        val photo = if (l.category == Category.Profile && !s.privateMode && s.shareProfile) (RpcAssets.profileImageUrl ?: RpcAssets.PROFILE_FALLBACK_URL) else null
        val small = photo ?: lang?.let { RpcAssets.smallKey(it) } ?: ext?.first ?: l.icon?.takeIf { !s.privateMode }
        fun safe(t: String?) = t?.let { Redactor.redact(it).filter { c -> !c.isISOControl() }.take(128) }?.takeIf { it.length >= 2 }
        return RpcActivity(
            details = safe(l.details) ?: "Working in BloomCode",
            state = safe(state),
            largeKey = RpcAssets.LARGE,
            largeText = "BloomCode",
            smallKey = small,
            smallText = when { photo != null -> "Profile"; lang != null -> lang.label; ext != null -> ext.second; small != null -> RpcAssets.actLabels[small]; else -> null },
            startMillis = l.start,
        )
    }

    /** Time at which the composed activity will change by itself (flash expiry, idle). Null = no timed change. */
    fun nextChangeAt(st: PresenceState, now: Long): Long? {
        val times = ArrayList<Long>()
        st.flash?.takeIf { now < it.until }?.let { times += it.until }
        if (st.jobs.isEmpty() && st.lastEventAt > 0 && now - st.lastEventAt <= idleAfter(st)) times += st.lastEventAt + idleAfter(st) + 1
        return times.minOrNull()
    }
}
