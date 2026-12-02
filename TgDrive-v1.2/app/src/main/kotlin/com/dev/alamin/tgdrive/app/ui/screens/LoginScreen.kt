package com.dev.alamin.tgdrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.dev.alamin.tgdrive.app.data.telegram.AuthState
import com.dev.alamin.tgdrive.app.ui.TgDriveViewModel
import com.dev.alamin.tgdrive.app.ui.theme.spacing

/**
 * Country codes for the phone login. Default is Bangladesh (+880) — the
 * user picks the code and types only the rest of the number; the leading
 * zero of the local number is dropped automatically (+880 01… → +8801…).
 */
private data class CountryCode(val code: String, val name: String)

private val COUNTRY_CODES = listOf(
    CountryCode("+880", "Bangladesh"),
    CountryCode("+91", "India"),
    CountryCode("+92", "Pakistan"),
    CountryCode("+1", "USA / Canada"),
    CountryCode("+44", "United Kingdom"),
    CountryCode("+971", "UAE"),
    CountryCode("+966", "Saudi Arabia"),
    CountryCode("+60", "Malaysia"),
    CountryCode("+65", "Singapore"),
    CountryCode("+62", "Indonesia"),
    CountryCode("+84", "Vietnam"),
    CountryCode("+81", "Japan"),
    CountryCode("+82", "South Korea"),
    CountryCode("+61", "Australia"),
    CountryCode("+33", "France"),
    CountryCode("+49", "Germany"),
    CountryCode("+7", "Russia / Kazakhstan"),
    CountryCode("+90", "Turkey"),
    CountryCode("+94", "Sri Lanka"),
    CountryCode("+977", "Nepal"),
    CountryCode("+975", "Bhutan"),
    CountryCode("+86", "China"),
    CountryCode("+34", "Spain"),
    CountryCode("+39", "Italy"),
    CountryCode("+31", "Netherlands"),
    CountryCode("+46", "Sweden"),
    CountryCode("+41", "Switzerland"),
    CountryCode("+20", "Egypt"),
    CountryCode("+27", "South Africa"),
    CountryCode("+55", "Brazil"),
    CountryCode("+52", "Mexico"),
    CountryCode("+63", "Philippines"),
    CountryCode("+66", "Thailand"),
    CountryCode("+93", "Afghanistan"),
    CountryCode("+98", "Iran"),
    CountryCode("+964", "Iraq"),
    CountryCode("+962", "Jordan"),
    CountryCode("+965", "Kuwait"),
    CountryCode("+974", "Qatar"),
    CountryCode("+968", "Oman"),
    CountryCode("+973", "Bahrain"),
    CountryCode("+213", "Algeria"),
    CountryCode("+234", "Nigeria"),
    CountryCode("+254", "Kenya"),
    CountryCode("+380", "Ukraine"),
    CountryCode("+48", "Poland"),
    CountryCode("+353", "Ireland"),
    CountryCode("+45", "Denmark"),
    CountryCode("+47", "Norway"),
    CountryCode("+358", "Finland"),
    CountryCode("+351", "Portugal"),
    CountryCode("+30", "Greece"),
    CountryCode("+420", "Czechia"),
    CountryCode("+36", "Hungary"),
    CountryCode("+40", "Romania")
)

/**
 * Login flow, in order:
 * 1. api_id + api_hash (from my.telegram.org) — entered once, stored on device.
 * 2. Phone number → Telegram sends an OTP code.
 * 3. OTP code.
 * 4. 2FA password, only if the account has one.
 * The session is kept by TDLib, so this is a one-time flow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(viewModel: TgDriveViewModel, authState: AuthState) {
    val spacing = MaterialTheme.spacing
    var apiId by remember { mutableStateOf("") }
    var apiHash by remember { mutableStateOf("") }
    var hashVisible by remember { mutableStateOf(false) }
    var country by remember { mutableStateOf(COUNTRY_CODES[0]) }
    var countryExpanded by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.md),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "TGDrive",
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = "Your files, stored on your own Telegram account.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(spacing.lg))

        when (authState) {
            is AuthState.NeedApiKeys, AuthState.Unknown -> {
                Text(
                    text = "First, add your Telegram API keys.",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "Get them at my.telegram.org → API development tools. " +
                        "They are your account keys: keep them private and never " +
                        "paste them into a chat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(spacing.md))
                OutlinedTextField(
                    value = apiId,
                    onValueChange = { apiId = it },
                    label = { Text("api_id") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(spacing.sm))
                OutlinedTextField(
                    value = apiHash,
                    onValueChange = { apiHash = it },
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
                Spacer(Modifier.height(spacing.md))
                Button(
                    onClick = {
                        viewModel.saveApiCredentials(apiId, apiHash)
                        viewModel.startTelegram()
                    },
                    enabled = apiId.isNotBlank() && apiHash.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save keys")
                }
            }

            AuthState.WaitPhone -> {
                Text(
                    text = "Log in with your Telegram phone number.",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(spacing.md))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ExposedDropdownMenuBox(
                        expanded = countryExpanded,
                        onExpandedChange = { countryExpanded = it },
                        modifier = Modifier.width(128.dp)
                    ) {
                        OutlinedTextField(
                            value = "${country.code} ${country.name}",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Country") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(
                                    expanded = countryExpanded
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.menuAnchor(
                                MenuAnchorType.PrimaryNotEditable
                            )
                        )
                        ExposedDropdownMenu(
                            expanded = countryExpanded,
                            onDismissRequest = { countryExpanded = false }
                        ) {
                            for (item in COUNTRY_CODES) {
                                DropdownMenuItem(
                                    text = { Text("${item.code} — ${item.name}") },
                                    onClick = {
                                        country = item
                                        countryExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(spacing.sm))
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Phone number") },
                        placeholder = { Text("1XXXXXXXXX") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "Country code ta select koro, tarpor sudhu number ta " +
                        "likho — shurur 0 ta nije thekei bad jabe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(spacing.md))
                Button(
                    onClick = {
                        val digits = phone.trim().removePrefix("0")
                        viewModel.sendPhoneNumber(country.code + digits)
                    },
                    enabled = phone.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Send code")
                }
            }

            is AuthState.WaitCode -> {
                Text(
                    text = "Enter the code sent to ${authState.phoneNumber}.",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(spacing.md))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Code") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(spacing.md))
                Button(
                    onClick = { viewModel.sendCode(code) },
                    enabled = code.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Verify code")
                }
            }

            is AuthState.WaitPassword -> {
                Text(
                    text = "Two-step verification is on for this account.",
                    style = MaterialTheme.typography.titleMedium
                )
                if (authState.hint.isNotEmpty()) {
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Hint: ${authState.hint}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(spacing.md))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("2FA password") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = if (passwordVisible) {
                                    "Hide password"
                                } else {
                                    "Show password"
                                }
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(spacing.md))
                Button(
                    onClick = { viewModel.sendPassword(password) },
                    enabled = password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Log in")
                }
            }

            AuthState.Ready -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(spacing.md))
                Text("Logged in — opening your drive…")
            }

            is AuthState.Error -> {
                Text(
                    text = authState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(spacing.md))
                Button(onClick = { viewModel.startTelegram() }) {
                    Text("Try again")
                }
            }
        }
    }
}
