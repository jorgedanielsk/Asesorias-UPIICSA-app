package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.AppDatabase
import com.example.data.local.RoomOfflineLocalStore
import com.example.data.model.AdvisoryStatus
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.network.AndroidConnectivityMonitor
import com.example.data.network.ApiClient
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.AuthSession
import com.example.data.preferences.SessionPreferences
import com.example.data.preferences.ThemePreferences
import com.example.data.repository.AsesoriasRepository
import com.example.notifications.AdvisoryNotificationHelper
import com.example.ui.auth.LoginScreen
import com.example.ui.screens.ConfirmationScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HistorialScreen
import com.example.ui.screens.HorariosScreen
import com.example.ui.screens.PerfilScreen
import com.example.ui.screens.ProfessorDashboardScreen
import com.example.ui.screens.ProfessorHistorialScreen
import com.example.ui.screens.ProfessorHorariosScreen
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PendingAmber
import com.example.ui.theme.PendingAmberDarkBg
import com.example.ui.theme.PendingAmberSoft
import com.example.ui.theme.UpiicsaAsesoriasTheme
import com.example.ui.theme.VerdeUpiicsa
import com.example.ui.theme.VinoIpn
import com.example.ui.viewmodel.AsesoriasViewModel
import com.example.ui.viewmodel.BookingUiState
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.launch

enum class UpiicsaTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    INICIO("Inicio", Icons.Filled.Home, Icons.Outlined.Home, "nav_inicio"),
    HORARIOS("Horarios", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, "nav_horarios"),
    HISTORIAL("Historial", Icons.Filled.History, Icons.Outlined.History, "nav_historial"),
    PERFIL("Perfil", Icons.Filled.Person, Icons.Outlined.Person, "nav_perfil")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AdvisoryNotificationHelper.ensureChannel(this)
        enableEdgeToEdge()
        setContent {
            AppRoot()
        }
    }
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themePreferences = remember(context) { ThemePreferences(context.applicationContext) }
    val sessionPreferences = remember(context) { SessionPreferences(context.applicationContext) }
    val connectivityMonitor = remember(context) {
        AndroidConnectivityMonitor.getInstance(context.applicationContext)
    }
    val offlineLocalStore = remember(context) {
        val db = AppDatabase.getInstance(context.applicationContext)
        RoomOfflineLocalStore(db.offlineCacheDao())
    }

    val themeMode by themePreferences.themeModeFlow.collectAsStateWithLifecycle(initialValue = AppThemeMode.SYSTEM)
    val isOnline by connectivityMonitor.isOnline.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val currentSession by sessionPreferences.sessionFlow.collectAsStateWithLifecycle(initialValue = null)
    val tokenHolder = remember { mutableStateOf<String?>(null) }
    tokenHolder.value = currentSession?.token

    val repository = remember(sessionPreferences, offlineLocalStore, connectivityMonitor) {
        val apiService = ApiClient.create(tokenProvider = { tokenHolder.value })
        AsesoriasRepository(
            api = apiService,
            sessionPreferences = sessionPreferences,
            localStore = offlineLocalStore,
            connectivityMonitor = connectivityMonitor
        )
    }

    var isAuthLoading by rememberSaveable { mutableStateOf(false) }
    var authError by rememberSaveable { mutableStateOf<String?>(null) }

    val toggleQuickTheme: () -> Unit = {
        val next = if (isDarkTheme) AppThemeMode.LIGHT else AppThemeMode.DARK
        scope.launch { themePreferences.setThemeMode(next) }
    }

    val activeSession = currentSession
    if (activeSession == null) {
        UpiicsaAsesoriasTheme(darkTheme = isDarkTheme) {
            LoginScreen(
                isLoading = isAuthLoading,
                authError = authError,
                isOffline = !isOnline,
                onClearAuthError = { authError = null },
                onToggleTheme = toggleQuickTheme,
                onLoginStudent = { boleta, password ->
                    scope.launch {
                        isAuthLoading = true
                        authError = null
                        repository.loginStudent(boleta, password).onFailure { err ->
                            authError = err.message ?: "Error al iniciar sesión."
                        }
                        isAuthLoading = false
                    }
                },
                onLoginProfessor = { email, password ->
                    scope.launch {
                        isAuthLoading = true
                        authError = null
                        repository.loginProfessor(email, password).onFailure { err ->
                            authError = err.message ?: "Error al iniciar sesión."
                        }
                        isAuthLoading = false
                    }
                },
                onRegisterStudent = { fullName, boleta, email, carrera, semestre, password ->
                    scope.launch {
                        isAuthLoading = true
                        authError = null
                        repository.registerStudent(
                            fullName = fullName,
                            boleta = boleta,
                            email = email,
                            carrera = carrera,
                            semestre = semestre,
                            password = password
                        ).onFailure { err ->
                            authError = err.message ?: "Error al registrar alumno."
                        }
                        isAuthLoading = false
                    }
                },
                onRegisterProfessor = { fullName, numeroEmpleado, email, academia, cubiculo, materias, password ->
                    scope.launch {
                        isAuthLoading = true
                        authError = null
                        repository.registerProfessor(
                            fullName = fullName,
                            numeroEmpleado = numeroEmpleado,
                            email = email,
                            academia = academia,
                            cubiculo = cubiculo,
                            materias = materias,
                            password = password
                        ).onFailure { err ->
                            authError = err.message ?: "Error al registrar profesor."
                        }
                        isAuthLoading = false
                    }
                }
            )
        }
    } else {
        key(activeSession.profile.userId) {
            AuthenticatedShell(
                session = activeSession,
                repository = repository,
                themeMode = themeMode,
                isDarkTheme = isDarkTheme,
                onSelectThemeMode = { mode ->
                    scope.launch { themePreferences.setThemeMode(mode) }
                },
                onToggleQuickTheme = toggleQuickTheme
            )
        }
    }
}

@Composable
private fun AuthenticatedShell(
    session: AuthSession,
    repository: AsesoriasRepository,
    themeMode: AppThemeMode,
    isDarkTheme: Boolean,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onToggleQuickTheme: () -> Unit
) {
    val currentUserId = session.profile.userId
    val initialProfile: UserProfile = session.profile

    val viewModel: AsesoriasViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                AsesoriasViewModel(
                    repository = repository,
                    currentUserId = currentUserId,
                    initialProfile = initialProfile
                )
            }
        }
    )

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    var notificationsGranted by remember {
        mutableStateOf(AdvisoryNotificationHelper.hasNotificationPermission(context))
    }
    var notificationPermissionRequestedOnce by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
        if (!granted) {
            uiScope.launch {
                snackbarHostState.showSnackbar(
                    message = "Permiso de notificaciones denegado. Puedes activarlo después desde Perfil para recibir avisos de tus asesorías.",
                    duration = SnackbarDuration.Long
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !AdvisoryNotificationHelper.hasNotificationPermission(context) &&
            !notificationPermissionRequestedOnce
        ) {
            notificationPermissionRequestedOnce = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = AdvisoryNotificationHelper.hasNotificationPermission(context)
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val userRole by viewModel.userRole.collectAsStateWithLifecycle()
    val currentProfessor by viewModel.currentProfessor.collectAsStateWithLifecycle()
    val professorsState by viewModel.professors.collectAsStateWithLifecycle()
    val selectedProfessorId by viewModel.selectedProfessorId.collectAsStateWithLifecycle()
    val selectedSubject by viewModel.selectedSubject.collectAsStateWithLifecycle()
    val slotsState by viewModel.slotsForSelectedProfessor.collectAsStateWithLifecycle()
    val professorOwnSlotsState by viewModel.professorOwnSlots.collectAsStateWithLifecycle()
    val professorAdvisoriesState by viewModel.professorAdvisories.collectAsStateWithLifecycle()
    val selectedSlot by viewModel.selectedSlot.collectAsStateWithLifecycle()
    val selectedDateIso by viewModel.selectedDateIso.collectAsStateWithLifecycle()
    val topicInput by viewModel.topicInput.collectAsStateWithLifecycle()
    val topicError by viewModel.topicError.collectAsStateWithLifecycle()
    val advisoriesState by viewModel.advisories.collectAsStateWithLifecycle()
    val bookingState by viewModel.bookingState.collectAsStateWithLifecycle()
    val profileSaveMsg by viewModel.profileSaveMessage.collectAsStateWithLifecycle()
    val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()
    val isUpdatingPhoto by viewModel.isUpdatingPhoto.collectAsStateWithLifecycle()
    val isSavingSchedule by viewModel.isSavingSchedule.collectAsStateWithLifecycle()
    val scheduleActionError by viewModel.scheduleActionError.collectAsStateWithLifecycle()
    val actionFeedbackMsg by viewModel.actionFeedbackMessage.collectAsStateWithLifecycle()
    val syncStatusSummary by viewModel.syncStatusSummary.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(UpiicsaTab.INICIO) }

    LaunchedEffect(viewModel) {
        viewModel.notificationEvents.collect { event ->
            AdvisoryNotificationHelper.showAdvisoryDecisionNotification(context, event)
            val snackbarMsg = event.customMessage.ifBlank {
                val statusWord = if (event.status == AdvisoryStatus.CONFIRMADA) "aprobada / agendada" else "rechazada"
                "Asesoría de ${event.subject} $statusWord por ${event.professorName}"
            }
            snackbarHostState.showSnackbar(
                message = snackbarMsg,
                duration = SnackbarDuration.Long
            )
        }
    }

    LaunchedEffect(profileSaveMsg) {
        val msg = profileSaveMsg ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearProfileSaveMessage()
    }

    LaunchedEffect(actionFeedbackMsg) {
        val msg = actionFeedbackMsg ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearActionFeedback()
    }

    UpiicsaAsesoriasTheme(darkTheme = isDarkTheme) {
        if (userProfileState is UiState.Loading) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = VinoIpn)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Cargando perfil institucional...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@UpiicsaAsesoriasTheme
        }

        val confirmedState = bookingState as? BookingUiState.Confirmed
        if (confirmedState != null) {
            ConfirmationScreen(
                advisory = confirmedState.advisory,
                onGoHome = {
                    viewModel.resetBookingConfirmation()
                    currentTab = UpiicsaTab.INICIO
                },
                onGoHistory = {
                    viewModel.resetBookingConfirmation()
                    currentTab = UpiicsaTab.HISTORIAL
                }
            )
            return@UpiicsaAsesoriasTheme
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 6.dp
                        ) {
                            UpiicsaTab.entries.forEach { tab ->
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
                                        selectedIconColor = Color.White,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = VinoIpn,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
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
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            UpiicsaTab.entries.forEach { tab ->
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
                                        selectedIconColor = Color.White,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = VinoIpn
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        OfflineSyncStatusBanner(
                            summary = syncStatusSummary,
                            onSyncNow = viewModel::syncNow
                        )
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (currentTab) {
                            UpiicsaTab.INICIO -> if (userRole == UserRole.PROFESOR) {
                                ProfessorDashboardScreen(
                                    userProfileState = userProfileState,
                                    professor = currentProfessor,
                                    advisoriesState = professorAdvisoriesState,
                                    ownSlotsState = professorOwnSlotsState,
                                    onToggleQuickTheme = onToggleQuickTheme,
                                    onRespondAdvisory = { advisory, approve ->
                                        viewModel.respondToAdvisoryAsProfessor(advisory, approve)
                                    },
                                    onNavigateToHorarios = { currentTab = UpiicsaTab.HORARIOS },
                                    onNavigateToHistorial = { currentTab = UpiicsaTab.HISTORIAL }
                                )
                            } else {
                                DashboardScreen(
                                    userProfileState = userProfileState,
                                    advisoriesState = advisoriesState,
                                    professorsState = professorsState,
                                    onToggleQuickTheme = onToggleQuickTheme,
                                    onCancelAdvisory = viewModel::cancelAdvisory,
                                    onNavigateToHorarios = { professorId ->
                                        if (professorId != null) {
                                            viewModel.selectProfessor(professorId)
                                        }
                                        currentTab = UpiicsaTab.HORARIOS
                                    },
                                    onNavigateToHistorial = {
                                        currentTab = UpiicsaTab.HISTORIAL
                                    }
                                )
                            }
                            UpiicsaTab.HORARIOS -> if (userRole == UserRole.PROFESOR) {
                                ProfessorHorariosScreen(
                                    professor = currentProfessor,
                                    slotsState = professorOwnSlotsState,
                                    isSavingMetadata = isSavingProfile,
                                    isSavingSchedule = isSavingSchedule,
                                    scheduleActionError = scheduleActionError,
                                    onClearScheduleActionError = viewModel::clearScheduleActionError,
                                    onUpdateMetadata = viewModel::updateProfessorMetadata,
                                    onUpsertSlots = viewModel::upsertProfessorSlots,
                                    onLoadDefaultTemplate = viewModel::loadDefaultProfessorTemplate,
                                    onUpdateSlot = viewModel::updateSlotAsProfessor,
                                    onDeleteSlot = viewModel::deleteSlotAsProfessor
                                )
                            } else {
                                HorariosScreen(
                                    currentUserId = currentUserId,
                                    professorsState = professorsState,
                                    selectedProfessorId = selectedProfessorId,
                                    selectedSubject = selectedSubject,
                                    slotsState = slotsState,
                                    studentAdvisories = (advisoriesState as? UiState.Success)?.data.orEmpty(),
                                    selectedSlot = selectedSlot,
                                    selectedDateIso = selectedDateIso,
                                    topicInput = topicInput,
                                    topicError = topicError,
                                    bookingState = bookingState,
                                    onSelectProfessor = viewModel::selectProfessor,
                                    onSelectSubject = viewModel::selectSubject,
                                    onSelectDateIso = viewModel::selectDateIso,
                                    onSelectSlot = viewModel::selectSlot,
                                    onClearSelectedSlot = viewModel::clearSelectedSlot,
                                    onTopicChange = viewModel::onTopicChange,
                                    onSubmitRequest = viewModel::submitAdvisoryRequest,
                                    onDismissBookingError = viewModel::dismissBookingError
                                )
                            }
                            UpiicsaTab.HISTORIAL -> if (userRole == UserRole.PROFESOR) {
                                ProfessorHistorialScreen(
                                    advisoriesState = professorAdvisoriesState,
                                    onRespondAdvisory = viewModel::respondToAdvisoryAsProfessor,
                                    onCancelConfirmedAdvisory = viewModel::cancelConfirmedAdvisoryAsProfessor
                                )
                            } else {
                                HistorialScreen(
                                    advisoriesState = advisoriesState,
                                    onCancelAdvisory = viewModel::cancelAdvisory
                                )
                            }
                            UpiicsaTab.PERFIL -> PerfilScreen(
                                userProfileState = userProfileState,
                                userRole = userRole,
                                currentProfessor = currentProfessor,
                                themeMode = themeMode,
                                notificationsGranted = notificationsGranted,
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val activity = context as? Activity
                                        val canAskAgain = activity != null &&
                                            ActivityCompat.shouldShowRequestPermissionRationale(
                                                activity,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            )
                                        if (!notificationPermissionRequestedOnce || canAskAgain) {
                                            notificationPermissionRequestedOnce = true
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            AdvisoryNotificationHelper.openAppNotificationSettings(context)
                                        }
                                    }
                                },
                                onSelectThemeMode = onSelectThemeMode,
                                onSaveStudentProfile = viewModel::saveStudentProfile,
                                onSaveProfessorProfile = viewModel::saveProfessorProfile,
                                onUpdateProfilePhoto = viewModel::updateProfilePhoto,
                                onPhotoFeedback = viewModel::showProfileFeedback,
                                onSignOut = viewModel::signOut,
                                isSaving = isSavingProfile,
                                isUpdatingPhoto = isUpdatingPhoto
                            )
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineSyncStatusBanner(
    summary: SyncStatusSummary,
    onSyncNow: () -> Unit
) {
    val visible = summary.isOffline || summary.isSyncing || summary.pendingCount > 0
    val isDark = LocalIsDarkTheme.current
    AnimatedVisibility(visible = visible) {
        val bgColor = when {
            summary.isOffline -> if (isDark) PendingAmberDarkBg else PendingAmberSoft
            summary.isSyncing -> MaterialTheme.colorScheme.secondaryContainer
            else -> if (isDark) PendingAmberDarkBg else PendingAmberSoft
        }
        val accentColor = if (summary.isSyncing && !summary.isOffline) VerdeUpiicsa else PendingAmber
        val bannerText = when {
            summary.isOffline && summary.pendingCount > 0 ->
                "Modo Offline · ${summary.pendingCount} cambio(s) pendiente(s) por sincronizar"
            summary.isOffline ->
                "Modo Offline · Consultando caché local (sin conexión)"
            summary.isSyncing ->
                "Sincronizando cambios pendientes con Railway..."
            else ->
                "${summary.pendingCount} cambio(s) pendiente(s) listo(s) para sincronizar"
        }

        Surface(
            color = bgColor,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("offline_sync_status_banner")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (summary.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = accentColor
                        )
                    } else {
                        Icon(
                            imageVector = if (summary.isOffline) Icons.Filled.CloudOff else Icons.Filled.Sync,
                            contentDescription = "Estado de conexión y sincronización",
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = bannerText,
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (!summary.isOffline && !summary.isSyncing && summary.pendingCount > 0) {
                    TextButton(
                        onClick = onSyncNow,
                        modifier = Modifier.testTag("sync_now_button")
                    ) {
                        Text(
                            text = "Sincronizar",
                            style = MaterialTheme.typography.labelMedium,
                            color = VerdeUpiicsa,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
