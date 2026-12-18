package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.github.RepoInspectResult
import com.example.data.model.GitHubRepoDto
import com.example.data.model.ZipInspectionResult
import com.example.localization.LocalAppStrings
import com.example.ui.components.ForgeCard
import com.example.ui.components.StackBadge
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.StatusSuccess
import com.example.ui.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportProjectScreen(
    isGithubConnected: Boolean,
    isBusy: Boolean,
    busyLabel: String?,
    userRepos: List<GitHubRepoDto>,
    zipInspection: ZipInspectionResult?,
    repoInspect: RepoInspectResult?,
    onBack: () -> Unit,
    onOpenGithubConnect: () -> Unit,
    onPickZip: (android.net.Uri) -> Unit,
    onUploadZip: (createNew: Boolean, newName: String, isPrivate: Boolean, existingFullName: String?) -> Unit,
    onInspectRepo: (String, String?) -> Unit,
    onSaveRepo: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current
    var selectedTab by remember { mutableIntStateOf(0) }

    // ZIP target repo state
    var createNewRepo by remember { mutableStateOf(true) }
    var newRepoName by remember(zipInspection) {
        mutableStateOf(zipInspection?.displayName?.lowercase()?.replace(Regex("[^a-z0-9-]"), "-") ?: "apk-forge-app")
    }
    var isPrivateRepo by remember { mutableStateOf(true) }
    var selectedExistingRepo by remember(userRepos) { mutableStateOf(userRepos.firstOrNull()?.fullName.orEmpty()) }
    var repoDropdownExpanded by remember { mutableStateOf(false) }

    // GitHub Repo import state
    var repoUrlInput by remember { mutableStateOf("") }
    var selectedRef by remember(repoInspect) { mutableStateOf(repoInspect?.repo?.defaultBranch ?: "main") }
    var refDropdownExpanded by remember { mutableStateOf(false) }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onPickZip) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("import_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                }
                Text(strings.importTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }

        if (!isGithubConnected) {
            item {
                ForgeCard(borderColor = CyanSecondary.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            strings.githubRequiredBanner,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Button(onClick = onOpenGithubConnect) {
                            Text(strings.connectGithub)
                        }
                    }
                }
            }
        }

        item {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.clip(RoundedCornerShape(14.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(strings.tabZip) },
                    icon = { Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(strings.tabRepo) },
                    icon = { Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }
        }

        if (selectedTab == 0) {
            item {
                ForgeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Archive, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(38.dp))
                        OutlinedButton(
                            onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                            enabled = !isBusy,
                            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("pick_zip_button")
                        ) {
                            Text(strings.pickZipButton, color = EmeraldPrimary)
                        }
                        if (isBusy && busyLabel != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CyanSecondary)
                                Text(busyLabel, style = MaterialTheme.typography.bodySmall, color = CyanSecondary)
                            }
                        }
                    }
                }
            }

            if (zipInspection != null) {
                item {
                    ForgeCard(borderColor = StatusSuccess.copy(alpha = 0.4f)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(strings.zipValidationTitle, style = MaterialTheme.typography.titleMedium)
                                StackBadge(zipInspection.detectedStack)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Security, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(18.dp))
                                Text(strings.zipSecurityPassed, style = MaterialTheme.typography.bodySmall, color = StatusSuccess)
                            }
                            Text(zipInspection.displayName, style = MonoCodeStyle)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${strings.zipSizeLabel}: ${FormatUtils.formatBytes(zipInspection.totalSizeBytes)}", style = MaterialTheme.typography.bodySmall)
                                Text("${strings.zipFilesLabel}: ${zipInspection.fileCount}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (zipInspection.rootSubdir.isNotBlank()) {
                                Text(
                                    "${strings.zipRootLabel}: /${zipInspection.rootSubdir}",
                                    style = MonoCodeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ValidationTag("Gradlew", zipInspection.hasGradleWrapper)
                                ValidationTag("Manifest", zipInspection.hasManifest)
                                ValidationTag("Pubspec", zipInspection.hasPubspec)
                            }
                        }
                    }
                }

                item {
                    ForgeCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(strings.targetRepoLabel, style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = createNewRepo,
                                    onClick = { createNewRepo = true },
                                    label = { Text(strings.createNewRepo) },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = !createNewRepo,
                                    onClick = { createNewRepo = false },
                                    label = { Text("Existing") },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (createNewRepo) {
                                OutlinedTextField(
                                    value = newRepoName,
                                    onValueChange = { newRepoName = it },
                                    label = { Text(strings.newRepoNameLabel) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("new_repo_name_input")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(strings.privateRepoToggle, style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = isPrivateRepo, onCheckedChange = { isPrivateRepo = it })
                                }
                            } else {
                                ExposedDropdownMenuBox(
                                    expanded = repoDropdownExpanded,
                                    onExpandedChange = { repoDropdownExpanded = it }
                                ) {
                                    OutlinedTextField(
                                        value = selectedExistingRepo,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text(strings.targetRepoLabel) },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(repoDropdownExpanded) },
                                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    )
                                    ExposedDropdownMenu(
                                        expanded = repoDropdownExpanded,
                                        onDismissRequest = { repoDropdownExpanded = false }
                                    ) {
                                        userRepos.forEach { r ->
                                            DropdownMenuItem(
                                                text = { Text(r.fullName) },
                                                onClick = {
                                                    selectedExistingRepo = r.fullName
                                                    repoDropdownExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                strings.workflowInjectNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Button(
                                onClick = {
                                    if (!isGithubConnected) onOpenGithubConnect()
                                    else onUploadZip(createNewRepo, newRepoName, isPrivateRepo, selectedExistingRepo.ifBlank { null })
                                },
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("upload_zip_button")
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(strings.uploadToGithub)
                            }
                        }
                    }
                }
            }
        } else {
            item {
                ForgeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = repoUrlInput,
                            onValueChange = { repoUrlInput = it },
                            label = { Text(strings.repoUrlLabel) },
                            placeholder = { Text(strings.repoUrlHint) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth().testTag("repo_url_input")
                        )
                        Button(
                            onClick = {
                                if (!isGithubConnected) onOpenGithubConnect()
                                else onInspectRepo(repoUrlInput, null)
                            },
                            enabled = repoUrlInput.isNotBlank() && !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = CyanSecondary),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("check_repo_button")
                        ) {
                            if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            else {
                                Icon(Icons.Rounded.Search, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(strings.checkRepoAccess)
                            }
                        }
                    }
                }
            }

            if (repoInspect != null) {
                item {
                    val refs = (repoInspect.branches + repoInspect.tags).distinct()
                    ForgeCard(borderColor = CyanSecondary.copy(alpha = 0.4f)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(repoInspect.repo.fullName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (repoInspect.repo.private) "Private repository" else "Public repository",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StackBadge(repoInspect.inspection.detectedStack)
                            }

                            ExposedDropdownMenuBox(
                                expanded = refDropdownExpanded,
                                onExpandedChange = { refDropdownExpanded = it }
                            ) {
                                OutlinedTextField(
                                    value = selectedRef,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text(strings.branchOrTagLabel) },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(refDropdownExpanded) },
                                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                )
                                ExposedDropdownMenu(
                                    expanded = refDropdownExpanded,
                                    onDismissRequest = { refDropdownExpanded = false }
                                ) {
                                    refs.forEach { ref ->
                                        DropdownMenuItem(
                                            text = { Text(ref) },
                                            onClick = {
                                                selectedRef = ref
                                                refDropdownExpanded = false
                                                onInspectRepo(repoInspect.repo.htmlUrl, ref)
                                            }
                                        )
                                    }
                                }
                            }

                            Text(
                                strings.workflowInjectNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Button(
                                onClick = { onSaveRepo(selectedRef) },
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("save_repo_project_button")
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(strings.saveProject)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ValidationTag(label: String, present: Boolean) {
    val color = if (present) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    FilterChip(
        selected = present,
        onClick = {},
        enabled = false,
        label = { Text(if (present) "✓ $label" else label, color = color, style = MaterialTheme.typography.labelSmall) }
    )
}
