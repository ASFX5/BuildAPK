package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.FirestoreRepository
import com.example.data.firebase.PreferencesStore
import com.example.data.github.GitHubActionsManager
import com.example.data.github.GitHubApiService
import com.example.data.github.GitHubClientProvider
import com.example.data.github.RepoInspectResult
import com.example.data.model.ArtifactDto
import com.example.data.model.BuildLogEntry
import com.example.data.model.BuildPhase
import com.example.data.model.BuildRecord
import com.example.data.model.BuildStatus
import com.example.data.model.BuildVariant
import com.example.data.model.DeviceCodeResponse
import com.example.data.model.GitHubRepoDto
import com.example.data.model.ParsedBuildError
import com.example.data.model.ProjectRecord
import com.example.data.model.SourceType
import com.example.data.model.ThemeMode
import com.example.data.model.WorkflowJobDto
import com.example.data.model.ZipInspectionResult
import com.example.data.security.GitHubSession
import com.example.data.security.SafeZipInspector
import com.example.data.security.TokenVault
import com.example.ui.util.FormatUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class DeviceFlowState(
    val active: Boolean = false,
    val codeResponse: DeviceCodeResponse? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class DownloadedApk(
    val artifactId: Long,
    val file: File,
    val sizeBytes: Long
)

class ApkForgeViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val tokenVault: TokenVault,
    private val prefsStore: PreferencesStore,
    private val actionsManager: GitHubActionsManager,
    private val currentUserId: String
) : ViewModel() {

    private var githubApi: GitHubApiService? = null
    private var deviceFlowJob: Job? = null
    private var pollingJob: Job? = null

    // Firestore real-time state with two-tier CancellationException unwrapping
    val projectsState: StateFlow<UiState<List<ProjectRecord>>> =
        firestoreRepo.observeProjects(currentUserId)
            .map<List<ProjectRecord>, UiState<List<ProjectRecord>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Failed to load projects"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val buildsState: StateFlow<UiState<List<BuildRecord>>> =
        firestoreRepo.observeBuilds(currentUserId)
            .map<List<BuildRecord>, UiState<List<BuildRecord>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Failed to load builds"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    // GitHub Session & Repos
    private val _githubSession = MutableStateFlow<GitHubSession?>(null)
    val githubSession: StateFlow<GitHubSession?> = _githubSession.asStateFlow()

    private val _oauthClientId = MutableStateFlow(tokenVault.loadOAuthClientId().orEmpty())
    val oauthClientId: StateFlow<String> = _oauthClientId.asStateFlow()

    private val _deviceFlowState = MutableStateFlow(DeviceFlowState())
    val deviceFlowState: StateFlow<DeviceFlowState> = _deviceFlowState.asStateFlow()

    private val _userRepos = MutableStateFlow<List<GitHubRepoDto>>(emptyList())
    val userRepos: StateFlow<List<GitHubRepoDto>> = _userRepos.asStateFlow()

    // Status & Feedback
    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _busyLabel = MutableStateFlow<String?>(null)
    val busyLabel: StateFlow<String?> = _busyLabel.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    // Importer state
    private val _zipInspection = MutableStateFlow<ZipInspectionResult?>(null)
    val zipInspection: StateFlow<ZipInspectionResult?> = _zipInspection.asStateFlow()

    private val _selectedZipUri = MutableStateFlow<Uri?>(null)
    val selectedZipUri: StateFlow<Uri?> = _selectedZipUri.asStateFlow()

    private val _repoInspect = MutableStateFlow<RepoInspectResult?>(null)
    val repoInspect: StateFlow<RepoInspectResult?> = _repoInspect.asStateFlow()

    // Live Build Monitor & Logs
    private val _selectedBuildId = MutableStateFlow<String?>(null)
    val selectedBuildId: StateFlow<String?> = _selectedBuildId.asStateFlow()

    private val _activeJobs = MutableStateFlow<List<WorkflowJobDto>>(emptyList())
    val activeJobs: StateFlow<List<WorkflowJobDto>> = _activeJobs.asStateFlow()

    private val _buildLogs = MutableStateFlow<List<BuildLogEntry>>(emptyList())
    val buildLogs: StateFlow<List<BuildLogEntry>> = _buildLogs.asStateFlow()

    private val _parsedError = MutableStateFlow<ParsedBuildError?>(null)
    val parsedError: StateFlow<ParsedBuildError?> = _parsedError.asStateFlow()

    // Artifacts per runId
    private val _artifactsByRun = MutableStateFlow<Map<Long, List<ArtifactDto>>>(emptyMap())
    val artifactsByRun: StateFlow<Map<Long, List<ArtifactDto>>> = _artifactsByRun.asStateFlow()

    private val _downloadedApks = MutableStateFlow<Map<Long, DownloadedApk>>(emptyMap())
    val downloadedApks: StateFlow<Map<Long, DownloadedApk>> = _downloadedApks.asStateFlow()

    init {
        val saved = tokenVault.loadSession()
        if (saved != null) {
            _githubSession.value = saved
            githubApi = GitHubClientProvider.createApi(saved.token)
            loadUserRepos()
        }
        // Sync Firestore user preferences once loaded
        viewModelScope.launch {
            firestoreRepo.observePreferences(currentUserId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                }
                .collect { remote ->
                    if (remote != null) {
                        prefsStore.setLanguage(remote.languageCode)
                        prefsStore.setTheme(remote.themeEnum)
                        prefsStore.setNotifications(remote.notificationsEnabled)
                    }
                }
        }
    }

    fun clearMessages() {
        _bannerMessage.value = null
        _errorBanner.value = null
    }

    fun selectBuild(buildId: String) {
        _selectedBuildId.value = buildId
        _buildLogs.value = emptyList()
        _parsedError.value = null
        val build = (buildsState.value as? UiState.Success)?.data?.firstOrNull { it.id == buildId }
        if (build != null && build.workflowRunId != null && githubApi != null) {
            refreshBuildRun(build)
        }
    }

    // --- GitHub Auth (PAT & OAuth Device Flow) ---
    fun connectWithPat(rawToken: String, onSuccess: () -> Unit) {
        val token = rawToken.trim()
        if (token.length < 20) {
            _errorBanner.value = "Invalid token format"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _errorBanner.value = null
            try {
                val api = GitHubClientProvider.createApi(token)
                val user = api.getAuthenticatedUser()
                val session = GitHubSession(
                    token = token,
                    login = user.login,
                    avatarUrl = user.avatarUrl,
                    oauthClientId = _oauthClientId.value.ifBlank { null },
                    authMethod = "PAT"
                )
                tokenVault.saveSession(session)
                githubApi = api
                _githubSession.value = session
                _bannerMessage.value = "Connected as @${user.login}"
                loadUserRepos()
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = "GitHub verification failed: ${e.message ?: "Check token permissions"}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun startOAuthDeviceFlow(clientIdInput: String, onSuccess: () -> Unit) {
        val clientId = clientIdInput.trim()
        if (clientId.length < 8) {
            _deviceFlowState.value = DeviceFlowState(errorMessage = "Enter a valid GitHub OAuth App Client ID")
            return
        }
        tokenVault.saveOAuthClientId(clientId)
        _oauthClientId.value = clientId
        deviceFlowJob?.cancel()
        deviceFlowJob = viewModelScope.launch {
            _deviceFlowState.value = DeviceFlowState(active = true, statusMessage = "Requesting code...")
            try {
                val codeResp = GitHubClientProvider.authApi.requestDeviceCode(clientId = clientId)
                _deviceFlowState.value = DeviceFlowState(
                    active = true,
                    codeResponse = codeResp,
                    statusMessage = "Waiting for browser authorization..."
                )
                var intervalSec = codeResp.interval.coerceAtLeast(5)
                val deadline = System.currentTimeMillis() + (codeResp.expiresIn * 1000L)

                while (System.currentTimeMillis() < deadline) {
                    delay(intervalSec * 1000L)
                    val tokenResp = GitHubClientProvider.authApi.pollAccessToken(
                        clientId = clientId,
                        deviceCode = codeResp.deviceCode
                    )
                    when (tokenResp.error) {
                        null -> {
                            val accessToken = tokenResp.accessToken
                            if (!accessToken.isNullOrBlank()) {
                                val api = GitHubClientProvider.createApi(accessToken)
                                val user = api.getAuthenticatedUser()
                                val session = GitHubSession(
                                    token = accessToken,
                                    login = user.login,
                                    avatarUrl = user.avatarUrl,
                                    oauthClientId = clientId,
                                    authMethod = "OAUTH_DEVICE"
                                )
                                tokenVault.saveSession(session)
                                githubApi = api
                                _githubSession.value = session
                                _deviceFlowState.value = DeviceFlowState()
                                _bannerMessage.value = "Connected via OAuth as @${user.login}"
                                loadUserRepos()
                                onSuccess()
                                return@launch
                            }
                        }
                        "authorization_pending" -> continue
                        "slow_down" -> {
                            intervalSec += 5
                            continue
                        }
                        "access_denied", "expired_token" -> {
                            _deviceFlowState.value = DeviceFlowState(
                                errorMessage = tokenResp.errorDescription ?: tokenResp.error
                            )
                            return@launch
                        }
                        else -> {
                            _deviceFlowState.value = DeviceFlowState(
                                errorMessage = tokenResp.errorDescription ?: tokenResp.error
                            )
                            return@launch
                        }
                    }
                }
                _deviceFlowState.value = DeviceFlowState(errorMessage = "Device code expired. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _deviceFlowState.value = DeviceFlowState(errorMessage = e.message ?: "Device Flow error")
            }
        }
    }

    fun cancelDeviceFlow() {
        deviceFlowJob?.cancel()
        _deviceFlowState.value = DeviceFlowState()
    }

    fun disconnectGithub() {
        pollingJob?.cancel()
        deviceFlowJob?.cancel()
        tokenVault.clearSession()
        githubApi = null
        _githubSession.value = null
        _userRepos.value = emptyList()
        _artifactsByRun.value = emptyMap()
        _activeJobs.value = emptyList()
        _buildLogs.value = emptyList()
    }

    fun loadUserRepos() {
        val api = githubApi ?: return
        viewModelScope.launch {
            runCatching { api.listUserRepos() }
                .onSuccess { _userRepos.value = it }
                .onFailure { Log.w(TAG, "Failed loading repos: ${it.message}") }
        }
    }

    // --- ZIP Import ---
    fun inspectZip(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Inspecting ZIP..."
            _errorBanner.value = null
            try {
                val result = withContext(Dispatchers.IO) {
                    SafeZipInspector.inspectProjectZip(context, uri)
                }
                _selectedZipUri.value = uri
                _zipInspection.value = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _zipInspection.value = null
                _selectedZipUri.value = null
                _errorBanner.value = e.message ?: "ZIP validation failed"
            } finally {
                _isBusy.value = false
                _busyLabel.value = null
            }
        }
    }

    fun clearZipSelection() {
        _zipInspection.value = null
        _selectedZipUri.value = null
    }

    fun uploadZipProject(
        context: Context,
        createNewRepo: Boolean,
        newRepoName: String,
        isPrivate: Boolean,
        existingRepoFullName: String?,
        onImported: () -> Unit
    ) {
        val api = githubApi ?: run {
            _errorBanner.value = "Connect GitHub first"
            return
        }
        val uri = _selectedZipUri.value ?: return
        val inspection = _zipInspection.value ?: return

        viewModelScope.launch {
            _isBusy.value = true
            _errorBanner.value = null
            try {
                val repo = actionsManager.ensureRepo(api, createNewRepo, newRepoName, isPrivate, existingRepoFullName)
                val branch = actionsManager.uploadZipAndWorkflow(
                    context = context,
                    api = api,
                    repo = repo,
                    zipUri = uri,
                    rootSubdir = inspection.rootSubdir,
                    onProgress = { _busyLabel.value = it }
                )
                val project = ProjectRecord(
                    userId = currentUserId,
                    name = inspection.displayName,
                    owner = repo.owner.login,
                    repoName = repo.name,
                    repoUrl = repo.htmlUrl,
                    branch = branch,
                    sourceType = SourceType.ZIP.name,
                    projectStack = inspection.detectedStack.name,
                    rootSubdir = "",
                    privateRepo = repo.private,
                    signingConfigured = false,
                    sizeBytes = inspection.totalSizeBytes
                )
                firestoreRepo.createProject(project).getOrThrow()
                _zipInspection.value = null
                _selectedZipUri.value = null
                _bannerMessage.value = "Uploaded to ${repo.fullName} with Actions workflow"
                loadUserRepos()
                onImported()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.message ?: "ZIP upload failed"
            } finally {
                _isBusy.value = false
                _busyLabel.value = null
            }
        }
    }

    // --- GitHub Repo Import ---
    fun inspectRemoteRepo(repoUrl: String, ref: String? = null) {
        val api = githubApi ?: run {
            _errorBanner.value = "Connect GitHub first"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Checking repository..."
            _errorBanner.value = null
            try {
                _repoInspect.value = actionsManager.inspectRemoteRepository(api, repoUrl, ref)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _repoInspect.value = null
                _errorBanner.value = e.message ?: "Repository access check failed"
            } finally {
                _isBusy.value = false
                _busyLabel.value = null
            }
        }
    }

    fun saveRemoteRepoProject(branch: String, onSaved: () -> Unit) {
        val inspect = _repoInspect.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val repo = inspect.repo
                val project = ProjectRecord(
                    userId = currentUserId,
                    name = repo.name,
                    owner = repo.owner.login,
                    repoName = repo.name,
                    repoUrl = repo.htmlUrl,
                    branch = branch.ifBlank { repo.defaultBranch },
                    sourceType = SourceType.REPO.name,
                    projectStack = inspect.inspection.detectedStack.name,
                    rootSubdir = inspect.inspection.rootSubdir,
                    privateRepo = repo.private,
                    signingConfigured = false,
                    sizeBytes = inspect.inspection.totalSizeBytes
                )
                firestoreRepo.createProject(project).getOrThrow()
                _repoInspect.value = null
                _bannerMessage.value = "Project ${repo.name} added"
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.message ?: "Failed saving project"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteProjectFromApp(projectId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteProject(projectId)
                .onSuccess { _bannerMessage.value = "Removed from app list (GitHub repo untouched)" }
                .onFailure { _errorBanner.value = it.message ?: "Failed removing project" }
        }
    }

    // --- Manual Build Engine (DISPATCHED != SUCCESS) ---
    fun triggerManualBuild(
        project: ProjectRecord,
        branch: String,
        variant: BuildVariant,
        onDispatched: (String) -> Unit
    ) {
        val api = githubApi ?: run {
            _errorBanner.value = "Connect GitHub first"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Dispatching workflow..."
            _errorBanner.value = null
            try {
                val useSigning = project.signingConfigured &&
                    (variant == BuildVariant.RELEASE || variant == BuildVariant.BOTH)
                val dispatchTimeMs = System.currentTimeMillis()
                actionsManager.dispatchBuild(
                    api = api,
                    owner = project.owner,
                    repo = project.repoName,
                    branch = branch,
                    variant = variant,
                    rootSubdir = project.rootSubdir,
                    useSigning = useSigning
                )
                val record = BuildRecord(
                    userId = currentUserId,
                    projectId = project.id,
                    projectName = project.name,
                    repoFullName = project.repoFullName,
                    branch = branch,
                    variant = variant.name,
                    signedRelease = useSigning,
                    workflowStatus = BuildStatus.DISPATCHED.name,
                    currentPhase = BuildPhase.BUILD_STARTED.name
                )
                val buildId = firestoreRepo.createBuild(record).getOrThrow()
                _selectedBuildId.value = buildId
                _buildLogs.value = emptyList()
                _parsedError.value = null
                _activeJobs.value = emptyList()
                _bannerMessage.value = "workflow_dispatch accepted (waiting for GitHub runner)"
                startPollingBuild(buildId, project, branch, dispatchTimeMs)
                onDispatched(buildId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.message ?: "Build dispatch failed"
            } finally {
                _isBusy.value = false
                _busyLabel.value = null
            }
        }
    }

    private fun startPollingBuild(
        buildId: String,
        project: ProjectRecord,
        branch: String,
        dispatchTimeMs: Long
    ) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            val api = githubApi ?: return@launch
            var matchedRunId: Long? = null
            repeat(60) { attempt ->
                delay(if (attempt < 3) 4000L else 10000L)
                try {
                    if (matchedRunId == null) {
                        val run = actionsManager.findLatestRunForBranch(
                            api, project.owner, project.repoName, branch, dispatchTimeMs
                        )
                        if (run != null) matchedRunId = run.id
                    }
                    val runId = matchedRunId ?: return@repeat
                    val snap = actionsManager.fetchRunSnapshot(api, project.owner, project.repoName, runId)
                    _activeJobs.value = snap.jobs
                    if (snap.artifacts.isNotEmpty()) {
                        _artifactsByRun.value = _artifactsByRun.value + (runId to snap.artifacts)
                    }
                    val elapsed = FormatUtils.computeElapsedSeconds(
                        snap.run.runStartedAt ?: snap.run.createdAt,
                        if (snap.run.status == "completed") snap.run.updatedAt else null
                    )
                    firestoreRepo.updateBuildStatus(
                        buildId = buildId,
                        projectId = project.id,
                        status = snap.mappedStatus,
                        phase = snap.mappedPhase.name,
                        workflowRunId = runId,
                        conclusion = snap.run.conclusion,
                        durationSeconds = elapsed,
                        artifactCount = snap.artifacts.size.toLong(),
                        htmlUrl = snap.run.htmlUrl
                    )
                    if (snap.mappedStatus == BuildStatus.SUCCESS ||
                        snap.mappedStatus == BuildStatus.FAILED ||
                        snap.mappedStatus == BuildStatus.CANCELLED
                    ) {
                        if (snap.mappedStatus == BuildStatus.FAILED) {
                            fetchBuildLogsInternal(buildId, project.owner, project.repoName, project.id, runId)
                        }
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Polling error: ${e.message}")
                }
            }
        }
    }

    fun refreshBuildRun(build: BuildRecord) {
        val api = githubApi ?: run {
            _errorBanner.value = "Connect GitHub first"
            return
        }
        val parts = build.repoFullName.split("/")
        if (parts.size != 2) return
        val owner = parts[0]
        val repo = parts[1]

        viewModelScope.launch {
            _isBusy.value = true
            try {
                val runId = build.workflowRunId ?: actionsManager.findLatestRunForBranch(
                    api, owner, repo, build.branch, (build.createdAt?.seconds ?: 0L) * 1000L
                )?.id ?: run {
                    _bannerMessage.value = "Run not yet registered on GitHub Actions"
                    return@launch
                }
                val snap = actionsManager.fetchRunSnapshot(api, owner, repo, runId)
                _activeJobs.value = snap.jobs
                if (snap.artifacts.isNotEmpty()) {
                    _artifactsByRun.value = _artifactsByRun.value + (runId to snap.artifacts)
                }
                val elapsed = FormatUtils.computeElapsedSeconds(
                    snap.run.runStartedAt ?: snap.run.createdAt,
                    if (snap.run.status == "completed") snap.run.updatedAt else null
                )
                firestoreRepo.updateBuildStatus(
                    buildId = build.id,
                    projectId = build.projectId,
                    status = snap.mappedStatus,
                    phase = snap.mappedPhase.name,
                    workflowRunId = runId,
                    conclusion = snap.run.conclusion,
                    durationSeconds = elapsed,
                    artifactCount = snap.artifacts.size.toLong(),
                    htmlUrl = snap.run.htmlUrl
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.message ?: "Failed refreshing build status"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun fetchBuildLogs(build: BuildRecord) {
        val runId = build.workflowRunId ?: run {
            _errorBanner.value = "No GitHub Actions Run ID linked yet"
            return
        }
        val parts = build.repoFullName.split("/")
        if (parts.size != 2) return
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Fetching GitHub logs..."
            try {
                fetchBuildLogsInternal(build.id, parts[0], parts[1], build.projectId, runId)
            } finally {
                _isBusy.value = false
                _busyLabel.value = null
            }
        }
    }

    private suspend fun fetchBuildLogsInternal(
        buildId: String,
        owner: String,
        repo: String,
        projectId: String,
        runId: Long
    ) {
        val api = githubApi ?: return
        try {
            val (entries, diagnosis) = actionsManager.fetchAndParseLogs(api, owner, repo, runId)
            _buildLogs.value = entries
            _parsedError.value = diagnosis
            if (diagnosis != null) {
                firestoreRepo.updateBuildStatus(
                    buildId = buildId,
                    projectId = projectId,
                    status = BuildStatus.FAILED,
                    phase = BuildPhase.BUILD_FAILED.name,
                    workflowRunId = runId,
                    errorSummary = diagnosis.summary,
                    errorCategory = diagnosis.category
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _errorBanner.value = e.message ?: "Failed reading workflow logs"
        }
    }

    fun rerunWorkflow(build: BuildRecord) {
        val api = githubApi ?: return
        val runId = build.workflowRunId ?: return
        val parts = build.repoFullName.split("/")
        if (parts.size != 2) return
        viewModelScope.launch {
            try {
                val resp = api.rerunWorkflow(parts[0], parts[1], runId)
                if (resp.isSuccessful) {
                    firestoreRepo.updateBuildStatus(
                        buildId = build.id,
                        projectId = build.projectId,
                        status = BuildStatus.QUEUED,
                        phase = BuildPhase.BUILD_STARTED.name,
                        workflowRunId = runId
                    )
                    _bannerMessage.value = "Re-run requested on GitHub Actions"
                } else {
                    _errorBanner.value = "Re-run failed (HTTP ${resp.code()})"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.message ?: "Re-run failed"
            }
        }
    }

    fun cancelWorkflow(build: BuildRecord) {
        val api = githubApi ?: return
        val runId = build.workflowRunId ?: return
        val parts = build.repoFullName.split("/")
        if (parts.size != 2) return
        viewModelScope.launch {
            try {
                val resp = api.cancelWorkflow(parts[0], parts[1], runId)
                if (resp.isSuccessful) {
                    pollingJob?.cancel()
                    firestoreRepo.updateBuildStatus(
                        buildId = build.id,
                        projectId = build.projectId,
                        status = BuildStatus.CANCELLED,
                        phase = BuildPhase.BUILD_FAILED.name,
                        workflowRunId = runId,
                        conclusion = "cancelled"
                    )
                    _bannerMessage.value = "Workflow cancellation sent"
                } else {
                    _errorBanner.value = "Cancel failed (HTTP ${resp.code()})"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.message ?: "Cancel failed"
            }
        }
    }

    // --- Artifacts ---
    fun fetchArtifactsForCompletedBuilds(builds: List<BuildRecord>) {
        val api = githubApi ?: return
        viewModelScope.launch {
            builds.filter { it.statusEnum == BuildStatus.SUCCESS && it.workflowRunId != null }
                .take(15)
                .forEach { build ->
                    val runId = build.workflowRunId ?: return@forEach
                    if (_artifactsByRun.value.containsKey(runId)) return@forEach
                    val parts = build.repoFullName.split("/")
                    if (parts.size != 2) return@forEach
                    runCatching { api.listRunArtifacts(parts[0], parts[1], runId).artifacts }
                        .onSuccess { list ->
                            _artifactsByRun.value = _artifactsByRun.value + (runId to list)
                        }
                }
        }
    }

    fun downloadArtifact(context: Context, artifact: ArtifactDto, onReady: (File) -> Unit) {
        val api = githubApi ?: run {
            _errorBanner.value = "Connect GitHub first"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Downloading ${artifact.name}..."
            try {
                val dir = File(context.cacheDir, "apks")
                val apkFile = actionsManager.downloadArtifactApk(api, artifact, dir)
                _downloadedApks.value = _downloadedApks.value + (
                    artifact.id to DownloadedApk(artifact.id, apkFile, apkFile.length())
                    )
                _bannerMessage.value = "Ready: ${apkFile.name}"
                onReady(apkFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.message ?: "Artifact download failed"
            } finally {
                _isBusy.value = false
                _busyLabel.value = null
            }
        }
    }

    // --- Release Signing Secrets ---
    fun uploadSigningSecrets(
        context: Context,
        project: ProjectRecord,
        keystoreUri: Uri,
        keystorePassword: String,
        keyAlias: String,
        keyPassword: String,
        onComplete: () -> Unit
    ) {
        val api = githubApi ?: run {
            _errorBanner.value = "Connect GitHub first"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Encrypting & uploading secrets..."
            _errorBanner.value = null
            try {
                val ksBytes = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(keystoreUri)
                        ?: throw IllegalStateException("Cannot read Keystore file")
                    val bytes = stream.use { it.readBytes() }
                    require(bytes.size in 16..(2 * 1024 * 1024)) { "Keystore file size invalid (max 2 MB)" }
                    bytes
                }
                actionsManager.uploadSigningSecrets(
                    api = api,
                    owner = project.owner,
                    repo = project.repoName,
                    keystoreBytes = ksBytes,
                    keystorePassword = keystorePassword,
                    keyAlias = keyAlias,
                    keyPassword = keyPassword
                )
                firestoreRepo.updateProjectSigningConfigured(project.id, true).getOrThrow()
                _bannerMessage.value = "Signing secrets encrypted & saved to GitHub Actions"
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.message ?: "Secret upload failed"
            } finally {
                _isBusy.value = false
                _busyLabel.value = null
            }
        }
    }

    // --- Preferences ---
    fun setLanguage(code: String, currentTheme: ThemeMode, notifs: Boolean) {
        viewModelScope.launch {
            prefsStore.setLanguage(code)
            firestoreRepo.savePreferences(code, currentTheme, notifs)
        }
    }

    fun setTheme(mode: ThemeMode, currentLang: String, notifs: Boolean) {
        viewModelScope.launch {
            prefsStore.setTheme(mode)
            firestoreRepo.savePreferences(currentLang, mode, notifs)
        }
    }

    fun setNotifications(enabled: Boolean, currentLang: String, currentTheme: ThemeMode) {
        viewModelScope.launch {
            prefsStore.setNotifications(enabled)
            firestoreRepo.savePreferences(currentLang, currentTheme, enabled)
        }
    }

    fun clearLocalCache(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            File(context.cacheDir, "apks").deleteRecursively()
            _downloadedApks.value = emptyMap()
            _bannerMessage.value = "Local APK cache cleared"
        }
    }

    fun teardownOnSignOut() {
        pollingJob?.cancel()
        deviceFlowJob?.cancel()
        githubApi = null
    }

    override fun onCleared() {
        super.onCleared()
        pollingJob?.cancel()
        deviceFlowJob?.cancel()
    }

    private companion object {
        const val TAG = "ApkForgeVM"
    }
}
