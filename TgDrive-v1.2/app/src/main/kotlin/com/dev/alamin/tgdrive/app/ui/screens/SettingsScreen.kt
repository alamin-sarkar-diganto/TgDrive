package com.dev.alamin.tgdrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.dev.alamin.tgdrive.app.data.telegram.AuthState
import com.dev.alamin.tgdrive.app.ui.TgDriveViewModel
import com.dev.alamin.tgdrive.app.ui.theme.spacing

/**
 * Every settings field here has a matching DataStore key in SettingsStore.
 * api_id / api_hash are never hardcoded and never leave this device except
 * to TDLib on this phone.
 */
@Composable
fun SettingsScreen(viewModel: TgDriveViewModel) {
    val spacing = MaterialTheme.spacing
    val authState by viewModel.authState.collectAsState()
    val apiId by viewModel.apiId.collectAsState()
    val apiHash by viewModel.apiHash.collectAsState()
    val autoBackup by viewModel.autoBackup.collectAsState()
    val encryptionEnabled by viewModel.encryptionEnabled.collectAsState()
    val cryptoUnlocked by viewModel.cryptoUnlocked.collectAsState()
    val webEnabled by viewModel.webEnabled.collectAsState()
    val webToken by viewModel.webToken.collectAsState()
    val channelsReady by viewModel.channelsReady.collectAsState()
    val lastBackupStatus by viewModel.lastBackupStatus.collectAsState()

    var apiIdText by remember(apiId) { mutableStateOf(apiId) }
    var apiHashText by remember(apiHash) { mutableStateOf(apiHash) }
    var hashVisible by remember { mutableStateOf(false) }
    var showPassphraseDialog by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var passphraseConfirm by remember { mutableStateOf("") }
    var unlockText by remember { mutableStateOf("") }
    var confirmLogout by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall
            )
        }

        // Telegram API — clean minimal premium section.
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(spacing.md)) {
                    Text(
                        text = "Telegram API",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = when (authState) {
                            AuthState.Ready -> "Logged in."
                            AuthState.WaitPhone -> "Waiting for phone number."
                            is AuthState.WaitCode -> "Waiting for the code."
                            is AuthState.WaitPassword -> "Waiting for the 2FA password."
                            else -> "Not logged in."
                        } + if (channelsReady) " Storage channels are ready." else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(spacing.md))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { uriHandler.openUri("https://my.telegram.org") }
                            .padding(vertical = spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = " api_id ar api_hash kothay pabo? — my.telegram.org",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "my.telegram.org e phone number diye log in koro, " +
                            "tarpor API development tools → Create new application. " +
                            "Keys gulo sudhu ei phone ei thakbe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(spacing.md))
                    OutlinedTextField(
                        value = apiIdText,
                        onValueChange = { apiIdText = it },
                        label = { Text("api_id") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(spacing.sm))
                    OutlinedTextField(
                        value = apiHashText,
                        onValueChange = { apiHashText = it },
                        label = { Text("api_hash") },
                        singleLine = true,
                        visualTransformation = if (hashVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { hashVisible = !hashVisible }) {
                                Icon(
                                    imageVector = if (hashVisible) {
                                        Icons.Filled.VisibilityOff
                                    } else {
                                        Icons.Filled.Visibility
                                    },
                                    contentDescription = if (hashVisible) {
                                        "Hide api_hash"
                                    } else {
                                        "Show api_hash"
                                    }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Keys gulo kokhono chat e, screenshot e ba public " +
                            "repo te dio na.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(spacing.md))
                    Button(
                        onClick = {
                            viewModel.saveApiCredentials(apiIdText, apiHashText)
                            viewModel.startTelegram()
                        },
                        enabled = apiIdText.isNotBlank() && apiHashText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save keys")
                    }
                    Spacer(Modifier.height(spacing.sm))
                    OutlinedButton(
                        onClick = { confirmLogout = true },
                        enabled = authState == AuthState.Ready,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Log out")
                    }
                }
            }
        }

        // Private channels note.
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(Modifier.padding(start = spacing.md)) {
                        Text(
                            text = "Sob channel private",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Keu link diye dhukte parbe na. Channel gulor " +
                                "kono public username ba public link nei; share " +
                                "link sudhu t.me/c/... format e hoy ar sudhu ei " +
                                "account ei khole. Telegram e sob channel eksathe " +
                                "ekta TGDrive folder er vitore thakbe.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Auto backup
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(spacing.md)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Auto backup",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "New photos and videos upload automatically " +
                                    "when the phone is online.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoBackup,
                            onCheckedChange = { viewModel.setAutoBackup(it) }
                        )
                    }
                    if (lastBackupStatus.isNotEmpty()) {
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = "Last backup: $lastBackupStatus",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Encryption
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(spacing.md)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Encrypt before upload",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Files are encrypted on this device (AES-GCM) " +
                                    "before they reach Telegram.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = encryptionEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    showPassphraseDialog = true
                                } else {
                                    viewModel.setEncryptionEnabled(false, "")
                                }
                            }
                        )
                    }
                    if (encryptionEnabled) {
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = if (cryptoUnlocked) {
                                "Unlocked for this session."
                            } else {
                                "Locked — enter your passphrase to upload or " +
                                    "open encrypted files."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(spacing.sm))
                        OutlinedTextField(
                            value = unlockText,
                            onValueChange = { unlockText = it },
                            label = { Text("Passphrase") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Button(
                            onClick = {
                                viewModel.unlockEncryption(unlockText)
                                unlockText = ""
                            },
                            enabled = unlockText.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Unlock")
                        }
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = "If you forget the passphrase, encrypted files " +
                                "cannot be opened again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Web access
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(spacing.md)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Web access",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Browse and download your files from a " +
                                    "browser on the same Wi-Fi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = webEnabled,
                            onCheckedChange = { viewModel.setWebEnabled(it) }
                        )
                    }
                    if (webEnabled) {
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = "Access token: $webToken",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Open the address shown in the message after " +
                                "switching this on. The server only runs while " +
                                "this toggle is on, and only on your Wi-Fi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Trash
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(spacing.md)) {
                    Text(
                        text = "Trash",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Deleted files stay in Trash for 30 days, then are " +
                            "deleted permanently from Telegram and this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Text(
                text = "TGDrive 1.2.0 · Files are stored in your own Telegram " +
                    "account's private channels. Telegram's per-file limit is 2 GB.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showPassphraseDialog) {
        AlertDialog(
            onDismissRequest = { showPassphraseDialog = false },
            title = { Text("Set an encryption passphrase") },
            text = {
                Column {
                    Text(
                        "Choose a passphrase. Only its hash is stored — " +
                            "the passphrase itself is never saved."
                    )
                    Spacer(Modifier.height(spacing.md))
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(spacing.sm))
                    OutlinedTextField(
                        value = passphraseConfirm,
                        onValueChange = { passphraseConfirm = it },
                        label = { Text("Repeat passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (passphrase.isNotBlank() && passphrase == passphraseConfirm) {
                            viewModel.setEncryptionEnabled(true, passphrase)
                            showPassphraseDialog = false
                            passphrase = ""
                            passphraseConfirm = ""
                        }
                    },
                    enabled = passphrase.isNotBlank() && passphrase == passphraseConfirm
                ) { Text("Turn on") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPassphraseDialog = false
                    passphrase = ""
                    passphraseConfirm = ""
                }) { Text("Cancel") }
            }
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Log out?") },
            text = {
                Text(
                    "Your files stay in the Telegram channels. " +
                        "You will need your api_id, api_hash and phone number " +
                        "to log in again."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    viewModel.logout()
                }) { Text("Log out") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("Cancel") }
            }
        )
    }
}
