package com.bloomcode.ide.editor

/** What BloomCode can really do for a language. Shown in the UI exactly as declared here. */
enum class RunSupport(val label: String) {
    /** Executed by the bundled Node.js runtime. */
    Node("Runs with Node.js"),
    /** Rendered in the in-app preview (not executed as a program). */
    Preview("Preview only"),
    None("No runtime"),
}

enum class Language(
    val label: String,
    val extensions: List<String>,
    val completion: Boolean,
    val run: RunSupport,
    /** Key used by the Rich Presence asset table; null = no dedicated small image. */
    val rpcKey: String?,
) {
    HTML("HTML", listOf("html", "htm"), true, RunSupport.Preview, "html"),
    CSS("CSS", listOf("css"), true, RunSupport.None, null),
    JAVASCRIPT("JavaScript", listOf("js", "mjs", "cjs", "jsx"), true, RunSupport.Node, "javascript"),
    TYPESCRIPT("TypeScript", listOf("ts", "tsx", "mts", "cts"), true, RunSupport.None, "typescript"),
    PYTHON("Python", listOf("py", "pyw"), true, RunSupport.None, "python"),
    JAVA("Java", listOf("java"), true, RunSupport.None, "java"),
    C("C", listOf("c", "h"), true, RunSupport.None, "c"),
    CPP("C++", listOf("cpp", "cc", "cxx", "hpp", "hh", "hxx"), true, RunSupport.None, "cpp"),
    KOTLIN("Kotlin", listOf("kt", "kts"), true, RunSupport.None, "kotlin"),
    JSON("JSON", listOf("json", "jsonc"), false, RunSupport.None, null),
    MARKDOWN("Markdown", listOf("md", "markdown"), false, RunSupport.None, null),
    PLAIN("Plain text", emptyList(), false, RunSupport.None, null);

    val highlighted: Boolean get() = this != PLAIN

    /** Short, honest summary for the UI. */
    fun capabilityLine(): String {
        val parts = mutableListOf<String>()
        parts += if (highlighted) "Highlighting" else "No highlighting"
        if (completion) parts += "Completion (keywords & words)"
        parts += run.label
        return parts.joinToString(" · ")
    }

    companion object {
        fun fromFileName(name: String): Language {
            val lower = name.lowercase()
            if (lower == "dockerfile" || lower == ".gitignore" || lower == ".env") return PLAIN
            val ext = lower.substringAfterLast('.', "")
            return entries.firstOrNull { ext in it.extensions } ?: PLAIN
        }
    }
}
