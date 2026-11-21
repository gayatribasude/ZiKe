package com.zike.app.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.system.exitProcess

@Composable
fun SettingsScreen(
    state: UiState,
    onExport: (android.net.Uri) -> Unit,
    onRequestRestore: (android.net.Uri) -> Unit,
    onConfirmRestore: () -> Unit,
    onCancelRestore: () -> Unit,
    onDismissMessage: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val busy = state.backupBusy
    val needsRestart = state.restoreNeedsRestart

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> if (uri != null) onExport(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onRequestRestore(uri) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Backup & settings", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            if (!needsRestart) {
                TextButton(onClick = onBack, enabled = !busy) { Text("Back") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Backup", fontWeight = FontWeight.Medium)
                Text(
                    "Save a full copy of your data (words, meanings, review progress, " +
                        "retired cards, pending fixes and pasted lessons) to a file you can " +
                        "keep or move to another device. Audio is regenerated on demand and " +
                        "does not need to be backed up.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (needsRestart) {
                    Text(
                        "Backup restored. Restart ZiKe to use the restored data.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Button(
                        onClick = { restartApp(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Restart ZiKe") }
                } else {
                    Button(
                        onClick = {
                            val date = LocalDate.now().toString()
                            exportLauncher.launch("zike-backup-$date.db")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && state.ready,
                    ) { Text(if (busy) "Working…" else "Export backup") }

                    OutlinedButton(
                        onClick = {
                            importLauncher.launch(
                                arrayOf(
                                    "application/octet-stream",
                                    "application/x-sqlite3",
                                    "application/vnd.sqlite3",
                                    "*/*",
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    ) { Text("Import backup") }
                }

                state.backupMessage?.let { message ->
                    Text(
                        message,
                        fontSize = 13.sp,
                        color = if (state.backupIsError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    if (!needsRestart && !busy) {
                        TextButton(onClick = onDismissMessage) { Text("Dismiss") }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Restoring replaces all current data with the backup. " +
                "Use Export first if you want to keep what you have now.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (state.pendingRestoreUri != null) {
        AlertDialog(
            onDismissRequest = onCancelRestore,
            title = { Text("Replace current data?") },
            text = {
                Text(
                    "Importing this backup will replace all words, review progress, " +
                        "pending fixes and lessons on this device. ZiKe will restart " +
                        "after the restore.",
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmRestore) { Text("Replace and restore") }
            },
            dismissButton = {
                TextButton(onClick = onCancelRestore) { Text("Cancel") }
            },
        )
    }
}

private fun restartApp(context: android.content.Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    if (intent != null) {
        context.startActivity(intent)
    }
    if (context is Activity) {
        context.finishAffinity()
    }
    exitProcess(0)
}
