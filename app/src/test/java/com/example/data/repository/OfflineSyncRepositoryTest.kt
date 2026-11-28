package com.example.data.repository

import com.example.data.local.InMemoryOfflineLocalStore
import com.example.data.model.AdvisoryRequest
import com.example.data.model.AdvisoryStatus
import com.example.data.model.Professor
import com.example.data.model.ScheduleSlot
import com.example.data.model.SlotStatus
import com.example.data.model.SyncState
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.network.ApiClient
import com.example.data.network.ConnectivityMonitor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Offline-First, Airplane Mode, Queue & Auto-Sync unit tests covering
 * rubric test cases CP-05 (Offline persistence) and CP-06 (Reconnection sync & conflicts).
 */
class OfflineSyncRepositoryTest {

    private class FakeConnectivityMonitor(initialOnline: Boolean = true) : ConnectivityMonitor {
        private val _isOnline = MutableStateFlow(initialOnline)
        override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()
        override fun checkIsCurrentlyOnline(): Boolean = _isOnline.value
        fun setOnline(online: Boolean) {
            _isOnline.value = online
        }
    }

    private data class RecordedCall(
        val method: String,
        val path: String,
        val query: String,
        val bodyJson: String
    )

    private fun buildOfflineRepo(
        connectivity: FakeConnectivityMonitor,
        localStore: InMemoryOfflineLocalStore = InMemoryOfflineLocalStore(),
        handler: (RecordedCall) -> Pair<Int, String>
    ): Triple<AsesoriasRepository, MutableList<RecordedCall>, InMemoryOfflineLocalStore> {
        val recorded = mutableListOf<RecordedCall>()

        val interceptor = Interceptor { chain ->
            if (!connectivity.checkIsCurrentlyOnline()) {
                throw IOException("Airplane mode active")
            }
            val request = chain.request()
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            val call = RecordedCall(
                method = request.method,
                path = request.url.encodedPath,
                query = request.url.query.orEmpty(),
                bodyJson = buffer.readUtf8()
            )
            recorded.add(call)
            val (code, json) = handler(call)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(json.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val api = ApiClient.create(
            tokenProvider = { null },
            baseUrl = ApiClient.API_BASE_URL,
            extraInterceptors = listOf(interceptor)
        )
        val repo = AsesoriasRepository(
            api = api,
            sessionPreferences = null,
            localStore = localStore,
            connectivityMonitor = connectivity
        )
        return Triple(repo, recorded, localStore)
    }

    @Test
    fun `offline login succeeds with previously saved account and fails gracefully for unknown account`() = runTest {
        val connectivity = FakeConnectivityMonitor(initialOnline = true)
        val (repo, _, _) = buildOfflineRepo(connectivity) { _ ->
            200 to """
                {
                  "ok": true,
                  "usuario": {
                    "id_usuario": 15,
                    "nombre_completo": "Jorge Daniel Grande Quintana",
                    "correo_institucional": "jgrandeq2400@alumno.ipn.mx",
                    "rol": "Alumno",
                    "boleta": "2025601632",
                    "carrera": "Ciencias de la Informática",
                    "semestre": 4
                  }
                }
            """.trimIndent()
        }

        // 1. Online login stores account snapshot locally
        val onlineLogin = repo.loginStudent("2025601632", "Secret123.")
        assertTrue(onlineLogin.isSuccess)
        assertEquals("2025601632", onlineLogin.getOrThrow().boleta)

        // 2. Switch to Airplane Mode and sign out
        repo.logout()
        connectivity.setOnline(false)

        // 3. Re-login offline with known boleta succeeds from local cache
        val offlineLogin = repo.loginStudent("2025601632", "Secret123.")
        assertTrue(offlineLogin.isSuccess)
        assertEquals(UserRole.ALUMNO, offlineLogin.getOrThrow().userRole)
        assertEquals("Jorge Daniel Grande Quintana", offlineLogin.getOrThrow().displayName)

        // 4. Unknown boleta while offline fails cleanly without crashing
        val unknownOffline = repo.loginStudent("2025999999", "Secret123.")
        assertTrue(unknownOffline.isFailure)
        assertTrue(unknownOffline.exceptionOrNull()?.message?.contains("Sin conexión", ignoreCase = true) == true)
    }

    @Test
    fun `cached professors slots advisories and notifications remain readable in airplane mode`() = runTest {
        val connectivity = FakeConnectivityMonitor(initialOnline = true)
        val (repo, _, _) = buildOfflineRepo(connectivity) { call ->
            when {
                call.method == "GET" && call.path == "/api/profesores" -> 200 to """
                    {
                      "ok": true,
                      "profesores": [
                        {
                          "id_usuario": 9,
                          "nombre_completo": "M. en C. Laura Torres",
                          "correo_institucional": "ltorres@ipn.mx",
                          "rol": "Profesor",
                          "num_empleado": "EMP-3099",
                          "academia": "Ciencias Básicas",
                          "cubiculo": "Edif. Básicas 105",
                          "materias": [
                            { "id_materia": 14, "nombre_materia": "Cálculo Vectorial" }
                          ]
                        }
                      ]
                    }
                """.trimIndent()
                call.method == "GET" && call.path == "/api/profesores/EMP-3099/horarios" -> 200 to """
                    {
                      "ok": true,
                      "horarios": [
                        {
                          "id_bloque": 401,
                          "num_empleado": "EMP-3099",
                          "dia_semana": "Lunes",
                          "hora_inicio": "12:00:00",
                          "hora_fin": "14:00:00",
                          "estado_bloque": "Disponible"
                        }
                      ]
                    }
                """.trimIndent()
                call.method == "GET" && call.path == "/api/asesorias" -> 200 to """
                    {
                      "ok": true,
                      "asesorias": [
                        {
                          "id_asesoria": 88,
                          "boleta_alumno": "2025601632",
                          "nombre_alumno": "Jorge Daniel",
                          "num_empleado_profesor": "EMP-3099",
                          "nombre_profesor": "M. en C. Laura Torres",
                          "id_materia": 14,
                          "nombre_materia": "Cálculo Vectorial",
                          "id_bloque": 401,
                          "dia_semana": "Lunes",
                          "hora_inicio": "12:00:00",
                          "hora_fin": "14:00:00",
                          "fecha_asesoria": "2026-12-07",
                          "hora_asesoria": "12:00:00",
                          "motivo_duda": "Derivadas direccionales",
                          "estado_asesoria": "Pendiente"
                        }
                      ]
                    }
                """.trimIndent()
                call.method == "GET" && call.path == "/api/notificaciones" -> 200 to """
                    {
                      "ok": true,
                      "notificaciones": [
                        {
                          "id_notificacion": 501,
                          "id_asesoria": 88,
                          "titulo": "Asesoría registrada",
                          "mensaje": "Tu solicitud está en espera.",
                          "estado": "Pendiente",
                          "leida": false
                        }
                      ]
                    }
                """.trimIndent()
                else -> 404 to """{"ok":false}"""
            }
        }

        // Prime local Room/store cache while online
        assertEquals(1, repo.observeProfessors().first().size)
        assertEquals(1, repo.observeSlotsForProfessor("EMP-3099").first().size)
        assertEquals(1, repo.observeStudentAdvisories("15", boletaOverride = "2025601632").first().size)
        assertEquals(1, repo.observeNotifications("15").first().size)

        // Enable Airplane Mode -> all 4 streams still resolve from local cache without error
        connectivity.setOnline(false)
        assertEquals("M. en C. Laura Torres", repo.observeProfessors().first().single().name)
        assertEquals(401, repo.observeSlotsForProfessor("EMP-3099").first().single().blockId)
        assertEquals("88", repo.observeStudentAdvisories("15", boletaOverride = "2025601632").first().single().id)
        assertEquals("501", repo.observeNotifications("15").first().single().id)
    }

    @Test
    fun `offline booking queues as Pendiente and syncs to Railway automatically on reconnect`() = runTest {
        val connectivity = FakeConnectivityMonitor(initialOnline = false)
        val serverAdvisories = mutableListOf<String>()

        val (repo, calls, localStore) = buildOfflineRepo(connectivity) { call ->
            when {
                call.method == "POST" && call.path == "/api/asesorias" -> {
                    serverAdvisories.add(call.bodyJson)
                    201 to """
                        {
                          "ok": true,
                          "asesoria": {
                            "id_asesoria": 900,
                            "boleta_alumno": "2025601632",
                            "num_empleado_profesor": "EMP-3099",
                            "id_materia": 14,
                            "id_bloque": 401,
                            "fecha_asesoria": "2026-12-07",
                            "hora_asesoria": "12:00:00",
                            "motivo_duda": "Duda offline sobre integrales de línea",
                            "estado_asesoria": "Pendiente"
                          }
                        }
                    """.trimIndent()
                }
                call.method == "GET" && call.path == "/api/asesorias" -> 200 to """
                    {
                      "ok": true,
                      "asesorias": [
                        {
                          "id_asesoria": 900,
                          "boleta_alumno": "2025601632",
                          "nombre_alumno": "Jorge Daniel",
                          "num_empleado_profesor": "EMP-3099",
                          "nombre_profesor": "M. en C. Laura Torres",
                          "id_materia": 14,
                          "nombre_materia": "Cálculo Vectorial",
                          "id_bloque": 401,
                          "dia_semana": "Lunes",
                          "hora_inicio": "12:00:00",
                          "hora_fin": "14:00:00",
                          "fecha_asesoria": "2026-12-07",
                          "hora_asesoria": "12:00:00",
                          "motivo_duda": "Duda offline sobre integrales de línea",
                          "estado_asesoria": "Pendiente"
                        }
                      ]
                    }
                """.trimIndent()
                call.method == "GET" && call.path == "/api/profesores/EMP-3099/horarios" -> 200 to """
                    {"ok":true,"horarios":[]}
                """.trimIndent()
                else -> 200 to """{"ok":true}"""
            }
        }

        val slot = ScheduleSlot(
            id = "401",
            blockId = 401,
            professorId = "EMP-3099",
            professorName = "M. en C. Laura Torres",
            subject = "Cálculo Vectorial",
            subjectId = 14,
            cubiculo = "Edif. Básicas 105",
            dayOfWeek = "LUN",
            dayLabel = "Lunes",
            timeSlot = "12:00 - 14:00",
            startTimeRaw = "12:00:00",
            endTimeRaw = "14:00:00",
            status = SlotStatus.DISPONIBLE.wireValue
        )

        // Create booking in Airplane Mode
        val bookRes = repo.bookAdvisorySlot(
            slot = slot,
            topic = "Duda offline sobre integrales de línea",
            studentName = "Jorge Daniel",
            studentEmail = "jgrandeq2400@alumno.ipn.mx",
            studentId = "15",
            studentBoleta = "2025601632",
            dateIsoOverride = "2026-12-07"
        )
        assertTrue(bookRes.isSuccess)
        val localCreated = bookRes.getOrThrow()
        assertEquals(SyncState.PENDING.wireValue, localCreated.syncStatus)
        assertEquals(1, localStore.getPendingActions().size)
        assertTrue(calls.isEmpty())

        // Reconnect and sync
        connectivity.setOnline(true)
        val report = repo.syncPendingActions()
        assertEquals(1, report.syncedCount)
        assertTrue(report.conflictMessages.isEmpty())
        assertEquals(0, localStore.getPendingActions().size)
        assertTrue(calls.any { it.method == "POST" && it.path == "/api/asesorias" })
        assertTrue(serverAdvisories.single().contains("\"motivo_duda\":\"Duda offline sobre integrales de línea\""))

        // Local cache now holds server-confirmed ID 900 with Sincronizado state
        val syncedList = repo.observeStudentAdvisories("15", boletaOverride = "2025601632").first()
        assertEquals("900", syncedList.single().id)
        assertEquals(SyncState.SYNCED.wireValue, syncedList.single().syncStatus)
    }

    @Test
    fun `offline booking conflict HTTP 409 clears stale local item and notifies user`() = runTest {
        val connectivity = FakeConnectivityMonitor(initialOnline = false)
        val (repo, _, localStore) = buildOfflineRepo(connectivity) { call ->
            when {
                call.method == "POST" && call.path == "/api/asesorias" -> {
                    409 to """{"ok":false,"message":"El bloque ya fue reservado por otro alumno"}"""
                }
                else -> 200 to """{"ok":true,"asesorias":[],"horarios":[]}"""
            }
        }

        val slot = ScheduleSlot(
            id = "401",
            blockId = 401,
            professorId = "EMP-3099",
            dayOfWeek = "LUN",
            dayLabel = "Lunes",
            timeSlot = "12:00 - 14:00",
            startTimeRaw = "12:00:00",
            status = SlotStatus.DISPONIBLE.wireValue
        )

        val offlineRes = repo.bookAdvisorySlot(
            slot = slot,
            topic = "Conflicto de concurrencia offline",
            studentName = "Jorge",
            studentEmail = "jgrandeq2400@alumno.ipn.mx",
            studentId = "15",
            studentBoleta = "2025601632",
            dateIsoOverride = "2026-12-07"
        )
        assertTrue(offlineRes.isSuccess)
        assertEquals(1, localStore.getPendingActions().size)

        val events = mutableListOf<String>()
        val collector = launch {
            repo.syncNotificationEvents.collect { events.add(it) }
        }

        connectivity.setOnline(true)
        val report = repo.syncPendingActions()
        assertEquals(0, report.syncedCount)
        assertEquals(1, report.conflictMessages.size)
        assertEquals(0, localStore.getPendingActions().size)
        // Stale local pending advisory was removed after conflict
        assertTrue(localStore.getCachedAdvisories("student:2025601632").isEmpty())

        collector.cancel()
        assertTrue(report.conflictMessages.any { it.contains("reservado", ignoreCase = true) })
    }

    @Test
    fun `multiple queued professor and student actions sync cleanly on reconnection`() = runTest {
        val connectivity = FakeConnectivityMonitor(initialOnline = false)
        val (repo, calls, localStore) = buildOfflineRepo(connectivity) { call ->
            when {
                call.method == "POST" && call.path == "/api/profesores/EMP-1045/horarios" -> {
                    201 to """{"ok":true,"message":"Horario creado"}"""
                }
                call.method == "PATCH" && call.path == "/api/horarios/101" -> {
                    200 to """{"ok":true,"message":"Bloque actualizado"}"""
                }
                call.method == "PUT" && call.path == "/api/usuarios/3" -> {
                    200 to """
                        {
                          "ok": true,
                          "message": "Datos académicos actualizados",
                          "usuario": {
                            "id_usuario": 3,
                            "nombre_completo": "Dr. Carlos Mendoza",
                            "correo_institucional": "cmendoza@ipn.mx",
                            "rol": "Profesor",
                            "num_empleado": "EMP-1045",
                            "academia": "Informática",
                            "cubiculo": "Edif. Gobierno 205",
                            "materias": ["Bases de Datos", "Ingeniería de Software"]
                          }
                        }
                    """.trimIndent()
                }
                call.method == "PATCH" && call.path == "/api/asesorias/88/estado" -> {
                    200 to """{"ok":true,"message":"Estado actualizado"}"""
                }
                else -> 200 to """{"ok":true,"horarios":[],"asesorias":[]}"""
            }
        }

        val prof = Professor(
            id = "EMP-1045",
            name = "Dr. Carlos Mendoza",
            employeeNumber = "EMP-1045",
            department = "Informática",
            cubiculo = "204"
        )
        val existingSlot = ScheduleSlot(
            id = "101",
            blockId = 101,
            professorId = "EMP-1045",
            dayOfWeek = "LUN",
            dayLabel = "Lunes",
            timeSlot = "09:00 - 10:00",
            startTimeRaw = "09:00:00",
            endTimeRaw = "10:00:00",
            status = SlotStatus.DISPONIBLE.wireValue
        )
        val advisory = AdvisoryRequest(
            id = "88",
            studentId = "15",
            studentBoleta = "2025601632",
            professorId = "EMP-1045",
            dayOfWeek = "LUN",
            dayLabel = "Lunes",
            timeSlot = "09:00 - 10:00",
            slotId = "101",
            scheduledStartMillis = System.currentTimeMillis() + 6L * 60L * 60L * 1000L,
            status = AdvisoryStatus.PENDIENTE.wireValue
        )

        // Queue 4 distinct actions while offline
        assertTrue(
            repo.upsertProfessorSlots(
                professor = prof,
                dayCodes = listOf("MAR"),
                startTime = "14:00",
                endTime = "16:00",
                status = SlotStatus.DISPONIBLE,
                existingSlots = listOf(existingSlot)
            ).isSuccess
        )
        assertTrue(
            repo.updateSlotAsProfessor(
                slot = existingSlot,
                dayCode = "LUN",
                startTime = "09:00",
                endTime = "11:00",
                newStatus = SlotStatus.OCUPADO,
                existingSlots = listOf(existingSlot)
            ).isSuccess
        )
        assertTrue(
            repo.updateProfessorProfile(
                displayName = "Dr. Carlos Mendoza",
                academia = "Informática",
                cubiculo = "Edif. Gobierno 205",
                materias = listOf("Bases de Datos", "Ingeniería de Software"),
                idUsuarioOverride = "3",
                numEmpleadoOverride = "EMP-1045"
            ).isSuccess
        )
        assertTrue(
            repo.respondToAdvisoryAsProfessor(
                advisory = advisory,
                approve = true,
                actionUserIdOverride = "3"
            ).isSuccess
        )

        assertEquals(4, localStore.getPendingActions().size)
        assertTrue(calls.isEmpty())

        // Reconnect -> all 4 actions sync cleanly in FIFO order
        connectivity.setOnline(true)
        val report = repo.syncPendingActions()
        assertEquals(4, report.syncedCount)
        assertTrue(report.conflictMessages.isEmpty())
        assertEquals(0, localStore.getPendingActions().size)
        assertFalse(localStore.getPendingActions().isNotEmpty())

        assertTrue(calls.any { it.method == "POST" && it.path == "/api/profesores/EMP-1045/horarios" })
        assertTrue(calls.any { it.method == "PATCH" && it.path == "/api/horarios/101" })
        assertTrue(calls.any { it.method == "PUT" && it.path == "/api/usuarios/3" })
        assertTrue(calls.any { it.method == "PATCH" && it.path == "/api/asesorias/88/estado" })
    }

    @Test
    fun `professor profile photo persists locally sends foto_perfil and becomes visible to students`() = runTest {
        val connectivity = FakeConnectivityMonitor(initialOnline = true)
        val samplePhoto = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/"

        val (repo, calls, localStore) = buildOfflineRepo(connectivity) { call ->
            when {
                call.method == "PUT" && call.path == "/api/usuarios/9" -> 200 to """
                    {
                      "ok": true,
                      "message": "Datos académicos actualizados correctamente",
                      "usuario": {
                        "id_usuario": 9,
                        "nombre_completo": "M. en C. Laura Torres",
                        "correo_institucional": "ltorres@ipn.mx",
                        "rol": "Profesor",
                        "num_empleado": "EMP-3099",
                        "academia": "Ciencias Básicas",
                        "cubiculo": "Edif. Básicas 105"
                      }
                    }
                """.trimIndent()
                call.method == "GET" && call.path == "/api/profesores" -> 200 to """
                    {
                      "ok": true,
                      "profesores": [
                        {
                          "id_usuario": 9,
                          "nombre_completo": "M. en C. Laura Torres",
                          "correo_institucional": "ltorres@ipn.mx",
                          "rol": "Profesor",
                          "num_empleado": "EMP-3099",
                          "academia": "Ciencias Básicas",
                          "cubiculo": "Edif. Básicas 105",
                          "materias": [
                            { "id_materia": 14, "nombre_materia": "Cálculo Vectorial" }
                          ]
                        }
                      ]
                    }
                """.trimIndent()
                else -> 200 to """{"ok":true}"""
            }
        }

        val profProfile = UserProfile(
            id = "9",
            userId = "9",
            displayName = "M. en C. Laura Torres",
            email = "ltorres@ipn.mx",
            institutionalEmail = "ltorres@ipn.mx",
            role = UserRole.PROFESOR.wireValue,
            numeroEmpleado = "EMP-3099",
            professorId = "EMP-3099",
            academia = "Ciencias Básicas",
            cubiculo = "Edif. Básicas 105",
            materias = listOf("Cálculo Vectorial")
        )

        val updateRes = repo.updateProfilePhoto(
            photoData = samplePhoto,
            currentProfileOverride = profProfile
        )
        assertTrue(updateRes.isSuccess)
        assertEquals(samplePhoto, updateRes.getOrThrow().profile.photoUrl)

        val putCall = calls.single { it.method == "PUT" && it.path == "/api/usuarios/9" }
        assertTrue(putCall.bodyJson.contains("\"foto_perfil\":\"$samplePhoto\""))
        assertEquals(samplePhoto, localStore.getProfilePhoto("user:9"))
        assertEquals(samplePhoto, localStore.getProfilePhoto("prof:EMP-3099"))

        // Student observing professors sees the professor's photo even if server response omitted foto_perfil
        val visibleProfessor = repo.observeProfessors().first().single()
        assertEquals(samplePhoto, visibleProfessor.photoUrl)

        // Removing photo clears local cache and sends empty foto_perfil
        val clearRes = repo.updateProfilePhoto(
            photoData = null,
            currentProfileOverride = updateRes.getOrThrow().profile
        )
        assertTrue(clearRes.isSuccess)
        assertEquals("", clearRes.getOrThrow().profile.photoUrl)
        assertEquals(null, localStore.getProfilePhoto("user:9"))
        assertEquals(null, localStore.getProfilePhoto("prof:EMP-3099"))
        assertEquals("", repo.observeProfessors().first().single().photoUrl)
    }

    @Test
    fun `offline profile photo update queues and syncs on reconnect`() = runTest {
        val connectivity = FakeConnectivityMonitor(initialOnline = false)
        val samplePhoto = "data:image/jpeg;base64,R0lGODlhAQABAIAAAAUEBA=="

        val (repo, calls, localStore) = buildOfflineRepo(connectivity) { call ->
            when {
                call.method == "PUT" && call.path == "/api/usuarios/15" -> 200 to """
                    {
                      "ok": true,
                      "message": "Datos académicos actualizados correctamente",
                      "usuario": {
                        "id_usuario": 15,
                        "nombre_completo": "Jorge Daniel Grande Quintana",
                        "correo_institucional": "jgrandeq2400@alumno.ipn.mx",
                        "rol": "Alumno",
                        "boleta": "2025601632",
                        "carrera": "Ciencias de la Informática",
                        "semestre": 4,
                        "foto_perfil": "$samplePhoto"
                      }
                    }
                """.trimIndent()
                else -> 200 to """{"ok":true}"""
            }
        }

        val studentProfile = UserProfile(
            id = "15",
            userId = "15",
            displayName = "Jorge Daniel Grande Quintana",
            email = "jgrandeq2400@alumno.ipn.mx",
            institutionalEmail = "jgrandeq2400@alumno.ipn.mx",
            role = UserRole.ALUMNO.wireValue,
            boleta = "2025601632",
            carrera = "Ciencias de la Informática",
            semestre = "4"
        )

        val offlineRes = repo.updateProfilePhoto(
            photoData = samplePhoto,
            currentProfileOverride = studentProfile
        )
        assertTrue(offlineRes.isSuccess)
        assertEquals(samplePhoto, offlineRes.getOrThrow().profile.photoUrl)
        assertEquals(1, localStore.getPendingActions().size)
        assertTrue(calls.isEmpty())

        connectivity.setOnline(true)
        val report = repo.syncPendingActions()
        assertEquals(1, report.syncedCount)
        assertEquals(0, localStore.getPendingActions().size)
        val putCall = calls.single { it.method == "PUT" && it.path == "/api/usuarios/15" }
        assertTrue(putCall.bodyJson.contains("\"foto_perfil\":\"$samplePhoto\""))
    }
}
