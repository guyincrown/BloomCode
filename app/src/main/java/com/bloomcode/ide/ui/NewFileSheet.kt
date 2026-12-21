@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.bloomcode.ide.ui

import com.bloomcode.ide.ui.components.hairline
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom

/**
 * One entry in the "new file" picker. [fixedName] kinds always create that exact file name (package.json, .env ...).
 * [icon] kinds draw a Material icon instead of the lettered badge.
 */
private class FileKind(
    val title: String, val badge: String, val color: Long, val ext: String, val sample: String, val group: String,
    val fixedName: String? = null, val icon: ImageVector? = null, val isFolder: Boolean = false,
    val starter: (String) -> String = { "" },
)

private const val G_BASIC = "Basics"
private const val G_WEB = "Web"
private const val G_CODE = "Languages"
private const val G_BOT = "Node & Discord"
private const val G_CONFIG = "Config & data"

private val Kinds = listOf(
    FileKind("Folder", "", 0xFF8E8E93, "", "src", G_BASIC, icon = Icons.Rounded.Folder, isFolder = true),
    FileKind("Text", "TXT", 0xFF607D8B, "txt", "notes", G_BASIC),
    FileKind("Markdown", "MD", 0xFF455A64, "md", "notes", G_BASIC) { "# $it\n\n" },
    FileKind("README", "i", 0xFF00897B, "", "", G_BASIC, fixedName = "README.md") { "# My project\n\nDescribe your project here.\n" },

    FileKind("HTML", "<>", 0xFFE34F26, "html", "index", G_WEB) {
        """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <title>$it</title>
          <link rel="stylesheet" href="style.css">
        </head>
        <body>
          <h1>Hello, world</h1>
          <script src="script.js"></script>
        </body>
        </html>
        """.trimIndent() + "\n"
    },
    FileKind("CSS", "#", 0xFF663399, "css", "style", G_WEB) { "* {\n  box-sizing: border-box;\n}\n\nbody {\n  margin: 0;\n  font-family: system-ui, sans-serif;\n}\n" },
    FileKind("JavaScript", "JS", 0xFFF7DF1E, "js", "index", G_WEB) { "'use strict';\n\nconsole.log('Hello, world');\n" },
    FileKind("TypeScript", "TS", 0xFF3178C6, "ts", "index", G_WEB) { "const message: string = 'Hello, world';\nconsole.log(message);\n" },
    FileKind("PHP", "PHP", 0xFF777BB3, "php", "index", G_WEB) { "<?php\n\necho 'Hello, world';\n" },

    FileKind("Python", "PY", 0xFF3776AB, "py", "main", G_CODE) { "def main():\n    print('Hello, world')\n\n\nif __name__ == '__main__':\n    main()\n" },
    FileKind("Java", "JV", 0xFFE76F00, "java", "Main", G_CODE) { "public class $it {\n    public static void main(String[] args) {\n        System.out.println(\"Hello, world\");\n    }\n}\n" },
    FileKind("Kotlin", "KT", 0xFF7F52FF, "kt", "Main", G_CODE) { "fun main() {\n    println(\"Hello, world\")\n}\n" },
    FileKind("C", "C", 0xFF5C6BC0, "c", "main", G_CODE) { "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello, world\\n\");\n    return 0;\n}\n" },
    FileKind("C++", "C++", 0xFF00599C, "cpp", "main", G_CODE) { "#include <iostream>\n\nint main() {\n    std::cout << \"Hello, world\" << std::endl;\n    return 0;\n}\n" },
    FileKind("Go", "GO", 0xFF00ADD8, "go", "main", G_CODE) { "package main\n\nimport \"fmt\"\n\nfunc main() {\n\tfmt.Println(\"Hello, world\")\n}\n" },
    FileKind("Rust", "RS", 0xFFB7410E, "rs", "main", G_CODE) { "fn main() {\n    println!(\"Hello, world\");\n}\n" },
    FileKind("Ruby", "RB", 0xFFCC342D, "rb", "main", G_CODE) { "puts 'Hello, world'\n" },
    FileKind("Dart", "DT", 0xFF0175C2, "dart", "main", G_CODE) { "void main() {\n  print('Hello, world');\n}\n" },
    FileKind("Swift", "SW", 0xFFF05138, "swift", "main", G_CODE) { "print(\"Hello, world\")\n" },
    FileKind("Lua", "LUA", 0xFF000080, "lua", "main", G_CODE) { "print('Hello, world')\n" },
    FileKind("Shell", "SH", 0xFF4EAA25, "sh", "run", G_CODE) { "#!/usr/bin/env bash\nset -e\n\necho \"Hello, world\"\n" },
    FileKind("SQL", "SQL", 0xFF336791, "sql", "query", G_CODE) { "SELECT 1;\n" },

    FileKind("Discord bot", "BOT", 0xFF5865F2, "js", "bot", G_BOT) {
        "require('dotenv').config();\n" +
            "const { Client, Events, GatewayIntentBits } = require('discord.js');\n\n" +
            "const client = new Client({ intents: [GatewayIntentBits.Guilds] });\n\n" +
            "client.once(Events.ClientReady, (c) => {\n  console.log('Logged in as ' + c.user.tag);\n});\n\n" +
            "client.login(process.env.DISCORD_TOKEN);\n"
    },
    FileKind("package.json", "NPM", 0xFFCB3837, "", "", G_BOT, fixedName = "package.json") {
        "{\n  \"name\": \"my-app\",\n  \"version\": \"1.0.0\",\n  \"main\": \"index.js\",\n  \"scripts\": {\n    \"start\": \"node index.js\"\n  }\n}\n"
    },
    FileKind(".env", "ENV", 0xFF2E7D32, "", "", G_BOT, fixedName = ".env") { "# DISCORD_TOKEN=your-token-here\n" },
    FileKind(".gitignore", "GIT", 0xFFF05032, "", "", G_BOT, fixedName = ".gitignore") { "node_modules/\n.env\n" },

    FileKind("JSON", "{}", 0xFF8D8D8D, "json", "data", G_CONFIG) { "{\n  \n}\n" },
    FileKind("YAML", "YML", 0xFFCB171E, "yml", "config", G_CONFIG) { "name: example\n" },
    FileKind("XML", "XML", 0xFF0060AC, "xml", "data", G_CONFIG) { "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<root>\n</root>\n" },
    FileKind("Dockerfile", "DK", 0xFF2496ED, "", "", G_CONFIG, fixedName = "Dockerfile") { "FROM node:20-alpine\nWORKDIR /app\nCOPY . .\nCMD [\"node\", \"index.js\"]\n" },
    FileKind("Other", "…", 0xFF9E9E9E, "", "name.ext", G_CONFIG),
)

private val Groups = listOf(G_BASIC, G_WEB, G_CODE, G_BOT, G_CONFIG)
private val OtherKind = Kinds.last()

/** Finds the kind that matches a file name, for the coloured badge in the file tree. */
private fun kindFor(fileName: String): FileKind {
    val lower = fileName.lowercase()
    return Kinds.firstOrNull { !it.isFolder && it.fixedName?.lowercase() == lower }
        ?: Kinds.firstOrNull { !it.isFolder && it.ext.isNotEmpty() && lower.endsWith("." + it.ext) }
        ?: OtherKind
}

/** A small coloured language badge, used in the file list and the new-file picker. */
@Composable
fun FileBadge(fileName: String, size: Dp) = Badge(kindFor(fileName), size)

@Composable
private fun Badge(kind: FileKind, size: Dp) {
    val color = Color(kind.color)
    val darkText = kind.color == 0xFFF7DF1E
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.26f)).background(color), contentAlignment = Alignment.Center) {
        if (kind.icon != null) {
            Icon(kind.icon, null, Modifier.size(size * 0.6f), tint = Color.White)
        } else {
            Text(
                kind.badge, color = if (darkText) Color.Black else Color.White, fontWeight = FontWeight.Bold,
                fontSize = (size.value * if (kind.badge.length > 2) 0.3f else 0.42f).sp, maxLines = 1,
            )
        }
    }
}

@Composable
fun NewFileSheet(
    folder: String,
    onDismiss: () -> Unit,
    onCreateFolder: (name: String) -> Unit = {},
    onCreate: (name: String, content: String) -> Unit,
) {
    var kind by remember { mutableStateOf(Kinds.first { it.title == "JavaScript" }) }
    var name by remember { mutableStateOf("") }
    var starter by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }

    val typed = name.trim()
    val fixed = kind.fixedName
    val path = when {
        kind.isFolder -> typed.trim('/')
        fixed != null -> if (typed.isEmpty()) fixed else typed.trimEnd('/') + "/" + fixed
        typed.isEmpty() || typed.endsWith("/") -> ""
        kind.ext.isEmpty() || typed.substringAfterLast('/').contains('.') -> typed
        else -> typed + "." + kind.ext
    }

    BloomSheet(onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (kind.isFolder) "New folder" else "New file", style = MaterialTheme.typography.titleLarge)
            Text("In $folder", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)

            BloomTextField(query, { query = it }, placeholder = "Search file types", leading = Icons.Rounded.Search)

            val q = query.trim().lowercase()
            val visible = Kinds.filter { q.isEmpty() || it.title.lowercase().contains(q) || it.ext.contains(q) }
            if (visible.isEmpty()) Text("No file type matches \"$query\". Pick Other to type any extension.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted)
            Groups.forEach { g ->
                val items = visible.filter { it.group == g }
                if (items.isNotEmpty()) {
                    Text(g, style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items.forEach { k ->
                            val selected = k === kind
                            Column(
                                Modifier.width(78.dp).clip(RoundedCornerShape(16.dp)).background(Bloom.colors.field).hairline(RoundedCornerShape(16.dp))
                                    .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                                    .clickable { kind = k }.padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Badge(k, 36.dp)
                                Text(k.title, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }

            BloomTextField(
                name, { name = it },
                placeholder = when {
                    kind.isFolder -> "Folder name, e.g. src/utils"
                    fixed != null -> "Folder (optional)"
                    else -> "Name, e.g. " + kind.sample
                },
            )
            if (path.isNotEmpty()) Text("Creates: $path", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            if (!kind.isFolder) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Add starter code", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    BloomSwitch(starter, { starter = it })
                }
            }
            BloomButton(
                if (kind.isFolder) "Create folder" else "Create",
                {
                    if (kind.isFolder) onCreateFolder(path)
                    else {
                        val stem = path.substringAfterLast('/').substringBeforeLast('.').filter { it.isLetterOrDigit() || it == '_' }
                        val safe = if (stem.firstOrNull()?.isLetter() == true) stem else "Main"
                        onCreate(path, if (starter) kind.starter(safe) else "")
                    }
                },
                Modifier.fillMaxWidth(), if (kind.isFolder) Icons.Rounded.CreateNewFolder else Icons.Rounded.NoteAdd, enabled = path.isNotEmpty(),
            )
        }
    }
}
