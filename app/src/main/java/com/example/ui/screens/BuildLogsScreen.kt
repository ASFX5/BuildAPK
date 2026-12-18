package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BuildLogEntry
import com.example.data.model.BuildPhase
import com.example.data.model.BuildRecord
import com.example.data.model.BuildStatus
import com.example.data.model.LogSeverity
import com.example.data.model.ParsedBuildError
import com.example.data.model.WorkflowJobDto
import com.example.localization.LocalAppStrings
import com.example.ui.components.ForgeCard
import com.example.ui.components.StatusPill
import com.example.ui.components.copyToClipboard
import com.example.ui.components.openHttpsUrl
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.util.FormatUtils

@Composable
fun BuildLogsScreen(
    builds: List<BuildRecord>,
    selectedBuildId: String?,
    jobs: List<WorkflowJobDto>,
    logs: List<BuildLogEntry>,
    parsedError: ParsedBuildError?,
    isBusy: Boolean,
    isArabic: Boolean,
    onSelectBuild: (String) -> Unit,
    onRefresh: (BuildRecord) -> Unit,
    onFetchLogs: (BuildRecord) -> Unit,
    onRerun: (BuildRecord) -> Unit,
    onCancel: (BuildRecord) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val activeBuild = builds.firstOrNull { it.id == selectedBuildId } ?: builds.firstOrNull()
    var searchQuery by remember { mutableStateOf("") }
    var onlyErrors by remember { mutableStateOf(false) }

    val filteredLogs = remember(logs, searchQuery, onlyErrors) {
        logs.filter { entry ->
            val matchQuery = searchQuery.isBlank() ||
                entry.message.contains(searchQuery, ignoreCase = true) ||
                entry.stepName.contains(searchQuery, ignoreCase = true)
            val matchSeverity = !onlyErrors || entry.severity == LogSeverity.ERROR || entry.severity == LogSeverity.WARNING
            matchQuery && matchSeverity
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.buildLogsTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        if (builds.isEmpty()) {
            item {
                ForgeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(strings.emptyBuildsTitle, style = MaterialTheme.typography.titleMedium)
                        Text(strings.emptyBuildsHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            return@LazyColumn
        }

        // Build switcher chips
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                builds.take(12).forEach { b ->
                    FilterChip(
                        selected = b.id == activeBuild?.id,
                        onClick = { onSelectBuild(b.id) },
                        label = { Text("${b.projectName} · ${b.variant}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }

        if (activeBuild != null) {
            item {
                ForgeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(activeBuild.projectName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${activeBuild.repoFullName} · ${activeBuild.branch} · ${FormatUtils.formatDuration(activeBuild.durationSeconds)}",
                                    style = MonoCodeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StatusPill(activeBuild.statusEnum)
                        }

                        // Workflow Phases Strip
                        val phases = listOf(
                            BuildPhase.BUILD_STARTED to strings.phaseBuildStarted,
                            BuildPhase.SOURCE_UPLOADED to strings.phaseSourceUploaded,
                            BuildPhase.DEPENDENCIES_INSTALLED to strings.phaseDepsInstalled,
                            BuildPhase.GRADLE_BUILD to strings.phaseGradleBuild,
                            if (activeBuild.statusEnum == BuildStatus.FAILED || activeBuild.statusEnum == BuildStatus.CANCELLED)
                                BuildPhase.BUILD_FAILED to strings.phaseBuildFailed
                            else
                                BuildPhase.APK_GENERATED to strings.phaseApkGenerated
                        )
                        val currentOrder = activeBuild.phaseEnum.order
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            phases.forEachIndexed { idx, (phase, label) ->
                                val isFailed = phase == BuildPhase.BUILD_FAILED
                                val isDone = activeBuild.statusEnum == BuildStatus.SUCCESS || idx < currentOrder
                                val isCurrent = phase == activeBuild.phaseEnum
                                val color = when {
                                    isFailed -> StatusError
                                    isDone -> StatusSuccess
                                    isCurrent -> CyanSecondary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = color.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = label,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = color
                                    )
                                }
                            }
                        }

                        // Control Buttons
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onRefresh(activeBuild) },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).testTag("refresh_build_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.refreshStatus, maxLines = 1)
                            }
                            if (activeBuild.isActive) {
                                OutlinedButton(
                                    onClick = { onCancel(activeBuild) },
                                    border = BorderStroke(1.dp, StatusError.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).testTag("cancel_build_button")
                                ) {
                                    Icon(Icons.Rounded.Cancel, contentDescription = null, tint = StatusError, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.cancelBuild, color = StatusError, maxLines = 1)
                                }
                            } else if (activeBuild.workflowRunId != null) {
                                OutlinedButton(
                                    onClick = { onRerun(activeBuild) },
                                    modifier = Modifier.weight(1f).testTag("rerun_build_button")
                                ) {
                                    Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.rerunBuild, maxLines = 1)
                                }
                            }
                            val url = activeBuild.htmlUrl
                            if (!url.isNullOrBlank()) {
                                IconButton(onClick = { openHttpsUrl(context, url) }) {
                                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = strings.openOnGithub, tint = CyanSecondary)
                                }
                            }
                        }
                    }
                }
            }

            // Jobs & Steps from real GitHub API
            if (jobs.isNotEmpty()) {
                item {
                    ForgeCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(strings.jobsAndStepsTitle, style = MaterialTheme.typography.titleMedium)
                            jobs.forEach { job ->
                                job.steps.forEach { step ->
                                    val (icon, tint) = when {
                                        step.conclusion == "success" -> Icons.Rounded.CheckCircle to StatusSuccess
                                        step.conclusion == "failure" -> Icons.Rounded.Error to StatusError
                                        step.status == "in_progress" -> Icons.Rounded.Refresh to CyanSecondary
                                        else -> Icons.Rounded.BugReport to MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                                        Text(step.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        Text(
                                            step.conclusion ?: step.status,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tint
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Parsed Error Diagnosis Card (real errors only)
            if (parsedError != null) {
                item {
                    ForgeCard(borderColor = StatusError.copy(alpha = 0.5f)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Error, contentDescription = null, tint = StatusError)
                                    Text("${strings.errorDiagnosisTitle} • ${parsedError.category}", style = MaterialTheme.typography.titleMedium, color = StatusError)
                                }
                                IconButton(onClick = {
                                    val full = buildString {
                                        appendLine(parsedError.summary)
                                        if (parsedError.filePath != null) appendLine("${parsedError.filePath}:${parsedError.lineNumber ?: ""}")
                                        parsedError.stackTrace.forEach { appendLine(it) }
                                    }
                                    copyToClipboard(context, "APK Forge Error", full)
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = strings.copyError, tint = StatusError)
                                }
                            }

                            Text(parsedError.summary, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onErrorContainer)

                            if (parsedError.filePath != null) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = StatusWarning.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        "${parsedError.filePath}:${parsedError.lineNumber ?: "?"}",
                                        style = MonoCodeStyle,
                                        color = StatusWarning,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Text(strings.suggestedFixTitle, style = MaterialTheme.typography.labelLarge, color = EmeraldPrimary)
                            (if (isArabic) parsedError.suggestionsAr else parsedError.suggestionsEn).forEach { tip ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(16.dp))
                                    Text(tip, style = MaterialTheme.typography.bodySmall)
                                }
                            }

                            if (parsedError.stackTrace.isNotEmpty()) {
                                Text(strings.stackTraceTitle, style = MaterialTheme.typography.labelLarge)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF05080C),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        parsedError.stackTrace.joinToString("\n"),
                                        style = MonoCodeStyle,
                                        color = StatusError.copy(alpha = 0.9f),
                                        modifier = Modifier.padding(10.dp).horizontalScroll(rememberScrollState())
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Real log fetch & search toolbar
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onFetchLogs(activeBuild) },
                        enabled = activeBuild.workflowRunId != null && !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = CyanSecondary),
                        modifier = Modifier.fillMaxWidth().testTag("fetch_logs_button")
                    ) {
                        if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        else {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(strings.fetchRealLogs)
                        }
                    }

                    if (logs.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(strings.searchLogsHint) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("search_logs_input")
                            )
                            FilterChip(
                                selected = onlyErrors,
                                onClick = { onlyErrors = !onlyErrors },
                                label = { Text("Errors/Warn") }
                            )
                        }
                    }
                }
            }

            if (logs.isEmpty()) {
                item {
                    ForgeCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            strings.noLogsYet,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(filteredLogs.take(400), key = { "${it.lineNumber}_${it.stepName}" }) { entry ->
                    val color = when (entry.severity) {
                        LogSeverity.ERROR -> StatusError
                        LogSeverity.WARNING -> StatusWarning
                        LogSeverity.SUCCESS -> StatusSuccess
                        LogSeverity.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (entry.severity == LogSeverity.ERROR) StatusError.copy(alpha = 0.08f)
                                else Color(0xFF0A0F16)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            entry.lineNumber.toString().padStart(4, ' '),
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        )
                        Text(
                            entry.message,
                            style = MonoCodeStyle,
                            color = color,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
