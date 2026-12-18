package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class GitHubUserDto(
    val id: Long = 0L,
    val login: String = "",
    val name: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    val email: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubRepoDto(
    val id: Long = 0L,
    val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    val owner: GitHubOwnerDto = GitHubOwnerDto(),
    val private: Boolean = false,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "default_branch") val defaultBranch: String = "main",
    val description: String? = null,
    val size: Long = 0L
)

@JsonClass(generateAdapter = true)
data class GitHubOwnerDto(
    val login: String = "",
    @Json(name = "avatar_url") val avatarUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateRepoRequest(
    val name: String,
    val description: String = "Android/Flutter project managed by APK Forge",
    val private: Boolean = true,
    @Json(name = "auto_init") val autoInit: Boolean = true
)

@JsonClass(generateAdapter = true)
data class GitHubBranchDto(
    val name: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubTagDto(
    val name: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubTreeResponse(
    val sha: String = "",
    val tree: List<GitHubTreeItem> = emptyList(),
    val truncated: Boolean = false
)

@JsonClass(generateAdapter = true)
data class GitHubTreeItem(
    val path: String = "",
    val mode: String = "100644",
    val type: String = "blob",
    val sha: String? = null,
    val size: Long? = null
)

@JsonClass(generateAdapter = true)
data class GitRefResponse(
    val ref: String = "",
    @Json(name = "object") val refObject: GitRefObject = GitRefObject()
)

@JsonClass(generateAdapter = true)
data class GitRefObject(
    val sha: String = "",
    val type: String = "commit"
)

@JsonClass(generateAdapter = true)
data class CreateBlobRequest(
    val content: String,
    val encoding: String = "base64"
)

@JsonClass(generateAdapter = true)
data class CreateBlobResponse(
    val sha: String = ""
)

@JsonClass(generateAdapter = true)
data class GitTreeEntryRequest(
    val path: String,
    val mode: String = "100644",
    val type: String = "blob",
    val sha: String
)

@JsonClass(generateAdapter = true)
data class CreateTreeRequest(
    @Json(name = "base_tree") val baseTree: String? = null,
    val tree: List<GitTreeEntryRequest>
)

@JsonClass(generateAdapter = true)
data class CreateTreeResponse(
    val sha: String = ""
)

@JsonClass(generateAdapter = true)
data class CreateCommitRequest(
    val message: String,
    val tree: String,
    val parents: List<String>
)

@JsonClass(generateAdapter = true)
data class CreateCommitResponse(
    val sha: String = ""
)

@JsonClass(generateAdapter = true)
data class UpdateRefRequest(
    val sha: String,
    val force: Boolean = false
)

@JsonClass(generateAdapter = true)
data class GitHubFileContentResponse(
    val sha: String? = null,
    val path: String? = null
)

@JsonClass(generateAdapter = true)
data class PutFileContentRequest(
    val message: String,
    val content: String,
    val branch: String? = null,
    val sha: String? = null
)

@JsonClass(generateAdapter = true)
data class WorkflowDispatchRequest(
    val ref: String,
    val inputs: Map<String, String>
)

@JsonClass(generateAdapter = true)
data class WorkflowRunsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    @Json(name = "workflow_runs") val workflowRuns: List<WorkflowRunDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class WorkflowRunDto(
    val id: Long = 0L,
    val name: String? = null,
    val status: String = "",
    val conclusion: String? = null,
    @Json(name = "head_branch") val headBranch: String? = null,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null,
    @Json(name = "run_started_at") val runStartedAt: String? = null,
    @Json(name = "run_number") val runNumber: Int = 0
)

@JsonClass(generateAdapter = true)
data class WorkflowJobsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    val jobs: List<WorkflowJobDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class WorkflowJobDto(
    val id: Long = 0L,
    val name: String = "",
    val status: String = "",
    val conclusion: String? = null,
    @Json(name = "started_at") val startedAt: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null,
    val steps: List<WorkflowStepDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class WorkflowStepDto(
    val name: String = "",
    val status: String = "",
    val conclusion: String? = null,
    val number: Int = 0,
    @Json(name = "started_at") val startedAt: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class ArtifactsResponse(
    @Json(name = "total_count") val totalCount: Int = 0,
    val artifacts: List<ArtifactDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ArtifactDto(
    val id: Long = 0L,
    val name: String = "",
    @Json(name = "size_in_bytes") val sizeInBytes: Long = 0L,
    val expired: Boolean = false,
    @Json(name = "created_at") val createdAt: String = "",
    @Json(name = "expires_at") val expiresAt: String = "",
    @Json(name = "archive_download_url") val archiveDownloadUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class RepoPublicKeyDto(
    @Json(name = "key_id") val keyId: String = "",
    val key: String = ""
)

@JsonClass(generateAdapter = true)
data class PutSecretRequest(
    @Json(name = "encrypted_value") val encryptedValue: String,
    @Json(name = "key_id") val keyId: String
)

@JsonClass(generateAdapter = true)
data class DeviceCodeResponse(
    @Json(name = "device_code") val deviceCode: String = "",
    @Json(name = "user_code") val userCode: String = "",
    @Json(name = "verification_uri") val verificationUri: String = "https://github.com/login/device",
    @Json(name = "expires_in") val expiresIn: Int = 900,
    val interval: Int = 5
)

@JsonClass(generateAdapter = true)
data class AccessTokenResponse(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "token_type") val tokenType: String? = null,
    val scope: String? = null,
    val error: String? = null,
    @Json(name = "error_description") val errorDescription: String? = null
)

// Domain UI models for real parsed logs and archive inspection
enum class LogSeverity { INFO, SUCCESS, WARNING, ERROR }

data class BuildLogEntry(
    val lineNumber: Int,
    val stepName: String,
    val message: String,
    val severity: LogSeverity
)

data class ParsedBuildError(
    val category: String,
    val summary: String,
    val filePath: String?,
    val lineNumber: Int?,
    val stackTrace: List<String>,
    val suggestionsAr: List<String>,
    val suggestionsEn: List<String>
)

data class ZipInspectionResult(
    val displayName: String,
    val totalSizeBytes: Long,
    val fileCount: Int,
    val detectedStack: ProjectStack,
    val rootSubdir: String,
    val hasGradleWrapper: Boolean,
    val hasManifest: Boolean,
    val hasPubspec: Boolean,
    val securityVerified: Boolean
)
