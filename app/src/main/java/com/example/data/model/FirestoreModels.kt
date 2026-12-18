package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SourceType { ZIP, REPO }
enum class ProjectStack { KOTLIN, JAVA, COMPOSE, FLUTTER, MULTI_MODULE, UNKNOWN }
enum class BuildVariant { DEBUG, RELEASE, BOTH }
enum class BuildStatus { DISPATCHED, QUEUED, IN_PROGRESS, SUCCESS, FAILED, CANCELLED }
enum class ThemeMode { DARK, LIGHT, SYSTEM }

enum class BuildPhase(val order: Int) {
    BUILD_STARTED(0),
    SOURCE_UPLOADED(1),
    DEPENDENCIES_INSTALLED(2),
    GRADLE_BUILD(3),
    APK_GENERATED(4),
    BUILD_FAILED(5)
}

@Keep
@IgnoreExtraProperties
data class ProjectRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val owner: String = "",
    val repoName: String = "",
    val repoUrl: String = "",
    val branch: String = "main",
    val sourceType: String = SourceType.REPO.name,
    val projectStack: String = ProjectStack.UNKNOWN.name,
    val rootSubdir: String = "",
    val privateRepo: Boolean = false,
    val signingConfigured: Boolean = false,
    val sizeBytes: Long = 0L,
    val lastBuildId: String? = null,
    val lastBuildStatus: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val stackEnum: ProjectStack
        get() = ProjectStack.entries.firstOrNull { it.name == projectStack } ?: ProjectStack.UNKNOWN

    val sourceEnum: SourceType
        get() = SourceType.entries.firstOrNull { it.name == sourceType } ?: SourceType.REPO

    val lastStatusEnum: BuildStatus?
        get() = lastBuildStatus?.let { raw -> BuildStatus.entries.firstOrNull { it.name == raw } }

    val repoFullName: String
        get() = "$owner/$repoName"

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(120).ifEmpty { "Android App" },
        "owner" to owner.trim().take(100),
        "repoName" to repoName.trim().take(100),
        "repoUrl" to repoUrl.trim().take(300),
        "branch" to branch.trim().take(120).ifEmpty { "main" },
        "sourceType" to sourceEnum.name,
        "projectStack" to stackEnum.name,
        "rootSubdir" to rootSubdir.trim().take(200),
        "privateRepo" to privateRepo,
        "signingConfigured" to signingConfigured,
        "sizeBytes" to sizeBytes.coerceAtLeast(0L),
        "lastBuildId" to lastBuildId,
        "lastBuildStatus" to lastBuildStatus,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null }.mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class BuildRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val projectName: String = "",
    val repoFullName: String = "",
    val branch: String = "main",
    val variant: String = BuildVariant.DEBUG.name,
    val signedRelease: Boolean = false,
    val workflowRunId: Long? = null,
    val workflowStatus: String = BuildStatus.DISPATCHED.name,
    val conclusion: String? = null,
    val currentPhase: String = BuildPhase.BUILD_STARTED.name,
    val durationSeconds: Long = 0L,
    val artifactCount: Long = 0L,
    val errorSummary: String? = null,
    val errorCategory: String? = null,
    val versionName: String? = null,
    val htmlUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val variantEnum: BuildVariant
        get() = BuildVariant.entries.firstOrNull { it.name == variant } ?: BuildVariant.DEBUG

    val statusEnum: BuildStatus
        get() = BuildStatus.entries.firstOrNull { it.name == workflowStatus } ?: BuildStatus.DISPATCHED

    val phaseEnum: BuildPhase
        get() = BuildPhase.entries.firstOrNull { it.name == currentPhase } ?: BuildPhase.BUILD_STARTED

    val isActive: Boolean
        get() = statusEnum == BuildStatus.DISPATCHED ||
            statusEnum == BuildStatus.QUEUED ||
            statusEnum == BuildStatus.IN_PROGRESS

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "projectId" to projectId.trim(),
        "projectName" to projectName.trim().take(120),
        "repoFullName" to repoFullName.trim().take(205),
        "branch" to branch.trim().take(120).ifEmpty { "main" },
        "variant" to variantEnum.name,
        "signedRelease" to signedRelease,
        "workflowRunId" to workflowRunId,
        "workflowStatus" to statusEnum.name,
        "conclusion" to conclusion,
        "currentPhase" to phaseEnum.name,
        "durationSeconds" to durationSeconds.coerceAtLeast(0L),
        "artifactCount" to artifactCount.coerceAtLeast(0L),
        "errorSummary" to errorSummary?.take(1000),
        "errorCategory" to errorCategory?.take(80),
        "versionName" to versionName?.take(60),
        "htmlUrl" to htmlUrl?.take(400),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null }.mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class UserPreferencesRecord(
    val userId: String = "",
    val languageCode: String = "ar",
    val themeMode: String = ThemeMode.DARK.name,
    val notificationsEnabled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val themeEnum: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == themeMode } ?: ThemeMode.DARK
}
