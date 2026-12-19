package com.bloomcode.ide.editor

/** What BloomCode can really do for a language. Shown in the UI exactly as declared here. */
enum class RunSupport(val label: String) {
    /** Executed by the Node.js in Termux. */
    Node("Runs with Node"),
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
    /** Short mark drawn inside the language badge. */
    val badge: String,
    /** Badge background, 0xAARRGGBB. */
    val badgeColor: Long,
) {
    HTML("HTML", listOf("html", "htm"), true, RunSupport.Preview, "html", "HT", 0xFFE44D26),
    CSS("CSS", listOf("css"), true, RunSupport.None, "css", "CS", 0xFF2965F1),
    JAVASCRIPT("JavaScript", listOf("js", "mjs", "cjs", "jsx"), true, RunSupport.Node, "javascript", "JS", 0xFFF0DB4F),
    TYPESCRIPT("TypeScript", listOf("ts", "tsx", "mts", "cts"), true, RunSupport.None, "typescript", "TS", 0xFF3178C6),
    PYTHON("Python", listOf("py", "pyw"), true, RunSupport.None, "python", "PY", 0xFF3776AB),
    JAVA("Java", listOf("java"), true, RunSupport.None, "java", "JV", 0xFFE76F00),
    C("C", listOf("c", "h"), true, RunSupport.None, "c", "C", 0xFF5C6BC0),
    CPP("C++", listOf("cpp", "cc", "cxx", "hpp", "hh", "hxx"), true, RunSupport.None, "cpp", "C+", 0xFF00599C),
    KOTLIN("Kotlin", listOf("kt", "kts"), true, RunSupport.None, "kotlin", "KT", 0xFF7F52FF),
    JSON("JSON", listOf("json", "jsonc"), false, RunSupport.None, "json", "{}", 0xFF6B7280),
    MARKDOWN("Markdown", listOf("md", "markdown"), false, RunSupport.None, "markdown", "MD", 0xFF4B5563),
    PLAIN("Plain text", emptyList(), false, RunSupport.None, null, "TXT", 0xFF52525B);

    val highlighted: Boolean get() = this != PLAIN

    /** Short, honest summary for the UI. */
    fun capabilityLine(): String {
        val parts = mutableListOf<String>()
        if (highlighted) parts += "Highlight"
        if (completion) parts += "Autocomplete"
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
