package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.BuildRecord
import com.example.data.model.BuildStatus
import com.example.data.model.ProjectRecord
import com.example.data.model.ThemeMode
import com.example.data.model.UserPreferencesRecord
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreRepository(private val db: FirebaseFirestore) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeProjects(userId: String): Flow<List<ProjectRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Account mismatch while observing projects" }
        val path = "users/$uid/projects"
        emitAll(
            db.collection("users").document(uid).collection("projects")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ProjectRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeBuilds(userId: String): Flow<List<BuildRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Account mismatch while observing builds" }
        val path = "users/$uid/builds"
        emitAll(
            db.collection("users").document(uid).collection("builds")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(BuildRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePreferences(userId: String): Flow<UserPreferencesRecord?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Account mismatch while observing preferences" }
        val path = "users/$uid/preferences/settings"
        emitAll(
            db.collection("users").document(uid).collection("preferences").document("settings")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserPreferencesRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createProject(project: ProjectRecord): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/projects"
        return try {
            val uid = requireUserId()
            require(project.repoUrl.startsWith("https://")) { "Repository URL must use HTTPS" }
            val docRef = db.collection("users").document(uid).collection("projects").document()
            docPath = docRef.path
            docRef.set(project.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectSigningConfigured(projectId: String, configured: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "signingConfigured" to configured,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectLastBuild(
        projectId: String,
        buildId: String,
        status: BuildStatus
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "lastBuildId" to buildId,
                    "lastBuildStatus" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createBuild(build: BuildRecord): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/builds"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("builds").document()
            docPath = docRef.path
            docRef.set(build.toCreateMap(uid)).await()
            updateProjectLastBuild(build.projectId, docRef.id, build.statusEnum)
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBuildStatus(
        buildId: String,
        projectId: String,
        status: BuildStatus,
        phase: String,
        workflowRunId: Long? = null,
        conclusion: String? = null,
        durationSeconds: Long = 0L,
        artifactCount: Long = 0L,
        errorSummary: String? = null,
        errorCategory: String? = null,
        htmlUrl: String? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/builds/$buildId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("builds").document(buildId)
            docPath = docRef.path
            val payload = mutableMapOf<String, Any?>(
                "workflowStatus" to status.name,
                "currentPhase" to phase,
                "durationSeconds" to durationSeconds.coerceAtLeast(0L),
                "artifactCount" to artifactCount.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (workflowRunId != null && workflowRunId >= 0L) payload["workflowRunId"] = workflowRunId
            if (!conclusion.isNullOrBlank()) payload["conclusion"] = conclusion.take(60)
            if (!errorSummary.isNullOrBlank()) payload["errorSummary"] = errorSummary.take(1000)
            if (!errorCategory.isNullOrBlank()) payload["errorCategory"] = errorCategory.take(80)
            if (!htmlUrl.isNullOrBlank() && htmlUrl.startsWith("https://")) payload["htmlUrl"] = htmlUrl.take(400)

            @Suppress("UNCHECKED_CAST")
            val nonNullPayload = payload.filterValues { it != null } as Map<String, Any>
            docRef.update(nonNullPayload).await()
            updateProjectLastBuild(projectId, buildId, status)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBuild(buildId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/builds/$buildId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("builds").document(buildId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun savePreferences(
        languageCode: String,
        themeMode: ThemeMode,
        notificationsEnabled: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/preferences/settings"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("preferences").document("settings")
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "languageCode" to if (languageCode == "en") "en" else "ar",
                        "themeMode" to themeMode.name,
                        "notificationsEnabled" to notificationsEnabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "languageCode" to if (languageCode == "en") "en" else "ar",
                        "themeMode" to themeMode.name,
                        "notificationsEnabled" to notificationsEnabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
