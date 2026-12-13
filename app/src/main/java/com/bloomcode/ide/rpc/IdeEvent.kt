package com.bloomcode.ide.rpc

import com.bloomcode.ide.editor.Language

enum class Section(val label: String) { Projects("Projects"), Code("Code"), Terminal("Terminal"), Bot("Bot"), Git("Git"), Profile("Profile"), Settings("Settings") }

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

    data object TerminalOpened : IdeEvent
    /** A command was sent to the Termux app (shown as a short "Running in Termux" activity; never the command text). */
    data object TermuxRun : IdeEvent
    data class JobStarted(val id: String, val kind: JobKind, val script: String? = null, val lang: Language? = null) : IdeEvent
    data class JobProgress(val id: String, val percent: Int) : IdeEvent
    data class JobFinished(val id: String, val ok: Boolean, val stopped: Boolean = false) : IdeEvent

    data class Bot(val action: BotAction) : IdeEvent
    data class Git(val action: GitAction) : IdeEvent
    data class Profile(val action: ProfileAction) : IdeEvent
}
