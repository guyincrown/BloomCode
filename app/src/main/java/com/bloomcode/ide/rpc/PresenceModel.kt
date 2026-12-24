package com.bloomcode.ide.rpc

import com.bloomcode.ide.editor.Language

enum class Category { App, Editing, Terminal, Bot, Git, GitHub, Build, Profile }

enum class FlashKind(val category: Category) {
    ProjectCreated(Category.Editing), ProjectOpened(Category.Editing), ProjectClosed(Category.Editing), ProjectSwitched(Category.Editing),
    ProjectImported(Category.Editing), ProjectExported(Category.Editing),
    AppLaunched(Category.App),
    SectionProjects(Category.App), SectionCode(Category.Editing), SectionTerminal(Category.Terminal), SectionBot(Category.Bot), SectionGit(Category.Git), SectionHub(Category.GitHub), SectionSettings(Category.App), SectionProfile(Category.Profile), SectionForge(Category.Bot),
    ProfileSwitched(Category.Profile), ProfileCreated(Category.Profile), ProfileEdited(Category.Profile), ProfilePhotoChanged(Category.Profile), ProfilePhotoRemoved(Category.Profile),
    ProfileSignedIn(Category.Profile), ProfileBackedUp(Category.Profile), ProfileRestored(Category.Profile), ProfileExported(Category.Profile), ProfileImported(Category.Profile),
    ProfileDeleted(Category.Profile), ProfileBackupFile(Category.Profile),
    FileOpened(Category.Editing), FileSwitched(Category.Editing), FileCreated(Category.Editing), FileSaved(Category.Editing), FileRenamed(Category.Editing), FileDeleted(Category.Editing),
    FolderCreated(Category.Editing), FolderRenamed(Category.Editing), FolderDeleted(Category.Editing),
    Searching(Category.Editing), Replacing(Category.Editing), Formatting(Category.Editing), LanguageSwitched(Category.Editing),
    TermuxRun(Category.Terminal), TerminalOpened(Category.Terminal), ProcessStopped(Category.Terminal), CommandOk(Category.Terminal), CommandFailed(Category.Terminal),
    BotProjectCreated(Category.Bot), BotConfigured(Category.Bot), BotRestarted(Category.Bot), BotDebugging(Category.Bot), BotDebugOff(Category.Bot),
    BotStopped(Category.Bot), BotCrashed(Category.Bot), BotInstalled(Category.Bot), BotInstallFailed(Category.Bot),
    GitInit(Category.Git), GitBranchCreated(Category.Git), GitBranchSwitched(Category.Git), GitDone(Category.Git), GitFailed(Category.Git),
    BuildOk(Category.Build), BuildFailed(Category.Build), TestsOk(Category.Build), TestsFailed(Category.Build),
    HubCommitted(Category.GitHub), HubPullRequest(Category.GitHub), HubRunRerun(Category.GitHub), HubRunCancelled(Category.GitHub),
    HubPagesOn(Category.GitHub), HubPagesOff(Category.GitHub), HubReleased(Category.GitHub), HubSecretSaved(Category.GitHub),
    HubSecretDeleted(Category.GitHub), HubSearched(Category.GitHub), HubSignedIn(Category.GitHub), HubSignedOut(Category.GitHub),
}

data class ActiveJob(val id: String, val kind: JobKind, val startedAt: Long, val script: String?, val lang: Language?, val percent: Int?, val commit: Int? = null) {
    val category: Category get() = when (kind) {
        JobKind.Command, JobKind.NpmInstall, JobKind.Script -> Category.Terminal
        JobKind.Test, JobKind.Build -> Category.Build
        JobKind.BotInstall, JobKind.BotRun -> Category.Bot
        else -> Category.Git
    }
}

data class Flash(val kind: FlashKind, val subject: String?, val until: Long, val commit: Int? = null)

data class PresenceState(
    val section: Section = Section.Projects,
    val project: String? = null,
    val file: String? = null,
    val lang: Language? = null,
    val editing: Boolean = false,
    val jobs: Map<String, ActiveJob> = emptyMap(),
    val flash: Flash? = null,
    val sessionStart: Long = 0,
    val projectStart: Long = 0,
    val lastEventAt: Long = 0,
    val botDebug: Boolean = false,
    val botRunning: Boolean = false,
    val botWeb: Boolean = false,
    val cursorLine: Int = 1,
    val cursorColumn: Int = 1,
    /** The open Hub page (null outside the Hub and on the Profile page) and the GitHub repo it works on. Cleared when the user leaves the Hub. */
    val hubPage: HubPage? = null,
    val hubRepo: String? = null,
    val hubRepoPrivate: Boolean = false,
    /** What the user is doing inside the BotForge portal (null outside it). */
    val forge: IdeEvent.ForgeAt? = null,
)

object PresenceModel {
    const val FLASH_MS = 8_000L

    /** Events that fire many times per second while typing; the engine debounces publishing for them. */
    fun isNoisy(e: IdeEvent) = e is IdeEvent.File && e.action == FileAction.Edited || e is IdeEvent.CursorMoved || e is IdeEvent.JobProgress || e is IdeEvent.Touched

    fun reduce(s: PresenceState, e: IdeEvent, now: Long): PresenceState {
        val base = s.copy(lastEventAt = if (e is IdeEvent.JobProgress) s.lastEventAt else now)
        fun flash(k: FlashKind, subject: String? = null) = base.copy(flash = Flash(k, subject, now + FLASH_MS))
        return when (e) {
            IdeEvent.AppOpened -> base.copy(sessionStart = if (s.sessionStart == 0L) now else s.sessionStart,
                flash = Flash(FlashKind.AppLaunched, null, now + FLASH_MS))
            IdeEvent.AppResumed -> base.copy(sessionStart = if (s.sessionStart == 0L) now else s.sessionStart)
            IdeEvent.AppBackgrounded -> base
            is IdeEvent.SectionChanged -> {
                val k = when (e.section) {
                    Section.Projects -> FlashKind.SectionProjects
                    Section.Code -> FlashKind.SectionCode
                    Section.Terminal -> FlashKind.SectionTerminal
                    Section.Bot -> FlashKind.SectionBot
                    Section.Git -> FlashKind.SectionGit
                    Section.Hub -> FlashKind.SectionHub
                    Section.Settings -> FlashKind.SectionSettings
                    Section.Profile -> FlashKind.SectionProfile
                    Section.Forge -> FlashKind.SectionForge
                }
                // Leaving the Hub forgets its page and repo, so the next section never shows GitHub details.
                val keepHub = e.section == Section.Hub
                base.copy(section = e.section, editing = e.section == Section.Code && s.file != null,
                    hubPage = if (keepHub) s.hubPage else null, hubRepo = if (keepHub) s.hubRepo else null, hubRepoPrivate = keepHub && s.hubRepoPrivate,
                    forge = if (e.section == Section.Forge) s.forge else null,
                    flash = Flash(k, null, now + FLASH_MS))
            }
            is IdeEvent.Project -> when (e.action) {
                ProjectAction.Created -> flash(FlashKind.ProjectCreated, e.name).copy(project = e.name, file = null, lang = null, editing = false, projectStart = now)
                ProjectAction.Opened -> flash(FlashKind.ProjectOpened, e.name).copy(project = e.name, file = null, lang = null, editing = false, projectStart = now)
                ProjectAction.Switched -> flash(FlashKind.ProjectSwitched, e.name).copy(project = e.name, file = null, lang = null, editing = false, projectStart = now)
                ProjectAction.Closed -> flash(FlashKind.ProjectClosed).copy(project = null, file = null, lang = null, editing = false, projectStart = 0)
                ProjectAction.Imported -> flash(FlashKind.ProjectImported, e.name)
                ProjectAction.Exported -> flash(FlashKind.ProjectExported, e.name)
            }
            is IdeEvent.File -> when (e.action) {
                FileAction.Opened -> flash(FlashKind.FileOpened, e.name).copy(file = e.name, lang = e.lang ?: s.lang, editing = true, section = Section.Code)
                FileAction.Switched -> flash(FlashKind.FileSwitched, e.name).copy(file = e.name, lang = e.lang ?: s.lang, editing = true, section = Section.Code)
                FileAction.Edited -> base.copy(file = e.name, lang = e.lang ?: s.lang, editing = true)
                FileAction.Created -> (if (e.isFolder) flash(FlashKind.FolderCreated, e.name) else flash(FlashKind.FileCreated, e.name))
                FileAction.Saved -> flash(FlashKind.FileSaved, e.name)
                FileAction.Renamed -> (if (e.isFolder) flash(FlashKind.FolderRenamed, e.name) else flash(FlashKind.FileRenamed, e.name))
                    .let { if (!e.isFolder && s.file != null) it.copy(file = e.name) else it }
                FileAction.Deleted -> (if (e.isFolder) flash(FlashKind.FolderDeleted, e.name) else flash(FlashKind.FileDeleted, e.name))
                    .let { if (!e.isFolder && e.name == s.file) it.copy(file = null, editing = false) else it }
            }
            is IdeEvent.LanguageChanged -> flash(FlashKind.LanguageSwitched, e.lang.label).copy(lang = e.lang)
            is IdeEvent.CursorMoved -> base.copy(cursorLine = e.line.coerceAtLeast(1), cursorColumn = e.column.coerceAtLeast(1), flash = null)
            IdeEvent.Touched -> base
            is IdeEvent.HubPageOpened ->
                // The page line itself says what the user is doing, so a page change shows it at once (no flash).
                // This sets the section itself, so it does not matter whether it arrives before or after SectionChanged.
                if (e.page == HubPage.Profile) base.copy(section = Section.Profile, hubPage = null, hubRepo = null, hubRepoPrivate = false, editing = false, flash = null)
                else base.copy(section = Section.Hub, hubPage = e.page, hubRepo = e.repo, hubRepoPrivate = e.isPrivate, editing = false, flash = null)
            is IdeEvent.Hub -> flash(when (e.action) {
                HubAction.Committed -> FlashKind.HubCommitted; HubAction.PullRequestOpened -> FlashKind.HubPullRequest
                HubAction.RunRerun -> FlashKind.HubRunRerun; HubAction.RunCancelled -> FlashKind.HubRunCancelled
                HubAction.PagesEnabled -> FlashKind.HubPagesOn; HubAction.PagesDisabled -> FlashKind.HubPagesOff
                HubAction.ReleaseCreated -> FlashKind.HubReleased; HubAction.SecretSaved -> FlashKind.HubSecretSaved
                HubAction.SecretDeleted -> FlashKind.HubSecretDeleted; HubAction.Searched -> FlashKind.HubSearched
                HubAction.SignedIn -> FlashKind.HubSignedIn; HubAction.SignedOut -> FlashKind.HubSignedOut
            })
            // The portal's own page line says what the user is doing, so it shows at once (no flash), like the Hub pages.
            is IdeEvent.ForgeAt -> base.copy(section = Section.Forge, forge = e, editing = false, hubPage = null, hubRepo = null, hubRepoPrivate = false, flash = null)
            IdeEvent.SearchStarted -> flash(FlashKind.Searching)
            IdeEvent.Replaced -> flash(FlashKind.Replacing)
            IdeEvent.Formatted -> flash(FlashKind.Formatting)
            IdeEvent.TermuxRun -> flash(FlashKind.TermuxRun).copy(section = Section.Terminal, editing = false)
            IdeEvent.TerminalOpened -> flash(FlashKind.TerminalOpened).copy(section = Section.Terminal, editing = false)
            is IdeEvent.JobStarted -> base.copy(jobs = s.jobs + (e.id to ActiveJob(e.id, e.kind, now, e.script, e.lang, null, e.commit)), flash = null)
            is IdeEvent.JobProgress -> s.jobs[e.id]?.let { s.copy(jobs = s.jobs + (e.id to it.copy(percent = e.percent.coerceIn(0, 100)))) } ?: s
            is IdeEvent.JobFinished -> {
                val job = s.jobs[e.id]
                val rest = base.copy(jobs = s.jobs - e.id)
                if (job == null) rest else {
                    val k = when {
                        e.stopped && job.kind == JobKind.BotRun -> FlashKind.BotStopped
                        e.stopped -> FlashKind.ProcessStopped
                        else -> when (job.kind) {
                            JobKind.BotRun -> if (e.ok) FlashKind.BotStopped else FlashKind.BotCrashed
                            JobKind.BotInstall -> if (e.ok) FlashKind.BotInstalled else FlashKind.BotInstallFailed
                            JobKind.Build -> if (e.ok) FlashKind.BuildOk else FlashKind.BuildFailed
                            JobKind.Test -> if (e.ok) FlashKind.TestsOk else FlashKind.TestsFailed
                            JobKind.GitClone, JobKind.GitCommit, JobKind.GitPush, JobKind.GitPull, JobKind.GitFetch ->
                                if (e.ok) FlashKind.GitDone else FlashKind.GitFailed
                            else -> if (e.ok) FlashKind.CommandOk else FlashKind.CommandFailed
                        }
                    }
                    // Remember what finished so the flash can name it ("Pushed to GitHub").
                    rest.copy(flash = Flash(k, job.kind.name, now + FLASH_MS, job.commit))
                }
            }
            is IdeEvent.BotPanel -> base.copy(botRunning = e.running, botWeb = e.web)
            is IdeEvent.Bot -> when (e.action) {
                BotAction.ProjectCreated -> flash(FlashKind.BotProjectCreated)
                BotAction.Configured -> flash(FlashKind.BotConfigured)
                BotAction.Restarted -> flash(FlashKind.BotRestarted)
                BotAction.DebugOn -> flash(FlashKind.BotDebugging).copy(botDebug = true)
                BotAction.DebugOff -> flash(FlashKind.BotDebugOff).copy(botDebug = false)
            }
            is IdeEvent.Profile -> flash(when (e.action) {
                ProfileAction.Switched -> FlashKind.ProfileSwitched; ProfileAction.Created -> FlashKind.ProfileCreated; ProfileAction.Edited -> FlashKind.ProfileEdited
                ProfileAction.PhotoChanged -> FlashKind.ProfilePhotoChanged; ProfileAction.PhotoRemoved -> FlashKind.ProfilePhotoRemoved; ProfileAction.SignedIn -> FlashKind.ProfileSignedIn
                ProfileAction.BackedUp -> FlashKind.ProfileBackedUp; ProfileAction.Restored -> FlashKind.ProfileRestored; ProfileAction.Exported -> FlashKind.ProfileExported
                ProfileAction.Imported -> FlashKind.ProfileImported; ProfileAction.Deleted -> FlashKind.ProfileDeleted; ProfileAction.BackupFile -> FlashKind.ProfileBackupFile
            }).let { if (it.section == Section.Hub) it else it.copy(section = Section.Profile, editing = false) }
            is IdeEvent.Git -> when (e.action) {
                GitAction.Init -> flash(FlashKind.GitInit)
                GitAction.BranchCreated -> flash(FlashKind.GitBranchCreated)
                GitAction.BranchSwitched -> flash(FlashKind.GitBranchSwitched)
            }
        }
    }
}
