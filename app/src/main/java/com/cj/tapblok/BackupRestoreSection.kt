package com.cj.tapblok

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.cj.tapblok.backup.DecodeResult
import com.cj.tapblok.backup.SettingsFile
import com.cj.tapblok.backup.SettingsSnapshot
import com.cj.tapblok.backup.SettingsTransfer
import kotlinx.coroutines.launch

/**
 * Export everything to one file, and load such a file back.
 *
 * Android's own phone-to-phone copy carries the same data (see data_extraction_rules.xml),
 * but whether it runs for a sideloaded app is up to the phone. This is the path that does
 * not depend on it.
 *
 * @param editable false while a session runs. Import is locked then, like every other row
 * on this screen. Export stays available: it changes nothing.
 */
@Composable
fun BackupRestoreSection(editable: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingImport by remember { mutableStateOf<SettingsSnapshot?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    // After an import every value on this screen is stale, so the screen is rebuilt
    var reloadOnDismiss by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            notice = if (SettingsTransfer.exportTo(context, uri)) {
                "Settings exported. To use them on another phone, copy the file there, then " +
                    "open TapBlokPlus → Settings → Import settings."
            } else {
                "The file could not be saved there. Tap Export settings again and pick a different folder."
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            when (val result = SettingsTransfer.readFrom(context, uri)) {
                is DecodeResult.Ok -> pendingImport = result.snapshot
                is DecodeResult.Refused -> notice = result.message
            }
        }
    }

    SettingsSection(title = "Backup and restore") {
        Text(
            text = "Save your blocked apps, groups, limits and every setting on this screen to " +
                "one file, and load it on another phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = { exportLauncher.launch(SettingsFile.fileName(System.currentTimeMillis())) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Export settings")
        }
        Text(
            text = "The file is not encrypted. It contains your home location and the code " +
                "behind your QR unlock code, so keep it somewhere private.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = {
                // */* as well: many file managers don't label a .json file as JSON
                importLauncher.launch(arrayOf("application/json", "*/*"))
            },
            enabled = editable,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Import settings")
        }
        Text(
            text = "Import replaces everything on this phone with what is in the file. Time " +
                "you have already used today is kept.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    pendingImport?.let { snapshot ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Replace everything on this phone?") },
            text = {
                Text(
                    "This file has ${SettingsFile.describe(snapshot)}.\n\n" +
                        "Your current blocked apps, groups, limits and settings will be replaced " +
                        "with it. Time you have already used today is kept."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        if (SettingsTransfer.apply(context, snapshot)) {
                            reloadOnDismiss = true
                            notice = "Settings imported: ${SettingsFile.describe(snapshot)}.\n\n" +
                                "Permissions are not part of the file. Go back to the main " +
                                "screen and grant any that this phone still asks for."
                        } else {
                            notice = "A session is active, so nothing was imported. Stop the session, then import again."
                        }
                    }
                }) { Text("Replace") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel") } }
        )
    }

    notice?.let { message ->
        val dismiss = {
            notice = null
            if (reloadOnDismiss) {
                reloadOnDismiss = false
                (context as? Activity)?.recreate()
            }
        }
        AlertDialog(
            onDismissRequest = dismiss,
            text = { Text(message) },
            confirmButton = { TextButton(onClick = dismiss) { Text("OK") } }
        )
    }
}
