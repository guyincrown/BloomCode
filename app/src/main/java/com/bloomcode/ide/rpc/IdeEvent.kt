package com.bloomcode.ide.rpc

import com.bloomcode.ide.editor.Language

enum class Section(val label: String) { Projects("Projects"), Code("Code"), Terminal("Terminal"), Bot("Bot"), Git("Git"), Hub("Hub"), Profile("Profile"), Settings("Settings"), Forge("BotForge") }

/** Where the user is inside the BotForge portal. */
enum class ForgeSpot { Home, Project, Command, Event, Studio, Design, DesignV2, Exporting, Hosting, Live, Deploy, Kits, Settings, About }

/** The pages of the Hub tab. [key] is the id the Hub screen uses for the page. */
enum class HubPage(val key: String) {
    Profile("profile"), Account("account"), Repos("repos"), Actions("actions"), Pages("pages"),
    Releases("releases"), Secrets("secrets"), Search("search"), Bot("bot"), Server("server"), Settings("settings");

    /** Pages that work on one chosen repository. */
    val needsRepo: Boolean get() = this == Actions || this == Pages || this == Releases || this == Secrets

    companion object { fun fromKey(key: String): HubPage = entries.firstOrNull { it.key == key } ?: Settings }
}

/** Things done on GitHub from the Hub. Never carries names, messages, secret names or search terms. */
enum class HubAction { Committed, PullRequestOpened, RunRerun, RunCancelled, PagesEnabled, PagesDisabled, ReleaseCreated, SecretSaved, SecretDeleted, Searched, SignedIn, SignedOut }

enum class ProjectAction { Created, Opened, Closed, Switched, Imported, Exported }
enum class FileAction { Created, Opened, Edited, Saved, Renamed, Deleted, Switched }
enum class BotAction { ProjectCreated, Configured, Restarted, DebugOn, DebugOff }
enum class ProfileAction { Switched, Created, Edited, PhotoChanged, PhotoRemoved, SignedIn, BackedUp, Restored, Exported, Imported, Deleted, BackupFile }
enum class GitAction { Init, BranchCreated, BranchSwitched }

enum class JobKind {
    Command, NpmInstall, Script, Test, Build,
    BotInstall, BotRun,
    GitClone, GitCommit, GitPush, GitPull, GitFetch,
}

/** Everything the IDE tells the Rich Presence manager. Events carry facts, never display text. */
sealed interface IdeEvent {
    data object AppOpened : IdeEvent
    data object AppResumed : IdeEvent
    data object AppBackgrounded : IdeEvent
    data class SectionChanged(val section: Section) : IdeEvent

    data class Project(val action: ProjectAction, val name: String?) : IdeEvent
    data class File(val action: FileAction, val name: String?, val lang: Language? = null, val isFolder: Boolean = false) : IdeEvent
    data class LanguageChanged(val lang: Language) : IdeEvent
    data class CursorMoved(val line: Int, val column: Int = 1) : IdeEvent
    data object SearchStarted : IdeEvent
    data object Replaced : IdeEvent
    data object Formatted : IdeEvent

    /**
     * The user opened a Hub page. [repo] ("owner/name") is the repository that page is working on, if any; [isPrivate] is true
     * when it is private or its visibility is not known yet, so the composer hides the name.
     */
    data class HubPageOpened(val page: HubPage, val repo: String?, val isPrivate: Boolean) : IdeEvent
    data class Hub(val action: HubAction) : IdeEvent
    /** The user touched the screen (throttled). Keeps "Idle" from starting while reading, scrolling or browsing. */
    data object Touched : IdeEvent

    data object TerminalOpened : IdeEvent
    /** A command was sent to the Termux app (shown as a short "Running in Termux" activity; never the command text). */
    data object TermuxRun : IdeEvent
    data class JobStarted(val id: String, val kind: JobKind, val script: String? = null, val lang: Language? = null, val commit: Int? = null) : IdeEvent
    data class JobProgress(val id: String, val percent: Int) : IdeEvent
    data class JobFinished(val id: String, val ok: Boolean, val stopped: Boolean = false) : IdeEvent

    data class Bot(val action: BotAction) : IdeEvent
    /** What the Bots tab is showing: whether that project is running, and whether it serves a website. */
    data class BotPanel(val running: Boolean, val web: Boolean) : IdeEvent
    data class Git(val action: GitAction) : IdeEvent
    data class Profile(val action: ProfileAction) : IdeEvent

    /** The user is inside the BotForge portal. [project] is the bot project, [item] the command, event or design being edited. */
    data class ForgeAt(val spot: ForgeSpot, val project: String?, val item: String? = null, val detail: String? = null, val lang: com.bloomcode.ide.editor.Language? = null) : IdeEvent
}
