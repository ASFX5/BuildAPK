package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.ProjectRecord
import com.example.data.security.SafeZipInspector
import com.example.localization.LocalAppStrings
import com.example.ui.components.ForgeCard
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun SigningSecretsScreen(
    project: ProjectRecord,
    isBusy: Boolean,
    onBack: () -> Unit,
    onUploadSecrets: (
        keystoreUri: Uri,
        keystorePassword: String,
        keyAlias: String,
        keyPassword: String,
        onDone: () -> Unit
    ) -> Unit
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current
    val context = LocalContext.current

    var keystoreUri by remember { mutableStateOf<Uri?>(null) }
    var keystoreName by remember { mutableStateOf("") }
    var keystorePassword by remember { mutableStateOf("") }
    var keyAlias by remember { mutableStateOf("") }
    var keyPassword by remember { mutableStateOf("") }
    var clearedNotice by remember { mutableStateOf(false) }

    val ksPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            keystoreUri = uri
            keystoreName = SafeZipInspector.resolveDisplayName(context, uri)
            clearedNotice = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                }
                Column {
                    Text(strings.signingTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(project.repoFullName, style = MonoCodeStyle, color = CyanSecondary)
                }
            }
        }

        item {
            val configured = project.signingConfigured || clearedNotice
            ForgeCard(borderColor = if (configured) StatusSuccess.copy(alpha = 0.5f) else StatusWarning.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        if (configured) Icons.Rounded.VerifiedUser else Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = if (configured) StatusSuccess else StatusWarning
                    )
                    Text(
                        if (configured) strings.signingConfigured else strings.signingNotConfigured,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (configured) StatusSuccess else StatusWarning
                    )
                }
            }
        }

        item {
            ForgeCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(strings.signingSubtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    OutlinedButton(
                        onClick = { ksPicker.launch(arrayOf("*/*")) },
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("pick_keystore_button")
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = EmeraldPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(keystoreName.ifBlank { strings.pickKeystore }, color = EmeraldPrimary)
                    }

                    OutlinedTextField(
                        value = keystorePassword,
                        onValueChange = { keystorePassword = it },
                        label = { Text(strings.keystorePasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("keystore_password_input")
                    )

                    OutlinedTextField(
                        value = keyAlias,
                        onValueChange = { keyAlias = it },
                        label = { Text(strings.keyAliasLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("key_alias_input")
                    )

                    OutlinedTextField(
                        value = keyPassword,
                        onValueChange = { keyPassword = it },
                        label = { Text(strings.keyPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("key_password_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = CyanSecondary, modifier = Modifier.size(18.dp))
                        Text(strings.secretsSecurityNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Button(
                        onClick = {
                            val uri = keystoreUri ?: return@Button
                            val ksPass = keystorePassword
                            val alias = keyAlias
                            val kPass = keyPassword
                            onUploadSecrets(uri, ksPass, alias, kPass) {
                                keystorePassword = ""
                                keyPassword = ""
                                keyAlias = ""
                                keystoreUri = null
                                keystoreName = ""
                                clearedNotice = true
                            }
                        },
                        enabled = keystoreUri != null && keystorePassword.isNotBlank() && keyAlias.isNotBlank() && !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("upload_secrets_button")
                    ) {
                        if (isBusy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        else {
                            Icon(Icons.Rounded.Lock, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(strings.uploadSecretsButton)
                        }
                    }

                    if (clearedNotice) {
                        Text(
                            strings.passwordsClearedNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusSuccess
                        )
                    }
                }
            }
        }
    }
}
