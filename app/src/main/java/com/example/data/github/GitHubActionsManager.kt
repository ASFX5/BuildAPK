package com.example.data.github

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.model.ArtifactDto
import com.example.data.model.BuildLogEntry
import com.example.data.model.BuildPhase
import com.example.data.model.BuildStatus
import com.example.data.model.BuildVariant
import com.example.data.model.CreateBlobRequest
import com.example.data.model.CreateCommitRequest
import com.example.data.model.CreateRepoRequest
import com.example.data.model.CreateTreeRequest
import com.example.data.model.GitHubRepoDto
import com.example.data.model.GitTreeEntryRequest
import com.example.data.model.ParsedBuildError
import com.example.data.model.PutFileContentRequest
import com.example.data.model.PutSecretRequest
import com.example.data.model.UpdateRefRequest
import com.example.data.model.WorkflowDispatchRequest
import com.example.data.model.WorkflowJobDto
import com.example.data.model.WorkflowRunDto
import com.example.data.model.ZipInspectionResult
import com.example.data.security.GitHubSecretEncryptor
import com.example.data.security.SafeZipInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class RepoInspectResult(
    val repo: GitHubRepoDto,
    val branches: List<String>,
    val tags: List<String>,
    val inspection: ZipInspectionResult
)

data class RunSnapshot(
    val run: WorkflowRunDto,
    val jobs: List<WorkflowJobDto>,
    val artifacts: List<ArtifactDto>,
    val mappedStatus: BuildStatus,
    val mappedPhase: BuildPhase
)

class GitHubActionsManager {

    suspend fun inspectRemoteRepository(
        api: GitHubApiService,
        rawUrl: String,
        requestedRef: String? = null
    ): RepoInspectResult = withContext(Dispatchers.IO) {
        val (owner, repoName) = GitHubClientProvider.parseRepoUrl(rawUrl)
            ?: throw IllegalArgumentException("Invalid GitHub repository URL. Use https://github.com/owner/repo")
        val repo = api.getRepo(owner, repoName)
        val branches = runCatching { api.listBranches(owner, repoName).map { it.name } }.getOrDefault(listOf(repo.defaultBranch))
        val tags = runCatching { api.listTags(owner, repoName).map { it.name } }.getOrDefault(emptyList())
        val ref = requestedRef?.takeIf { it.isNotBlank() } ?: repo.defaultBranch

        val tree = api.getGitTree(owner, repoName, ref)
        val paths = tree.tree.filter { it.type == "blob" }.map { it.path }
        val totalSize = tree.tree.sumOf { it.size ?: 0L }
        val inspection = SafeZipInspector.analyzePaths(repo.name, totalSize, paths)
        RepoInspectResult(repo, branches.ifEmpty { listOf(repo.defaultBranch) }, tags, inspection)
    }

    suspend fun ensureRepo(
        api: GitHubApiService,
        createNew: Boolean,
        newName: String,
        isPrivate: Boolean,
        existingFullName: String?
    ): GitHubRepoDto = withContext(Dispatchers.IO) {
        if (createNew) {
            val cleanName = newName.trim()
                .replace(Regex("[^A-Za-z0-9._-]"), "-")
                .trim('-')
            require(cleanName.length >= 2) { "Repository name must be at least 2 characters" }
            api.createRepo(CreateRepoRequest(name = cleanName, private = isPrivate, autoInit = true))
        } else {
            val parts = existingFullName?.split("/")
            require(parts != null && parts.size == 2) { "Select a target GitHub repository" }
            api.getRepo(parts[0], parts[1])
        }
    }

    /**
     * Uploads validated ZIP source files plus .github/workflows/apk-forge-build.yml in one atomic Git commit.
     */
    suspend fun uploadZipAndWorkflow(
        context: Context,
        api: GitHubApiService,
        repo: GitHubRepoDto,
        zipUri: Uri,
        rootSubdir: String,
        onProgress: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val owner = repo.owner.login
        val repoName = repo.name
        val branch = repo.defaultBranch.ifBlank { "main" }

        onProgress("1/4 Reading validated archive...")
        val files = SafeZipInspector.readUploadableFiles(context, zipUri, rootSubdir).toMutableMap()
        files[GitHubClientProvider.WORKFLOW_REPO_PATH] = GitHubWorkflowTemplate.buildYaml().toByteArray(Charsets.UTF_8)

        onProgress("2/4 Uploading ${files.size} source blobs to GitHub...")
        val headRef = api.getBranchRef(owner, repoName, branch)
        val parentSha = headRef.refObject.sha

        val treeEntries = mutableListOf<GitTreeEntryRequest>()
        files.entries.forEachIndexed { idx, (path, bytes) ->
            if (idx % 10 == 0) {
                onProgress("2/4 Uploading file ${idx + 1}/${files.size}...")
            }
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val blob = api.createBlob(owner, repoName, CreateBlobRequest(content = encoded, encoding = "base64"))
            val mode = if (path.endsWith("gradlew")) "100755" else "100644"
            treeEntries.add(GitTreeEntryRequest(path = path, mode = mode, type = "blob", sha = blob.sha))
        }

        onProgress("3/4 Creating Git tree & commit...")
        val tree = api.createTree(owner, repoName, CreateTreeRequest(baseTree = null, tree = treeEntries))
        val commit = api.createCommit(
            owner,
            repoName,
            CreateCommitRequest(
                message = "Import project & APK Forge workflow",
                tree = tree.sha,
                parents = listOf(parentSha)
            )
        )
        onProgress("4/4 Updating branch $branch...")
        api.updateBranchRef(owner, repoName, branch, UpdateRefRequest(sha = commit.sha, force = false))
        branch
    }

    suspend fun ensureWorkflowFile(
        api: GitHubApiService,
        owner: String,
        repo: String,
        branch: String
    ) = withContext(Dispatchers.IO) {
        val existingResp = api.getFileContent(owner, repo, GitHubClientProvider.WORKFLOW_REPO_PATH, ref = branch)
        val existingSha = if (existingResp.isSuccessful) existingResp.body()?.sha else null
        val contentBase64 = Base64.encodeToString(
            GitHubWorkflowTemplate.buildYaml().toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP
        )
        api.putFileContent(
            owner,
            repo,
            GitHubClientProvider.WORKFLOW_REPO_PATH,
            PutFileContentRequest(
                message = "Add/update APK Forge build workflow",
                content = contentBase64,
                branch = branch,
                sha = existingSha
            )
        )
    }

    suspend fun dispatchBuild(
        api: GitHubApiService,
        owner: String,
        repo: String,
        branch: String,
        variant: BuildVariant,
        rootSubdir: String,
        useSigning: Boolean
    ) = withContext(Dispatchers.IO) {
        ensureWorkflowFile(api, owner, repo, branch)
        val resp = api.dispatchWorkflow(
            owner = owner,
            repo = repo,
            workflowId = GitHubClientProvider.WORKFLOW_FILE_NAME,
            request = WorkflowDispatchRequest(
                ref = branch,
                inputs = mapOf(
                    "build_variant" to variant.name.lowercase(),
                    "root_subdir" to rootSubdir.trim('/'),
                    "use_signing" to useSigning.toString()
                )
            )
        )
        if (!resp.isSuccessful) {
            val err = resp.errorBody()?.string()?.take(300) ?: "HTTP ${resp.code()}"
            throw IllegalStateException("GitHub workflow_dispatch rejected: $err")
        }
    }

    suspend fun findLatestRunForBranch(
        api: GitHubApiService,
        owner: String,
        repo: String,
        branch: String,
        afterIsoEpochMillis: Long
    ): WorkflowRunDto? = withContext(Dispatchers.IO) {
        val runs = api.listWorkflowRuns(owner, repo, GitHubClientProvider.WORKFLOW_FILE_NAME).workflowRuns
        runs.firstOrNull { run ->
            val createdMs = com.example.ui.util.FormatUtils.parseIsoMillis(run.createdAt) ?: 0L
            (run.headBranch.isNullOrBlank() || run.headBranch == branch) && createdMs >= (afterIsoEpochMillis - 120_000L)
        } ?: runs.firstOrNull()
    }

    suspend fun fetchRunSnapshot(
        api: GitHubApiService,
        owner: String,
        repo: String,
        runId: Long
    ): RunSnapshot = withContext(Dispatchers.IO) {
        val run = api.getWorkflowRun(owner, repo, runId)
        val jobs = runCatching { api.getWorkflowJobs(owner, repo, runId).jobs }.getOrDefault(emptyList())
        val artifacts = if (run.status == "completed") {
            runCatching { api.listRunArtifacts(owner, repo, runId).artifacts }.getOrDefault(emptyList())
        } else emptyList()

        val mappedStatus = when {
            run.status == "queued" || run.status == "waiting" -> BuildStatus.QUEUED
            run.status == "in_progress" -> BuildStatus.IN_PROGRESS
            run.status == "completed" && run.conclusion == "success" -> BuildStatus.SUCCESS
            run.status == "completed" && run.conclusion == "cancelled" -> BuildStatus.CANCELLED
            run.status == "completed" -> BuildStatus.FAILED
            else -> BuildStatus.DISPATCHED
        }

        val mappedPhase = derivePhase(mappedStatus, jobs)
        RunSnapshot(run, jobs, artifacts, mappedStatus, mappedPhase)
    }

    private fun derivePhase(status: BuildStatus, jobs: List<WorkflowJobDto>): BuildPhase {
        if (status == BuildStatus.SUCCESS) return BuildPhase.APK_GENERATED
        if (status == BuildStatus.FAILED || status == BuildStatus.CANCELLED) return BuildPhase.BUILD_FAILED
        val steps = jobs.flatMap { it.steps }
        val activeOrDone = steps.filter { it.status == "in_progress" || it.status == "completed" }.map { it.name.lowercase() }
        return when {
            activeOrDone.any { it.contains("upload") || it.contains("collect") } -> BuildPhase.APK_GENERATED
            activeOrDone.any { it.contains("build") || it.contains("gradle") && !it.contains("cache") } -> BuildPhase.GRADLE_BUILD
            activeOrDone.any { it.contains("jdk") || it.contains("sdk") || it.contains("flutter") || it.contains("cache") } -> BuildPhase.DEPENDENCIES_INSTALLED
            activeOrDone.any { it.contains("checkout") || it.contains("detect") } -> BuildPhase.SOURCE_UPLOADED
            else -> BuildPhase.BUILD_STARTED
        }
    }

    suspend fun fetchAndParseLogs(
        api: GitHubApiService,
        owner: String,
        repo: String,
        runId: Long
    ): Pair<List<BuildLogEntry>, ParsedBuildError?> = withContext(Dispatchers.IO) {
        val resp = api.downloadRunLogs(owner, repo, runId)
        if (!resp.isSuccessful) {
            throw IllegalStateException("GitHub logs unavailable (HTTP ${resp.code()}). Run may still be executing.")
        }
        val body = resp.body() ?: throw IllegalStateException("Empty logs response")
        body.byteStream().use { stream -> BuildLogParser.parseLogZip(stream) }
    }

    suspend fun downloadArtifactApk(
        api: GitHubApiService,
        artifact: ArtifactDto,
        targetDir: File
    ): File = withContext(Dispatchers.IO) {
        val resp = api.downloadByUrl(artifact.archiveDownloadUrl)
        if (!resp.isSuccessful) {
            throw IllegalStateException("Failed to download artifact (HTTP ${resp.code()})")
        }
        val body = resp.body() ?: throw IllegalStateException("Artifact archive body is empty")
        body.byteStream().use { stream ->
            SafeZipInspector.extractApkFromArtifactZip(stream, targetDir, artifact.name)
        }
    }

    suspend fun uploadSigningSecrets(
        api: GitHubApiService,
        owner: String,
        repo: String,
        keystoreBytes: ByteArray,
        keystorePassword: String,
        keyAlias: String,
        keyPassword: String
    ) = withContext(Dispatchers.IO) {
        try {
            val publicKey = api.getRepoPublicKey(owner, repo)
            val ksBase64 = Base64.encodeToString(keystoreBytes, Base64.NO_WRAP)

            val secrets = mapOf(
                "ANDROID_KEYSTORE_BASE64" to ksBase64,
                "ANDROID_KEYSTORE_PASSWORD" to keystorePassword,
                "ANDROID_KEY_ALIAS" to keyAlias.trim(),
                "ANDROID_KEY_PASSWORD" to keyPassword.ifBlank { keystorePassword }
            )

            for ((name, value) in secrets) {
                val sealed = GitHubSecretEncryptor.sealStringSecret(value, publicKey.key)
                val resp = api.putRepoSecret(
                    owner = owner,
                    repo = repo,
                    secretName = name,
                    request = PutSecretRequest(encryptedValue = sealed, keyId = publicKey.keyId)
                )
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Failed to save secret $name (HTTP ${resp.code()})")
                }
            }
        } finally {
            keystoreBytes.fill(0)
        }
    }
}
