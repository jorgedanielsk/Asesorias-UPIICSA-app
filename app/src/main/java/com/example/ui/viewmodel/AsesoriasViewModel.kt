package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AdvisoryRequest
import com.example.data.model.AdvisoryStatus
import com.example.data.model.AppNotification
import com.example.data.model.Professor
import com.example.data.model.ScheduleSlot
import com.example.data.model.ScheduleTimeUtils
import com.example.data.model.SlotStatus
import com.example.data.model.SubjectItem
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.repository.AsesoriasRepository
import com.example.notifications.AdvisoryNotificationEvent
import com.example.notifications.AdvisoryNotificationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface BookingUiState {
    data object Idle : BookingUiState
    data object Submitting : BookingUiState
    data class Confirmed(val advisory: AdvisoryRequest) : BookingUiState
    data class Error(val message: String) : BookingUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class AsesoriasViewModel(
    private val repository: AsesoriasRepository,
    private val currentUserId: String,
    initialProfile: UserProfile? = null
) : ViewModel() {

    private val _selectedProfessorId = MutableStateFlow<String?>(null)
    val selectedProfessorId: StateFlow<String?> = _selectedProfessorId.asStateFlow()

    private val _selectedSubject = MutableStateFlow<SubjectItem?>(null)
    val selectedSubject: StateFlow<SubjectItem?> = _selectedSubject.asStateFlow()

    private val _selectedSlot = MutableStateFlow<ScheduleSlot?>(null)
    val selectedSlot: StateFlow<ScheduleSlot?> = _selectedSlot.asStateFlow()

    private val _selectedDateIso = MutableStateFlow<String?>(null)
    val selectedDateIso: StateFlow<String?> = _selectedDateIso.asStateFlow()

    private val _topicInput = MutableStateFlow("")
    val topicInput: StateFlow<String> = _topicInput.asStateFlow()

    private val _topicError = MutableStateFlow<String?>(null)
    val topicError: StateFlow<String?> = _topicError.asStateFlow()

    private val _bookingState = MutableStateFlow<BookingUiState>(BookingUiState.Idle)
    val bookingState: StateFlow<BookingUiState> = _bookingState.asStateFlow()

    private val _profileSaveMessage = MutableStateFlow<String?>(null)
    val profileSaveMessage: StateFlow<String?> = _profileSaveMessage.asStateFlow()

    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile.asStateFlow()

    private val _isUpdatingPhoto = MutableStateFlow(false)
    val isUpdatingPhoto: StateFlow<Boolean> = _isUpdatingPhoto.asStateFlow()

    private val _isSavingSchedule = MutableStateFlow(false)
    val isSavingSchedule: StateFlow<Boolean> = _isSavingSchedule.asStateFlow()

    private val _scheduleActionError = MutableStateFlow<String?>(null)
    val scheduleActionError: StateFlow<String?> = _scheduleActionError.asStateFlow()

    private val _actionFeedbackMessage = MutableStateFlow<String?>(null)
    val actionFeedbackMessage: StateFlow<String?> = _actionFeedbackMessage.asStateFlow()

    private val _notificationEvents = MutableSharedFlow<AdvisoryNotificationEvent>(extraBufferCapacity = 8)
    val notificationEvents = _notificationEvents.asSharedFlow()

    val syncStatusSummary: StateFlow<SyncStatusSummary> = repository.syncStatusSummary
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = SyncStatusSummary(isOffline = repository.isOfflineMode.value)
        )

    private var hasInitialAdvisorySnapshot = false
    private val knownAdvisoryStatuses = mutableMapOf<String, String>()
    private var hasInitialNotificationsSnapshot = false
    private val seenNotificationKeys = mutableSetOf<String>()
    private val emittedAdvisoryDecisionKeys = mutableSetOf<String>()

    val userProfile: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing user profile", error)
            emit(UiState.Error(error.message ?: "Error al cargar el perfil del usuario"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = if (initialProfile != null) UiState.Success(initialProfile) else UiState.Loading
        )

    val professors: StateFlow<UiState<List<Professor>>> = repository.observeProfessors()
        .map<List<Professor>, UiState<List<Professor>>> { list ->
            if (_selectedProfessorId.value == null && list.isNotEmpty()) {
                _selectedProfessorId.value = list.first().id
            }
            val activeProf = list.firstOrNull { it.id == _selectedProfessorId.value }
            syncSelectedSubjectWithProfessor(activeProf)
            UiState.Success(list)
        }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing professors", error)
            emit(UiState.Error(error.message ?: "Error al cargar profesores"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val slotsForSelectedProfessor: StateFlow<UiState<List<ScheduleSlot>>> = _selectedProfessorId
        .filterNotNull()
        .flatMapLatest { professorId ->
            repository.observeSlotsForProfessor(professorId)
                .map<List<ScheduleSlot>, UiState<List<ScheduleSlot>>> { slots ->
                    val currentSelected = _selectedSlot.value
                    if (currentSelected != null && currentSelected.professorId == professorId) {
                        val updated = slots.firstOrNull { it.id == currentSelected.id }
                        if (updated != null && updated.slotStatus != SlotStatus.DISPONIBLE) {
                            _selectedSlot.value = null
                            _bookingState.value = BookingUiState.Error("Horario no disponible, acaba de ser reservado")
                        }
                    }
                    UiState.Success(slots)
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Error observing schedule slots", error)
                    emit(UiState.Error(error.message ?: "Error al cargar disponibilidad"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val advisories: StateFlow<UiState<List<AdvisoryRequest>>> = userProfile
        .map { state ->
            (state as? UiState.Success)?.data?.boleta ?: initialProfile?.boleta.orEmpty()
        }
        .distinctUntilChanged()
        .flatMapLatest { boleta ->
            repository.observeStudentAdvisories(currentUserId, boletaOverride = boleta)
                .onEach { list ->
                    detectStatusDecisionsAndNotify(list)
                }
                .map<List<AdvisoryRequest>, UiState<List<AdvisoryRequest>>> { UiState.Success(it) }
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Error observing advisories", error)
                    emit(UiState.Error(error.message ?: "Error al cargar tus asesorías"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val userRole: StateFlow<UserRole> = userProfile
        .map { state ->
            (state as? UiState.Success)?.data?.userRole ?: initialProfile?.userRole ?: UserRole.ALUMNO
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialProfile?.userRole ?: UserRole.ALUMNO
        )

    private val linkedProfessorIdFlow: StateFlow<String?> = userProfile
        .map { state ->
            val profile = (state as? UiState.Success)?.data
            val emp = profile?.numeroEmpleado?.ifBlank { profile.professorId }?.trim().orEmpty()
            if (profile?.userRole == UserRole.PROFESOR && emp.isNotBlank()) {
                emp
            } else {
                null
            }
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialProfile
                ?.takeIf { it.userRole == UserRole.PROFESOR }
                ?.let { it.numeroEmpleado.ifBlank { it.professorId }.trim() }
                ?.takeIf { it.isNotBlank() }
        )

    val currentProfessor: StateFlow<Professor?> = combine(
        userProfile,
        professors,
        linkedProfessorIdFlow
    ) { profileState, profsState, linkedId ->
        if (linkedId == null) return@combine null
        val profile = (profileState as? UiState.Success)?.data
        val fromProfile = profile?.let { repository.buildProfessorFromProfile(it) }
        val fromServer = (profsState as? UiState.Success)?.data?.firstOrNull {
            it.id.equals(linkedId, ignoreCase = true) ||
                it.employeeNumber.equals(linkedId, ignoreCase = true)
        }
        when {
            fromProfile != null && fromServer != null -> {
                val useProfileSubjects = profile.updatedAtMillis > 0L || fromServer.subjects.isEmpty()
                val subjects = if (useProfileSubjects) fromProfile.subjects else fromServer.subjects
                val catalog = if (useProfileSubjects) {
                    fromProfile.subjectCatalog.map { item ->
                        if (item.id > 0) item
                        else item.copy(
                            id = fromServer.subjectCatalog
                                .firstOrNull { it.name.equals(item.name, ignoreCase = true) && it.id > 0 }
                                ?.id ?: 0
                        )
                    }
                } else {
                    fromServer.subjectCatalog
                }
                fromServer.copy(
                    name = fromProfile.name.ifBlank { fromServer.name },
                    department = fromProfile.department.ifBlank { fromServer.department },
                    cubiculo = fromProfile.cubiculo.ifBlank { fromServer.cubiculo },
                    email = fromProfile.email.ifBlank { fromServer.email },
                    subjects = subjects,
                    subjectCatalog = catalog,
                    subject = subjects.firstOrNull() ?: "Sin materias asignadas",
                    subjectId = catalog.firstOrNull { it.id > 0 }?.id ?: fromServer.subjectId,
                    photoUrl = if (profile.updatedAtMillis > 0L) {
                        fromProfile.photoUrl
                    } else {
                        fromProfile.photoUrl.ifBlank { fromServer.photoUrl }
                    }
                )
            }
            fromProfile != null -> fromProfile
            else -> fromServer
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = initialProfile?.let { repository.buildProfessorFromProfile(it) }
    )

    val professorOwnSlots: StateFlow<UiState<List<ScheduleSlot>>> = linkedProfessorIdFlow
        .flatMapLatest { profId ->
            if (profId == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeSlotsForProfessor(profId)
                    .map<List<ScheduleSlot>, UiState<List<ScheduleSlot>>> { UiState.Success(it) }
                    .catch { error ->
                        if (error is CancellationException) throw error
                        Log.w(TAG, "Error observing professor own slots", error)
                        emit(UiState.Error(error.message ?: "Error al cargar tu horario"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val professorAdvisories: StateFlow<UiState<List<AdvisoryRequest>>> = linkedProfessorIdFlow
        .flatMapLatest { profId ->
            if (profId == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeProfessorAdvisories(profId)
                    .map<List<AdvisoryRequest>, UiState<List<AdvisoryRequest>>> { UiState.Success(it) }
                    .catch { error ->
                        if (error is CancellationException) throw error
                        Log.w(TAG, "Error observing professor advisories", error)
                        emit(UiState.Error(error.message ?: "Error al cargar solicitudes recibidas"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    init {
        viewModelScope.launch {
            repository.refreshMyProfile()
        }
        viewModelScope.launch {
            repository.observeConnectivityAndAutoSync()
        }
        viewModelScope.launch {
            repository.syncNotificationEvents.collect { msg ->
                _actionFeedbackMessage.value = msg
            }
        }
        viewModelScope.launch {
            repository.observeNotifications(currentUserId)
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Error observing notifications", error)
                }
                .collect { notifications ->
                    handleServerNotifications(notifications)
                }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            repository.refreshNow()
        }
    }

    fun onAppResumed() {
        viewModelScope.launch {
            repository.onAppResumed()
        }
    }

    private fun syncSelectedSubjectWithProfessor(professor: Professor?) {
        if (professor == null) return
        val catalog = professor.subjectCatalog
        val current = _selectedSubject.value
        if (current == null) {
            _selectedSubject.value = catalog.firstOrNull()
        } else {
            val matched = catalog.firstOrNull {
                (current.id > 0 && it.id == current.id) ||
                    it.name.equals(current.name, ignoreCase = true)
            }
            _selectedSubject.value = matched ?: catalog.firstOrNull()
        }
    }

    private fun handleServerNotifications(notifications: List<AppNotification>) {
        if (!hasInitialNotificationsSnapshot) {
            hasInitialNotificationsSnapshot = true
            notifications.forEach { notif ->
                val key = notif.id.ifBlank { "${notif.advisoryId}:${notif.status}:${notif.message}" }
                seenNotificationKeys.add(key)
                if (!notif.isRead && key.isNotBlank()) {
                    val decisionKey = "${notif.advisoryId}:${notif.status}"
                    if (notif.advisoryId.isBlank() || emittedAdvisoryDecisionKeys.add(decisionKey)) {
                        _notificationEvents.tryEmit(AdvisoryNotificationHelper.fromAppNotification(notif))
                    }
                }
            }
            return
        }

        notifications.forEach { notif ->
            val key = notif.id.ifBlank { "${notif.advisoryId}:${notif.status}:${notif.message}" }
            if (key.isNotBlank() && seenNotificationKeys.add(key) && !notif.isRead) {
                val decisionKey = "${notif.advisoryId}:${notif.status}"
                if (notif.advisoryId.isBlank() || emittedAdvisoryDecisionKeys.add(decisionKey)) {
                    _notificationEvents.tryEmit(AdvisoryNotificationHelper.fromAppNotification(notif))
                }
            }
        }
    }

    private fun detectStatusDecisionsAndNotify(advisories: List<AdvisoryRequest>) {
        if (!hasInitialAdvisorySnapshot) {
            advisories.forEach { knownAdvisoryStatuses[it.id] = it.status }
            hasInitialAdvisorySnapshot = true
            return
        }

        advisories.forEach { advisory ->
            val previousStatus = knownAdvisoryStatuses[advisory.id]
            val newStatus = advisory.advisoryStatus
            val transitionedToDecision =
                previousStatus != null &&
                    AdvisoryStatus.fromWire(previousStatus) == AdvisoryStatus.PENDIENTE &&
                    (newStatus == AdvisoryStatus.CONFIRMADA || newStatus == AdvisoryStatus.RECHAZADA)

            if (transitionedToDecision) {
                val decisionKey = "${advisory.id}:${advisory.status}"
                if (emittedAdvisoryDecisionKeys.add(decisionKey)) {
                    _notificationEvents.tryEmit(AdvisoryNotificationHelper.fromAdvisory(advisory))
                }
            }
            knownAdvisoryStatuses[advisory.id] = advisory.status
        }
    }

    fun selectProfessor(professorId: String) {
        if (_selectedProfessorId.value != professorId) {
            _selectedProfessorId.value = professorId
            val activeProf = (professors.value as? UiState.Success)?.data?.firstOrNull { it.id == professorId }
            _selectedSubject.value = activeProf?.subjectCatalog?.firstOrNull()
            _selectedSlot.value = null
            _selectedDateIso.value = null
            _topicError.value = null
            if (_bookingState.value is BookingUiState.Error) {
                _bookingState.value = BookingUiState.Idle
            }
        }
    }

    fun selectSubject(subject: SubjectItem) {
        _selectedSubject.value = subject
    }

    fun selectDateIso(dateIso: String) {
        val slot = _selectedSlot.value ?: return
        if (ScheduleTimeUtils.isIsoDateMatchingDayOfWeek(dateIso, slot.dayOfWeek)) {
            _selectedDateIso.value = dateIso
        }
    }

    fun selectSlot(slot: ScheduleSlot) {
        val currentAdvisories = (advisories.value as? UiState.Success)?.data.orEmpty()
        val ownActive = currentAdvisories.firstOrNull { adv ->
            if (!adv.isActive) return@firstOrNull false
            val matchesBlock = (slot.blockId > 0 && adv.slotId == slot.blockId.toString()) ||
                (slot.id.isNotBlank() && adv.slotId == slot.id)
            val matchesProfSlot = adv.professorId.equals(slot.professorId, ignoreCase = true) &&
                ScheduleTimeUtils.normalizeDayCode(adv.dayOfWeek) == ScheduleTimeUtils.normalizeDayCode(slot.dayOfWeek) &&
                adv.timeSlot == slot.timeSlot
            matchesBlock || matchesProfSlot
        }
        if (ownActive != null) {
            _actionFeedbackMessage.value = "Ya tienes una asesoría ${ownActive.displayStatus.lowercase()} en este bloque."
            return
        }
        if (slot.slotStatus != SlotStatus.DISPONIBLE) {
            val feedback = if (slot.slotStatus == SlotStatus.OCUPADO) {
                if (slot.bookedByUid == currentUserId) {
                    "Este bloque ya fue reservado por ti."
                } else {
                    "Horario no disponible, este bloque ya está ocupado."
                }
            } else {
                "Horario inhabilitado por el profesor."
            }
            _actionFeedbackMessage.value = feedback
            return
        }
        _selectedSlot.value = slot
        _selectedDateIso.value = ScheduleTimeUtils.computeNextSlotDateIso(slot.dayOfWeek, slot.timeSlot)
        _topicError.value = null
        if (_bookingState.value is BookingUiState.Error) {
            _bookingState.value = BookingUiState.Idle
        }
    }

    fun clearSelectedSlot() {
        _selectedSlot.value = null
        _selectedDateIso.value = null
        _topicError.value = null
    }

    fun onTopicChange(newTopic: String) {
        _topicInput.value = newTopic
        if (newTopic.trim().length >= 5) {
            _topicError.value = null
        }
    }

    fun dismissBookingError() {
        if (_bookingState.value is BookingUiState.Error) {
            _bookingState.value = BookingUiState.Idle
        }
    }

    fun resetBookingConfirmation() {
        _bookingState.value = BookingUiState.Idle
    }

    fun clearActionFeedback() {
        _actionFeedbackMessage.value = null
    }

    fun clearProfileSaveMessage() {
        _profileSaveMessage.value = null
    }

    fun clearScheduleActionError() {
        _scheduleActionError.value = null
    }

    fun submitAdvisoryRequest() {
        val slot = _selectedSlot.value ?: return
        val topic = _topicInput.value.trim()
        if (topic.length < 5) {
            _topicError.value = "Debes ingresar el motivo o tema de tu duda (mínimo 5 caracteres)."
            return
        }

        val profile = (userProfile.value as? UiState.Success)?.data
        val studentName = profile?.displayName?.ifBlank { null } ?: "Alumno UPIICSA"
        val studentEmail = profile?.resolvedEmail?.ifBlank { null } ?: "alumno@alumno.ipn.mx"
        val studentBoleta = profile?.boleta.orEmpty()
        val studentCarrera = profile?.carrera.orEmpty()
        val studentSemestre = profile?.semestre.orEmpty()

        val activeProf = (professors.value as? UiState.Success)?.data?.firstOrNull {
            it.id == slot.professorId || it.employeeNumber == slot.professorId
        }
        val chosenSubject = _selectedSubject.value ?: activeProf?.subjectCatalog?.firstOrNull()
        val resolvedSubjectId = chosenSubject?.id?.takeIf { it > 0 } ?: slot.subjectId
        val resolvedSubjectName = chosenSubject?.name?.takeIf { it.isNotBlank() } ?: slot.subject

        _bookingState.value = BookingUiState.Submitting
        viewModelScope.launch {
            val result = repository.bookAdvisorySlot(
                slot = slot,
                topic = topic,
                studentName = studentName,
                studentEmail = studentEmail,
                studentId = currentUserId,
                studentBoleta = studentBoleta,
                studentCarrera = studentCarrera,
                studentSemestre = studentSemestre,
                subjectId = resolvedSubjectId,
                subjectName = resolvedSubjectName,
                dateIsoOverride = _selectedDateIso.value
            )
            result.fold(
                onSuccess = { created ->
                    knownAdvisoryStatuses[created.id] = created.status
                    _selectedSlot.value = null
                    _selectedDateIso.value = null
                    _topicInput.value = ""
                    _topicError.value = null
                    _bookingState.value = BookingUiState.Confirmed(created)
                },
                onFailure = { error ->
                    _bookingState.value = BookingUiState.Error(
                        error.message ?: "No se pudo completar la solicitud."
                    )
                }
            )
        }
    }

    fun cancelAdvisory(advisory: AdvisoryRequest) {
        val currentProfile = (userProfile.value as? UiState.Success)?.data
        val actionUserId = currentProfile?.id?.ifBlank { currentProfile.userId } ?: currentUserId
        viewModelScope.launch {
            val result = repository.cancelAdvisory(
                advisory = advisory,
                actionUserIdOverride = actionUserId
            )
            result.fold(
                onSuccess = {
                    _actionFeedbackMessage.value = if (repository.isOfflineMode.value) {
                        "Asesoría cancelada localmente (Pendiente de sincronizar al reconectar)."
                    } else {
                        "Asesoría cancelada y horario liberado correctamente."
                    }
                },
                onFailure = { err ->
                    _actionFeedbackMessage.value = err.message ?: "No se pudo cancelar la asesoría."
                }
            )
        }
    }

    fun updateProfessorMetadata(
        professorId: String,
        name: String,
        materias: List<String>,
        department: String,
        cubiculo: String,
        onSuccess: () -> Unit = {}
    ) {
        if (_isSavingProfile.value) return
        val currentProfile = (userProfile.value as? UiState.Success)?.data
        val idUsuario = currentProfile?.id?.ifBlank { currentProfile.userId }
            ?: currentUserId
        val numEmpleado = professorId.ifBlank {
            currentProfile?.numeroEmpleado?.ifBlank { currentProfile.professorId }.orEmpty()
        }
        val cleanMaterias = materias
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("Sin materias asignadas", ignoreCase = true) }
            .distinct()
        _actionFeedbackMessage.value = null
        _isSavingProfile.value = true
        viewModelScope.launch {
            try {
                val result = repository.updateProfessorMetadata(
                    professorId = numEmpleado,
                    name = name,
                    subject = cleanMaterias.firstOrNull().orEmpty(),
                    department = department,
                    cubiculo = cubiculo,
                    idUsuarioOverride = idUsuario,
                    existingMaterias = cleanMaterias,
                    materiasOverride = cleanMaterias
                )
                result.fold(
                    onSuccess = { updated ->
                        _actionFeedbackMessage.value = updated.message
                        onSuccess()
                    },
                    onFailure = { err ->
                        _actionFeedbackMessage.value = err.message ?: "No se pudieron actualizar los datos."
                    }
                )
            } finally {
                _isSavingProfile.value = false
            }
        }
    }

    fun upsertProfessorSlots(
        professor: Professor,
        dayCodes: List<String>,
        startTime: String,
        endTime: String,
        status: SlotStatus,
        blockReason: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        if (_isSavingSchedule.value) return
        val existingSlots = (professorOwnSlots.value as? UiState.Success)?.data.orEmpty()
        _scheduleActionError.value = null
        _actionFeedbackMessage.value = null
        _isSavingSchedule.value = true
        viewModelScope.launch {
            try {
                val result = repository.upsertProfessorSlots(
                    professor = professor,
                    dayCodes = dayCodes,
                    startTime = startTime,
                    endTime = endTime,
                    status = status,
                    blockReason = blockReason,
                    existingSlots = existingSlots
                )
                result.fold(
                    onSuccess = { msg ->
                        _actionFeedbackMessage.value = msg
                        onSuccess()
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "No se pudo guardar el horario."
                        _scheduleActionError.value = msg
                        _actionFeedbackMessage.value = msg
                    }
                )
            } finally {
                _isSavingSchedule.value = false
            }
        }
    }

    fun loadDefaultProfessorTemplate(professor: Professor) {
        if (_isSavingSchedule.value) return
        _scheduleActionError.value = null
        _actionFeedbackMessage.value = null
        _isSavingSchedule.value = true
        viewModelScope.launch {
            try {
                val days = listOf("LUN", "MAR", "MIE", "JUE", "VIE")
                val blocks = listOf(
                    "09:00" to "10:00",
                    "10:00" to "11:00",
                    "11:00" to "12:00"
                )
                var currentExisting = (professorOwnSlots.value as? UiState.Success)?.data.orEmpty()
                for ((start, end) in blocks) {
                    val res = repository.upsertProfessorSlots(
                        professor = professor,
                        dayCodes = days,
                        startTime = start,
                        endTime = end,
                        status = SlotStatus.DISPONIBLE,
                        blockReason = null,
                        existingSlots = currentExisting
                    )
                    if (res.isFailure) {
                        val msg = res.exceptionOrNull()?.message ?: "No se pudo cargar la plantilla."
                        _scheduleActionError.value = msg
                        _actionFeedbackMessage.value = msg
                        return@launch
                    }
                    currentExisting = (professorOwnSlots.value as? UiState.Success)?.data.orEmpty()
                }
                _actionFeedbackMessage.value = "Plantilla Lun-Vie (09:00 a 12:00) publicada."
            } finally {
                _isSavingSchedule.value = false
            }
        }
    }

    fun updateSlotAsProfessor(
        slot: ScheduleSlot,
        dayCode: String,
        startTime: String,
        endTime: String,
        newStatus: SlotStatus,
        blockReason: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        if (_isSavingSchedule.value) return
        val existingSlots = (professorOwnSlots.value as? UiState.Success)?.data.orEmpty()
        _scheduleActionError.value = null
        _actionFeedbackMessage.value = null
        _isSavingSchedule.value = true
        viewModelScope.launch {
            try {
                val result = repository.updateSlotAsProfessor(
                    slot = slot,
                    dayCode = dayCode,
                    startTime = startTime,
                    endTime = endTime,
                    newStatus = newStatus,
                    blockReason = blockReason,
                    existingSlots = existingSlots
                )
                result.fold(
                    onSuccess = { msg ->
                        _actionFeedbackMessage.value = msg
                        onSuccess()
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "No se pudo actualizar el bloque."
                        _scheduleActionError.value = msg
                        _actionFeedbackMessage.value = msg
                    }
                )
            } finally {
                _isSavingSchedule.value = false
            }
        }
    }

    fun deleteSlotAsProfessor(
        slot: ScheduleSlot,
        onSuccess: () -> Unit = {}
    ) {
        if (_isSavingSchedule.value) return
        _scheduleActionError.value = null
        _actionFeedbackMessage.value = null
        _isSavingSchedule.value = true
        viewModelScope.launch {
            try {
                val result = repository.deleteSlotAsProfessor(slot)
                result.fold(
                    onSuccess = { msg ->
                        _actionFeedbackMessage.value = msg
                        onSuccess()
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "No se pudo eliminar el bloque."
                        _scheduleActionError.value = msg
                        _actionFeedbackMessage.value = msg
                    }
                )
            } finally {
                _isSavingSchedule.value = false
            }
        }
    }

    fun respondToAdvisoryAsProfessor(
        advisory: AdvisoryRequest,
        approve: Boolean,
        rejectionReason: String? = null
    ) {
        val currentProfile = (userProfile.value as? UiState.Success)?.data
        val actionUserId = currentProfile?.id?.ifBlank { currentProfile.userId } ?: currentUserId
        viewModelScope.launch {
            val result = repository.respondToAdvisoryAsProfessor(
                advisory = advisory,
                approve = approve,
                rejectionReason = rejectionReason,
                actionUserIdOverride = actionUserId
            )
            result.fold(
                onSuccess = {
                    _actionFeedbackMessage.value = if (repository.isOfflineMode.value) {
                        if (approve) {
                            "Solicitud aceptada localmente para ${advisory.studentName} (Pendiente de sincronizar)."
                        } else {
                            "Solicitud rechazada localmente (Pendiente de sincronizar)."
                        }
                    } else {
                        if (approve) {
                            "Solicitud aceptada y agendada para ${advisory.studentName}."
                        } else {
                            "Solicitud rechazada y bloque liberado nuevamente."
                        }
                    }
                },
                onFailure = { err ->
                    _actionFeedbackMessage.value = err.message ?: "No se pudo responder la solicitud."
                }
            )
        }
    }

    fun cancelConfirmedAdvisoryAsProfessor(advisory: AdvisoryRequest) {
        val currentProfile = (userProfile.value as? UiState.Success)?.data
        val actionUserId = currentProfile?.id?.ifBlank { currentProfile.userId } ?: currentUserId
        viewModelScope.launch {
            val result = repository.cancelConfirmedAdvisoryAsProfessor(
                advisory = advisory,
                actionUserIdOverride = actionUserId
            )
            result.fold(
                onSuccess = {
                    _actionFeedbackMessage.value = if (repository.isOfflineMode.value) {
                        "Asesoría cancelada localmente (Pendiente de sincronizar al reconectar)."
                    } else {
                        "Asesoría cancelada y bloque liberado."
                    }
                },
                onFailure = { err ->
                    _actionFeedbackMessage.value = err.message ?: "No se pudo cancelar la asesoría."
                }
            )
        }
    }

    fun saveStudentProfile(
        displayName: String,
        boleta: String,
        carrera: String,
        semestre: String
    ) {
        if (_isSavingProfile.value) return
        val currentProfile = (userProfile.value as? UiState.Success)?.data
        val idUsuario = currentProfile?.id?.ifBlank { currentProfile.userId }
            ?: currentUserId
        _profileSaveMessage.value = null
        _isSavingProfile.value = true
        viewModelScope.launch {
            try {
                val result = repository.updateStudentProfile(
                    displayName = displayName,
                    boleta = boleta,
                    carrera = carrera,
                    semestre = semestre,
                    idUsuarioOverride = idUsuario
                )
                result.fold(
                    onSuccess = { updated ->
                        _profileSaveMessage.value = updated.message
                    },
                    onFailure = { err ->
                        _profileSaveMessage.value = err.message ?: "No se pudieron guardar los cambios."
                    }
                )
            } finally {
                _isSavingProfile.value = false
            }
        }
    }

    fun saveProfessorProfile(
        displayName: String,
        academia: String,
        cubiculo: String,
        materias: List<String>
    ) {
        if (_isSavingProfile.value) return
        val currentProfile = (userProfile.value as? UiState.Success)?.data
        val idUsuario = currentProfile?.id?.ifBlank { currentProfile.userId }
            ?: currentUserId
        val numEmpleado = currentProfile?.numeroEmpleado?.ifBlank { currentProfile.professorId }
        _profileSaveMessage.value = null
        _isSavingProfile.value = true
        viewModelScope.launch {
            try {
                val result = repository.updateProfessorProfile(
                    displayName = displayName,
                    academia = academia,
                    cubiculo = cubiculo,
                    materias = materias,
                    idUsuarioOverride = idUsuario,
                    numEmpleadoOverride = numEmpleado
                )
                result.fold(
                    onSuccess = { updated ->
                        _profileSaveMessage.value = updated.message
                    },
                    onFailure = { err ->
                        _profileSaveMessage.value = err.message ?: "No se pudieron guardar los cambios."
                    }
                )
            } finally {
                _isSavingProfile.value = false
            }
        }
    }

    fun updateProfilePhoto(photoData: String?) {
        if (_isUpdatingPhoto.value) return
        val currentProfile = (userProfile.value as? UiState.Success)?.data
        val idUsuario = currentProfile?.id?.ifBlank { currentProfile.userId } ?: currentUserId
        _isUpdatingPhoto.value = true
        viewModelScope.launch {
            try {
                val result = repository.updateProfilePhoto(
                    photoData = photoData,
                    idUsuarioOverride = idUsuario
                )
                result.fold(
                    onSuccess = { updated ->
                        _profileSaveMessage.value = updated.message
                    },
                    onFailure = { err ->
                        _profileSaveMessage.value = err.message ?: "No se pudo actualizar la foto de perfil."
                    }
                )
            } finally {
                _isUpdatingPhoto.value = false
            }
        }
    }

    fun showProfileFeedback(message: String) {
        if (message.isNotBlank()) {
            _profileSaveMessage.value = message
        }
    }

    fun signOut() {
        viewModelScope.launch {
            repository.logout()
        }
    }

    private companion object {
        const val TAG = "AsesoriasVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
