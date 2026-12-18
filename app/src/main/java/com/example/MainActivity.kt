package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.auth.performSignOut
import com.example.data.firebase.FirestoreRepository
import com.example.data.firebase.LocalUiPrefs
import com.example.data.firebase.PreferencesStore
import com.example.data.github.GitHubActionsManager
import com.example.data.model.ProjectRecord
import com.example.data.security.TokenVault
import com.example.localization.LocalAppStrings
import com.example.ui.components.BuildTriggerSheet
import com.example.ui.components.FeedbackBanner
import com.example.ui.components.GitHubConnectSheet
import com.example.ui.screens.ApkManagerScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BuildLogsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ImportProjectScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SigningSecretsScreen
import com.example.ui.theme.ApkForgeTheme
import com.example.ui.viewmodel.ApkForgeViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class AppDestination(val route: String, val icon: ImageVector) {
    DASHBOARD("dashboard", Icons.Rounded.Dashboard),
    PROJECTS("projects", Icons.Rounded.FolderCopy),
    BUILDS("builds", Icons.Rounded.Terminal),
    APKS("apks", Icons.Rounded.Android),
    SETTINGS("settings", Icons.Rounded.Settings)
}

sealed interface SubScreen {
    data object None : SubScreen
    data object ImportProject : SubScreen
    data class Signing(val project: ProjectRecord) : SubScreen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val prefsStore = remember(context) { PreferencesStore(context) }
            val uiPrefs by prefsStore.prefsFlow.collectAsStateWithLifecycle(initialValue = LocalUiPrefs())
            val scope = rememberCoroutineScope()

            ApkForgeTheme(
                themeMode = uiPrefs.themeMode,
                languageCode = uiPrefs.languageCode
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(
                        uiPrefs = uiPrefs,
                        prefsStore = prefsStore,
                        onToggleLanguageUnauth = {
                            scope.launch {
                                prefsStore.setLanguage(if (uiPrefs.languageCode == "ar") "en" else "ar")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppRoot(
    uiPrefs: LocalUiPrefs,
    prefsStore: PreferencesStore,
    onToggleLanguageUnauth: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            languageCode = uiPrefs.languageCode,
            onToggleLanguage = onToggleLanguageUnauth,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            val viewModel: ApkForgeViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        ApkForgeViewModel(
                            firestoreRepo = FirestoreRepository(db),
                            tokenVault = TokenVault(app),
                            prefsStore = prefsStore,
                            actionsManager = GitHubActionsManager(),
                            currentUserId = user.uid
                        )
                    }
                }
            )
            ApkForgeMainShell(
                userEmail = user.email,
                uiPrefs = uiPrefs,
                viewModel = viewModel
            )
        }
    }
}

@Composable
private fun ApkForgeMainShell(
    userEmail: String?,
    uiPrefs: LocalUiPrefs,
    viewModel: ApkForgeViewModel
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val buildsState by viewModel.buildsState.collectAsStateWithLifecycle()
    val githubSession by viewModel.githubSession.collectAsStateWithLifecycle()
    val oauthClientId by viewModel.oauthClientId.collectAsStateWithLifecycle()
    val deviceFlowState by viewModel.deviceFlowState.collectAsStateWithLifecycle()
    val userRepos by viewModel.userRepos.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val busyLabel by viewModel.busyLabel.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    val zipInspection by viewModel.zipInspection.collectAsStateWithLifecycle()
    val repoInspect by viewModel.repoInspect.collectAsStateWithLifecycle()
    val selectedBuildId by viewModel.selectedBuildId.collectAsStateWithLifecycle()
    val activeJobs by viewModel.activeJobs.collectAsStateWithLifecycle()
    val buildLogs by viewModel.buildLogs.collectAsStateWithLifecycle()
    val parsedError by viewModel.parsedError.collectAsStateWithLifecycle()
    val artifactsByRun by viewModel.artifactsByRun.collectAsStateWithLifecycle()
    val downloadedApks by viewModel.downloadedApks.collectAsStateWithLifecycle()

    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
    val builds = (buildsState as? UiState.Success)?.data.orEmpty()

    var currentDest by remember { mutableStateOf(AppDestination.DASHBOARD) }
    var subScreen by remember { mutableStateOf<SubScreen>(SubScreen.None) }
    var showGithubSheet by remember { mutableStateOf(false) }
    var buildTriggerProject by remember { mutableStateOf<ProjectRecord?>(null) }
    var showBuildTriggerSheet by remember { mutableStateOf(false) }
    val isArabic = uiPrefs.languageCode != "en"

    val navLabels = mapOf(
        AppDestination.DASHBOARD to strings.navDashboard,
        AppDestination.PROJECTS to strings.navProjects,
        AppDestination.BUILDS to strings.navBuilds,
        AppDestination.APKS to strings.navApks,
        AppDestination.SETTINGS to strings.navSettings
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail && subScreen == SubScreen.None) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        AppDestination.entries.forEach { dest ->
                            NavigationBarItem(
                                selected = currentDest == dest,
                                onClick = { currentDest = dest },
                                icon = { Icon(dest.icon, contentDescription = navLabels[dest]) },
                                label = { Text(navLabels[dest].orEmpty(), maxLines = 1) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && subScreen == SubScreen.None) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        AppDestination.entries.forEach { dest ->
                            NavigationRailItem(
                                selected = currentDest == dest,
                                onClick = { currentDest = dest },
                                icon = { Icon(dest.icon, contentDescription = navLabels[dest]) },
                                label = { Text(navLabels[dest].orEmpty()) }
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    if (!bannerMessage.isNullOrBlank()) {
                        FeedbackBanner(
                            message = bannerMessage,
                            isError = false,
                            onDismiss = viewModel::clearMessages,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    if (!errorBanner.isNullOrBlank()) {
                        FeedbackBanner(
                            message = errorBanner,
                            isError = true,
                            onDismiss = viewModel::clearMessages,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    // Show any Firestore error state clearly instead of silently failing
                    val fsError = (projectsState as? UiState.Error)?.message ?: (buildsState as? UiState.Error)?.message
                    if (!fsError.isNullOrBlank()) {
                        FeedbackBanner(
                            message = fsError,
                            isError = true,
                            onDismiss = {},
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    when (val sub = subScreen) {
                        is SubScreen.ImportProject -> {
                            ImportProjectScreen(
                                isGithubConnected = githubSession != null,
                                isBusy = isBusy,
                                busyLabel = busyLabel,
                                userRepos = userRepos,
                                zipInspection = zipInspection,
                                repoInspect = repoInspect,
                                onBack = { subScreen = SubScreen.None },
                                onOpenGithubConnect = { showGithubSheet = true },
                                onPickZip = { uri -> viewModel.inspectZip(context, uri) },
                                onUploadZip = { createNew, newName, isPriv, existing ->
                                    viewModel.uploadZipProject(context, createNew, newName, isPriv, existing) {
                                        subScreen = SubScreen.None
                                        currentDest = AppDestination.PROJECTS
                                    }
                                },
                                onInspectRepo = { url, ref -> viewModel.inspectRemoteRepo(url, ref) },
                                onSaveRepo = { branch ->
                                    viewModel.saveRemoteRepoProject(branch) {
                                        subScreen = SubScreen.None
                                        currentDest = AppDestination.PROJECTS
                                    }
                                }
                            )
                        }
                        is SubScreen.Signing -> {
                            val freshProj = projects.firstOrNull { it.id == sub.project.id } ?: sub.project
                            SigningSecretsScreen(
                                project = freshProj,
                                isBusy = isBusy,
                                onBack = { subScreen = SubScreen.None },
                                onUploadSecrets = { uri, ksPass, alias, kPass, onDone ->
                                    viewModel.uploadSigningSecrets(context, freshProj, uri, ksPass, alias, kPass, onDone)
                                }
                            )
                        }
                        SubScreen.None -> {
                            AnimatedContent(targetState = currentDest, label = "tab_content") { dest ->
                                when (dest) {
                                    AppDestination.DASHBOARD -> DashboardScreen(
                                        projects = projects,
                                        builds = builds,
                                        githubSession = githubSession,
                                        isArabic = isArabic,
                                        onOpenGithubConnect = { showGithubSheet = true },
                                        onOpenBuildTrigger = {
                                            buildTriggerProject = projects.firstOrNull()
                                            showBuildTriggerSheet = true
                                        },
                                        onOpenImport = { subScreen = SubScreen.ImportProject },
                                        onOpenBuildLogs = { b ->
                                            viewModel.selectBuild(b.id)
                                            currentDest = AppDestination.BUILDS
                                        },
                                        onViewAllBuilds = { currentDest = AppDestination.BUILDS }
                                    )
                                    AppDestination.PROJECTS -> ProjectsScreen(
                                        projects = projects,
                                        onOpenImport = { subScreen = SubScreen.ImportProject },
                                        onBuildProject = { p ->
                                            if (githubSession == null) showGithubSheet = true
                                            else {
                                                buildTriggerProject = p
                                                showBuildTriggerSheet = true
                                            }
                                        },
                                        onManageSigning = { p -> subScreen = SubScreen.Signing(p) },
                                        onDeleteProject = { p -> viewModel.deleteProjectFromApp(p.id) }
                                    )
                                    AppDestination.BUILDS -> BuildLogsScreen(
                                        builds = builds,
                                        selectedBuildId = selectedBuildId,
                                        jobs = activeJobs,
                                        logs = buildLogs,
                                        parsedError = parsedError,
                                        isBusy = isBusy,
                                        isArabic = isArabic,
                                        onSelectBuild = viewModel::selectBuild,
                                        onRefresh = viewModel::refreshBuildRun,
                                        onFetchLogs = viewModel::fetchBuildLogs,
                                        onRerun = viewModel::rerunWorkflow,
                                        onCancel = viewModel::cancelWorkflow
                                    )
                                    AppDestination.APKS -> ApkManagerScreen(
                                        builds = builds,
                                        artifactsByRun = artifactsByRun,
                                        downloadedApks = downloadedApks,
                                        isBusy = isBusy,
                                        isArabic = isArabic,
                                        onRequestArtifactsRefresh = { viewModel.fetchArtifactsForCompletedBuilds(builds) },
                                        onDownloadArtifact = { art, onReady ->
                                            viewModel.downloadArtifact(context, art, onReady)
                                        }
                                    )
                                    AppDestination.SETTINGS -> SettingsScreen(
                                        userEmail = userEmail,
                                        githubSession = githubSession,
                                        languageCode = uiPrefs.languageCode,
                                        themeMode = uiPrefs.themeMode,
                                        notificationsEnabled = uiPrefs.notificationsEnabled,
                                        onSetLanguage = { viewModel.setLanguage(it, uiPrefs.themeMode, uiPrefs.notificationsEnabled) },
                                        onSetTheme = { viewModel.setTheme(it, uiPrefs.languageCode, uiPrefs.notificationsEnabled) },
                                        onSetNotifications = { viewModel.setNotifications(it, uiPrefs.languageCode, uiPrefs.themeMode) },
                                        onOpenGithubConnect = { showGithubSheet = true },
                                        onClearCache = { viewModel.clearLocalCache(context) },
                                        onSignOut = {
                                            performSignOut(
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                onBeforeSignOut = { viewModel.teardownOnSignOut() }
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGithubSheet) {
        GitHubConnectSheet(
            initialClientId = oauthClientId,
            deviceFlowState = deviceFlowState,
            isBusy = isBusy,
            isConnected = githubSession != null,
            connectedLogin = githubSession?.login,
            onConnectPat = { pat -> viewModel.connectWithPat(pat) { showGithubSheet = false } },
            onStartDeviceFlow = { id -> viewModel.startOAuthDeviceFlow(id) { showGithubSheet = false } },
            onCancelDeviceFlow = viewModel::cancelDeviceFlow,
            onDisconnect = viewModel::disconnectGithub,
            onDismiss = { showGithubSheet = false }
        )
    }

    if (showBuildTriggerSheet) {
        BuildTriggerSheet(
            projects = projects,
            initialProject = buildTriggerProject,
            isBusy = isBusy,
            onTriggerBuild = { proj, branch, variant ->
                viewModel.triggerManualBuild(proj, branch, variant) {
                    showBuildTriggerSheet = false
                    currentDest = AppDestination.BUILDS
                }
            },
            onDismiss = { showBuildTriggerSheet = false }
        )
    }
}
