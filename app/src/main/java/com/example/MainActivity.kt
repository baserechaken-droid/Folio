package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.PlannerAiRepository
import com.example.data.CaptionFirestoreRepository
import com.example.data.FolioFirestoreRepository
import com.example.data.LocalSettingsStore
import com.example.data.PlannerFirestoreRepository
import com.example.firebase.attemptAutoSignIn
import com.example.firebase.configureAppCheck
import com.example.firebase.signOutUser
import com.example.planner.EveningPlanScheduler
import com.example.ui.FolioViewModel
import com.example.ui.PlannerViewModel
import com.example.ui.components.EveningCheckInBanner
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.EveningReminderSheet
import com.example.ui.screens.FolioDeadlinesScreen
import com.example.ui.screens.FolioFocusScreen
import com.example.ui.screens.FolioSettingsSheet
import com.example.ui.screens.FolioTodayScreen
import com.example.ui.screens.PlanScreen
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.CaptionierTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private enum class FolioTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TODAY("Today", Icons.Filled.Today, Icons.Outlined.Today),
    PLAN("Plan", Icons.AutoMirrored.Filled.EventNote, Icons.AutoMirrored.Outlined.EventNote),
    TASKS("Tasks", Icons.Filled.TaskAlt, Icons.Outlined.TaskAlt),
    FOCUS("Focus", Icons.Filled.Timer, Icons.Outlined.Timer)
}

class MainActivity : ComponentActivity() {
    private var openPlannerRequestCount by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // App Check MUST run before setContent, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)
        EveningPlanScheduler.ensureNotificationChannel(this)

        if (intent?.getBooleanExtra(EveningPlanScheduler.EXTRA_OPEN_PLANNER, false) == true) {
            openPlannerRequestCount += 1
        }

        enableEdgeToEdge()
        setContent {
            FolioRoot(openPlannerRequestCount = openPlannerRequestCount)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EveningPlanScheduler.EXTRA_OPEN_PLANNER, false)) {
            openPlannerRequestCount += 1
        }
    }
}

@Composable
private fun FolioRoot(openPlannerRequestCount: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val localSettingsStore = remember(context) { LocalSettingsStore(context) }
    val cachedSettings = remember { localSettingsStore.load() }

    var activeTheme by remember { mutableStateOf(cachedSettings.themeEnum) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    // Non-blocking silent auto sign-in so returning users land seamlessly without stalling UI
    LaunchedEffect(Unit) {
        if (currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = { },
                scope = scope
            )
        }
    }

    CaptionierTheme(themeId = activeTheme) {
        if (currentUser == null) {
            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
        } else {
            val user = currentUser!!
            val uid = user.uid
            key(uid) {
                AuthenticatedFolioShell(
                    uid = uid,
                    userName = user.displayName.orEmpty(),
                    userEmail = user.email.orEmpty(),
                    localSettingsStore = localSettingsStore,
                    openPlannerRequestCount = openPlannerRequestCount,
                    onThemeChanged = { activeTheme = it },
                    onSignOut = {
                        signOutUser(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = { currentUser = null }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedFolioShell(
    uid: String,
    userName: String,
    userEmail: String,
    localSettingsStore: LocalSettingsStore,
    openPlannerRequestCount: Int,
    onThemeChanged: (AppThemeId) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext

    val folioRepo = remember(uid) { FolioFirestoreRepository(appContext) }
    val settingsRepo = remember(uid) { CaptionFirestoreRepository(appContext) }
    val plannerRepo = remember(uid) { PlannerFirestoreRepository(appContext) }
    val plannerAiRepo = remember { PlannerAiRepository() }
    val initialSettings = remember { localSettingsStore.load() }

    val folioViewModel: FolioViewModel = viewModel(
        key = "folio_$uid",
        factory = viewModelFactory {
            initializer {
                FolioViewModel(
                    uid = uid,
                    folioRepo = folioRepo,
                    settingsRepo = settingsRepo,
                    localSettingsStore = localSettingsStore,
                    initialSettings = initialSettings
                )
            }
        }
    )

    val plannerViewModel: PlannerViewModel = viewModel(
        key = "planner_$uid",
        factory = viewModelFactory {
            initializer {
                PlannerViewModel(
                    uid = uid,
                    plannerRepo = plannerRepo,
                    plannerAiRepo = plannerAiRepo,
                    localSettingsStore = localSettingsStore,
                    appContext = appContext,
                    initialSettings = initialSettings
                )
            }
        }
    )

    val settings by folioViewModel.settings.collectAsStateWithLifecycle()
    val deadlinesState by folioViewModel.deadlinesState.collectAsStateWithLifecycle()
    val focusSessionsState by folioViewModel.focusSessionsState.collectAsStateWithLifecycle()
    val folioMessage by folioViewModel.message.collectAsStateWithLifecycle()

    val tomorrowDay by plannerViewModel.tomorrowDay.collectAsStateWithLifecycle()
    val tomorrowLabel by plannerViewModel.tomorrowLabel.collectAsStateWithLifecycle()
    val timetableState by plannerViewModel.timetableState.collectAsStateWithLifecycle()
    val tomorrowPlanState by plannerViewModel.tomorrowPlanState.collectAsStateWithLifecycle()
    val aiSuggestionState by plannerViewModel.aiSuggestionState.collectAsStateWithLifecycle()
    val timetableImportState by plannerViewModel.timetableImportState.collectAsStateWithLifecycle()
    val checkInPromptState by plannerViewModel.checkInPromptState.collectAsStateWithLifecycle()
    val plannerMessage by plannerViewModel.message.collectAsStateWithLifecycle()

    LaunchedEffect(settings.themeEnum) {
        onThemeChanged(settings.themeEnum)
    }

    LaunchedEffect(settings.eveningPromptEnabled, settings.eveningPromptMinutes) {
        plannerViewModel.syncSettings(settings)
    }

    var currentTab by remember { mutableStateOf(FolioTab.TODAY) }
    var showSettings by remember { mutableStateOf(false) }
    var showEveningReminderSheet by remember { mutableStateOf(false) }
    var focusInitialMinutes by remember { mutableIntStateOf(25) }
    var focusInitialLabel by remember { mutableStateOf("Deep Focus Sprint") }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(openPlannerRequestCount) {
        if (openPlannerRequestCount > 0) {
            currentTab = FolioTab.PLAN
            plannerViewModel.previewEveningPromptNow()
        }
    }

    LaunchedEffect(folioMessage) {
        val text = folioMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        folioViewModel.clearMessage()
    }

    LaunchedEffect(plannerMessage) {
        val text = plannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        plannerViewModel.clearMessage()
    }

    BackHandler(enabled = currentTab != FolioTab.TODAY) {
        currentTab = FolioTab.TODAY
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        FolioTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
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
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.statusBarsPadding()
                    ) {
                        FolioTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp)
                    ) {
                        EveningCheckInBanner(
                            promptState = checkInPromptState,
                            onAiSuggestTomorrow = {
                                currentTab = FolioTab.PLAN
                                plannerViewModel.suggestTomorrowPlan("")
                            },
                            onOpenTomorrowPlan = {
                                currentTab = FolioTab.PLAN
                            },
                            onSnoozeOneHour = plannerViewModel::snoozeEveningPromptOneHour,
                            onDismissTonight = plannerViewModel::dismissEveningPromptTonight,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            when (currentTab) {
                                FolioTab.TODAY -> FolioTodayScreen(
                                    userName = userName,
                                    eveningPromptEnabled = settings.eveningPromptEnabled,
                                    eveningPromptMinutes = settings.eveningPromptMinutes,
                                    timetableState = timetableState,
                                    deadlinesState = deadlinesState,
                                    onOpenSettings = { showSettings = true },
                                    onOpenReminderSettings = { showEveningReminderSheet = true },
                                    onGoToPlan = { currentTab = FolioTab.PLAN },
                                    onGoToTasks = { currentTab = FolioTab.TASKS },
                                    onStartFocus = { mins, label ->
                                        focusInitialMinutes = mins
                                        focusInitialLabel = label
                                        currentTab = FolioTab.FOCUS
                                    }
                                )

                                FolioTab.PLAN -> PlanScreen(
                                    tomorrowLabel = tomorrowLabel,
                                    tomorrowDay = tomorrowDay,
                                    eveningPromptEnabled = settings.eveningPromptEnabled,
                                    eveningPromptMinutes = settings.eveningPromptMinutes,
                                    timetableState = timetableState,
                                    tomorrowPlanState = tomorrowPlanState,
                                    aiSuggestionState = aiSuggestionState,
                                    timetableImportState = timetableImportState,
                                    onOpenReminderSettings = { showEveningReminderSheet = true },
                                    onSuggestTomorrowPlan = plannerViewModel::suggestTomorrowPlan,
                                    onSavePlanItem = plannerViewModel::addOrUpdatePlanItem,
                                    onTogglePlanItemCompleted = plannerViewModel::togglePlanItemCompleted,
                                    onDeletePlanItem = plannerViewModel::deletePlanItem,
                                    onSaveFocusNote = plannerViewModel::updateFocusNote,
                                    onToggleConfirmed = plannerViewModel::setTomorrowConfirmed,
                                    onSaveTimetableEntry = plannerViewModel::saveTimetableEntry,
                                    onDeleteTimetableEntry = plannerViewModel::deleteTimetableEntry,
                                    onScanTimetableImage = plannerViewModel::scanTimetableFromImage,
                                    onScanTimetableDocument = plannerViewModel::scanTimetableFromDocument,
                                    onScanTimetableText = plannerViewModel::scanTimetableFromText,
                                    onConfirmImportedTimetable = plannerViewModel::confirmExtractedTimetable,
                                    onDismissImportedTimetable = plannerViewModel::clearTimetableImport
                                )

                                FolioTab.TASKS -> FolioDeadlinesScreen(
                                    deadlinesState = deadlinesState,
                                    onSaveDeadline = folioViewModel::saveDeadline,
                                    onToggleCompleted = folioViewModel::toggleDeadlineCompleted,
                                    onDeleteDeadline = folioViewModel::deleteDeadline
                                )

                                FolioTab.FOCUS -> FolioFocusScreen(
                                    initialDurationMinutes = focusInitialMinutes,
                                    initialLabel = focusInitialLabel,
                                    timetableState = timetableState,
                                    focusSessionsState = focusSessionsState,
                                    onSessionCompleted = folioViewModel::logFocusSession
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        FolioSettingsSheet(
            userName = userName,
            userEmail = userEmail,
            activeTheme = settings.themeEnum,
            eveningPromptEnabled = settings.eveningPromptEnabled,
            eveningPromptMinutes = settings.eveningPromptMinutes,
            onSelectTheme = { option ->
                val updated = settings.copy(themeId = option.name)
                onThemeChanged(option)
                folioViewModel.updateSettings(updated)
            },
            onOpenEveningReminder = {
                showSettings = false
                showEveningReminderSheet = true
            },
            onSignOut = {
                showSettings = false
                onSignOut()
            },
            onDismiss = { showSettings = false }
        )
    }

    if (showEveningReminderSheet) {
        EveningReminderSheet(
            enabled = settings.eveningPromptEnabled,
            promptMinutes = settings.eveningPromptMinutes,
            onSave = { enabled, minutes ->
                val updated = settings.copy(
                    eveningPromptEnabled = enabled,
                    eveningPromptMinutes = minutes
                )
                folioViewModel.updateSettings(updated)
                plannerViewModel.syncSettings(updated)
                showEveningReminderSheet = false
            },
            onPreviewInApp = {
                showEveningReminderSheet = false
                plannerViewModel.previewEveningPromptNow()
            },
            onSendTestNotification = {
                val sent = plannerViewModel.sendTestNotification()
                if (!sent) {
                    folioViewModel.showMessage("Allow notification permission to test alerts.")
                }
            },
            onDismiss = { showEveningReminderSheet = false }
        )
    }
}
