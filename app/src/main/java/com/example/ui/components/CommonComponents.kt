package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BuildStatus
import com.example.data.model.BuildVariant
import com.example.data.model.ProjectRecord
import com.example.data.model.ProjectStack
import com.example.localization.LocalAppStrings
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.viewmodel.DeviceFlowState

@Composable
fun ForgeCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 1.dp,
        content = content
    )
}

@Composable
fun StatusPill(status: BuildStatus, modifier: Modifier = Modifier) {
    val (color, label) = when (status) {
        BuildStatus.SUCCESS -> StatusSuccess to "SUCCESS"
        BuildStatus.FAILED -> StatusError to "FAILED"
        BuildStatus.CANCELLED -> StatusWarning to "CANCELLED"
        BuildStatus.IN_PROGRESS -> CyanSecondary to "RUNNING"
        BuildStatus.QUEUED -> StatusWarning to "QUEUED"
        BuildStatus.DISPATCHED -> CyanSecondary to "DISPATCHED"
    }
    val pulsing = status == BuildStatus.IN_PROGRESS || status == BuildStatus.QUEUED || status == BuildStatus.DISPATCHED
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "pulse")
        val a by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "alpha"
        )
        a
    } else 1f

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.38f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun StackBadge(stack: ProjectStack, modifier: Modifier = Modifier) {
    val label = when (stack) {
        ProjectStack.COMPOSE -> "Compose"
        ProjectStack.KOTLIN -> "Kotlin"
        ProjectStack.JAVA -> "Java"
        ProjectStack.FLUTTER -> "Flutter"
        ProjectStack.MULTI_MODULE -> "Multi-Module"
        ProjectStack.UNKNOWN -> "Android"
    }
    val color = when (stack) {
        ProjectStack.FLUTTER -> CyanSecondary
        ProjectStack.COMPOSE -> EmeraldPrimary
        ProjectStack.KOTLIN -> Color(0xFF8B5CF6)
        ProjectStack.JAVA -> StatusWarning
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
fun FeedbackBanner(
    message: String?,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (message.isNullOrBlank()) return
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    val icon = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = fg,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = fg, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubConnectSheet(
    initialClientId: String,
    deviceFlowState: DeviceFlowState,
    isBusy: Boolean,
    isConnected: Boolean,
    connectedLogin: String?,
    onConnectPat: (String) -> Unit,
    onStartDeviceFlow: (String) -> Unit,
    onCancelDeviceFlow: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var clientId by remember(initialClientId) { mutableStateOf(initialClientId) }
    var patToken by remember { mutableStateOf("") }
    var showPat by remember { mutableStateOf(false) }
    var copiedCode by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = {
            onCancelDeviceFlow()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(strings.connectGithubTitle, style = MaterialTheme.typography.titleLarge)

            if (isConnected && !connectedLogin.isNullOrBlank()) {
                ForgeCard(borderColor = EmeraldPrimary.copy(alpha = 0.5f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = EmeraldPrimary)
                            Column {
                                Text(strings.githubConnected, style = MaterialTheme.typography.labelLarge, color = EmeraldPrimary)
                                Text("@$connectedLogin", style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier.testTag("disconnect_github_button")
                        ) {
                            Text(strings.disconnectGithub)
                        }
                    }
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(strings.tabDeviceFlow, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(strings.tabPat, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }

            if (selectedTab == 0) {
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text(strings.oauthClientIdLabel) },
                    placeholder = { Text(strings.oauthClientIdHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("oauth_client_id_input")
                )

                val codeResp = deviceFlowState.codeResponse
                if (codeResp != null) {
                    ForgeCard(borderColor = CyanSecondary.copy(alpha = 0.5f)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(codeResp.userCode, style = MaterialTheme.typography.headlineMedium, color = CyanSecondary)
                            Text(strings.waitingAuthorization, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = {
                                    copyToClipboard(context, "GitHub Code", codeResp.userCode)
                                    copiedCode = true
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (copiedCode) strings.copied else strings.copyCode)
                                }
                                Button(onClick = {
                                    openHttpsUrl(context, codeResp.verificationUri)
                                }) {
                                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.openGithubDevice)
                                }
                            }
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = CyanSecondary)
                        }
                    }
                } else {
                    Button(
                        onClick = { onStartDeviceFlow(clientId) },
                        enabled = clientId.isNotBlank() && !deviceFlowState.active,
                        modifier = Modifier.fillMaxWidth().testTag("start_device_flow_button")
                    ) {
                        if (deviceFlowState.active) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(strings.startDeviceFlow)
                        }
                    }
                }

                deviceFlowState.errorMessage?.let { err ->
                    FeedbackBanner(message = err, isError = true, onDismiss = onCancelDeviceFlow)
                }
            } else {
                OutlinedTextField(
                    value = patToken,
                    onValueChange = { patToken = it },
                    label = { Text(strings.patLabel) },
                    placeholder = { Text(strings.patHint) },
                    singleLine = true,
                    visualTransformation = if (showPat) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPat = !showPat }) {
                            Icon(
                                if (showPat) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle visibility"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("github_pat_input")
                )
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(18.dp))
                    Text(
                        strings.patScopesNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        val t = patToken
                        patToken = ""
                        onConnectPat(t)
                    },
                    enabled = patToken.length >= 20 && !isBusy,
                    modifier = Modifier.fillMaxWidth().testTag("connect_pat_button")
                ) {
                    if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(strings.verifyAndConnect)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildTriggerSheet(
    projects: List<ProjectRecord>,
    initialProject: ProjectRecord?,
    isBusy: Boolean,
    onTriggerBuild: (ProjectRecord, String, BuildVariant) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedProject by remember(projects, initialProject) {
        mutableStateOf(initialProject ?: projects.firstOrNull())
    }
    var branch by remember(selectedProject) { mutableStateOf(selectedProject?.branch ?: "main") }
    var variant by remember { mutableStateOf(BuildVariant.DEBUG) }
    var dropdownExpanded by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(strings.triggerBuildTitle, style = MaterialTheme.typography.titleLarge)

            if (projects.isEmpty()) {
                Text(strings.noProjectsHint, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                ExposedDropdownMenuBox(
                    expanded = dropdownExpanded,
                    onExpandedChange = { dropdownExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedProject?.name ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(strings.selectProjectLabel) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(dropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false }
                    ) {
                        projects.forEach { proj ->
                            DropdownMenuItem(
                                text = { Text("${proj.name} (${proj.repoFullName})") },
                                onClick = {
                                    selectedProject = proj
                                    branch = proj.branch
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it },
                    label = { Text(strings.selectBranchLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(strings.buildVariantLabel, style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        BuildVariant.DEBUG to strings.variantDebug,
                        BuildVariant.RELEASE to strings.variantRelease,
                        BuildVariant.BOTH to strings.variantBoth
                    ).forEach { (v, label) ->
                        FilterChip(
                            selected = variant == v,
                            onClick = { variant = v },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EmeraldPrimary.copy(alpha = 0.18f),
                                selectedLabelColor = EmeraldPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (variant != BuildVariant.DEBUG && selectedProject != null) {
                    val signed = selectedProject!!.signingConfigured
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (signed) StatusSuccess.copy(alpha = 0.12f) else StatusWarning.copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                if (signed) Icons.Rounded.VerifiedUser else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (signed) StatusSuccess else StatusWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (signed) strings.releaseSignedBadge else strings.releaseUnsignedBadge,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (signed) StatusSuccess else StatusWarning
                            )
                        }
                    }
                }

                Text(
                    strings.manualBuildNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = {
                        selectedProject?.let { onTriggerBuild(it, branch.trim().ifEmpty { it.branch }, variant) }
                    },
                    enabled = selectedProject != null && !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("confirm_build_apk_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.startBuildApk, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun openHttpsUrl(context: Context, url: String) {
    if (!url.startsWith("https://")) return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
