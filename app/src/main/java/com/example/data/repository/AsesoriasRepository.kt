package com.example.data.repository

import android.util.Log
import com.example.data.local.CreateAdvisoryQueuePayload
import com.example.data.local.CreateHorariosQueuePayload
import com.example.data.local.DeleteHorarioQueuePayload
import com.example.data.local.OfflineLocalStore
import com.example.data.local.PendingSyncActionEntity
import com.example.data.local.SyncActionType
import com.example.data.local.UpdateAdvisoryStatusQueuePayload
import com.example.data.local.UpdateHorarioQueuePayload
import com.example.data.local.UpdateProfileQueuePayload
import com.example.data.model.AdvisoryRequest
import com.example.data.model.AdvisoryStatus
import com.example.data.model.AppNotification
import com.example.data.model.CancellationEligibility
import com.example.data.model.CancellationWindowException
import com.example.data.model.InvalidTopicException
import com.example.data.model.Professor
import com.example.data.model.ScheduleOverlapException
import com.example.data.model.ScheduleSlot
import com.example.data.model.ScheduleTimeUtils
import com.example.data.model.SlotAlreadyBookedException
import com.example.data.model.SlotStatus
import com.example.data.model.SubjectItem
import com.example.data.model.SyncState
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.network.ApiClient
import com.example.data.network.ConnectivityMonitor
import com.example.data.network.CreateAdvisoryApiRequest
import com.example.data.network.CreateHorariosApiRequest
import com.example.data.network.LoginApiRequest
import com.example.data.network.MateriaItemDto
import com.example.data.network.RegisterApiRequest
import com.example.data.network.UpdateAdvisoryStatusApiRequest
import com.example.data.network.UpdateHorarioApiRequest
import com.example.data.network.UpdateUserApiRequest
import com.example.data.network.UpiicsaApiService
import com.example.data.preferences.SessionPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

data class ProfileUpdateResult(
    val profile: UserProfile,
    val message: String
)

data class SyncExecutionResult(
    val syncedCount: Int = 0,
    val conflictMessages: List<String> = emptyList(),
    val stoppedByNetworkLoss: Boolean = false
)

class AsesoriasRepository(
    private val api: UpiicsaApiService,
    private val sessionPreferences: SessionPreferences? = null,
    private val pollIntervalMillis: Long = DEFAULT_POLL_INTERVAL_MILLIS,
    private val localStore: OfflineLocalStore? = null,
    private val connectivityMonitor: ConnectivityMonitor? = null
) {
    private val refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    private val syncMutex = Mutex()
    private val tempIdCounter = AtomicInteger(1)

    private val professorsFlow = MutableStateFlow<List<Professor>>(emptyList())
    private val sessionAdvisoriesFlow = MutableStateFlow<List<AdvisoryRequest>>(emptyList())

    private val _isOfflineMode = MutableStateFlow(
        connectivityMonitor?.let { !it.checkIsCurrentlyOnline() } ?: false
    )
    val isOfflineMode: StateFlow<Boolean> = _isOfflineMode.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    private val _lastSyncFeedback = MutableStateFlow<SyncFeedbackState?>(null)

    private val _syncNotificationEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val syncNotificationEvents: SharedFlow<String> = _syncNotificationEvents.asSharedFlow()

    private val moshi = ApiClient.moshi
    private val createAdvisoryPayloadAdapter = moshi.adapter(CreateAdvisoryQueuePayload::class.java)
    private val createHorariosPayloadAdapter = moshi.adapter(CreateHorariosQueuePayload::class.java)
    private val updateHorarioPayloadAdapter = moshi.adapter(UpdateHorarioQueuePayload::class.java)
    private val deleteHorarioPayloadAdapter = moshi.adapter(DeleteHorarioQueuePayload::class.java)
    private val updateProfilePayloadAdapter = moshi.adapter(UpdateProfileQueuePayload::class.java)
    private val updateAdvisoryStatusPayloadAdapter = moshi.adapter(UpdateAdvisoryStatusQueuePayload::class.java)

    val syncStatusSummary: Flow<SyncStatusSummary> = combine(
        _isOfflineMode,
        localStore?.observeAllSyncActions() ?: flowOf(emptyList()),
        _isSyncing,
        _lastSyncFeedback
    ) { offline, actions, syncing, feedback ->
        val pendingCount = actions.count { it.status == SyncState.PENDING.wireValue }
        val syncedCount = actions.count { it.status == SyncState.SYNCED.wireValue }
        val hasConflict = feedback?.hasConflict == true ||
            actions.any { it.status == SyncState.CONFLICT.wireValue }
        SyncStatusSummary(
            isOffline = offline,
            pendingCount = pendingCount,
            syncedCount = syncedCount,
            isSyncing = syncing,
            lastEventMessage = feedback?.message,
            hasConflict = hasConflict
        )
    }

    private data class SyncFeedbackState(
        val message: String,
        val hasConflict: Boolean,
        val createdAtMillis: Long = System.currentTimeMillis()
    )

    private fun isDeviceOnline(): Boolean {
        return connectivityMonitor?.checkIsCurrentlyOnline() ?: true
    }

    private fun markOnline() {
        if (_isOfflineMode.value) {
            _isOfflineMode.value = false
        }
    }

    private fun markOffline() {
        if (!_isOfflineMode.value) {
            _isOfflineMode.value = true
        }
    }

    suspend fun observeConnectivityAndAutoSync() {
        val monitor = connectivityMonitor ?: return
        var previousOnline = monitor.checkIsCurrentlyOnline()
        _isOfflineMode.value = !previousOnline
        if (previousOnline) {
            syncPendingActions(forceRefreshEvenIfEmpty = false)
        }
        monitor.isOnline
            .collect { nowOnline ->
                _isOfflineMode.value = !nowOnline
                if (nowOnline && (!previousOnline || (localStore?.getPendingActions()?.isNotEmpty() == true))) {
                    syncPendingActions(forceRefreshEvenIfEmpty = true)
                }
                previousOnline = nowOnline
            }
    }

    suspend fun refreshNow() {
        if (isDeviceOnline()) {
            syncPendingActions(forceRefreshEvenIfEmpty = true)
        } else {
            markOffline()
            triggerRefresh()
        }
    }

    suspend fun onAppResumed() {
        val online = isDeviceOnline()
        _isOfflineMode.value = !online
        if (online) {
            val hasPending = localStore?.getPendingActions()?.isNotEmpty() == true
            if (hasPending) {
                Log.i(TAG, "App resumed online with pending actions -> syncing with Railway")
                syncPendingActions(forceRefreshEvenIfEmpty = true)
            } else {
                triggerRefresh()
            }
        }
    }

    suspend fun checkHealth(): Result<String> {
        if (!isDeviceOnline()) {
            markOffline()
            return Result.failure(
                IllegalStateException("Sin conexión con el servidor Railway. Modo Offline activo.")
            )
        }
        return try {
            val response = api.checkHealth()
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(response, "No se pudo verificar el estado de la API")
                    )
                )
            }
            val body = response.body()
            if (body?.ok == true) {
                markOnline()
                Result.success(body.message ?: "API y PostgreSQL activos")
            } else {
                Result.failure(
                    IllegalStateException(body?.message ?: "El servidor respondió con estado inactivo")
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            markOffline()
            Result.failure(
                IllegalStateException("Sin conexión con el servidor Railway. Verifica tu red.", e)
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loginStudent(boleta: String, password: String): Result<UserProfile> {
        val cleanBoleta = boleta.trim()
        if (!isValidBoleta(cleanBoleta)) {
            return Result.failure(
                IllegalArgumentException("Ingresa un número de boleta válido de 10 dígitos.")
            )
        }
        if (password.isBlank()) {
            return Result.failure(IllegalArgumentException("Ingresa tu contraseña."))
        }
        if (!isDeviceOnline()) {
            return attemptOfflineLogin(UserRole.ALUMNO, cleanBoleta)
        }
        return try {
            val response = api.login(
                LoginApiRequest(
                    rol = "Alumno",
                    identificador = cleanBoleta,
                    contrasena = password
                )
            )
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(response, "Credenciales de alumno incorrectas")
                    )
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor."))
            val usuario = body.usuario
            if (!body.ok || usuario == null) {
                return Result.failure(
                    IllegalStateException(
                        body.message ?: body.error ?: "No se pudo iniciar sesión como alumno."
                    )
                )
            }
            val rawProfile = usuario.toUserProfile()
            val profile = rawProfile.copy(photoUrl = resolveProfilePhoto(rawProfile))
            val token = body.token?.takeIf { it.isNotBlank() } ?: "pg-session-${profile.userId}"
            markOnline()
            sessionPreferences?.saveSession(token, profile)
            localStore?.saveAccountSnapshot(UserRole.ALUMNO, cleanBoleta, token, profile)
            syncProfessorFromProfile(profile)
            triggerRefresh()
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "Network error on student login, checking offline cache", e)
            attemptOfflineLogin(UserRole.ALUMNO, cleanBoleta, e)
        } catch (e: Exception) {
            Log.e(TAG, "Error on student login", e)
            Result.failure(e)
        }
    }

    suspend fun loginProfessor(email: String, password: String): Result<UserProfile> {
        val cleanEmail = email.trim().lowercase()
        if (!isTeacherEmail(cleanEmail)) {
            return Result.failure(
                IllegalArgumentException("Ingresa un correo institucional docente válido terminado en @ipn.mx.")
            )
        }
        if (password.isBlank()) {
            return Result.failure(IllegalArgumentException("Ingresa tu contraseña."))
        }
        if (!isDeviceOnline()) {
            return attemptOfflineLogin(UserRole.PROFESOR, cleanEmail)
        }
        return try {
            val response = api.login(
                LoginApiRequest(
                    rol = "Profesor",
                    identificador = cleanEmail,
                    contrasena = password
                )
            )
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(response, "Credenciales de profesor incorrectas")
                    )
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor."))
            val usuario = body.usuario
            if (!body.ok || usuario == null) {
                return Result.failure(
                    IllegalStateException(
                        body.message ?: body.error ?: "No se pudo iniciar sesión como profesor."
                    )
                )
            }
            val rawProfile = usuario.toUserProfile()
            val profile = rawProfile.copy(photoUrl = resolveProfilePhoto(rawProfile))
            val token = body.token?.takeIf { it.isNotBlank() } ?: "pg-session-${profile.userId}"
            markOnline()
            sessionPreferences?.saveSession(token, profile)
            localStore?.saveAccountSnapshot(UserRole.PROFESOR, cleanEmail, token, profile)
            syncProfessorFromProfile(profile)
            triggerRefresh()
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "Network error on professor login, checking offline cache", e)
            attemptOfflineLogin(UserRole.PROFESOR, cleanEmail, e)
        } catch (e: Exception) {
            Log.e(TAG, "Error on professor login", e)
            Result.failure(e)
        }
    }

    private suspend fun attemptOfflineLogin(
        role: UserRole,
        identifier: String,
        cause: Throwable? = null
    ): Result<UserProfile> {
        markOffline()
        val saved = localStore?.findSavedAccount(role, identifier)
        if (saved != null) {
            Log.i(TAG, "Offline login granted from Room cache for role=${role.wireValue}")
            sessionPreferences?.saveSession(saved.token, saved.profile)
            warmMemoryCachesFromLocalStore(saved.profile)
            syncProfessorFromProfile(saved.profile)
            _syncNotificationEvents.tryEmit(
                "Modo Offline activado: ingresaste con tu sesión guardada localmente."
            )
            triggerRefresh()
            return Result.success(saved.profile)
        }
        return Result.failure(
            IllegalStateException(
                "Sin conexión con el servidor Railway (Modo Avión) y no hay una sesión guardada localmente para este identificador y rol.",
                cause
            )
        )
    }

    private suspend fun warmMemoryCachesFromLocalStore(profile: UserProfile) {
        val store = localStore ?: return
        val cachedProfs = store.getCachedProfessors()
        if (cachedProfs.isNotEmpty()) {
            professorsFlow.value = mergeProfessorsWithSession(cachedProfs)
        }
        val scopeKey = if (profile.userRole == UserRole.PROFESOR) {
            val emp = profile.numeroEmpleado.ifBlank { profile.professorId }.trim()
            if (emp.isNotBlank()) "prof:$emp" else ""
        } else {
            val boleta = profile.boleta.trim()
            if (boleta.isNotBlank()) "student:$boleta" else ""
        }
        if (scopeKey.isNotBlank()) {
            val cachedAdvisories = store.getCachedAdvisories(scopeKey)
                .sortedByDescending { it.createdAtMillis }
            if (cachedAdvisories.isNotEmpty()) {
                sessionAdvisoriesFlow.value = cachedAdvisories
            }
        }
    }

    suspend fun registerStudent(
        fullName: String,
        boleta: String,
        email: String,
        carrera: String,
        semestre: String,
        password: String
    ): Result<UserProfile> {
        val cleanName = fullName.trim()
        val cleanBoleta = boleta.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanCarrera = carrera.trim()
        val semestreNum = semestre.trim().filter { it.isDigit() }.toIntOrNull()

        if (cleanName.length < 3) {
            return Result.failure(IllegalArgumentException("Ingresa tu nombre completo."))
        }
        if (!isValidBoleta(cleanBoleta)) {
            return Result.failure(IllegalArgumentException("La boleta debe contener exactamente 10 dígitos."))
        }
        if (!isInstitutionalIpnEmail(cleanEmail)) {
            return Result.failure(
                IllegalArgumentException("Usa un correo institucional válido (@alumno.ipn.mx o @ipn.mx).")
            )
        }
        if (cleanCarrera.length < 3) {
            return Result.failure(IllegalArgumentException("Ingresa tu carrera o programa académico."))
        }
        if (semestreNum == null || semestreNum !in 1..12) {
            return Result.failure(IllegalArgumentException("Ingresa un semestre numérico válido (1 a 12)."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("La contraseña debe tener al menos 6 caracteres."))
        }
        if (!isDeviceOnline()) {
            markOffline()
            return Result.failure(
                IllegalStateException("Se requiere conexión a internet para registrar una cuenta nueva en Railway.")
            )
        }

        return try {
            val response = api.register(
                RegisterApiRequest(
                    rol = "Alumno",
                    nombreCompleto = cleanName.take(80),
                    correoInstitucional = cleanEmail.take(120),
                    contrasena = password,
                    boleta = cleanBoleta,
                    carrera = cleanCarrera.take(80),
                    semestre = semestreNum
                )
            )
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(response, "No se pudo completar el registro del alumno")
                    )
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor."))
            val usuario = body.usuario
            if (!body.ok || usuario == null) {
                return Result.failure(
                    IllegalStateException(
                        body.message ?: body.error ?: "No se pudo registrar al alumno."
                    )
                )
            }
            val profile = usuario.toUserProfile()
            val token = body.token?.takeIf { it.isNotBlank() } ?: "pg-session-${profile.userId}"
            markOnline()
            sessionPreferences?.saveSession(token, profile)
            localStore?.saveAccountSnapshot(UserRole.ALUMNO, cleanBoleta, token, profile)
            syncProfessorFromProfile(profile)
            triggerRefresh()
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            markOffline()
            Log.e(TAG, "Network error on student register", e)
            Result.failure(
                IllegalStateException(
                    "No se pudo conectar con el servidor Railway. Verifica tu conexión a internet.",
                    e
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error on student register", e)
            Result.failure(e)
        }
    }

    suspend fun registerProfessor(
        fullName: String,
        numeroEmpleado: String,
        email: String,
        academia: String,
        cubiculo: String,
        materias: List<String> = emptyList(),
        password: String
    ): Result<UserProfile> {
        val cleanName = fullName.trim()
        val cleanEmpleado = numeroEmpleado.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanAcademia = academia.trim()
        val cleanCubiculo = cubiculo.trim()
        val cleanMaterias = materias.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        if (cleanName.length < 3) {
            return Result.failure(IllegalArgumentException("Ingresa tu nombre completo."))
        }
        if (cleanEmpleado.length < 3) {
            return Result.failure(IllegalArgumentException("Ingresa un número de empleado válido."))
        }
        if (!isTeacherEmail(cleanEmail)) {
            return Result.failure(
                IllegalArgumentException("El correo del profesor debe terminar en @ipn.mx.")
            )
        }
        if (cleanAcademia.length < 3) {
            return Result.failure(IllegalArgumentException("Ingresa la academia o departamento al que perteneces."))
        }
        if (cleanCubiculo.length < 2) {
            return Result.failure(IllegalArgumentException("Ingresa tu cubículo o ubicación asignada."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("La contraseña debe tener al menos 6 caracteres."))
        }
        if (!isDeviceOnline()) {
            markOffline()
            return Result.failure(
                IllegalStateException("Se requiere conexión a internet para registrar una cuenta nueva en Railway.")
            )
        }

        return try {
            val response = api.register(
                RegisterApiRequest(
                    rol = "Profesor",
                    nombreCompleto = cleanName.take(80),
                    correoInstitucional = cleanEmail.take(120),
                    contrasena = password,
                    numEmpleado = cleanEmpleado.take(20),
                    academia = cleanAcademia.take(80),
                    cubiculo = cleanCubiculo.take(80),
                    materias = cleanMaterias.ifEmpty { null }
                )
            )
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(response, "No se pudo completar el registro del profesor")
                    )
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor."))
            val usuario = body.usuario
            if (!body.ok || usuario == null) {
                return Result.failure(
                    IllegalStateException(
                        body.message ?: body.error ?: "No se pudo registrar al profesor."
                    )
                )
            }
            val base = usuario.toUserProfile()
            val resolvedMaterias = base.materias.ifEmpty { cleanMaterias }
            val resolvedCatalog = base.subjectCatalog.ifEmpty {
                resolvedMaterias.map { SubjectItem(id = 0, name = it) }
            }
            val profile = base.copy(
                materias = resolvedMaterias,
                subjectCatalog = resolvedCatalog
            )
            val token = body.token?.takeIf { it.isNotBlank() } ?: "pg-session-${profile.userId}"
            markOnline()
            sessionPreferences?.saveSession(token, profile)
            localStore?.saveAccountSnapshot(UserRole.PROFESOR, cleanEmail, token, profile)
            syncProfessorFromProfile(profile)
            triggerRefresh()
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            markOffline()
            Log.e(TAG, "Network error on professor register", e)
            Result.failure(
                IllegalStateException(
                    "No se pudo conectar con el servidor Railway. Verifica tu conexión a internet.",
                    e
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error on professor register", e)
            Result.failure(e)
        }
    }

    suspend fun logout() {
        sessionAdvisoriesFlow.value = emptyList()
        professorsFlow.value = emptyList()
        sessionPreferences?.clearSession()
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> {
        val prefs = sessionPreferences
        if (prefs != null) {
            return prefs.sessionFlow.map { session ->
                val profile = session?.profile?.takeIf { it.userId == uid || uid.isBlank() }
                if (profile != null) {
                    syncProfessorFromProfile(profile)
                }
                profile
            }
        }
        return flow { emit(null) }
    }

    suspend fun refreshMyProfile(): Result<UserProfile> {
        val session = sessionPreferences?.getCurrentSession()
        val cached = session?.profile
        if (cached != null) {
            val id = when (cached.userRole) {
                UserRole.ALUMNO -> cached.boleta
                UserRole.PROFESOR -> cached.resolvedEmail
            }
            localStore?.saveAccountSnapshot(cached.userRole, id, session.token, cached)
            syncProfessorFromProfile(cached)
        }
        if (isDeviceOnline()) {
            checkHealth().onFailure { err ->
                Log.w(TAG, "Health check warning: ${err.message}")
            }
        } else {
            markOffline()
        }
        return if (cached != null) {
            Result.success(cached)
        } else {
            Result.failure(IllegalStateException("No hay una sesión activa."))
        }
    }

    suspend fun updateStudentProfile(
        displayName: String,
        boleta: String,
        carrera: String,
        semestre: String,
        idUsuarioOverride: String? = null
    ): Result<ProfileUpdateResult> {
        val cleanName = displayName.trim().take(80)
        val cleanBoleta = boleta.trim()
        val cleanCarrera = carrera.trim().take(80)
        val semestreNum = semestre.trim().filter { it.isDigit() }.toIntOrNull()

        if (cleanName.length < 3) {
            return Result.failure(IllegalArgumentException("El nombre completo debe tener al menos 3 caracteres."))
        }
        if (!isValidBoleta(cleanBoleta)) {
            return Result.failure(IllegalArgumentException("La boleta debe tener exactamente 10 dígitos."))
        }
        if (cleanCarrera.length < 3) {
            return Result.failure(IllegalArgumentException("Ingresa tu carrera o programa académico."))
        }
        if (semestreNum == null || semestreNum !in 1..12) {
            return Result.failure(IllegalArgumentException("Ingresa un semestre numérico válido (1 a 12)."))
        }

        val current = sessionPreferences?.getCurrentSession()?.profile
        val idUsuario = (idUsuarioOverride ?: current?.id?.ifBlank { current.userId })?.trim().orEmpty()
        if (idUsuario.isBlank()) {
            return Result.failure(IllegalStateException("Sesión no disponible. Inicia sesión nuevamente."))
        }

        val request = UpdateUserApiRequest(
            rol = "Alumno",
            nombreCompleto = cleanName,
            boleta = cleanBoleta,
            carrera = cleanCarrera,
            semestre = semestreNum,
            fotoPerfil = current?.photoUrl?.takeIf { it.isNotBlank() }
        )

        if (!isDeviceOnline() && localStore != null) {
            return queueStudentProfileUpdateOffline(current, idUsuario, request)
        }

        return try {
            val response = api.updateUser(
                idUsuario = idUsuario,
                request = request
            )
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(
                            response,
                            "No se pudieron actualizar los datos académicos"
                        )
                    )
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor."))
            val usuario = body.usuario
            if (!body.ok || usuario == null) {
                return Result.failure(
                    IllegalStateException(
                        body.message ?: body.error ?: "No se pudieron actualizar los datos académicos."
                    )
                )
            }
            markOnline()
            val mapped = usuario.toUserProfile()
            val updated = mapped.copy(
                id = if (usuario.idUsuario > 0L) mapped.id else idUsuario,
                userId = if (usuario.idUsuario > 0L) mapped.userId else (current?.userId?.ifBlank { idUsuario } ?: idUsuario),
                email = mapped.email.ifBlank { current?.email.orEmpty() },
                institutionalEmail = mapped.institutionalEmail.ifBlank { current?.resolvedEmail.orEmpty() },
                photoUrl = mapped.photoUrl.ifBlank { current?.photoUrl.orEmpty() },
                updatedAtMillis = System.currentTimeMillis()
            )
            if (updated.photoUrl.isNotBlank()) {
                persistProfilePhotoLocally(updated, updated.photoUrl)
            }
            sessionPreferences?.updateProfile(updated)
            localStore?.updateAccountProfileSnapshot(updated)
            triggerRefresh()
            Result.success(
                ProfileUpdateResult(
                    profile = updated,
                    message = body.message?.takeIf { it.isNotBlank() }
                        ?: "Datos académicos actualizados correctamente"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "Network error updating student profile", e)
            if (localStore != null) {
                queueStudentProfileUpdateOffline(current, idUsuario, request)
            } else {
                Result.failure(
                    IllegalStateException(
                        "No se pudo conectar con el servidor Railway. Verifica tu conexión a internet.",
                        e
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error updating student profile", e)
            Result.failure(e)
        }
    }

    private suspend fun queueStudentProfileUpdateOffline(
        current: UserProfile?,
        idUsuario: String,
        request: UpdateUserApiRequest
    ): Result<ProfileUpdateResult> {
        markOffline()
        val now = System.currentTimeMillis()
        val updated = (current ?: UserProfile(id = idUsuario, userId = idUsuario, role = UserRole.ALUMNO.wireValue)).copy(
            displayName = request.nombreCompleto,
            boleta = request.boleta.orEmpty(),
            carrera = request.carrera.orEmpty(),
            semestre = request.semestre?.toString().orEmpty(),
            updatedAtMillis = now
        )
        sessionPreferences?.updateProfile(updated)
        localStore?.updateAccountProfileSnapshot(updated)
        coalesceAndEnqueueProfileUpdate(idUsuario, request, "Actualización de perfil del alumno")
        triggerRefresh()
        return Result.success(
            ProfileUpdateResult(
                profile = updated,
                message = "Perfil guardado localmente (Pendiente de sincronizar al reconectar)."
            )
        )
    }

    suspend fun updateProfessorProfile(
        displayName: String,
        academia: String,
        cubiculo: String,
        materias: List<String>,
        idUsuarioOverride: String? = null,
        numEmpleadoOverride: String? = null
    ): Result<ProfileUpdateResult> {
        val cleanName = displayName.trim().take(80)
        val cleanAcademia = academia.trim().take(80)
        val cleanCubiculo = cubiculo.trim().take(80)
        val cleanMaterias = materias.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanName.length < 3 || cleanAcademia.length < 3 || cleanCubiculo.length < 2) {
            return Result.failure(
                IllegalArgumentException("Completa nombre, academia y cubículo asignado válidos.")
            )
        }

        val current = sessionPreferences?.getCurrentSession()?.profile
        val idUsuario = (idUsuarioOverride ?: current?.id?.ifBlank { current.userId })?.trim().orEmpty()
        val numEmpleado = (numEmpleadoOverride
            ?: current?.numeroEmpleado?.ifBlank { current.professorId })?.trim().orEmpty()
        if (idUsuario.isBlank() || numEmpleado.isBlank()) {
            return Result.failure(IllegalStateException("Datos de sesión del profesor incompletos."))
        }

        val request = UpdateUserApiRequest(
            rol = "Profesor",
            nombreCompleto = cleanName,
            numEmpleado = numEmpleado,
            academia = cleanAcademia,
            cubiculo = cleanCubiculo,
            materias = cleanMaterias,
            fotoPerfil = current?.photoUrl?.takeIf { it.isNotBlank() }
        )

        if (!isDeviceOnline() && localStore != null) {
            return queueProfessorProfileUpdateOffline(current, idUsuario, numEmpleado, cleanMaterias, request)
        }

        return try {
            val response = api.updateUser(
                idUsuario = idUsuario,
                request = request
            )
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(
                            response,
                            "No se pudieron actualizar los datos académicos"
                        )
                    )
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor."))
            val usuario = body.usuario
            if (!body.ok || usuario == null) {
                return Result.failure(
                    IllegalStateException(
                        body.message ?: body.error ?: "No se pudieron actualizar los datos del profesor."
                    )
                )
            }
            markOnline()
            val mapped = usuario.toUserProfile()
            val resolvedMaterias = mapped.materias.ifEmpty { cleanMaterias }
            val resolvedCatalog = mapped.subjectCatalog.ifEmpty {
                resolvedMaterias.map { SubjectItem(id = 0, name = it) }
            }
            val updated = mapped.copy(
                id = if (usuario.idUsuario > 0L) mapped.id else idUsuario,
                userId = if (usuario.idUsuario > 0L) mapped.userId else (current?.userId?.ifBlank { idUsuario } ?: idUsuario),
                email = mapped.email.ifBlank { current?.email.orEmpty() },
                institutionalEmail = mapped.institutionalEmail.ifBlank { current?.resolvedEmail.orEmpty() },
                materias = resolvedMaterias,
                subjectCatalog = resolvedCatalog,
                photoUrl = mapped.photoUrl.ifBlank { current?.photoUrl.orEmpty() },
                updatedAtMillis = System.currentTimeMillis()
            )
            if (updated.photoUrl.isNotBlank()) {
                persistProfilePhotoLocally(updated, updated.photoUrl)
            }
            sessionPreferences?.updateProfile(updated)
            localStore?.updateAccountProfileSnapshot(updated)
            syncProfessorFromProfile(updated)
            localStore?.saveProfessors(professorsFlow.value)
            triggerRefresh()
            Result.success(
                ProfileUpdateResult(
                    profile = updated,
                    message = body.message?.takeIf { it.isNotBlank() }
                        ?: "Datos académicos actualizados correctamente"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "Network error updating professor profile", e)
            if (localStore != null) {
                queueProfessorProfileUpdateOffline(current, idUsuario, numEmpleado, cleanMaterias, request)
            } else {
                Result.failure(
                    IllegalStateException(
                        "No se pudo conectar con el servidor Railway. Verifica tu conexión a internet.",
                        e
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error updating professor profile", e)
            Result.failure(e)
        }
    }

    private suspend fun queueProfessorProfileUpdateOffline(
        current: UserProfile?,
        idUsuario: String,
        numEmpleado: String,
        cleanMaterias: List<String>,
        request: UpdateUserApiRequest
    ): Result<ProfileUpdateResult> {
        markOffline()
        val now = System.currentTimeMillis()
        val existingCatalog = current?.subjectCatalog.orEmpty()
        val resolvedCatalog = cleanMaterias.map { name ->
            val existingId = existingCatalog.firstOrNull {
                it.name.equals(name, ignoreCase = true) && it.id > 0
            }?.id ?: 0
            SubjectItem(id = existingId, name = name)
        }
        val updated = (current ?: UserProfile(
            id = idUsuario,
            userId = idUsuario,
            role = UserRole.PROFESOR.wireValue,
            numeroEmpleado = numEmpleado,
            professorId = numEmpleado
        )).copy(
            displayName = request.nombreCompleto,
            numeroEmpleado = numEmpleado,
            professorId = numEmpleado,
            academia = request.academia.orEmpty(),
            cubiculo = request.cubiculo.orEmpty(),
            materias = cleanMaterias,
            subjectCatalog = resolvedCatalog,
            updatedAtMillis = now
        )
        sessionPreferences?.updateProfile(updated)
        localStore?.updateAccountProfileSnapshot(updated)
        syncProfessorFromProfile(updated)
        localStore?.saveProfessors(professorsFlow.value)
        coalesceAndEnqueueProfileUpdate(idUsuario, request, "Actualización de datos y materias del profesor")
        triggerRefresh()
        return Result.success(
            ProfileUpdateResult(
                profile = updated,
                message = "Cambios guardados localmente (Pendiente de sincronizar al reconectar)."
            )
        )
    }

    suspend fun updateProfilePhoto(
        photoData: String?,
        idUsuarioOverride: String? = null,
        currentProfileOverride: UserProfile? = null
    ): Result<ProfileUpdateResult> {
        val current = currentProfileOverride ?: sessionPreferences?.getCurrentSession()?.profile
            ?: return Result.failure(IllegalStateException("Sesión no disponible. Inicia sesión nuevamente."))
        val idUsuario = (idUsuarioOverride ?: current.id.ifBlank { current.userId }).trim()
        if (idUsuario.isBlank()) {
            return Result.failure(IllegalStateException("Sesión no disponible. Inicia sesión nuevamente."))
        }

        val cleanPhoto = photoData?.trim().orEmpty()
        val now = System.currentTimeMillis()
        val updatedLocal = current.copy(
            photoUrl = cleanPhoto,
            updatedAtMillis = now
        )

        persistProfilePhotoLocally(updatedLocal, cleanPhoto)
        sessionPreferences?.updateProfile(updatedLocal)
        localStore?.updateAccountProfileSnapshot(updatedLocal)
        if (updatedLocal.userRole == UserRole.PROFESOR) {
            syncProfessorFromProfile(updatedLocal)
            localStore?.saveProfessors(professorsFlow.value)
        }

        val request = if (updatedLocal.userRole == UserRole.PROFESOR) {
            UpdateUserApiRequest(
                rol = "Profesor",
                nombreCompleto = updatedLocal.displayName.ifBlank { "Profesor UPIICSA" },
                numEmpleado = updatedLocal.numeroEmpleado.ifBlank { updatedLocal.professorId },
                academia = updatedLocal.academia.ifBlank { "UPIICSA" },
                cubiculo = updatedLocal.cubiculo.ifBlank { "Por asignar" },
                materias = updatedLocal.materias,
                fotoPerfil = cleanPhoto
            )
        } else {
            UpdateUserApiRequest(
                rol = "Alumno",
                nombreCompleto = updatedLocal.displayName.ifBlank { "Alumno UPIICSA" },
                boleta = updatedLocal.boleta.takeIf { it.isNotBlank() },
                carrera = updatedLocal.carrera.ifBlank { "UPIICSA" },
                semestre = updatedLocal.semestre.filter { it.isDigit() }.toIntOrNull() ?: 1,
                fotoPerfil = cleanPhoto
            )
        }

        val summary = if (cleanPhoto.isBlank()) {
            "Eliminación de foto de perfil"
        } else {
            "Actualización de foto de perfil"
        }

        if (!isDeviceOnline() && localStore != null) {
            markOffline()
            coalesceAndEnqueueProfileUpdate(idUsuario, request, summary)
            triggerRefresh()
            val offlineMsg = if (cleanPhoto.isBlank()) {
                "Foto eliminada localmente (Pendiente de sincronizar al reconectar)."
            } else {
                "Foto guardada localmente (Pendiente de sincronizar al reconectar)."
            }
            return Result.success(ProfileUpdateResult(profile = updatedLocal, message = offlineMsg))
        }

        return try {
            val response = api.updateUser(idUsuario = idUsuario, request = request)
            val body = response.body()
            val usuario = body?.usuario
            if (response.isSuccessful && body?.ok == true && usuario != null) {
                markOnline()
                val serverPhoto = usuario.resolvedPhotoUrl()
                val finalPhoto = if (cleanPhoto.isBlank()) "" else serverPhoto.ifBlank { cleanPhoto }
                val syncedProfile = updatedLocal.copy(
                    photoUrl = finalPhoto,
                    updatedAtMillis = System.currentTimeMillis()
                )
                persistProfilePhotoLocally(syncedProfile, finalPhoto)
                sessionPreferences?.updateProfile(syncedProfile)
                localStore?.updateAccountProfileSnapshot(syncedProfile)
                if (syncedProfile.userRole == UserRole.PROFESOR) {
                    syncProfessorFromProfile(syncedProfile)
                    localStore?.saveProfessors(professorsFlow.value)
                }
                triggerRefresh()
                val okMsg = if (cleanPhoto.isBlank()) {
                    "Foto de perfil eliminada correctamente."
                } else {
                    "Foto de perfil actualizada correctamente."
                }
                Result.success(ProfileUpdateResult(profile = syncedProfile, message = okMsg))
            } else {
                // Local Room photo is already saved so UI stays resilient even if backend rejects photo field
                Log.w(TAG, "Backend did not persist foto_perfil (HTTP ${response.code()}); kept local Room copy.")
                triggerRefresh()
                val fallbackMsg = if (cleanPhoto.isBlank()) {
                    "Foto de perfil eliminada en este dispositivo."
                } else {
                    "Foto guardada en este dispositivo."
                }
                Result.success(ProfileUpdateResult(profile = updatedLocal, message = fallbackMsg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.e(TAG, "Network error updating profile photo; queued offline", e)
            if (localStore != null) {
                markOffline()
                coalesceAndEnqueueProfileUpdate(idUsuario, request, summary)
                triggerRefresh()
                val offlineMsg = if (cleanPhoto.isBlank()) {
                    "Foto eliminada localmente (Pendiente de sincronizar al reconectar)."
                } else {
                    "Foto guardada localmente (Pendiente de sincronizar al reconectar)."
                }
                Result.success(ProfileUpdateResult(profile = updatedLocal, message = offlineMsg))
            } else {
                Result.failure(
                    IllegalStateException("Sin conexión con el servidor Railway al guardar la foto.", e)
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error updating profile photo", e)
            triggerRefresh()
            Result.success(
                ProfileUpdateResult(
                    profile = updatedLocal,
                    message = if (cleanPhoto.isBlank()) {
                        "Foto de perfil eliminada en este dispositivo."
                    } else {
                        "Foto guardada en este dispositivo."
                    }
                )
            )
        }
    }

    private fun userPhotoKey(userId: String): String = "user:${userId.trim()}"

    private fun professorPhotoKey(numEmpleado: String): String = "prof:${numEmpleado.trim().uppercase()}"

    private suspend fun persistProfilePhotoLocally(profile: UserProfile, photoData: String) {
        val store = localStore ?: return
        val uid = profile.userId.ifBlank { profile.id }.trim()
        if (uid.isNotBlank()) {
            if (photoData.isBlank()) {
                store.deleteProfilePhoto(userPhotoKey(uid))
            } else {
                store.saveProfilePhoto(userPhotoKey(uid), photoData)
            }
        }
        if (profile.userRole == UserRole.PROFESOR) {
            val emp = profile.numeroEmpleado.ifBlank { profile.professorId }.trim()
            if (emp.isNotBlank()) {
                if (photoData.isBlank()) {
                    store.deleteProfilePhoto(professorPhotoKey(emp))
                } else {
                    store.saveProfilePhoto(professorPhotoKey(emp), photoData)
                }
            }
        }
    }

    private suspend fun resolveProfilePhoto(profile: UserProfile): String {
        val fromServer = profile.photoUrl.trim()
        if (fromServer.isNotBlank()) {
            persistProfilePhotoLocally(profile, fromServer)
            return fromServer
        }
        val store = localStore ?: return ""
        val uid = profile.userId.ifBlank { profile.id }.trim()
        if (uid.isNotBlank()) {
            store.getProfilePhoto(userPhotoKey(uid))?.let { return it }
        }
        if (profile.userRole == UserRole.PROFESOR) {
            val emp = profile.numeroEmpleado.ifBlank { profile.professorId }.trim()
            if (emp.isNotBlank()) {
                store.getProfilePhoto(professorPhotoKey(emp))?.let { return it }
            }
        }
        return ""
    }

    private suspend fun enrichProfessorPhoto(prof: Professor): Professor {
        val store = localStore ?: return prof
        val emp = prof.employeeNumber.ifBlank { prof.id }.trim()
        val serverPhoto = prof.photoUrl.trim()
        if (serverPhoto.isNotBlank()) {
            if (emp.isNotBlank()) {
                store.saveProfilePhoto(professorPhotoKey(emp), serverPhoto)
            }
            if (prof.ownerUid.isNotBlank()) {
                store.saveProfilePhoto(userPhotoKey(prof.ownerUid), serverPhoto)
            }
            return prof
        }
        val localPhoto = (if (emp.isNotBlank()) store.getProfilePhoto(professorPhotoKey(emp)) else null)
            ?: (if (prof.ownerUid.isNotBlank()) store.getProfilePhoto(userPhotoKey(prof.ownerUid)) else null)
        return if (!localPhoto.isNullOrBlank()) prof.copy(photoUrl = localPhoto) else prof
    }

    private suspend fun coalesceAndEnqueueProfileUpdate(
        idUsuario: String,
        request: UpdateUserApiRequest,
        summary: String
    ) {
        val store = localStore ?: return
        val now = System.currentTimeMillis()
        val payloadJson = updateProfilePayloadAdapter.toJson(
            UpdateProfileQueuePayload(idUsuario = idUsuario, request = request)
        )
        val existing = store.findPendingAction(SyncActionType.UPDATE_USER_PROFILE, idUsuario)
        if (existing != null) {
            store.updateAction(
                existing.copy(
                    payloadJson = payloadJson,
                    displaySummary = summary,
                    updatedAtMillis = now
                )
            )
        } else {
            store.enqueueAction(
                PendingSyncActionEntity(
                    actionType = SyncActionType.UPDATE_USER_PROFILE,
                    ownerUserId = idUsuario,
                    entityKey = idUsuario,
                    payloadJson = payloadJson,
                    displaySummary = summary,
                    status = SyncState.PENDING.wireValue,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
    }

    fun observeProfessors(): Flow<List<Professor>> = pollingFlow {
        if (!isDeviceOnline() && localStore != null) {
            markOffline()
            return@pollingFlow loadCachedProfessorsMerged()
        }
        try {
            val response = api.getProfesores()
            if (!response.isSuccessful) {
                val cached = loadCachedProfessorsMerged()
                if (cached.isNotEmpty()) return@pollingFlow cached
                throw IllegalStateException(
                    ApiClient.extractErrorMessage(response, "No se pudieron cargar los profesores.")
                )
            }
            val body = response.body()
            if (body == null || !body.ok) {
                val cached = loadCachedProfessorsMerged()
                if (cached.isNotEmpty()) return@pollingFlow cached
                throw IllegalStateException(
                    body?.message ?: body?.error ?: "El servidor no devolvió profesores válidos."
                )
            }
            markOnline()
            val fromServer = body.profesores.mapNotNull { it.toProfessor() }
            val merged = mergeProfessorsWithSession(fromServer)
            professorsFlow.value = merged
            localStore?.saveProfessors(merged)
            merged
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            markOffline()
            val cached = loadCachedProfessorsMerged()
            if (localStore != null || cached.isNotEmpty()) {
                return@pollingFlow cached
            }
            throw IllegalStateException(
                "Sin conexión con el servidor Railway al consultar profesores.",
                e
            )
        }
    }

    private suspend fun loadCachedProfessorsMerged(): List<Professor> {
        val base = professorsFlow.value.ifEmpty {
            localStore?.getCachedProfessors().orEmpty()
        }
        val merged = mergeProfessorsWithSession(base)
        if (merged.isNotEmpty()) {
            professorsFlow.value = merged
        }
        return merged
    }

    fun observeSlotsForProfessor(professorId: String): Flow<List<ScheduleSlot>> = pollingFlow {
        val numEmpleado = professorId.trim()
        if (!isDeviceOnline() && localStore != null) {
            markOffline()
            return@pollingFlow localStore.getCachedSlotsForProfessor(numEmpleado)
                .sortedWith(compareBy({ dayRank(it.dayOfWeek) }, { it.slotOrder }))
        }
        try {
            val response = api.getProfessorHorarios(numEmpleado)
            if (!response.isSuccessful) {
                if (response.code() == 404) {
                    val sessionProfile = sessionPreferences?.getCurrentSession()?.profile
                        ?.takeIf {
                            it.userRole == UserRole.PROFESOR &&
                                (it.numeroEmpleado.equals(numEmpleado, ignoreCase = true) ||
                                    it.professorId.equals(numEmpleado, ignoreCase = true))
                        }
                    if (sessionProfile != null) {
                        syncProfessorFromProfile(sessionProfile)
                        return@pollingFlow localStore?.getCachedSlotsForProfessor(numEmpleado)
                            ?.filter { it.syncStatus == SyncState.PENDING.wireValue }
                            ?.sortedWith(compareBy({ dayRank(it.dayOfWeek) }, { it.slotOrder }))
                            ?: emptyList()
                    }
                }
                if (localStore != null) {
                    val cached = localStore.getCachedSlotsForProfessor(numEmpleado)
                    if (cached.isNotEmpty()) {
                        return@pollingFlow cached.sortedWith(compareBy({ dayRank(it.dayOfWeek) }, { it.slotOrder }))
                    }
                }
                throw IllegalStateException(
                    ApiClient.extractErrorMessage(
                        response,
                        "No se pudieron obtener los horarios de $numEmpleado"
                    )
                )
            }
            val body = response.body()
                ?: throw IllegalStateException("Respuesta vacía del servidor al consultar horarios.")
            if (!body.ok) {
                throw IllegalStateException(
                    body.message ?: body.error ?: "El servidor no devolvió horarios válidos."
                )
            }
            markOnline()
            val professorFromServer = body.profesor?.toProfessor(extraMaterias = body.materias)
            val resolvedProfessor = mergeProfessorDetailIntoFlow(
                numEmpleado = numEmpleado,
                serverProfessor = professorFromServer,
                extraMaterias = body.materias
            )
            val serverSlots = body.horarios
                .map { dto -> dto.toScheduleSlot(requestedNumEmpleado = numEmpleado, professor = resolvedProfessor) }
            if (localStore != null) {
                localStore.saveSlotsFromServer(numEmpleado, serverSlots)
                filterOutPendingDeletes(numEmpleado, localStore.getCachedSlotsForProfessor(numEmpleado))
                    .sortedWith(compareBy({ dayRank(it.dayOfWeek) }, { it.slotOrder }))
            } else {
                serverSlots.sortedWith(compareBy({ dayRank(it.dayOfWeek) }, { it.slotOrder }))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            markOffline()
            if (localStore != null) {
                return@pollingFlow localStore.getCachedSlotsForProfessor(numEmpleado)
                    .sortedWith(compareBy({ dayRank(it.dayOfWeek) }, { it.slotOrder }))
            }
            throw IllegalStateException(
                "Sin conexión con el servidor Railway al consultar horarios.",
                e
            )
        }
    }

    private suspend fun filterOutPendingDeletes(
        professorId: String,
        slots: List<ScheduleSlot>
    ): List<ScheduleSlot> {
        val store = localStore ?: return slots
        val deletedIds = store.getPendingActions()
            .filter { it.actionType == SyncActionType.DELETE_HORARIO }
            .mapNotNull { action ->
                try {
                    deleteHorarioPayloadAdapter.fromJson(action.payloadJson)
                } catch (_: Exception) {
                    null
                }
            }
            .filter { it.professorId.equals(professorId, ignoreCase = true) }
            .map { it.idBloque.toString() }
            .toSet()
        return if (deletedIds.isEmpty()) slots else slots.filterNot { it.id in deletedIds }
    }

    fun observeStudentAdvisories(
        uid: String,
        boletaOverride: String? = null
    ): Flow<List<AdvisoryRequest>> = pollingFlow {
        val boleta = boletaOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: sessionPreferences?.getCurrentSession()?.profile?.boleta.orEmpty().trim()
        if (boleta.isBlank()) {
            return@pollingFlow sessionAdvisoriesFlow.value
                .filter { it.studentId == uid || uid.isBlank() }
                .sortedByDescending { it.createdAtMillis }
        }
        val scopeKey = "student:$boleta"
        if (!isDeviceOnline() && localStore != null) {
            markOffline()
            val cached = localStore.getCachedAdvisories(scopeKey)
                .sortedByDescending { it.createdAtMillis }
            sessionAdvisoriesFlow.value = cached
            return@pollingFlow cached
        }
        try {
            val response = api.getAdvisories(boleta = boleta)
            if (!response.isSuccessful) {
                if (localStore != null) {
                    val cached = localStore.getCachedAdvisories(scopeKey)
                        .sortedByDescending { it.createdAtMillis }
                    if (cached.isNotEmpty()) {
                        sessionAdvisoriesFlow.value = cached
                        return@pollingFlow cached
                    }
                }
                throw IllegalStateException(
                    ApiClient.extractErrorMessage(response, "No se pudo cargar tu historial de asesorías.")
                )
            }
            val body = response.body()
                ?: throw IllegalStateException("Respuesta vacía al consultar asesorías.")
            if (!body.ok) {
                throw IllegalStateException(
                    body.message ?: body.error ?: "No se pudieron obtener tus asesorías."
                )
            }
            markOnline()
            val mapped = body.asesorias
                .map { it.toAdvisoryRequestFromServer(professorsFlow.value) }
                .sortedByDescending { it.createdAtMillis }
            val result = if (localStore != null) {
                localStore.saveAdvisoriesFromServer(scopeKey, mapped)
                localStore.getCachedAdvisories(scopeKey).sortedByDescending { it.createdAtMillis }
            } else {
                mapped
            }
            sessionAdvisoriesFlow.value = result
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            markOffline()
            if (localStore != null) {
                val cached = localStore.getCachedAdvisories(scopeKey)
                    .sortedByDescending { it.createdAtMillis }
                sessionAdvisoriesFlow.value = cached
                return@pollingFlow cached
            }
            throw IllegalStateException(
                "Sin conexión con el servidor Railway al consultar tus asesorías.",
                e
            )
        }
    }

    fun observeProfessorAdvisories(professorId: String): Flow<List<AdvisoryRequest>> = pollingFlow {
        val numEmpleado = professorId.trim()
        if (numEmpleado.isBlank()) {
            return@pollingFlow emptyList()
        }
        val scopeKey = "prof:$numEmpleado"
        if (!isDeviceOnline() && localStore != null) {
            markOffline()
            val cached = localStore.getCachedAdvisories(scopeKey)
                .sortedByDescending { it.createdAtMillis }
            sessionAdvisoriesFlow.value = cached
            return@pollingFlow cached
        }
        try {
            val response = api.getAdvisories(numEmpleado = numEmpleado)
            if (!response.isSuccessful) {
                if (localStore != null) {
                    val cached = localStore.getCachedAdvisories(scopeKey)
                        .sortedByDescending { it.createdAtMillis }
                    if (cached.isNotEmpty()) {
                        sessionAdvisoriesFlow.value = cached
                        return@pollingFlow cached
                    }
                }
                throw IllegalStateException(
                    ApiClient.extractErrorMessage(response, "No se pudieron cargar las solicitudes recibidas.")
                )
            }
            val body = response.body()
                ?: throw IllegalStateException("Respuesta vacía al consultar solicitudes.")
            if (!body.ok) {
                throw IllegalStateException(
                    body.message ?: body.error ?: "No se pudieron obtener las solicitudes recibidas."
                )
            }
            markOnline()
            val mapped = body.asesorias
                .map { it.toAdvisoryRequestFromServer(professorsFlow.value) }
                .sortedByDescending { it.createdAtMillis }
            val result = if (localStore != null) {
                localStore.saveAdvisoriesFromServer(scopeKey, mapped)
                localStore.getCachedAdvisories(scopeKey).sortedByDescending { it.createdAtMillis }
            } else {
                mapped
            }
            sessionAdvisoriesFlow.value = result
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            markOffline()
            if (localStore != null) {
                val cached = localStore.getCachedAdvisories(scopeKey)
                    .sortedByDescending { it.createdAtMillis }
                sessionAdvisoriesFlow.value = cached
                return@pollingFlow cached
            }
            throw IllegalStateException(
                "Sin conexión con el servidor Railway al consultar solicitudes.",
                e
            )
        }
    }

    fun observeNotifications(idUsuario: String): Flow<List<AppNotification>> = pollingFlow {
        val cleanId = idUsuario.trim()
        if (cleanId.isBlank()) return@pollingFlow emptyList()
        if (!isDeviceOnline() && localStore != null) {
            return@pollingFlow localStore.getCachedNotifications(cleanId)
        }
        try {
            val response = api.getNotificaciones(cleanId)
            if (!response.isSuccessful) {
                return@pollingFlow localStore?.getCachedNotifications(cleanId) ?: emptyList()
            }
            val body = response.body() ?: return@pollingFlow localStore?.getCachedNotifications(cleanId) ?: emptyList()
            if (!body.ok) return@pollingFlow localStore?.getCachedNotifications(cleanId) ?: emptyList()
            val mapped = body.notificaciones.map { it.toAppNotification() }
            localStore?.saveNotifications(cleanId, mapped)
            mapped
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            localStore?.getCachedNotifications(cleanId) ?: emptyList()
        }
    }

    suspend fun bookAdvisorySlot(
        slot: ScheduleSlot,
        topic: String,
        studentName: String,
        studentEmail: String,
        studentId: String = "",
        studentBoleta: String = "",
        studentCarrera: String = "",
        studentSemestre: String = "",
        subjectId: Int = 0,
        subjectName: String = "",
        dateIsoOverride: String? = null
    ): Result<AdvisoryRequest> {
        val cleanTopic = topic.trim()
        if (cleanTopic.length < 5) {
            return Result.failure(InvalidTopicException())
        }
        val idBloque = slot.blockId.takeIf { it > 0 } ?: slot.id.toIntOrNull()
        if (idBloque == null || idBloque <= 0) {
            return Result.failure(IllegalArgumentException("Bloque horario inválido (id_bloque faltante)."))
        }
        val cleanBoleta = studentBoleta.trim()
        if (!isValidBoleta(cleanBoleta)) {
            return Result.failure(
                IllegalArgumentException("Se requiere una boleta válida de 10 dígitos para agendar asesoría.")
            )
        }

        // RN-03 client pre-check against current session advisories
        val overlap = sessionAdvisoriesFlow.value.firstOrNull { adv ->
            (studentId.isBlank() || adv.studentId == studentId || adv.studentBoleta == cleanBoleta) &&
                adv.isActive &&
                adv.dayOfWeek == slot.dayOfWeek &&
                adv.timeSlot == slot.timeSlot
        }
        if (overlap != null) {
            return Result.failure(
                ScheduleOverlapException(
                    "Empalme detectado (RN-03): ya tienes una asesoría de ${overlap.subject} el ${slot.dayLabel} de ${slot.timeSlot}."
                )
            )
        }

        val cleanOverrideDate = dateIsoOverride?.trim()?.takeIf {
            ScheduleTimeUtils.isIsoDateMatchingDayOfWeek(it, slot.dayOfWeek)
        }
        val fechaAsesoria = cleanOverrideDate ?: ScheduleTimeUtils.computeNextSlotDateIso(
            dayOfWeek = slot.dayOfWeek,
            timeSlot = slot.timeSlot
        )
        val scheduledStartMillis = ScheduleTimeUtils.computeSlotStartMillisForDate(
            dateIso = fechaAsesoria,
            timeSlot = slot.timeSlot
        ) ?: ScheduleTimeUtils.computeNextSlotStartMillis(
            dayOfWeek = slot.dayOfWeek,
            timeSlot = slot.timeSlot
        )
        val horaAsesoria = slot.startTimeRaw.ifBlank {
            val (h, m) = ScheduleTimeUtils.parseStartHourMinute(slot.timeSlot)
            "%02d:%02d:00".format(h, m)
        }

        val matchedProf = professorsFlow.value.firstOrNull {
            it.id.equals(slot.professorId, ignoreCase = true) ||
                it.employeeNumber.equals(slot.professorId, ignoreCase = true)
        }
        val resolvedSubjectId = subjectId.takeIf { it > 0 }
            ?: slot.subjectId.takeIf { it > 0 }
            ?: matchedProf?.subjectCatalog?.firstOrNull { it.id > 0 }?.id
            ?: 1
        val resolvedSubjectName = subjectName.trim().ifBlank {
            matchedProf?.subjectCatalog?.firstOrNull { it.id == resolvedSubjectId }?.name
                ?: slot.subject.ifBlank { matchedProf?.subjects?.firstOrNull().orEmpty() }
        }

        val request = CreateAdvisoryApiRequest(
            boletaAlumno = cleanBoleta,
            numEmpleadoProfesor = slot.professorId,
            idMateria = resolvedSubjectId,
            idBloque = idBloque,
            fechaAsesoria = fechaAsesoria,
            horaAsesoria = horaAsesoria,
            motivoDuda = cleanTopic.take(500)
        )

        if (!isDeviceOnline() && localStore != null) {
            return queueAdvisoryOffline(
                slot = slot,
                request = request,
                studentId = studentId,
                studentName = studentName,
                studentBoleta = cleanBoleta,
                studentCarrera = studentCarrera,
                studentSemestre = studentSemestre,
                studentEmail = studentEmail,
                resolvedSubjectName = resolvedSubjectName,
                cleanTopic = cleanTopic,
                scheduledStartMillis = scheduledStartMillis
            )
        }

        return try {
            val response = api.createAdvisory(request)
            if (response.code() == 409) {
                return Result.failure(
                    SlotAlreadyBookedException(
                        ApiClient.extractErrorMessage(response, "Horario no disponible, acaba de ser reservado")
                    )
                )
            }
            if (!response.isSuccessful) {
                val errMsg = ApiClient.extractErrorMessage(response, "No se pudo completar la solicitud")
                if (errMsg.contains("reservado", ignoreCase = true) ||
                    errMsg.contains("no disponible", ignoreCase = true) ||
                    errMsg.contains("ocupado", ignoreCase = true)
                ) {
                    return Result.failure(SlotAlreadyBookedException(errMsg))
                }
                return Result.failure(IllegalStateException(errMsg))
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía al agendar asesoría."))
            if (!body.ok) {
                return Result.failure(
                    IllegalStateException(body.message ?: body.error ?: "No se pudo registrar la asesoría.")
                )
            }
            markOnline()
            val created = body.asesoria?.toAdvisoryRequest(
                slot = slot,
                studentId = studentId,
                studentName = studentName.trim().take(80).ifBlank { "Alumno UPIICSA" },
                studentBoleta = cleanBoleta,
                studentCarrera = studentCarrera.trim().take(80),
                studentSemestre = studentSemestre.trim().take(20),
                studentEmail = studentEmail.trim().take(120),
                fallbackSubject = resolvedSubjectName,
                fallbackTopic = cleanTopic.take(500),
                scheduledStartMillis = scheduledStartMillis
            ) ?: AdvisoryRequest(
                id = System.currentTimeMillis().toString(),
                studentId = studentId,
                studentName = studentName.trim().take(80).ifBlank { "Alumno UPIICSA" },
                studentBoleta = cleanBoleta,
                studentCarrera = studentCarrera.trim().take(80),
                studentSemestre = studentSemestre.trim().take(20),
                studentEmail = studentEmail.trim().take(120),
                professorId = slot.professorId,
                professorName = slot.professorName,
                subject = resolvedSubjectName,
                cubiculo = slot.cubiculo,
                dayOfWeek = slot.dayOfWeek,
                dayLabel = slot.dayLabel,
                timeSlot = slot.timeSlot,
                slotId = idBloque.toString(),
                topic = cleanTopic.take(500),
                scheduledStartMillis = scheduledStartMillis,
                status = "Pendiente",
                createdAtMillis = System.currentTimeMillis(),
                updatedAtMillis = System.currentTimeMillis()
            )

            sessionAdvisoriesFlow.value = listOf(created) + sessionAdvisoriesFlow.value
            localStore?.upsertLocalAdvisory("student:$cleanBoleta", created)
            triggerRefresh()
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (localStore != null) {
                queueAdvisoryOffline(
                    slot = slot,
                    request = request,
                    studentId = studentId,
                    studentName = studentName,
                    studentBoleta = cleanBoleta,
                    studentCarrera = studentCarrera,
                    studentSemestre = studentSemestre,
                    studentEmail = studentEmail,
                    resolvedSubjectName = resolvedSubjectName,
                    cleanTopic = cleanTopic,
                    scheduledStartMillis = scheduledStartMillis
                )
            } else {
                Result.failure(
                    IllegalStateException("Error de red al conectar con el servidor Railway.", e)
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun queueAdvisoryOffline(
        slot: ScheduleSlot,
        request: CreateAdvisoryApiRequest,
        studentId: String,
        studentName: String,
        studentBoleta: String,
        studentCarrera: String,
        studentSemestre: String,
        studentEmail: String,
        resolvedSubjectName: String,
        cleanTopic: String,
        scheduledStartMillis: Long
    ): Result<AdvisoryRequest> {
        markOffline()
        val now = System.currentTimeMillis()
        val localId = "offline-adv-$now-${tempIdCounter.getAndIncrement()}"
        val scopeKey = "student:$studentBoleta"
        val created = AdvisoryRequest(
            id = localId,
            studentId = studentId,
            studentName = studentName.trim().take(80).ifBlank { "Alumno UPIICSA" },
            studentBoleta = studentBoleta,
            studentCarrera = studentCarrera.trim().take(80),
            studentSemestre = studentSemestre.trim().take(20),
            studentEmail = studentEmail.trim().take(120),
            professorId = slot.professorId,
            professorName = slot.professorName,
            subject = resolvedSubjectName,
            cubiculo = slot.cubiculo,
            dayOfWeek = slot.dayOfWeek,
            dayLabel = slot.dayLabel,
            timeSlot = slot.timeSlot,
            slotId = slot.id,
            topic = cleanTopic.take(500),
            scheduledStartMillis = scheduledStartMillis,
            status = AdvisoryStatus.PENDIENTE.wireValue,
            createdAtMillis = now,
            updatedAtMillis = now,
            syncStatus = SyncState.PENDING.wireValue
        )
        sessionAdvisoriesFlow.value = listOf(created) + sessionAdvisoriesFlow.value
        localStore?.upsertLocalAdvisory(scopeKey, created)
        localStore?.upsertLocalSlot(
            slot.professorId,
            slot.copy(
                status = SlotStatus.OCUPADO.wireValue,
                bookedByUid = studentId,
                advisoryId = localId,
                updatedAtMillis = now,
                syncStatus = SyncState.PENDING.wireValue
            )
        )
        val payloadJson = createAdvisoryPayloadAdapter.toJson(
            CreateAdvisoryQueuePayload(
                scopeKey = scopeKey,
                localAdvisoryId = localId,
                professorId = slot.professorId,
                slotId = slot.id,
                request = request
            )
        )
        localStore?.enqueueAction(
            PendingSyncActionEntity(
                actionType = SyncActionType.CREATE_ADVISORY,
                ownerUserId = studentId.ifBlank { studentBoleta },
                entityKey = localId,
                payloadJson = payloadJson,
                displaySummary = "Solicitar asesoría ($resolvedSubjectName · ${slot.dayLabel} ${slot.timeSlot})",
                status = SyncState.PENDING.wireValue,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        triggerRefresh()
        return Result.success(created)
    }

    suspend fun cancelAdvisory(
        advisory: AdvisoryRequest,
        nowMillis: Long = System.currentTimeMillis(),
        actionUserIdOverride: String? = null
    ): Result<Unit> {
        if (advisory.id.isBlank()) {
            return Result.failure(IllegalArgumentException("ID de asesoría inválido."))
        }
        val eligibility = ScheduleTimeUtils.evaluateCancellationEligibility(advisory, nowMillis)
        if (eligibility is CancellationEligibility.TooClose) {
            return Result.failure(CancellationWindowException(eligibility.reason))
        }
        return updateAdvisoryStatusRemote(
            advisory = advisory,
            estadoAsesoria = "Cancelada",
            motivoRechazo = null,
            actionUserIdOverride = actionUserIdOverride
        )
    }

    suspend fun updateProfessorMetadata(
        professorId: String,
        name: String,
        subject: String = "",
        department: String,
        cubiculo: String,
        idUsuarioOverride: String? = null,
        existingMaterias: List<String> = emptyList(),
        materiasOverride: List<String>? = null
    ): Result<ProfileUpdateResult> {
        val mergedMaterias = if (materiasOverride != null) {
            materiasOverride
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals("Sin materias asignadas", ignoreCase = true) }
                .distinct()
        } else {
            buildList {
                val cleanSubject = subject.trim()
                if (cleanSubject.isNotEmpty()) add(cleanSubject)
                existingMaterias.forEach { item ->
                    val clean = item.trim()
                    if (clean.isNotEmpty() && !contains(clean)) add(clean)
                }
            }
        }
        return updateProfessorProfile(
            displayName = name,
            academia = department,
            cubiculo = cubiculo,
            materias = mergedMaterias,
            idUsuarioOverride = idUsuarioOverride,
            numEmpleadoOverride = professorId
        )
    }

    suspend fun upsertProfessorSlots(
        professor: Professor,
        dayCodes: List<String>,
        startTime: String,
        endTime: String,
        status: SlotStatus,
        blockReason: String? = null,
        existingSlots: List<ScheduleSlot> = emptyList()
    ): Result<String> {
        val numEmpleado = professor.employeeNumber.ifBlank { professor.id }.trim()
        if (numEmpleado.isBlank()) {
            return Result.failure(IllegalArgumentException("Número de empleado no disponible."))
        }
        val cleanDays = dayCodes.map { it.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
        if (cleanDays.isEmpty()) {
            return Result.failure(IllegalArgumentException("Selecciona al menos un día de la semana."))
        }
        val startMinutes = ScheduleTimeUtils.parseTimeToMinutes(startTime)
            ?: return Result.failure(IllegalArgumentException("Ingresa una hora de inicio válida en formato HH:MM (ej. 14:00)."))
        val endMinutes = ScheduleTimeUtils.parseTimeToMinutes(endTime)
            ?: return Result.failure(IllegalArgumentException("Ingresa una hora de fin válida en formato HH:MM (ej. 16:00)."))
        if (endMinutes <= startMinutes) {
            return Result.failure(IllegalArgumentException("La hora de fin debe ser mayor que la hora de inicio."))
        }
        val cleanReason = blockReason?.trim()?.takeIf { it.isNotEmpty() }
        if (status == SlotStatus.INHABILITADO && cleanReason == null) {
            return Result.failure(
                IllegalArgumentException("Ingresa el motivo de bloqueo para marcar el horario como Inhabilitado.")
            )
        }

        val combinedExisting = if (localStore != null && existingSlots.isEmpty()) {
            localStore.getCachedSlotsForProfessor(numEmpleado)
        } else {
            existingSlots
        }

        for (dayCode in cleanDays) {
            val conflict = ScheduleTimeUtils.findOverlappingSlot(
                dayOfWeek = dayCode,
                startMinutes = startMinutes,
                endMinutes = endMinutes,
                existingSlots = combinedExisting
            )
            if (conflict != null) {
                val rangeLabel = "${ScheduleTimeUtils.formatMinutesToShort(startMinutes)} - ${ScheduleTimeUtils.formatMinutesToShort(endMinutes)}"
                return Result.failure(
                    ScheduleOverlapException(
                        "El horario $rangeLabel del ${dayLabelForCode(dayCode)} se traslapa con otro existente (${conflict.timeSlot})."
                    )
                )
            }
        }

        val dayNames = cleanDays.map { dayLabelForCode(it) }
        val startSql = ScheduleTimeUtils.formatMinutesToSql(startMinutes)
        val endSql = ScheduleTimeUtils.formatMinutesToSql(endMinutes)
        val backendStatus = toBackendBlockStatus(status)
        val effectiveReason = if (status == SlotStatus.INHABILITADO) cleanReason else null

        if (!isDeviceOnline() && localStore != null) {
            return queueCreateSlotsOffline(
                professor = professor,
                numEmpleado = numEmpleado,
                cleanDays = cleanDays,
                startMinutes = startMinutes,
                endMinutes = endMinutes,
                startSql = startSql,
                endSql = endSql,
                status = status,
                backendStatus = backendStatus,
                effectiveReason = effectiveReason
            )
        }

        return try {
            val response = api.createProfessorHorarios(
                numEmpleado = numEmpleado,
                request = CreateHorariosApiRequest(
                    dias = dayNames,
                    diaSemana = if (dayNames.size == 1) dayNames.first() else null,
                    horaInicio = startSql,
                    horaFin = endSql,
                    estadoBloque = backendStatus,
                    motivoBloqueo = effectiveReason
                )
            )
            if (!response.isSuccessful) {
                triggerRefresh()
                val errMsg = ApiClient.extractErrorMessage(
                    response,
                    if (response.code() == 409) {
                        "El horario se traslapa con otro bloque existente."
                    } else {
                        "No se pudo guardar el horario."
                    }
                )
                return Result.failure(
                    if (response.code() == 409) ScheduleOverlapException(errMsg)
                    else IllegalStateException(errMsg)
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor al subir horarios."))
            if (!body.ok) {
                triggerRefresh()
                return Result.failure(
                    IllegalStateException(body.message ?: body.error ?: "No se pudo guardar el horario.")
                )
            }
            markOnline()
            triggerRefresh()
            Result.success(
                body.message?.takeIf { it.isNotBlank() }
                    ?: "Horario publicado correctamente (${dayNames.joinToString(", ")})."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (localStore != null) {
                queueCreateSlotsOffline(
                    professor = professor,
                    numEmpleado = numEmpleado,
                    cleanDays = cleanDays,
                    startMinutes = startMinutes,
                    endMinutes = endMinutes,
                    startSql = startSql,
                    endSql = endSql,
                    status = status,
                    backendStatus = backendStatus,
                    effectiveReason = effectiveReason
                )
            } else {
                Result.failure(
                    IllegalStateException("No se pudo conectar con el servidor Railway. Verifica tu conexión a internet.", e)
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun queueCreateSlotsOffline(
        professor: Professor,
        numEmpleado: String,
        cleanDays: List<String>,
        startMinutes: Int,
        endMinutes: Int,
        startSql: String,
        endSql: String,
        status: SlotStatus,
        backendStatus: String,
        effectiveReason: String?
    ): Result<String> {
        markOffline()
        val now = System.currentTimeMillis()
        val startShort = ScheduleTimeUtils.formatMinutesToShort(startMinutes)
        val endShort = ScheduleTimeUtils.formatMinutesToShort(endMinutes)
        val timeRange = "$startShort - $endShort"
        val ownerUserId = sessionPreferences?.getCurrentSession()?.profile?.userId ?: professor.ownerUid

        val dayLabels = mutableListOf<String>()
        cleanDays.forEach { dayCode ->
            val dayLabel = dayLabelForCode(dayCode)
            dayLabels.add(dayLabel)
            val tempBlockId = -((now % 1_000_000L).toInt() + tempIdCounter.getAndIncrement())
            val tempIdStr = tempBlockId.toString()
            val localSlot = ScheduleSlot(
                id = tempIdStr,
                blockId = tempBlockId,
                professorId = numEmpleado,
                professorName = professor.name,
                subject = professor.subjects.firstOrNull() ?: professor.subject,
                subjectId = professor.subjectId,
                cubiculo = professor.cubiculo,
                dayOfWeek = dayCode,
                dayLabel = dayLabel,
                timeSlot = timeRange,
                startTimeRaw = startSql,
                endTimeRaw = endSql,
                slotOrder = startMinutes.toLong(),
                status = status.wireValue,
                blockReason = effectiveReason,
                updatedAtMillis = now,
                syncStatus = SyncState.PENDING.wireValue
            )
            localStore?.upsertLocalSlot(numEmpleado, localSlot)
            val req = CreateHorariosApiRequest(
                dias = listOf(dayLabel),
                diaSemana = dayLabel,
                horaInicio = startSql,
                horaFin = endSql,
                estadoBloque = backendStatus,
                motivoBloqueo = effectiveReason
            )
            val payloadJson = createHorariosPayloadAdapter.toJson(
                CreateHorariosQueuePayload(
                    numEmpleado = numEmpleado,
                    tempSlotId = tempIdStr,
                    request = req
                )
            )
            localStore?.enqueueAction(
                PendingSyncActionEntity(
                    actionType = SyncActionType.CREATE_HORARIOS,
                    ownerUserId = ownerUserId,
                    entityKey = tempIdStr,
                    payloadJson = payloadJson,
                    displaySummary = "Publicar horario $dayLabel ($timeRange)",
                    status = SyncState.PENDING.wireValue,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
        triggerRefresh()
        return Result.success(
            "Horario guardado localmente como Pendiente (${dayLabels.joinToString(", ")}). Se sincronizará al reconectar."
        )
    }

    suspend fun updateSlotAsProfessor(
        slot: ScheduleSlot,
        dayCode: String,
        startTime: String,
        endTime: String,
        newStatus: SlotStatus,
        blockReason: String? = null,
        existingSlots: List<ScheduleSlot> = emptyList()
    ): Result<String> {
        val idBloque = slot.blockId.takeIf { it != 0 } ?: slot.id.toIntOrNull()
        if (idBloque == null || idBloque == 0) {
            return Result.failure(IllegalArgumentException("Bloque horario inválido (id_bloque faltante)."))
        }
        val cleanDay = dayCode.trim().uppercase().ifBlank { slot.dayOfWeek }
        val startMinutes = ScheduleTimeUtils.parseTimeToMinutes(startTime)
            ?: return Result.failure(IllegalArgumentException("Ingresa una hora de inicio válida en formato HH:MM."))
        val endMinutes = ScheduleTimeUtils.parseTimeToMinutes(endTime)
            ?: return Result.failure(IllegalArgumentException("Ingresa una hora de fin válida en formato HH:MM."))
        if (endMinutes <= startMinutes) {
            return Result.failure(IllegalArgumentException("La hora de fin debe ser mayor que la hora de inicio."))
        }
        val cleanReason = blockReason?.trim()?.takeIf { it.isNotEmpty() }
        if (newStatus == SlotStatus.INHABILITADO && cleanReason == null) {
            return Result.failure(
                IllegalArgumentException("Ingresa el motivo de bloqueo para marcar el bloque como Inhabilitado.")
            )
        }

        val conflict = ScheduleTimeUtils.findOverlappingSlot(
            dayOfWeek = cleanDay,
            startMinutes = startMinutes,
            endMinutes = endMinutes,
            existingSlots = existingSlots,
            excludeSlotId = slot.id,
            excludeBlockId = idBloque
        )
        if (conflict != null) {
            val rangeLabel = "${ScheduleTimeUtils.formatMinutesToShort(startMinutes)} - ${ScheduleTimeUtils.formatMinutesToShort(endMinutes)}"
            return Result.failure(
                ScheduleOverlapException(
                    "El horario $rangeLabel del ${dayLabelForCode(cleanDay)} se traslapa con otro existente (${conflict.timeSlot})."
                )
            )
        }

        val dayLabel = dayLabelForCode(cleanDay)
        val startSql = ScheduleTimeUtils.formatMinutesToSql(startMinutes)
        val endSql = ScheduleTimeUtils.formatMinutesToSql(endMinutes)
        val backendStatus = toBackendBlockStatus(newStatus)
        val effectiveReason = if (newStatus == SlotStatus.INHABILITADO) cleanReason else null
        val startShort = ScheduleTimeUtils.formatMinutesToShort(startMinutes)
        val endShort = ScheduleTimeUtils.formatMinutesToShort(endMinutes)
        val timeRange = "$startShort - $endShort"

        // If this slot was created offline and hasn't been assigned a server id_bloque yet
        if (idBloque < 0) {
            val now = System.currentTimeMillis()
            val updatedSlot = slot.copy(
                dayOfWeek = cleanDay,
                dayLabel = dayLabel,
                timeSlot = timeRange,
                startTimeRaw = startSql,
                endTimeRaw = endSql,
                slotOrder = startMinutes.toLong(),
                status = newStatus.wireValue,
                blockReason = effectiveReason,
                updatedAtMillis = now,
                syncStatus = SyncState.PENDING.wireValue
            )
            localStore?.upsertLocalSlot(slot.professorId, updatedSlot)
            val pendingCreate = localStore?.findPendingAction(SyncActionType.CREATE_HORARIOS, slot.id)
            if (pendingCreate != null) {
                val oldPayload = try {
                    createHorariosPayloadAdapter.fromJson(pendingCreate.payloadJson)
                } catch (_: Exception) {
                    null
                }
                if (oldPayload != null) {
                    val newPayload = oldPayload.copy(
                        request = CreateHorariosApiRequest(
                            dias = listOf(dayLabel),
                            diaSemana = dayLabel,
                            horaInicio = startSql,
                            horaFin = endSql,
                            estadoBloque = backendStatus,
                            motivoBloqueo = effectiveReason
                        )
                    )
                    localStore?.updateAction(
                        pendingCreate.copy(
                            payloadJson = createHorariosPayloadAdapter.toJson(newPayload),
                            displaySummary = "Publicar horario $dayLabel ($timeRange)",
                            updatedAtMillis = now
                        )
                    )
                }
            }
            triggerRefresh()
            return Result.success("Bloque local actualizado (Pendiente de sincronizar).")
        }

        val request = UpdateHorarioApiRequest(
            diaSemana = dayLabel,
            horaInicio = startSql,
            horaFin = endSql,
            estadoBloque = backendStatus,
            motivoBloqueo = effectiveReason
        )

        if (!isDeviceOnline() && localStore != null) {
            return queueUpdateSlotOffline(slot, cleanDay, dayLabel, timeRange, startSql, endSql, startMinutes, newStatus, effectiveReason, idBloque, request)
        }

        return try {
            val response = api.updateHorario(
                idBloque = idBloque,
                request = request
            )
            triggerRefresh()
            if (!response.isSuccessful) {
                val errMsg = ApiClient.extractErrorMessage(
                    response,
                    if (response.code() == 409) {
                        "El cambio se traslapa con otro bloque existente."
                    } else {
                        "No se pudo actualizar el bloque horario."
                    }
                )
                return Result.failure(
                    if (response.code() == 409) ScheduleOverlapException(errMsg)
                    else IllegalStateException(errMsg)
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor al actualizar el bloque."))
            if (!body.ok) {
                return Result.failure(
                    IllegalStateException(body.message ?: body.error ?: "No se pudo actualizar el bloque horario.")
                )
            }
            markOnline()
            Result.success(
                body.message?.takeIf { it.isNotBlank() }
                    ?: "Bloque actualizado correctamente."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (localStore != null) {
                queueUpdateSlotOffline(slot, cleanDay, dayLabel, timeRange, startSql, endSql, startMinutes, newStatus, effectiveReason, idBloque, request)
            } else {
                triggerRefresh()
                Result.failure(
                    IllegalStateException("Error de red al conectar con el servidor Railway.", e)
                )
            }
        } catch (e: Exception) {
            triggerRefresh()
            Result.failure(e)
        }
    }

    private suspend fun queueUpdateSlotOffline(
        slot: ScheduleSlot,
        cleanDay: String,
        dayLabel: String,
        timeRange: String,
        startSql: String,
        endSql: String,
        startMinutes: Int,
        newStatus: SlotStatus,
        effectiveReason: String?,
        idBloque: Int,
        request: UpdateHorarioApiRequest
    ): Result<String> {
        markOffline()
        val now = System.currentTimeMillis()
        val updatedSlot = slot.copy(
            dayOfWeek = cleanDay,
            dayLabel = dayLabel,
            timeSlot = timeRange,
            startTimeRaw = startSql,
            endTimeRaw = endSql,
            slotOrder = startMinutes.toLong(),
            status = newStatus.wireValue,
            blockReason = effectiveReason,
            updatedAtMillis = now,
            syncStatus = SyncState.PENDING.wireValue
        )
        localStore?.upsertLocalSlot(slot.professorId, updatedSlot)
        val payloadJson = updateHorarioPayloadAdapter.toJson(
            UpdateHorarioQueuePayload(
                professorId = slot.professorId,
                idBloque = idBloque,
                request = request
            )
        )
        val entityKey = idBloque.toString()
        val existing = localStore?.findPendingAction(SyncActionType.UPDATE_HORARIO, entityKey)
        if (existing != null) {
            localStore?.updateAction(
                existing.copy(
                    payloadJson = payloadJson,
                    displaySummary = "Editar horario $dayLabel ($timeRange)",
                    updatedAtMillis = now
                )
            )
        } else {
            val ownerUserId = sessionPreferences?.getCurrentSession()?.profile?.userId ?: slot.professorId
            localStore?.enqueueAction(
                PendingSyncActionEntity(
                    actionType = SyncActionType.UPDATE_HORARIO,
                    ownerUserId = ownerUserId,
                    entityKey = entityKey,
                    payloadJson = payloadJson,
                    displaySummary = "Editar horario $dayLabel ($timeRange)",
                    status = SyncState.PENDING.wireValue,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
        triggerRefresh()
        return Result.success("Cambio guardado localmente como Pendiente. Se sincronizará al reconectar.")
    }

    suspend fun deleteSlotAsProfessor(slot: ScheduleSlot): Result<String> {
        val idBloque = slot.blockId.takeIf { it != 0 } ?: slot.id.toIntOrNull()
        if (idBloque == null || idBloque == 0) {
            return Result.failure(IllegalArgumentException("Bloque horario inválido (id_bloque faltante)."))
        }
        if (idBloque < 0) {
            localStore?.deleteLocalSlot(slot.professorId, slot.id)
            localStore?.findPendingAction(SyncActionType.CREATE_HORARIOS, slot.id)?.let {
                localStore.deleteActionById(it.id)
            }
            triggerRefresh()
            return Result.success("Bloque local ${slot.dayLabel} ${slot.timeSlot} eliminado.")
        }
        if (!isDeviceOnline() && localStore != null) {
            return queueDeleteSlotOffline(slot, idBloque)
        }
        return try {
            val response = api.deleteHorario(idBloque)
            triggerRefresh()
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(response, "No se pudo eliminar el bloque horario.")
                    )
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía del servidor al eliminar el bloque."))
            if (!body.ok) {
                return Result.failure(
                    IllegalStateException(body.message ?: body.error ?: "No se pudo eliminar el bloque horario.")
                )
            }
            markOnline()
            localStore?.deleteLocalSlot(slot.professorId, slot.id)
            Result.success(
                body.message?.takeIf { it.isNotBlank() }
                    ?: "Bloque ${slot.dayLabel} ${slot.timeSlot} eliminado."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (localStore != null) {
                queueDeleteSlotOffline(slot, idBloque)
            } else {
                triggerRefresh()
                Result.failure(
                    IllegalStateException("Error de red al conectar con el servidor Railway.", e)
                )
            }
        } catch (e: Exception) {
            triggerRefresh()
            Result.failure(e)
        }
    }

    private suspend fun queueDeleteSlotOffline(slot: ScheduleSlot, idBloque: Int): Result<String> {
        markOffline()
        val now = System.currentTimeMillis()
        localStore?.deleteLocalSlot(slot.professorId, slot.id)
        localStore?.findPendingAction(SyncActionType.UPDATE_HORARIO, idBloque.toString())?.let {
            localStore.deleteActionById(it.id)
        }
        val payloadJson = deleteHorarioPayloadAdapter.toJson(
            DeleteHorarioQueuePayload(professorId = slot.professorId, idBloque = idBloque)
        )
        val ownerUserId = sessionPreferences?.getCurrentSession()?.profile?.userId ?: slot.professorId
        localStore?.enqueueAction(
            PendingSyncActionEntity(
                actionType = SyncActionType.DELETE_HORARIO,
                ownerUserId = ownerUserId,
                entityKey = idBloque.toString(),
                payloadJson = payloadJson,
                displaySummary = "Eliminar horario ${slot.dayLabel} (${slot.timeSlot})",
                status = SyncState.PENDING.wireValue,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        triggerRefresh()
        return Result.success("Eliminación guardada como Pendiente. Se sincronizará al reconectar.")
    }

    suspend fun respondToAdvisoryAsProfessor(
        advisory: AdvisoryRequest,
        approve: Boolean,
        rejectionReason: String? = null,
        actionUserIdOverride: String? = null
    ): Result<Unit> {
        val nextStatus = if (approve) "Agendada" else "Rechazada"
        val cleanReason = if (approve) {
            null
        } else {
            rejectionReason?.trim()?.takeIf { it.isNotEmpty() } ?: "Solicitud rechazada por el profesor"
        }
        return updateAdvisoryStatusRemote(
            advisory = advisory,
            estadoAsesoria = nextStatus,
            motivoRechazo = cleanReason,
            actionUserIdOverride = actionUserIdOverride
        )
    }

    suspend fun cancelConfirmedAdvisoryAsProfessor(
        advisory: AdvisoryRequest,
        actionUserIdOverride: String? = null
    ): Result<Unit> {
        return updateAdvisoryStatusRemote(
            advisory = advisory,
            estadoAsesoria = "Cancelada",
            motivoRechazo = null,
            actionUserIdOverride = actionUserIdOverride
        )
    }

    private suspend fun updateAdvisoryStatusRemote(
        advisory: AdvisoryRequest,
        estadoAsesoria: String,
        motivoRechazo: String? = null,
        actionUserIdOverride: String? = null
    ): Result<Unit> {
        val advisoryId = advisory.id.trim()
        if (advisoryId.isBlank()) {
            return Result.failure(IllegalArgumentException("ID de asesoría inválido."))
        }
        val sessionProfile = sessionPreferences?.getCurrentSession()?.profile
        val resolvedActionUserId = (actionUserIdOverride
            ?: sessionProfile?.let { it.id.ifBlank { it.userId } })
            ?.trim()
            ?.toLongOrNull()

        // If user cancels an offline-created advisory before it ever synced to server
        if (advisoryId.startsWith("offline-adv-")) {
            val now = System.currentTimeMillis()
            val pendingCreate = localStore?.findPendingAction(SyncActionType.CREATE_ADVISORY, advisoryId)
            val payload = pendingCreate?.let {
                try {
                    createAdvisoryPayloadAdapter.fromJson(it.payloadJson)
                } catch (_: Exception) {
                    null
                }
            }
            if (pendingCreate != null) {
                localStore?.deleteActionById(pendingCreate.id)
            }
            val scopeKey = payload?.scopeKey ?: resolveAdvisoryScopeKey(advisory, sessionProfile)
            val updated = advisory.copy(
                status = estadoAsesoria,
                updatedAtMillis = now,
                syncStatus = SyncState.SYNCED.wireValue
            )
            sessionAdvisoriesFlow.value = sessionAdvisoriesFlow.value.map {
                if (it.id == advisoryId) updated else it
            }
            if (scopeKey.isNotBlank()) {
                localStore?.upsertLocalAdvisory(scopeKey, updated)
            }
            if (payload != null && (estadoAsesoria == "Cancelada" || estadoAsesoria == "Rechazada")) {
                val cachedSlot = localStore?.getCachedSlotsForProfessor(payload.professorId)
                    ?.firstOrNull { it.id == payload.slotId }
                if (cachedSlot != null) {
                    localStore?.upsertLocalSlot(
                        payload.professorId,
                        cachedSlot.copy(
                            status = SlotStatus.DISPONIBLE.wireValue,
                            bookedByUid = "",
                            advisoryId = "",
                            updatedAtMillis = now,
                            syncStatus = SyncState.SYNCED.wireValue
                        )
                    )
                }
            }
            triggerRefresh()
            return Result.success(Unit)
        }

        val request = UpdateAdvisoryStatusApiRequest(
            estadoAsesoria = estadoAsesoria,
            motivoRechazo = motivoRechazo,
            idUsuarioAccion = resolvedActionUserId
        )

        if (!isDeviceOnline() && localStore != null) {
            return queueAdvisoryStatusOffline(advisory, sessionProfile, estadoAsesoria, request)
        }

        return try {
            val response = api.updateAdvisoryStatus(
                idAsesoria = advisoryId,
                request = request
            )
            if (!response.isSuccessful) {
                triggerRefresh()
                return Result.failure(
                    IllegalStateException(
                        ApiClient.extractErrorMessage(
                            response,
                            "No se pudo actualizar el estado de la asesoría."
                        )
                    )
                )
            }
            val body = response.body()
                ?: return Result.failure(IllegalStateException("Respuesta vacía al actualizar el estado."))
            if (!body.ok) {
                triggerRefresh()
                return Result.failure(
                    IllegalStateException(body.message ?: body.error ?: "No se pudo actualizar el estado.")
                )
            }

            markOnline()
            // Update local snapshot immediately and reload server advisories + professor slots
            sessionAdvisoriesFlow.value = sessionAdvisoriesFlow.value.map { current ->
                if (current.id == advisoryId) {
                    current.copy(
                        status = estadoAsesoria,
                        updatedAtMillis = System.currentTimeMillis(),
                        syncStatus = SyncState.SYNCED.wireValue
                    )
                } else {
                    current
                }
            }
            val scopeKey = resolveAdvisoryScopeKey(advisory, sessionProfile)
            if (scopeKey.isNotBlank()) {
                localStore?.upsertLocalAdvisory(
                    scopeKey,
                    advisory.copy(
                        status = estadoAsesoria,
                        updatedAtMillis = System.currentTimeMillis(),
                        syncStatus = SyncState.SYNCED.wireValue
                    )
                )
            }
            refreshAdvisoriesAndSlotsBestEffort(
                boleta = sessionProfile?.boleta?.takeIf { it.isNotBlank() } ?: advisory.studentBoleta.takeIf { it.isNotBlank() },
                numEmpleado = advisory.professorId.takeIf { it.isNotBlank() }
                    ?: sessionProfile?.numeroEmpleado?.takeIf { it.isNotBlank() },
                isProfessorSession = sessionProfile?.userRole == UserRole.PROFESOR
            )
            triggerRefresh()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (localStore != null) {
                queueAdvisoryStatusOffline(advisory, sessionProfile, estadoAsesoria, request)
            } else {
                Result.failure(
                    IllegalStateException("Error de red al conectar con el servidor Railway.", e)
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun queueAdvisoryStatusOffline(
        advisory: AdvisoryRequest,
        sessionProfile: UserProfile?,
        estadoAsesoria: String,
        request: UpdateAdvisoryStatusApiRequest
    ): Result<Unit> {
        markOffline()
        val now = System.currentTimeMillis()
        val advisoryId = advisory.id.trim()
        val scopeKey = resolveAdvisoryScopeKey(advisory, sessionProfile)
        val updated = advisory.copy(
            status = estadoAsesoria,
            updatedAtMillis = now,
            syncStatus = SyncState.PENDING.wireValue
        )
        sessionAdvisoriesFlow.value = sessionAdvisoriesFlow.value.map { current ->
            if (current.id == advisoryId) updated else current
        }
        if (scopeKey.isNotBlank()) {
            localStore?.upsertLocalAdvisory(scopeKey, updated)
        }
        if ((estadoAsesoria == "Cancelada" || estadoAsesoria == "Rechazada") &&
            advisory.professorId.isNotBlank() && advisory.slotId.isNotBlank()
        ) {
            val cachedSlot = localStore?.getCachedSlotsForProfessor(advisory.professorId)
                ?.firstOrNull { it.id == advisory.slotId }
            if (cachedSlot != null) {
                localStore?.upsertLocalSlot(
                    advisory.professorId,
                    cachedSlot.copy(
                        status = SlotStatus.DISPONIBLE.wireValue,
                        bookedByUid = "",
                        advisoryId = "",
                        updatedAtMillis = now,
                        syncStatus = SyncState.PENDING.wireValue
                    )
                )
            }
        }
        val payloadJson = updateAdvisoryStatusPayloadAdapter.toJson(
            UpdateAdvisoryStatusQueuePayload(
                scopeKey = scopeKey,
                advisoryId = advisoryId,
                boleta = sessionProfile?.boleta?.takeIf { it.isNotBlank() }
                    ?: advisory.studentBoleta.takeIf { it.isNotBlank() },
                numEmpleado = advisory.professorId.takeIf { it.isNotBlank() }
                    ?: sessionProfile?.numeroEmpleado?.takeIf { it.isNotBlank() },
                request = request
            )
        )
        val existing = localStore?.findPendingAction(SyncActionType.UPDATE_ADVISORY_STATUS, advisoryId)
        val summary = "Cambiar asesoría ${advisory.subject} a $estadoAsesoria"
        if (existing != null) {
            localStore?.updateAction(
                existing.copy(
                    payloadJson = payloadJson,
                    displaySummary = summary,
                    updatedAtMillis = now
                )
            )
        } else {
            val ownerUserId = sessionProfile?.userId ?: advisory.studentId
            localStore?.enqueueAction(
                PendingSyncActionEntity(
                    actionType = SyncActionType.UPDATE_ADVISORY_STATUS,
                    ownerUserId = ownerUserId,
                    entityKey = advisoryId,
                    payloadJson = payloadJson,
                    displaySummary = summary,
                    status = SyncState.PENDING.wireValue,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
        triggerRefresh()
        return Result.success(Unit)
    }

    private fun resolveAdvisoryScopeKey(
        advisory: AdvisoryRequest,
        sessionProfile: UserProfile?
    ): String {
        return if (sessionProfile?.userRole == UserRole.PROFESOR) {
            val emp = sessionProfile.numeroEmpleado.ifBlank { sessionProfile.professorId }
                .ifBlank { advisory.professorId }
                .trim()
            if (emp.isNotBlank()) "prof:$emp" else ""
        } else {
            val boleta = sessionProfile?.boleta?.ifBlank { advisory.studentBoleta }
                ?: advisory.studentBoleta
            val clean = boleta.trim()
            if (clean.isNotBlank()) "student:$clean" else ""
        }
    }

    suspend fun syncPendingActions(forceRefreshEvenIfEmpty: Boolean = false): SyncExecutionResult {
        val store = localStore ?: return SyncExecutionResult()
        if (!isDeviceOnline()) {
            markOffline()
            return SyncExecutionResult(stoppedByNetworkLoss = true)
        }
        return syncMutex.withLock {
            if (!isDeviceOnline()) {
                markOffline()
                return@withLock SyncExecutionResult(stoppedByNetworkLoss = true)
            }
            val pending = store.getPendingActions()
            if (pending.isEmpty()) {
                markOnline()
                if (forceRefreshEvenIfEmpty) {
                    refreshAllCachedDataFromServer(extraProfessorIds = emptySet())
                    triggerRefresh()
                }
                return@withLock SyncExecutionResult()
            }

            _isSyncing.value = true
            Log.i(TAG, "Starting auto-sync of ${pending.size} pending offline action(s) with Railway")
            var syncedCount = 0
            val conflicts = mutableListOf<String>()
            val touchedProfessors = mutableSetOf<String>()
            var stoppedByNetwork = false

            try {
                for (action in pending) {
                    when (val outcome = executeSingleQueuedAction(action, store, touchedProfessors)) {
                        is ActionSyncOutcome.Synced -> {
                            syncedCount++
                            store.updateAction(
                                action.copy(
                                    status = SyncState.SYNCED.wireValue,
                                    errorMessage = null,
                                    updatedAtMillis = System.currentTimeMillis()
                                )
                            )
                        }
                        is ActionSyncOutcome.Conflict -> {
                            conflicts.add(outcome.message)
                            store.updateAction(
                                action.copy(
                                    status = SyncState.CONFLICT.wireValue,
                                    errorMessage = outcome.message,
                                    updatedAtMillis = System.currentTimeMillis()
                                )
                            )
                        }
                        is ActionSyncOutcome.NetworkError -> {
                            stoppedByNetwork = true
                            markOffline()
                            break
                        }
                    }
                }

                if (!stoppedByNetwork) {
                    markOnline()
                    refreshAllCachedDataFromServer(extraProfessorIds = touchedProfessors)
                    triggerRefresh()

                    val feedbackMessage = when {
                        conflicts.isNotEmpty() && syncedCount > 0 ->
                            "Se sincronizaron $syncedCount cambio(s), pero hubo un conflicto: ${conflicts.first()}"
                        conflicts.isNotEmpty() ->
                            "Conflicto al sincronizar: ${conflicts.first()}. Datos actualizados desde Railway."
                        syncedCount > 0 ->
                            "Sincronizado ($syncedCount cambio(s) guardado(s) en Railway)."
                        else -> null
                    }
                    if (feedbackMessage != null) {
                        Log.i(TAG, "Sync finished: $feedbackMessage")
                        _lastSyncFeedback.value = SyncFeedbackState(
                            message = feedbackMessage,
                            hasConflict = conflicts.isNotEmpty()
                        )
                        _syncNotificationEvents.tryEmit(feedbackMessage)
                    }
                }
            } finally {
                _isSyncing.value = false
            }

            SyncExecutionResult(
                syncedCount = syncedCount,
                conflictMessages = conflicts,
                stoppedByNetworkLoss = stoppedByNetwork
            )
        }
    }

    private sealed interface ActionSyncOutcome {
        data object Synced : ActionSyncOutcome
        data class Conflict(val message: String) : ActionSyncOutcome
        data object NetworkError : ActionSyncOutcome
    }

    private suspend fun executeSingleQueuedAction(
        action: PendingSyncActionEntity,
        store: OfflineLocalStore,
        touchedProfessors: MutableSet<String>
    ): ActionSyncOutcome {
        return try {
            when (action.actionType) {
                SyncActionType.CREATE_ADVISORY -> {
                    val payload = createAdvisoryPayloadAdapter.fromJson(action.payloadJson)
                        ?: return ActionSyncOutcome.Conflict("Datos locales de asesoría inválidos.")
                    touchedProfessors.add(payload.professorId)
                    val response = api.createAdvisory(payload.request)
                    val body = response.body()
                    if (response.isSuccessful && body?.ok == true) {
                        store.deleteLocalAdvisory(payload.scopeKey, payload.localAdvisoryId)
                        ActionSyncOutcome.Synced
                    } else {
                        store.deleteLocalAdvisory(payload.scopeKey, payload.localAdvisoryId)
                        val msg = if (!response.isSuccessful) {
                            ApiClient.extractErrorMessage(response, "El horario ya fue ocupado o no está disponible.")
                        } else {
                            body?.message ?: body?.error ?: "No se pudo agendar la asesoría pendiente."
                        }
                        ActionSyncOutcome.Conflict(msg)
                    }
                }

                SyncActionType.CREATE_HORARIOS -> {
                    val payload = createHorariosPayloadAdapter.fromJson(action.payloadJson)
                        ?: return ActionSyncOutcome.Conflict("Datos locales de horario inválidos.")
                    touchedProfessors.add(payload.numEmpleado)
                    val response = api.createProfessorHorarios(payload.numEmpleado, payload.request)
                    val body = response.body()
                    store.deleteLocalSlot(payload.numEmpleado, payload.tempSlotId)
                    if (response.isSuccessful && body?.ok == true) {
                        ActionSyncOutcome.Synced
                    } else {
                        val msg = if (!response.isSuccessful) {
                            ApiClient.extractErrorMessage(response, "Conflicto de horario al sincronizar.")
                        } else {
                            body?.message ?: body?.error ?: "No se pudo publicar el horario pendiente."
                        }
                        ActionSyncOutcome.Conflict(msg)
                    }
                }

                SyncActionType.UPDATE_HORARIO -> {
                    val payload = updateHorarioPayloadAdapter.fromJson(action.payloadJson)
                        ?: return ActionSyncOutcome.Conflict("Datos locales de edición de bloque inválidos.")
                    touchedProfessors.add(payload.professorId)
                    val response = api.updateHorario(payload.idBloque, payload.request)
                    val body = response.body()
                    if (response.isSuccessful && body?.ok == true) {
                        ActionSyncOutcome.Synced
                    } else {
                        val msg = if (!response.isSuccessful) {
                            ApiClient.extractErrorMessage(response, "No se pudo actualizar el bloque en Railway.")
                        } else {
                            body?.message ?: body?.error ?: "No se pudo actualizar el bloque."
                        }
                        ActionSyncOutcome.Conflict(msg)
                    }
                }

                SyncActionType.DELETE_HORARIO -> {
                    val payload = deleteHorarioPayloadAdapter.fromJson(action.payloadJson)
                        ?: return ActionSyncOutcome.Conflict("Datos locales de eliminación inválidos.")
                    touchedProfessors.add(payload.professorId)
                    val response = api.deleteHorario(payload.idBloque)
                    val body = response.body()
                    if (response.code() == 404 || (response.isSuccessful && body?.ok == true)) {
                        store.deleteLocalSlot(payload.professorId, payload.idBloque.toString())
                        ActionSyncOutcome.Synced
                    } else {
                        val msg = if (!response.isSuccessful) {
                            ApiClient.extractErrorMessage(response, "No se pudo eliminar el bloque en Railway.")
                        } else {
                            body?.message ?: body?.error ?: "No se pudo eliminar el bloque."
                        }
                        ActionSyncOutcome.Conflict(msg)
                    }
                }

                SyncActionType.UPDATE_USER_PROFILE -> {
                    val payload = updateProfilePayloadAdapter.fromJson(action.payloadJson)
                        ?: return ActionSyncOutcome.Conflict("Datos locales de perfil inválidos.")
                    val response = api.updateUser(payload.idUsuario, payload.request)
                    val body = response.body()
                    val usuario = body?.usuario
                    if (response.isSuccessful && body?.ok == true && usuario != null) {
                        val current = sessionPreferences?.getCurrentSession()?.profile
                        val mapped = usuario.toUserProfile()
                        val resolvedPhoto = when {
                            payload.request.fotoPerfil != null && payload.request.fotoPerfil.isBlank() -> ""
                            mapped.photoUrl.isNotBlank() -> mapped.photoUrl
                            !payload.request.fotoPerfil.isNullOrBlank() -> payload.request.fotoPerfil
                            else -> current?.photoUrl.orEmpty()
                        }
                        val updated = mapped.copy(
                            id = if (usuario.idUsuario > 0L) mapped.id else payload.idUsuario,
                            userId = if (usuario.idUsuario > 0L) mapped.userId else (current?.userId?.ifBlank { payload.idUsuario } ?: payload.idUsuario),
                            email = mapped.email.ifBlank { current?.email.orEmpty() },
                            institutionalEmail = mapped.institutionalEmail.ifBlank { current?.resolvedEmail.orEmpty() },
                            materias = mapped.materias.ifEmpty { payload.request.materias.orEmpty() },
                            subjectCatalog = mapped.subjectCatalog.ifEmpty {
                                payload.request.materias.orEmpty().map { SubjectItem(id = 0, name = it) }
                            },
                            photoUrl = resolvedPhoto,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                        persistProfilePhotoLocally(updated, resolvedPhoto)
                        sessionPreferences?.updateProfile(updated)
                        store.updateAccountProfileSnapshot(updated)
                        syncProfessorFromProfile(updated)
                        ActionSyncOutcome.Synced
                    } else {
                        val msg = if (!response.isSuccessful) {
                            ApiClient.extractErrorMessage(response, "No se pudo sincronizar el perfil.")
                        } else {
                            body?.message ?: body?.error ?: "No se pudo sincronizar el perfil."
                        }
                        ActionSyncOutcome.Conflict(msg)
                    }
                }

                SyncActionType.UPDATE_ADVISORY_STATUS -> {
                    val payload = updateAdvisoryStatusPayloadAdapter.fromJson(action.payloadJson)
                        ?: return ActionSyncOutcome.Conflict("Datos locales de estado de asesoría inválidos.")
                    payload.numEmpleado?.takeIf { it.isNotBlank() }?.let { touchedProfessors.add(it) }
                    val response = api.updateAdvisoryStatus(payload.advisoryId, payload.request)
                    val body = response.body()
                    if (response.isSuccessful && body?.ok == true) {
                        val cached = store.getCachedAdvisories(payload.scopeKey)
                            .firstOrNull { it.id == payload.advisoryId }
                        if (cached != null) {
                            store.upsertLocalAdvisory(
                                payload.scopeKey,
                                cached.copy(
                                    status = payload.request.estadoAsesoria,
                                    syncStatus = SyncState.SYNCED.wireValue,
                                    updatedAtMillis = System.currentTimeMillis()
                                )
                            )
                        }
                        ActionSyncOutcome.Synced
                    } else {
                        val msg = if (!response.isSuccessful) {
                            ApiClient.extractErrorMessage(response, "No se pudo actualizar el estado de la asesoría.")
                        } else {
                            body?.message ?: body?.error ?: "No se pudo actualizar el estado."
                        }
                        ActionSyncOutcome.Conflict(msg)
                    }
                }

                else -> ActionSyncOutcome.Conflict("Acción desconocida en cola: ${action.actionType}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            ActionSyncOutcome.NetworkError
        } catch (e: Exception) {
            ActionSyncOutcome.Conflict(e.message ?: "Error al sincronizar acción.")
        }
    }

    private suspend fun refreshAllCachedDataFromServer(extraProfessorIds: Set<String>) {
        val store = localStore ?: return
        val sessionProfile = sessionPreferences?.getCurrentSession()?.profile

        // 1. Refresh GET /api/profesores
        try {
            val profResp = api.getProfesores()
            val profBody = profResp.takeIf { it.isSuccessful }?.body()
            if (profBody?.ok == true) {
                val fromServer = profBody.profesores.mapNotNull { it.toProfessor() }
                val merged = mergeProfessorsWithSession(fromServer)
                professorsFlow.value = merged
                store.saveProfessors(merged)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }

        // 2. Refresh GET /api/profesores/:numEmpleado/horarios for touched/own professor
        val profIdsToRefresh = buildSet {
            addAll(extraProfessorIds.filter { it.isNotBlank() })
            if (sessionProfile?.userRole == UserRole.PROFESOR) {
                val emp = sessionProfile.numeroEmpleado.ifBlank { sessionProfile.professorId }.trim()
                if (emp.isNotBlank()) add(emp)
            }
        }
        for (emp in profIdsToRefresh) {
            try {
                val resp = api.getProfessorHorarios(emp)
                val body = resp.takeIf { it.isSuccessful }?.body()
                if (body?.ok == true) {
                    val serverProf = body.profesor?.toProfessor(extraMaterias = body.materias)
                    val resolvedProf = mergeProfessorDetailIntoFlow(emp, serverProf, body.materias)
                    val slots = body.horarios.map {
                        it.toScheduleSlot(requestedNumEmpleado = emp, professor = resolvedProf)
                    }
                    store.saveSlotsFromServer(emp, slots)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        // 3. Refresh GET /api/asesorias
        if (sessionProfile != null) {
            try {
                val isProf = sessionProfile.userRole == UserRole.PROFESOR
                val emp = sessionProfile.numeroEmpleado.ifBlank { sessionProfile.professorId }.trim()
                val boleta = sessionProfile.boleta.trim()
                val scopeKey = if (isProf && emp.isNotBlank()) "prof:$emp" else if (boleta.isNotBlank()) "student:$boleta" else ""
                val resp = when {
                    isProf && emp.isNotBlank() -> api.getAdvisories(numEmpleado = emp)
                    !isProf && boleta.isNotBlank() -> api.getAdvisories(boleta = boleta)
                    else -> null
                }
                val body = resp?.takeIf { it.isSuccessful }?.body()
                if (body?.ok == true && scopeKey.isNotBlank()) {
                    val mapped = body.asesorias
                        .map { it.toAdvisoryRequestFromServer(professorsFlow.value) }
                        .sortedByDescending { it.createdAtMillis }
                    store.saveAdvisoriesFromServer(scopeKey, mapped)
                    sessionAdvisoriesFlow.value = store.getCachedAdvisories(scopeKey)
                        .sortedByDescending { it.createdAtMillis }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }

            // 4. Refresh GET /api/notificaciones
            val uid = sessionProfile.userId.ifBlank { sessionProfile.id }.trim()
            if (uid.isNotBlank()) {
                try {
                    val notifResp = api.getNotificaciones(uid)
                    val notifBody = notifResp.takeIf { it.isSuccessful }?.body()
                    if (notifBody?.ok == true) {
                        store.saveNotifications(uid, notifBody.notificaciones.map { it.toAppNotification() })
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun refreshAdvisoriesAndSlotsBestEffort(
        boleta: String?,
        numEmpleado: String?,
        isProfessorSession: Boolean
    ) {
        try {
            val advisoriesResponse = if (isProfessorSession && !numEmpleado.isNullOrBlank()) {
                api.getAdvisories(numEmpleado = numEmpleado)
            } else if (!boleta.isNullOrBlank()) {
                api.getAdvisories(boleta = boleta)
            } else if (!numEmpleado.isNullOrBlank()) {
                api.getAdvisories(numEmpleado = numEmpleado)
            } else {
                null
            }
            val body = advisoriesResponse?.takeIf { it.isSuccessful }?.body()
            if (body != null && body.ok) {
                val mapped = body.asesorias
                    .map { it.toAdvisoryRequestFromServer(professorsFlow.value) }
                    .sortedByDescending { it.createdAtMillis }
                sessionAdvisoriesFlow.value = mapped
                val scopeKey = if (isProfessorSession && !numEmpleado.isNullOrBlank()) {
                    "prof:$numEmpleado"
                } else if (!boleta.isNullOrBlank()) {
                    "student:$boleta"
                } else {
                    ""
                }
                if (scopeKey.isNotBlank()) {
                    localStore?.saveAdvisoriesFromServer(scopeKey, mapped)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }

        if (!numEmpleado.isNullOrBlank()) {
            try {
                val resp = api.getProfessorHorarios(numEmpleado)
                val body = resp.takeIf { it.isSuccessful }?.body()
                if (body?.ok == true && localStore != null) {
                    val serverProf = body.profesor?.toProfessor(extraMaterias = body.materias)
                    val resolvedProf = mergeProfessorDetailIntoFlow(numEmpleado, serverProf, body.materias)
                    val slots = body.horarios.map {
                        it.toScheduleSlot(requestedNumEmpleado = numEmpleado, professor = resolvedProf)
                    }
                    localStore.saveSlotsFromServer(numEmpleado, slots)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun mergeProfessorsWithSession(serverList: List<Professor>): List<Professor> {
        val enrichedList = serverList.map { enrichProfessorPhoto(it) }
        val sessionProfile = sessionPreferences?.getCurrentSession()?.profile
        if (sessionProfile == null || sessionProfile.userRole != UserRole.PROFESOR) {
            return enrichedList
        }
        val numEmp = sessionProfile.numeroEmpleado.ifBlank { sessionProfile.professorId }.trim()
        if (numEmp.isBlank()) return enrichedList

        val mutable = enrichedList.toMutableList()
        val idx = mutable.indexOfFirst {
            it.id.equals(numEmp, ignoreCase = true) ||
                it.employeeNumber.equals(numEmp, ignoreCase = true)
        }
        if (idx >= 0) {
            val serverProf = mutable[idx]
            val mergedSubjects = if (sessionProfile.updatedAtMillis > 0L) {
                sessionProfile.materias
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.equals("Sin materias asignadas", ignoreCase = true) }
                    .distinct()
            } else {
                serverProf.subjects
                    .ifEmpty { sessionProfile.materias }
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.equals("Sin materias asignadas", ignoreCase = true) }
                    .distinct()
            }
            val mergedCatalog = mergeCatalogs(serverProf.subjectCatalog, sessionProfile.subjectCatalog, mergedSubjects)
                .filter { item -> mergedSubjects.any { it.equals(item.name, ignoreCase = true) } }
            val resolvedPhoto = if (sessionProfile.updatedAtMillis > 0L) {
                sessionProfile.photoUrl
            } else {
                sessionProfile.photoUrl.ifBlank { serverProf.photoUrl }
            }
            mutable[idx] = serverProf.copy(
                name = sessionProfile.displayName.ifBlank { serverProf.name },
                department = sessionProfile.academia.ifBlank { serverProf.department },
                cubiculo = sessionProfile.cubiculo.ifBlank { serverProf.cubiculo },
                email = sessionProfile.resolvedEmail.ifBlank { serverProf.email },
                subjects = mergedSubjects,
                subjectCatalog = mergedCatalog,
                subject = mergedSubjects.firstOrNull() ?: "Sin materias asignadas",
                subjectId = mergedCatalog.firstOrNull { it.id > 0 }?.id ?: serverProf.subjectId,
                photoUrl = resolvedPhoto
            )
        } else {
            val fromSession = buildProfessorFromProfile(sessionProfile)
            if (fromSession != null) mutable.add(0, fromSession)
        }
        return mutable
    }

    private suspend fun mergeProfessorDetailIntoFlow(
        numEmpleado: String,
        serverProfessor: Professor?,
        extraMaterias: List<MateriaItemDto>
    ): Professor? {
        val currentList = professorsFlow.value.toMutableList()
        val existingIdx = currentList.indexOfFirst {
            it.id.equals(numEmpleado, ignoreCase = true) ||
                it.employeeNumber.equals(numEmpleado, ignoreCase = true)
        }
        val existing = currentList.getOrNull(existingIdx)
        val sessionProf = sessionPreferences?.getCurrentSession()?.profile
            ?.takeIf {
                it.userRole == UserRole.PROFESOR &&
                    (it.numeroEmpleado.equals(numEmpleado, ignoreCase = true) ||
                        it.professorId.equals(numEmpleado, ignoreCase = true))
            }
            ?.let { buildProfessorFromProfile(it) }
        val fallbackProf = existing ?: sessionProf

        val extraCatalog = extraMaterias.mapNotNull { dto ->
            val name = dto.nombre.trim()
            if (name.isEmpty()) null else SubjectItem(id = dto.idMateria, name = name)
        }
        val merged: Professor? = when {
            serverProfessor != null -> {
                val serverCatalog = mergeCatalogs(serverProfessor.subjectCatalog, extraCatalog, serverProfessor.subjects)
                val useSessionSubjects = sessionProf != null &&
                    (sessionPreferences?.getCurrentSession()?.profile?.updatedAtMillis ?: 0L) > 0L
                val effectiveCatalog = when {
                    useSessionSubjects -> {
                        val sessionNames = sessionProf?.subjects.orEmpty()
                        mergeCatalogs(serverCatalog, sessionProf?.subjectCatalog.orEmpty(), sessionNames)
                            .filter { item -> sessionNames.any { it.equals(item.name, ignoreCase = true) } }
                    }
                    serverCatalog.isNotEmpty() -> serverCatalog
                    else -> fallbackProf?.subjectCatalog.orEmpty()
                }
                val mergedNames = effectiveCatalog.map { it.name }.ifEmpty {
                    if (useSessionSubjects) sessionProf?.subjects.orEmpty()
                    else serverProfessor.subjects.ifEmpty { fallbackProf?.subjects.orEmpty() }
                }
                serverProfessor.copy(
                    name = serverProfessor.name.ifBlank { fallbackProf?.name.orEmpty() },
                    department = serverProfessor.department.ifBlank { fallbackProf?.department.orEmpty() },
                    cubiculo = serverProfessor.cubiculo.ifBlank { fallbackProf?.cubiculo.orEmpty() },
                    email = serverProfessor.email.ifBlank { fallbackProf?.email.orEmpty() },
                    subjects = mergedNames,
                    subjectCatalog = effectiveCatalog,
                    subject = mergedNames.firstOrNull() ?: "Sin materias asignadas",
                    subjectId = effectiveCatalog.firstOrNull { it.id > 0 }?.id
                        ?: fallbackProf?.subjectId
                        ?: serverProfessor.subjectId
                )
            }
            fallbackProf != null && extraCatalog.isNotEmpty() -> {
                val mergedCatalog = mergeCatalogs(fallbackProf.subjectCatalog, extraCatalog, fallbackProf.subjects)
                val mergedNames = mergedCatalog.map { it.name }
                fallbackProf.copy(
                    subjects = mergedNames,
                    subjectCatalog = mergedCatalog,
                    subject = mergedNames.firstOrNull() ?: fallbackProf.subject,
                    subjectId = mergedCatalog.firstOrNull { it.id > 0 }?.id ?: fallbackProf.subjectId
                )
            }
            else -> fallbackProf
        }
        if (merged != null) {
            if (existingIdx >= 0) {
                currentList[existingIdx] = merged
            } else {
                currentList.add(0, merged)
            }
            professorsFlow.value = currentList
        }
        return merged
    }

    private fun mergeCatalogs(
        primary: List<SubjectItem>,
        secondary: List<SubjectItem>,
        fallbackNames: List<String>
    ): List<SubjectItem> {
        val byName = linkedMapOf<String, SubjectItem>()
        for (item in primary + secondary) {
            val clean = item.name.trim()
            if (clean.isEmpty()) continue
            val key = clean.lowercase()
            val cur = byName[key]
            if (cur == null) {
                byName[key] = SubjectItem(id = item.id, name = clean)
            } else if (cur.id <= 0 && item.id > 0) {
                byName[key] = cur.copy(id = item.id)
            }
        }
        for (name in fallbackNames) {
            val clean = name.trim()
            if (clean.isNotEmpty() && !byName.containsKey(clean.lowercase())) {
                byName[clean.lowercase()] = SubjectItem(id = 0, name = clean)
            }
        }
        return byName.values.toList()
    }

    internal fun buildProfessorFromProfile(profile: UserProfile): Professor? {
        if (profile.userRole != UserRole.PROFESOR) return null
        val numEmp = profile.numeroEmpleado.ifBlank { profile.professorId }.trim()
        if (numEmp.isBlank()) return null
        val cleanName = profile.displayName.trim()
        val initials = cleanName
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { numEmp.take(2).uppercase() }

        val catalog = profile.subjectCatalog.ifEmpty {
            profile.materias.map { SubjectItem(id = 0, name = it) }
        }
        val names = catalog.map { it.name }.ifEmpty { profile.materias }

        return Professor(
            id = numEmp,
            name = cleanName.ifBlank { numEmp },
            employeeNumber = numEmp,
            department = profile.academia.trim(),
            subject = names.firstOrNull() ?: "Sin materias asignadas",
            subjects = names,
            subjectCatalog = catalog,
            subjectId = catalog.firstOrNull { it.id > 0 }?.id ?: 1,
            cubiculo = profile.cubiculo.trim(),
            email = profile.resolvedEmail.trim(),
            avatarInitials = initials,
            photoUrl = profile.photoUrl,
            ownerUid = profile.userId
        )
    }

    private fun syncProfessorFromProfile(profile: UserProfile) {
        val updatedProf = buildProfessorFromProfile(profile) ?: return
        val numEmp = updatedProf.employeeNumber

        val currentList = professorsFlow.value.toMutableList()
        val existingIdx = currentList.indexOfFirst {
            it.id.equals(numEmp, ignoreCase = true) ||
                it.employeeNumber.equals(numEmp, ignoreCase = true)
        }
        if (existingIdx >= 0) {
            val existing = currentList[existingIdx]
            val existingIdsByName = existing.subjectCatalog
                .filter { it.id > 0 }
                .associate { it.name.trim().lowercase() to it.id }
            val resolvedCatalog = if (updatedProf.subjectCatalog.isNotEmpty()) {
                updatedProf.subjectCatalog.map { item ->
                    if (item.id > 0) item
                    else item.copy(id = existingIdsByName[item.name.trim().lowercase()] ?: 0)
                }
            } else if (profile.updatedAtMillis > 0L) {
                emptyList()
            } else {
                existing.subjectCatalog
            }
            val resolvedNames = resolvedCatalog.map { it.name }
            currentList[existingIdx] = updatedProf.copy(
                subjects = resolvedNames,
                subjectCatalog = resolvedCatalog,
                subject = resolvedNames.firstOrNull() ?: updatedProf.subject,
                subjectId = resolvedCatalog.firstOrNull { it.id > 0 }?.id ?: existing.subjectId
            )
        } else {
            currentList.add(0, updatedProf)
        }
        professorsFlow.value = currentList
    }

    private fun triggerRefresh() {
        refreshSignal.tryEmit(Unit)
    }

    private fun <T> pollingFlow(fetcher: suspend () -> T): Flow<T> = flow {
        emit(fetcher())
        val manualTicks = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        kotlinx.coroutines.coroutineScope {
            val signalJob = launch {
                refreshSignal.collect { manualTicks.tryEmit(Unit) }
            }
            val timerJob = launch {
                while (currentCoroutineContext().isActive) {
                    delay(pollIntervalMillis)
                    if (isDeviceOnline() && localStore?.getPendingActions()?.isNotEmpty() == true) {
                        syncPendingActions(forceRefreshEvenIfEmpty = false)
                    }
                    manualTicks.tryEmit(Unit)
                }
            }
            try {
                manualTicks.collect {
                    emit(fetcher())
                }
            } finally {
                signalJob.cancel()
                timerJob.cancel()
            }
        }
    }

    companion object {
        private const val TAG = "AsesoriasRepo"
        private const val DEFAULT_POLL_INTERVAL_MILLIS = 8000L
        private val BOLETA_REGEX = Regex("^\\d{10}$")

        fun isValidBoleta(boleta: String): Boolean = BOLETA_REGEX.matches(boleta.trim())

        fun isTeacherEmail(email: String): Boolean {
            val trimmed = email.trim().lowercase()
            return trimmed.contains("@") &&
                trimmed.endsWith("@ipn.mx") &&
                !trimmed.endsWith("@alumno.ipn.mx")
        }

        fun isStudentEmail(email: String): Boolean {
            val trimmed = email.trim().lowercase()
            return trimmed.contains("@") && trimmed.endsWith("@alumno.ipn.mx")
        }

        fun isInstitutionalIpnEmail(email: String): Boolean {
            return isTeacherEmail(email) || isStudentEmail(email)
        }

        fun toBackendBlockStatus(status: SlotStatus): String = when (status) {
            SlotStatus.DISPONIBLE -> "Disponible"
            SlotStatus.OCUPADO -> "Ocupado"
            SlotStatus.INHABILITADO -> "Inhabilitado"
        }

        fun dayLabelForCode(dayCode: String): String = when (dayCode.trim().uppercase()) {
            "LUN" -> "Lunes"
            "MAR" -> "Martes"
            "MIE" -> "Miércoles"
            "JUE" -> "Jueves"
            "VIE" -> "Viernes"
            else -> "Lunes"
        }

        fun dayRank(dayOfWeek: String): Int = when (dayOfWeek) {
            "LUN" -> 1
            "MAR" -> 2
            "MIE" -> 3
            "JUE" -> 4
            "VIE" -> 5
            else -> 6
        }
    }
}
