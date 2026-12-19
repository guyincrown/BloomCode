package com.bloomcode.ide.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bloomcode.ide.hub.Finding
import com.bloomcode.ide.ui.components.ConfirmDialog
import com.bloomcode.ide.ui.theme.Bloom
import androidx.compose.material3.MaterialTheme

/** Shown when the pre-commit guard blocks a commit (local or remote). Only masked values are ever displayed. */
@Composable
fun SecretGuardDialog(
    findings: List<Finding>, onIgnore: (String) -> Unit, onUnstage: (String) -> Unit, onAnyway: () -> Unit, onDismiss: () -> Unit,
) {
    val files = findings.map { it.file }.distinct()
    ConfirmDialog(
        "Possible secret found",
        "The commit was blocked. Fix it, take the file out of the commit, or commit anyway if this is a false alarm.",
        "Commit anyway", onAnyway, onDismiss, destructive = true,
        extra = {
            Spacer(Modifier.height(10.dp))
            findings.take(8).forEach { f ->
                Text(
                    (if (f.line > 0) "${f.file}:${f.line}  ${f.masked}" else f.file) + "  (${f.kind})",
                    style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
            if (findings.size > 8) Text("…and ${findings.size - 8} more", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
            Spacer(Modifier.height(8.dp))
            files.take(4).forEach { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(file.substringAfterLast('/'), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton({ onIgnore(file) }) { Text("Add to .gitignore") }
                    TextButton({ onUnstage(file) }) { Text("Unstage") }
                }
            }
        },
    )
}
