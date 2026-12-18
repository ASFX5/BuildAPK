package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.model.ArtifactDto
import com.example.data.model.BuildRecord
import com.example.localization.LocalAppStrings
import com.example.ui.components.ForgeCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusWarning
import com.example.ui.util.FormatUtils
import com.example.ui.viewmodel.DownloadedApk
import java.io.File

@Composable
fun ApkManagerScreen(
    builds: List<BuildRecord>,
    artifactsByRun: Map<Long, List<ArtifactDto>>,
    downloadedApks: Map<Long, DownloadedApk>,
    isBusy: Boolean,
    isArabic: Boolean,
    onRequestArtifactsRefresh: () -> Unit,
    onDownloadArtifact: (ArtifactDto, (File) -> Unit) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current

    LaunchedEffect(builds) {
        onRequestArtifactsRefresh()
    }

    val artifactItems = builds.flatMap { build ->
        val runId = build.workflowRunId ?: return@flatMap emptyList()
        artifactsByRun[runId].orEmpty().map { build to it }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.apkManagerTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        if (artifactItems.isEmpty()) {
            item {
                ForgeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_builds),
                            contentDescription = null,
                            modifier = Modifier.height(140.dp).clip(RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Text(strings.noArtifactsYet, style = MaterialTheme.typography.titleMedium)
                        Text(strings.noArtifactsHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            items(artifactItems, key = { (b, a) -> "${b.id}_${a.id}" }) { (build, artifact) ->
                val (expiredByDate, expiryText) = FormatUtils.formatExpiryCountdown(artifact.expiresAt, isArabic)
                val isExpired = artifact.expired || expiredByDate
                val localApk = downloadedApks[artifact.id]
                val isSignedRelease = artifact.name.contains("release-signed", ignoreCase = true)

                ForgeCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (isExpired) StatusError.copy(alpha = 0.35f) else EmeraldPrimary.copy(alpha = 0.3f)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(EmeraldPrimary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Android, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(24.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(build.projectName, style = MaterialTheme.typography.titleMedium)
                                Text(artifact.name, style = MonoCodeStyle, color = CyanSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            StatusPill(build.statusEnum)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${FormatUtils.formatBytes(artifact.sizeInBytes)} • ${strings.durationLabel}: ${FormatUtils.formatDuration(build.durationSeconds)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isExpired) StatusError.copy(alpha = 0.14f) else StatusWarning.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = if (isExpired) StatusError else StatusWarning, modifier = Modifier.size(14.dp))
                                    Text(
                                        if (isExpired) strings.artifactExpired else "${strings.expiresIn}: $expiryText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isExpired) StatusError else StatusWarning
                                    )
                                }
                            }
                        }

                        if (isSignedRelease) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(16.dp))
                                Text(strings.releaseSignedBadge, style = MaterialTheme.typography.bodySmall, color = EmeraldPrimary)
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onDownloadArtifact(artifact) { file ->
                                        shareApkFile(context, file)
                                    }
                                },
                                enabled = !isExpired && !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("download_apk_${artifact.id}")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (localApk != null) strings.redownloadApk else strings.downloadApk)
                            }

                            if (localApk != null) {
                                OutlinedButton(
                                    onClick = { shareApkFile(context, localApk.file) },
                                    border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.6f)),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = strings.shareApk, tint = CyanSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Build History summary
        if (builds.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text(strings.recentBuilds, style = MaterialTheme.typography.titleMedium)
            }
            items(builds.take(15), key = { "hist_${it.id}" }) { b ->
                ForgeCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${b.projectName} · ${b.variant}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${FormatUtils.formatEpoch(b.createdAt?.seconds ?: 0L, isArabic)} • ${FormatUtils.formatDuration(b.durationSeconds)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(b.statusEnum)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun shareApkFile(context: android.content.Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, file.name))
    }
}
