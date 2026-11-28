package com.example.data.repository

import com.example.data.model.AdvisoryStatus
import com.example.data.model.ScheduleSlot
import com.example.data.model.SlotAlreadyBookedException
import com.example.data.model.SlotStatus
import com.example.data.model.UserRole
import com.example.data.network.ApiClient
import kotlinx.coroutines.flow.first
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

class AsesoriasRepositoryRestTest {

    private data class RecordedCall(
        val method: String,
        val path: String,
        val query: String,
        val bodyJson: String
    )

    private fun buildRepository(
        handler: (RecordedCall) -> Pair<Int, String>
    ): Pair<AsesoriasRepository, MutableList<RecordedCall>> {
        val recorded = mutableListOf<RecordedCall>()

        val mockInterceptor = Interceptor { chain ->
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
            baseUrl = "https://backend-asesorias-upiicsa-production.up.railway.app",
            extraInterceptors = listOf(mockInterceptor)
        )
        return AsesoriasRepository(api = api, sessionPreferences = null) to recorded
    }

    @Test
    fun `api base url points to production Railway backend`() {
        assertEquals(
            "https://backend-asesorias-upiicsa-production.up.railway.app",
            ApiClient.API_BASE_URL
        )
    }

    @Test
    fun `checkHealth calls GET api health and parses ok message`() = runTest {
        val (repo, calls) = buildRepository { _ ->
            200 to """{"ok":true,"message":"API y PostgreSQL activos"}"""
        }

        val result = repo.checkHealth()
        assertTrue(result.isSuccess)
        assertEquals("API y PostgreSQL activos", result.getOrThrow())
        assertEquals("GET", calls.single().method)
        assertEquals("/api/health", calls.single().path)
    }

    @Test
    fun `loginStudent posts to api login with Alumno rol and maps usuario`() = runTest {
        val (repo, calls) = buildRepository { _ ->
            200 to """
                {
                  "ok": true,
                  "usuario": {
                    "id_usuario": 15,
                    "nombre_completo": "Jorge Daniel Grande Quintana",
                    "correo_institucional": "jgrandeq2400@alumno.ipn.mx",
                    "rol": "Alumno",
                    "boleta": "2025601632",
                    "carrera": "Licenciatura en Ciencias de la Informática",
                    "semestre": 4
                  }
                }
            """.trimIndent()
        }

        assertTrue(repo.loginStudent("20256", "Akira600fgq.").isFailure)
        assertTrue(calls.isEmpty())

        val result = repo.loginStudent("2025601632", "Akira600fgq.")
        assertTrue(result.isSuccess)
        val user = result.getOrThrow()
        assertEquals(UserRole.ALUMNO, user.userRole)
        assertEquals("15", user.id)
        assertEquals("2025601632", user.boleta)
        assertEquals("4", user.semestre)
        assertEquals("jgrandeq2400@alumno.ipn.mx", user.resolvedEmail)
        assertEquals("/api/login", calls.single().path)
        assertTrue(calls.single().bodyJson.contains("\"rol\":\"Alumno\""))
        assertTrue(calls.single().bodyJson.contains("\"identificador\":\"2025601632\""))
        assertTrue(calls.single().bodyJson.contains("\"contrasena\":\"Akira600fgq.\""))
    }

    @Test
    fun `loginProfessor enforces ipn mx domain and posts to api login`() = runTest {
        val (repo, calls) = buildRepository { _ ->
            200 to """
                {
                  "ok": true,
                  "usuario": {
                    "id_usuario": 3,
                    "nombre_completo": "Dr. Carlos Mendoza Ríos",
                    "correo_institucional": "cmendoza@ipn.mx",
                    "rol": "Profesor",
                    "num_empleado": "EMP-1045",
                    "academia": "Academia de Computación",
                    "cubiculo": "Edif. Gobierno 204"
                  }
                }
            """.trimIndent()
        }

        assertTrue(repo.loginProfessor("usuario@alumno.ipn.mx", "secret123").isFailure)
        assertTrue(calls.isEmpty())

        val result = repo.loginProfessor("cmendoza@ipn.mx", "secret123")
        assertTrue(result.isSuccess)
        val user = result.getOrThrow()
        assertEquals(UserRole.PROFESOR, user.userRole)
        assertEquals("EMP-1045", user.numeroEmpleado)
        assertEquals("EMP-1045", user.professorId)
        assertEquals("Academia de Computación", user.academia)
        assertEquals("Edif. Gobierno 204", user.cubiculo)
        assertEquals("/api/login", calls.single().path)
        assertTrue(calls.single().bodyJson.contains("\"rol\":\"Profesor\""))
        assertTrue(calls.single().bodyJson.contains("\"identificador\":\"cmendoza@ipn.mx\""))
    }

    @Test
    fun `registerStudent and registerProfessor post exact PostgreSQL payloads`() = runTest {
        val (repo, calls) = buildRepository { call ->
            if (call.bodyJson.contains("\"rol\":\"Alumno\"")) {
                201 to """
                    {
                      "ok": true,
                      "usuario": {
                        "id_usuario": 22,
                        "nombre_completo": "Jorge Daniel Grande Quintana",
                        "correo_institucional": "jgrandeq2400@alumno.ipn.mx",
                        "rol": "Alumno",
                        "boleta": "2025601632",
                        "carrera": "Ciencias de la Informática",
                        "semestre": 4
                      }
                    }
                """.trimIndent()
            } else {
                201 to """
                    {
                      "ok": true,
                      "usuario": {
                        "id_usuario": 23,
                        "nombre_completo": "Dra. Sofía Navarro",
                        "correo_institucional": "snavarro@ipn.mx",
                        "rol": "Profesor",
                        "num_empleado": "EMP-1045",
                        "academia": "Informática",
                        "cubiculo": "Cubículo 302"
                      }
                    }
                """.trimIndent()
            }
        }

        val studentReg = repo.registerStudent(
            fullName = "Jorge Daniel Grande Quintana",
            boleta = "2025601632",
            email = "jgrandeq2400@alumno.ipn.mx",
            carrera = "Ciencias de la Informática",
            semestre = "4",
            password = "password123"
        )
        assertTrue(studentReg.isSuccess)
        assertEquals("/api/register", calls[0].path)
        assertTrue(calls[0].bodyJson.contains("\"semestre\":4"))
        assertTrue(calls[0].bodyJson.contains("\"correo_institucional\":\"jgrandeq2400@alumno.ipn.mx\""))
        assertFalse(calls[0].bodyJson.contains("\"num_empleado\""))

        val profReg = repo.registerProfessor(
            fullName = "Dra. Sofía Navarro",
            numeroEmpleado = "EMP-1045",
            email = "snavarro@ipn.mx",
            academia = "Informática",
            cubiculo = "Cubículo 302",
            password = "password123"
        )
        assertTrue(profReg.isSuccess)
        assertEquals("/api/register", calls[1].path)
        assertTrue(calls[1].bodyJson.contains("\"num_empleado\":\"EMP-1045\""))
        assertTrue(calls[1].bodyJson.contains("\"cubiculo\":\"Cubículo 302\""))
    }

    @Test
    fun `observeSlotsForProfessor normalizes Railway horarios payload`() = runTest {
        val (repo, calls) = buildRepository { _ ->
            200 to """
                {
                  "ok": true,
                  "horarios": [
                    {
                      "id_bloque": 101,
                      "num_empleado": "EMP-1045",
                      "dia_semana": "Lunes",
                      "hora_inicio": "09:00:00",
                      "hora_fin": "10:00:00",
                      "estado_bloque": "Disponible",
                      "motivo_bloqueo": null
                    },
                    {
                      "id_bloque": 102,
                      "num_empleado": "EMP-1045",
                      "dia_semana": "Miercoles",
                      "hora_inicio": "10:00:00",
                      "hora_fin": "11:00:00",
                      "estado_bloque": "Ocupado",
                      "motivo_bloqueo": "Asesoría previa"
                    }
                  ]
                }
            """.trimIndent()
        }

        val slots = repo.observeSlotsForProfessor("EMP-1045").first()
        assertEquals("/api/profesores/EMP-1045/horarios", calls.single().path)
        assertEquals(2, slots.size)
        assertEquals(101, slots[0].blockId)
        assertEquals("LUN", slots[0].dayOfWeek)
        assertEquals("09:00 - 10:00", slots[0].timeSlot)
        assertEquals("09:00:00", slots[0].startTimeRaw)
        assertEquals(SlotStatus.DISPONIBLE, slots[0].slotStatus)

        assertEquals("MIE", slots[1].dayOfWeek)
        assertEquals(SlotStatus.OCUPADO, slots[1].slotStatus)
        assertEquals("Asesoría previa", slots[1].blockReason)
    }

    @Test
    fun `bookAdvisorySlot posts exact Railway payload and keeps Pendiente status`() = runTest {
        val (repo, calls) = buildRepository { _ ->
            201 to """
                {
                  "ok": true,
                  "asesoria": {
                    "id_asesoria": 55,
                    "boleta_alumno": "2025601632",
                    "num_empleado_profesor": "EMP-1045",
                    "id_materia": 1,
                    "id_bloque": 101,
                    "fecha_asesoria": "2026-11-30",
                    "hora_asesoria": "09:00:00",
                    "motivo_duda": "Duda sobre árboles AVL y rotaciones",
                    "estado": "Pendiente"
                  }
                }
            """.trimIndent()
        }

        val slot = ScheduleSlot(
            id = "101",
            blockId = 101,
            professorId = "EMP-1045",
            professorName = "Dr. Carlos Mendoza",
            subject = "Estructuras de Datos",
            subjectId = 1,
            cubiculo = "Cubículo 204",
            dayOfWeek = "LUN",
            dayLabel = "Lunes",
            timeSlot = "09:00 - 10:00",
            startTimeRaw = "09:00:00",
            status = SlotStatus.DISPONIBLE.wireValue
        )

        val res = repo.bookAdvisorySlot(
            slot = slot,
            topic = "Duda sobre árboles AVL y rotaciones",
            studentName = "Jorge Daniel",
            studentEmail = "jgrandeq2400@alumno.ipn.mx",
            studentId = "15",
            studentBoleta = "2025601632",
            studentCarrera = "Ciencias de la Informática",
            studentSemestre = "4"
        )

        assertTrue(res.isSuccess)
        val created = res.getOrThrow()
        assertEquals("55", created.id)
        assertEquals(AdvisoryStatus.PENDIENTE, created.advisoryStatus)
        assertEquals("/api/asesorias", calls.single().path)
        assertTrue(calls.single().bodyJson.contains("\"boleta_alumno\":\"2025601632\""))
        assertTrue(calls.single().bodyJson.contains("\"num_empleado_profesor\":\"EMP-1045\""))
        assertTrue(calls.single().bodyJson.contains("\"id_materia\":1"))
        assertTrue(calls.single().bodyJson.contains("\"id_bloque\":101"))
        assertTrue(calls.single().bodyJson.contains("\"hora_asesoria\":\"09:00:00\""))
        assertTrue(calls.single().bodyJson.contains("\"motivo_duda\":\"Duda sobre árboles AVL y rotaciones\""))
    }

    @Test
    fun `http 401 409 500 and network errors return readable Spanish messages`() = runTest {
        val (repo401, _) = buildRepository { _ ->
            401 to """{"ok":false,"message":"Credenciales inválidas"}"""
        }
        val err401 = repo401.loginStudent("2025601632", "wrong").exceptionOrNull()
        assertEquals("Credenciales inválidas", err401?.message)

        val (repo409, _) = buildRepository { _ ->
            409 to """{"ok":false,"error":"El bloque ya está ocupado"}"""
        }
        val slot = ScheduleSlot(
            id = "101",
            blockId = 101,
            professorId = "EMP-1045",
            dayOfWeek = "LUN",
            dayLabel = "Lunes",
            timeSlot = "09:00 - 10:00",
            startTimeRaw = "09:00:00"
        )
        val err409 = repo409.bookAdvisorySlot(
            slot = slot,
            topic = "Duda sobre grafos",
            studentName = "Ana",
            studentEmail = "ana@alumno.ipn.mx",
            studentBoleta = "2025601632"
        ).exceptionOrNull()
        assertTrue(err409 is SlotAlreadyBookedException)
        assertEquals("El bloque ya está ocupado", err409?.message)

        val (repo500, _) = buildRepository { _ -> 500 to "" }
        val err500 = repo500.loginProfessor("docente@ipn.mx", "123456").exceptionOrNull()
        assertTrue(err500?.message?.contains("HTTP 500") == true)

        val offlineApi = ApiClient.create(
            tokenProvider = { null },
            baseUrl = "https://backend-asesorias-upiicsa-production.up.railway.app",
            extraInterceptors = listOf(Interceptor { throw IOException("timeout") })
        )
        val offlineRepo = AsesoriasRepository(api = offlineApi, sessionPreferences = null)
        val netErr = offlineRepo.loginStudent("2025601632", "123456").exceptionOrNull()
        assertTrue(netErr?.message?.contains("Railway") == true)
    }

    @Test
    fun `updateStudentProfile and updateProfessorProfile call PUT api usuarios idUsuario and return server message`() = runTest {
        val (repo, calls) = buildRepository { call ->
            if (call.bodyJson.contains("\"rol\":\"Alumno\"")) {
                200 to """
                    {
                      "ok": true,
                      "message": "Datos académicos actualizados correctamente",
                      "usuario": {
                        "id_usuario": 15,
                        "nombre_completo": "Jorge Daniel Grande Q.",
                        "correo_institucional": "jgrandeq2400@alumno.ipn.mx",
                        "rol": "Alumno",
                        "boleta": "2025601632",
                        "carrera": "Ingeniería en Informática",
                        "semestre": 5
                      }
                    }
                """.trimIndent()
            } else {
                200 to """
                    {
                      "ok": true,
                      "message": "Datos académicos actualizados correctamente",
                      "usuario": {
                        "id_usuario": 3,
                        "nombre_completo": "Dr. Carlos Mendoza",
                        "correo_institucional": "cmendoza@ipn.mx",
                        "rol": "Profesor",
                        "num_empleado": "EMP-1045",
                        "academia": "Academia de Sistemas",
                        "cubiculo": "Edif. Cultural 110"
                      }
                    }
                """.trimIndent()
            }
        }

        val studentRes = repo.updateStudentProfile(
            displayName = "Jorge Daniel Grande Q.",
            boleta = "2025601632",
            carrera = "Ingeniería en Informática",
            semestre = "5",
            idUsuarioOverride = "15"
        )
        assertTrue(studentRes.isSuccess)
        val studentResult = studentRes.getOrThrow()
        assertEquals("Datos académicos actualizados correctamente", studentResult.message)
        assertEquals("5", studentResult.profile.semestre)
        assertEquals("PUT", calls[0].method)
        assertEquals("/api/usuarios/15", calls[0].path)
        assertTrue(calls[0].bodyJson.contains("\"semestre\":5"))

        val profRes = repo.updateProfessorProfile(
            displayName = "Dr. Carlos Mendoza",
            academia = "Academia de Sistemas",
            cubiculo = "Edif. Cultural 110",
            materias = listOf("Estructuras de Datos"),
            idUsuarioOverride = "3",
            numEmpleadoOverride = "EMP-1045"
        )
        assertTrue(profRes.isSuccess)
        val profResult = profRes.getOrThrow()
        assertEquals("Edif. Cultural 110", profResult.profile.cubiculo)
        assertEquals(listOf("Estructuras de Datos"), profResult.profile.materias)
        assertEquals("PUT", calls[1].method)
        assertEquals("/api/usuarios/3", calls[1].path)
        assertTrue(calls[1].bodyJson.contains("\"num_empleado\":\"EMP-1045\""))
        assertTrue(calls[1].bodyJson.contains("\"cubiculo\":\"Edif. Cultural 110\""))
    }

    @Test
    fun `updateStudentProfile surfaces HTTP 404 and 409 messages cleanly`() = runTest {
        val (repo404, _) = buildRepository { _ ->
            404 to """{"ok":false,"message":"Usuario no encontrado en PostgreSQL"}"""
        }
        val err404 = repo404.updateStudentProfile(
            displayName = "Jorge Daniel",
            boleta = "2025601632",
            carrera = "Informática",
            semestre = "4",
            idUsuarioOverride = "999"
        ).exceptionOrNull()
        assertEquals("Usuario no encontrado en PostgreSQL", err404?.message)

        val (repo409, _) = buildRepository { _ ->
            409 to """{"ok":false,"message":"La boleta ya está asignada a otro alumno"}"""
        }
        val err409 = repo409.updateStudentProfile(
            displayName = "Jorge Daniel",
            boleta = "2025601632",
            carrera = "Informática",
            semestre = "4",
            idUsuarioOverride = "15"
        ).exceptionOrNull()
        assertEquals("La boleta ya está asignada a otro alumno", err409?.message)
    }

    @Test
    fun `upsertProfessorSlots validates custom range, frontend overlap, motivo_bloqueo, and posts to Railway`() = runTest {
        val (repo, calls) = buildRepository { call ->
            if (call.method == "POST" && call.path == "/api/profesores/EMP-1045/horarios") {
                201 to """{"ok":true,"message":"Horario publicado correctamente"}"""
            } else {
                404 to """{"ok":false,"message":"Ruta no encontrada"}"""
            }
        }

        val prof = com.example.data.model.Professor(
            id = "EMP-1045",
            name = "Dr. Carlos Mendoza",
            employeeNumber = "EMP-1045",
            department = "Computación",
            subject = "Estructuras de Datos",
            cubiculo = "204"
        )
        val existingSlots = listOf(
            ScheduleSlot(
                id = "101",
                blockId = 101,
                professorId = "EMP-1045",
                dayOfWeek = "LUN",
                dayLabel = "Lunes",
                timeSlot = "15:00 - 17:00",
                startTimeRaw = "15:00:00",
                endTimeRaw = "17:00:00"
            )
        )

        // 1. End time <= start time fails locally without hitting network
        val invalidRange = repo.upsertProfessorSlots(
            professor = prof,
            dayCodes = listOf("LUN"),
            startTime = "16:00",
            endTime = "15:00",
            status = SlotStatus.DISPONIBLE,
            existingSlots = existingSlots
        )
        assertTrue(invalidRange.isFailure)
        assertTrue(invalidRange.exceptionOrNull()?.message?.contains("mayor") == true)
        assertTrue(calls.isEmpty())

        // 2. Frontend overlap [14:00, 16:00) vs [15:00, 17:00) blocks API call
        val overlap = repo.upsertProfessorSlots(
            professor = prof,
            dayCodes = listOf("LUN"),
            startTime = "14:00",
            endTime = "16:00",
            status = SlotStatus.DISPONIBLE,
            existingSlots = existingSlots
        )
        assertTrue(overlap.exceptionOrNull() is com.example.data.model.ScheduleOverlapException)
        assertTrue(overlap.exceptionOrNull()?.message?.contains("traslapa") == true)
        assertTrue(calls.isEmpty())

        // 3. Inhabilitado without motivo_bloqueo fails locally
        val missingReason = repo.upsertProfessorSlots(
            professor = prof,
            dayCodes = listOf("MAR"),
            startTime = "14:00",
            endTime = "17:00",
            status = SlotStatus.INHABILITADO,
            blockReason = " ",
            existingSlots = existingSlots
        )
        assertTrue(missingReason.isFailure)
        assertTrue(calls.isEmpty())

        // 4. Valid 3-hour block on Tuesday and Wednesday succeeds
        val okCreate = repo.upsertProfessorSlots(
            professor = prof,
            dayCodes = listOf("MAR", "MIE"),
            startTime = "14:00",
            endTime = "17:00",
            status = SlotStatus.INHABILITADO,
            blockReason = "Junta de academia",
            existingSlots = existingSlots
        )
        assertTrue(okCreate.isSuccess)
        assertEquals("POST", calls.single().method)
        assertEquals("/api/profesores/EMP-1045/horarios", calls.single().path)
        assertTrue(calls.single().bodyJson.contains("\"hora_inicio\":\"14:00:00\""))
        assertTrue(calls.single().bodyJson.contains("\"hora_fin\":\"17:00:00\""))
        assertTrue(calls.single().bodyJson.contains("\"estado_bloque\":\"Inhabilitado\""))
        assertTrue(calls.single().bodyJson.contains("\"motivo_bloqueo\":\"Junta de academia\""))
    }

    @Test
    fun `updateSlotAsProfessor calls PATCH, handles 409 overlap, and deleteSlotAsProfessor calls DELETE`() = runTest {
        val (repo, calls) = buildRepository { call ->
            when {
                call.method == "PATCH" && call.path == "/api/horarios/101" -> {
                    200 to """{"ok":true,"message":"Bloque actualizado"}"""
                }
                call.method == "PATCH" && call.path == "/api/horarios/102" -> {
                    409 to """{"ok":false,"message":"El bloque se traslapa en PostgreSQL"}"""
                }
                call.method == "DELETE" && call.path == "/api/horarios/101" -> {
                    200 to """{"ok":true,"message":"Bloque eliminado"}"""
                }
                else -> 404 to """{"ok":false,"message":"No encontrado"}"""
            }
        }

        val slot101 = ScheduleSlot(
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
        val slot102 = slot101.copy(id = "102", blockId = 102, dayOfWeek = "MAR", dayLabel = "Martes")

        val patchOk = repo.updateSlotAsProfessor(
            slot = slot101,
            dayCode = "LUN",
            startTime = "09:00",
            endTime = "11:00",
            newStatus = SlotStatus.OCUPADO,
            existingSlots = listOf(slot101, slot102)
        )
        assertTrue(patchOk.isSuccess)
        assertEquals("PATCH", calls[0].method)
        assertEquals("/api/horarios/101", calls[0].path)
        assertTrue(calls[0].bodyJson.contains("\"estado_bloque\":\"Ocupado\""))
        assertTrue(calls[0].bodyJson.contains("\"hora_fin\":\"11:00:00\""))

        val patch409 = repo.updateSlotAsProfessor(
            slot = slot102,
            dayCode = "MAR",
            startTime = "09:00",
            endTime = "11:00",
            newStatus = SlotStatus.DISPONIBLE,
            existingSlots = listOf(slot101, slot102)
        )
        assertTrue(patch409.exceptionOrNull() is com.example.data.model.ScheduleOverlapException)
        assertEquals("El bloque se traslapa en PostgreSQL", patch409.exceptionOrNull()?.message)

        val deleteOk = repo.deleteSlotAsProfessor(slot101)
        assertTrue(deleteOk.isSuccess)
        assertEquals("DELETE", calls[2].method)
        assertEquals("/api/horarios/101", calls[2].path)
    }

    @Test
    fun `updateProfessorMetadata delegates to PUT api usuarios idUsuario`() = runTest {
        val (repo, calls) = buildRepository { _ ->
            200 to """
                {
                  "ok": true,
                  "message": "Datos académicos actualizados correctamente",
                  "usuario": {
                    "id_usuario": 3,
                    "nombre_completo": "Dr. Carlos Mendoza Ríos",
                    "correo_institucional": "cmendoza@ipn.mx",
                    "rol": "Profesor",
                    "num_empleado": "EMP-1045",
                    "academia": "Informática",
                    "cubiculo": "Edif. Gobierno 205"
                  }
                }
            """.trimIndent()
        }

        val res = repo.updateProfessorMetadata(
            professorId = "EMP-1045",
            name = "Dr. Carlos Mendoza Ríos",
            subject = "Estructuras de Datos",
            department = "Informática",
            cubiculo = "Edif. Gobierno 205",
            idUsuarioOverride = "3"
        )
        assertTrue(res.isSuccess)
        assertEquals("PUT", calls.single().method)
        assertEquals("/api/usuarios/3", calls.single().path)
        assertTrue(calls.single().bodyJson.contains("\"rol\":\"Profesor\""))
        assertTrue(calls.single().bodyJson.contains("\"cubiculo\":\"Edif. Gobierno 205\""))
    }

    @Test
    fun `same time range on different days does not trigger overlap on create or update`() = runTest {
        val (repo, calls) = buildRepository { call ->
            when {
                call.method == "POST" && call.path == "/api/profesores/EMP-1045/horarios" -> {
                    201 to """{"ok":true,"message":"Horario publicado correctamente"}"""
                }
                call.method == "PATCH" && call.path == "/api/horarios/202" -> {
                    200 to """{"ok":true,"message":"Bloque actualizado correctamente"}"""
                }
                else -> 404 to """{"ok":false,"message":"No encontrado"}"""
            }
        }

        val prof = com.example.data.model.Professor(
            id = "EMP-1045",
            name = "Dr. Carlos Mendoza",
            employeeNumber = "EMP-1045"
        )
        val mondayBlock = ScheduleSlot(
            id = "201",
            blockId = 201,
            professorId = "EMP-1045",
            dayOfWeek = "LUN",
            dayLabel = "Lunes",
            timeSlot = "14:00 - 16:00",
            startTimeRaw = "14:00:00",
            endTimeRaw = "16:00:00"
        )
        val tuesdayBlock = ScheduleSlot(
            id = "202",
            blockId = 202,
            professorId = "EMP-1045",
            dayOfWeek = "MAR",
            dayLabel = "Martes",
            timeSlot = "09:00 - 10:00",
            startTimeRaw = "09:00:00",
            endTimeRaw = "10:00:00"
        )

        // Creating Tuesday 14:00 - 16:00 when Monday 14:00 - 16:00 exists must succeed
        val createTuesday = repo.upsertProfessorSlots(
            professor = prof,
            dayCodes = listOf("MAR"),
            startTime = "14:00",
            endTime = "16:00",
            status = SlotStatus.DISPONIBLE,
            existingSlots = listOf(mondayBlock)
        )
        assertTrue(createTuesday.isSuccess)
        assertEquals("POST", calls[0].method)

        // Editing Tuesday block 202 to 14:00 - 16:00 when Monday 14:00 - 16:00 exists must succeed
        val updateTuesday = repo.updateSlotAsProfessor(
            slot = tuesdayBlock,
            dayCode = "MAR",
            startTime = "14:00",
            endTime = "16:00",
            newStatus = SlotStatus.DISPONIBLE,
            existingSlots = listOf(mondayBlock, tuesdayBlock)
        )
        assertTrue(updateTuesday.isSuccess)
        assertEquals("PATCH", calls[1].method)
        assertEquals("/api/horarios/202", calls[1].path)

        // Editing Monday block 201 itself from 14:00-16:00 to 14:00-17:00 excludes itself and succeeds
        val selfEditResult = com.example.data.model.ScheduleTimeUtils.findOverlappingSlot(
            dayOfWeek = "Lunes",
            startMinutes = 14 * 60,
            endMinutes = 17 * 60,
            existingSlots = listOf(mondayBlock, tuesdayBlock),
            excludeSlotId = mondayBlock.id,
            excludeBlockId = mondayBlock.blockId
        )
        assertEquals(null, selfEditResult)
    }

    @Test
    fun `updateProfessorProfile sends materias array and parses object catalog`() = runTest {
        val (repo, calls) = buildRepository { _ ->
            200 to """
                {
                  "ok": true,
                  "message": "Datos académicos actualizados correctamente",
                  "usuario": {
                    "id_usuario": 3,
                    "nombre_completo": "Dr. Carlos Mendoza Ríos",
                    "correo_institucional": "cmendoza@ipn.mx",
                    "rol": "Profesor",
                    "num_empleado": "EMP-1045",
                    "academia": "Informática",
                    "cubiculo": "Edif. Gobierno 204",
                    "materias": [
                      { "id_materia": 7, "nombre_materia": "Redes de Computadoras" },
                      { "id_materia": 8, "nombre_materia": "Sistemas Operativos" }
                    ]
                  }
                }
            """.trimIndent()
        }

        val res = repo.updateProfessorProfile(
            displayName = "Dr. Carlos Mendoza Ríos",
            academia = "Informática",
            cubiculo = "Edif. Gobierno 204",
            materias = listOf("Redes de Computadoras", "Sistemas Operativos"),
            idUsuarioOverride = "3",
            numEmpleadoOverride = "EMP-1045"
        )

        assertTrue(res.isSuccess)
        val profile = res.getOrThrow().profile
        assertEquals(listOf("Redes de Computadoras", "Sistemas Operativos"), profile.materias)
        assertEquals(7, profile.subjectCatalog[0].id)
        assertEquals(8, profile.subjectCatalog[1].id)
        assertEquals("PUT", calls.single().method)
        assertEquals("/api/usuarios/3", calls.single().path)
        assertTrue(calls.single().bodyJson.contains("\"materias\":[\"Redes de Computadoras\",\"Sistemas Operativos\"]"))
    }

    @Test
    fun `observeProfessors and observeSlotsForProfessor load real backend professors and materias`() = runTest {
        val (repo, calls) = buildRepository { call ->
            when {
                call.method == "GET" && call.path == "/api/profesores" -> {
                    200 to """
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
                }
                call.method == "GET" && call.path == "/api/profesores/EMP-3099/horarios" -> {
                    200 to """
                        {
                          "ok": true,
                          "profesor": {
                            "id_usuario": 9,
                            "nombre_completo": "M. en C. Laura Torres",
                            "correo_institucional": "ltorres@ipn.mx",
                            "rol": "Profesor",
                            "num_empleado": "EMP-3099",
                            "academia": "Ciencias Básicas",
                            "cubiculo": "Edif. Básicas 105"
                          },
                          "materias": [
                            { "id_materia": 14, "nombre_materia": "Cálculo Vectorial" },
                            { "id_materia": 15, "nombre_materia": "Ecuaciones Diferenciales" }
                          ],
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
                }
                else -> 404 to """{"ok":false}"""
            }
        }

        val profs = repo.observeProfessors().first()
        assertEquals("/api/profesores", calls[0].path)
        assertEquals(1, profs.size)
        assertEquals("M. en C. Laura Torres", profs[0].name)
        assertEquals("ltorres@ipn.mx", profs[0].email)
        assertEquals(listOf("Cálculo Vectorial"), profs[0].subjects)

        val slots = repo.observeSlotsForProfessor("EMP-3099").first()
        assertEquals("/api/profesores/EMP-3099/horarios", calls[1].path)
        assertEquals(1, slots.size)
        assertEquals("M. en C. Laura Torres", slots[0].professorName)
        assertEquals("Cálculo Vectorial", slots[0].subject)
        assertEquals(14, slots[0].subjectId)
        assertEquals("Edif. Básicas 105", slots[0].cubiculo)
    }

    @Test
    fun `advisories history, status PATCH, and notifications connect to Railway endpoints`() = runTest {
        val (repo, calls) = buildRepository { call ->
            when {
                call.method == "GET" && call.path == "/api/asesorias" && call.query.contains("boleta=2025601632") -> {
                    200 to """
                        {
                          "ok": true,
                          "asesorias": [
                            {
                              "id_asesoria": 88,
                              "boleta_alumno": "2025601632",
                              "nombre_alumno": "Jorge Daniel",
                              "num_empleado_profesor": "EMP-3099",
                              "nombre_profesor": "M. en C. Laura Torres",
                              "cubiculo": "Edif. Básicas 105",
                              "id_materia": 14,
                              "nombre_materia": "Cálculo Vectorial",
                              "id_bloque": 401,
                              "dia_semana": "Lunes",
                              "hora_inicio": "12:00:00",
                              "hora_fin": "14:00:00",
                              "fecha_asesoria": "2026-12-07",
                              "hora_asesoria": "12:00:00",
                              "motivo_duda": "Derivadas direccionales",
                              "estado": "Pendiente"
                            }
                          ]
                        }
                    """.trimIndent()
                }
                call.method == "GET" && call.path == "/api/asesorias" && call.query.contains("numEmpleado=EMP-3099") -> {
                    200 to """
                        {
                          "ok": true,
                          "asesorias": [
                            {
                              "id_asesoria": 88,
                              "boleta_alumno": "2025601632",
                              "nombre_alumno": "Jorge Daniel",
                              "carrera_alumno": "Ciencias de la Informática",
                              "semestre_alumno": "4",
                              "correo_alumno": "jgrandeq2400@alumno.ipn.mx",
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
                              "estado": "Pendiente"
                            }
                          ]
                        }
                    """.trimIndent()
                }
                call.method == "PATCH" && call.path == "/api/asesorias/88/estado" -> {
                    200 to """{"ok":true,"message":"Estado actualizado"}"""
                }
                call.method == "GET" && call.path == "/api/notificaciones" && call.query.contains("idUsuario=15") -> {
                    200 to """
                        {
                          "ok": true,
                          "notificaciones": [
                            {
                              "id_notificacion": 501,
                              "id_asesoria": 88,
                              "titulo": "Asesoría confirmada",
                              "mensaje": "M. en C. Laura Torres confirmó tu asesoría.",
                              "estado": "Confirmada",
                              "nombre_materia": "Cálculo Vectorial",
                              "nombre_profesor": "M. en C. Laura Torres",
                              "horario": "Lunes 12:00 - 14:00",
                              "leida": false
                            }
                          ]
                        }
                    """.trimIndent()
                }
                else -> 404 to """{"ok":false}"""
            }
        }

        val studentList = repo.observeStudentAdvisories("15", boletaOverride = "2025601632").first()
        assertEquals(1, studentList.size)
        assertEquals("Cálculo Vectorial", studentList[0].subject)
        assertEquals("M. en C. Laura Torres", studentList[0].professorName)

        val profList = repo.observeProfessorAdvisories("EMP-3099").first()
        assertEquals(1, profList.size)
        assertEquals("Ciencias de la Informática", profList[0].studentCarrera)
        assertEquals("Derivadas direccionales", profList[0].topic)

        val approveRes = repo.respondToAdvisoryAsProfessor(profList[0], approve = true)
        assertTrue(approveRes.isSuccess)
        assertEquals("PATCH", calls[2].method)
        assertEquals("/api/asesorias/88/estado", calls[2].path)
        assertTrue(calls[2].bodyJson.contains("\"estado_asesoria\":\"Agendada\""))

        val notifs = repo.observeNotifications("15").first()
        assertEquals(1, notifs.size)
        assertEquals("88", notifs[0].advisoryId)
        assertEquals("Cálculo Vectorial", notifs[0].subject)
        assertFalse(notifs[0].isRead)
    }

    @Test
    fun `cancel reject and accept send estado_asesoria with motivo_rechazo id_usuario_accion and reload data`() = runTest {
        val (repo, calls) = buildRepository { call ->
            when {
                call.method == "PATCH" && call.path == "/api/asesorias/88/estado" -> {
                    200 to """{"ok":true,"message":"Estado actualizado"}"""
                }
                call.method == "GET" && call.path == "/api/asesorias" -> {
                    200 to """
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
                              "estado_asesoria": "Agendada"
                            }
                          ]
                        }
                    """.trimIndent()
                }
                call.method == "GET" && call.path == "/api/profesores/EMP-3099/horarios" -> {
                    200 to """{"ok":true,"horarios":[]}"""
                }
                else -> 404 to """{"ok":false}"""
            }
        }

        val futureStart = System.currentTimeMillis() + 5L * 60L * 60L * 1000L
        val advisory = com.example.data.model.AdvisoryRequest(
            id = "88",
            studentId = "15",
            studentBoleta = "2025601632",
            professorId = "EMP-3099",
            professorName = "M. en C. Laura Torres",
            subject = "Cálculo Vectorial",
            dayOfWeek = "LUN",
            dayLabel = "Lunes",
            timeSlot = "12:00 - 14:00",
            slotId = "401",
            scheduledStartMillis = futureStart,
            status = "Pendiente"
        )

        val rejectRes = repo.respondToAdvisoryAsProfessor(
            advisory = advisory,
            approve = false,
            rejectionReason = "Junta académica en ese horario",
            actionUserIdOverride = "9"
        )
        assertTrue(rejectRes.isSuccess)
        val rejectPatch = calls.first { it.method == "PATCH" }
        assertTrue(rejectPatch.bodyJson.contains("\"estado_asesoria\":\"Rechazada\""))
        assertTrue(rejectPatch.bodyJson.contains("\"motivo_rechazo\":\"Junta académica en ese horario\""))
        assertTrue(rejectPatch.bodyJson.contains("\"id_usuario_accion\":9"))
        assertTrue(calls.any { it.method == "GET" && it.path == "/api/asesorias" })
        assertTrue(calls.any { it.method == "GET" && it.path == "/api/profesores/EMP-3099/horarios" })

        calls.clear()
        val cancelStudentRes = repo.cancelAdvisory(
            advisory = advisory,
            actionUserIdOverride = "15"
        )
        assertTrue(cancelStudentRes.isSuccess)
        val studentCancelPatch = calls.first { it.method == "PATCH" }
        assertTrue(studentCancelPatch.bodyJson.contains("\"estado_asesoria\":\"Cancelada\""))
        assertTrue(studentCancelPatch.bodyJson.contains("\"id_usuario_accion\":15"))
        assertTrue(calls.any { it.method == "GET" && it.path == "/api/asesorias" })
        assertTrue(calls.any { it.method == "GET" && it.path == "/api/profesores/EMP-3099/horarios" })

        calls.clear()
        val cancelProfRes = repo.cancelConfirmedAdvisoryAsProfessor(
            advisory = advisory.copy(status = "Agendada"),
            actionUserIdOverride = "9"
        )
        assertTrue(cancelProfRes.isSuccess)
        val profCancelPatch = calls.first { it.method == "PATCH" }
        assertTrue(profCancelPatch.bodyJson.contains("\"estado_asesoria\":\"Cancelada\""))
        assertTrue(profCancelPatch.bodyJson.contains("\"id_usuario_accion\":9"))

        val parsedAdvisories = repo.observeStudentAdvisories("15", boletaOverride = "2025601632").first()
        assertEquals(1, parsedAdvisories.size)
        assertEquals(AdvisoryStatus.CONFIRMADA, parsedAdvisories[0].advisoryStatus)
        assertEquals("Confirmada / Agendada", parsedAdvisories[0].displayStatus)
        assertTrue(parsedAdvisories[0].isActive)
    }

    @Test
    fun `ScheduleTimeUtils computes next matching weekday YYYY-MM-DD and validates bookAdvisorySlot date`() = runTest {
        val (repo, calls) = buildRepository { _ ->
            201 to """
                {
                  "ok": true,
                  "asesoria": {
                    "id_asesoria": 91,
                    "boleta_alumno": "2025601632",
                    "num_empleado_profesor": "EMP-1045",
                    "id_materia": 1,
                    "id_bloque": 101,
                    "fecha_asesoria": "2026-12-02",
                    "hora_asesoria": "11:00:00",
                    "motivo_duda": "Repaso de consultas SQL",
                    "estado_asesoria": "Pendiente"
                  }
                }
            """.trimIndent()
        }

        val computedWednesday = com.example.data.model.ScheduleTimeUtils.computeNextSlotDateIso(
            dayOfWeek = "MIE",
            timeSlot = "11:00 - 12:00"
        )
        assertTrue(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(computedWednesday))
        assertTrue(com.example.data.model.ScheduleTimeUtils.isIsoDateMatchingDayOfWeek(computedWednesday, "MIE"))
        assertFalse(com.example.data.model.ScheduleTimeUtils.isIsoDateMatchingDayOfWeek(computedWednesday, "LUN"))

        val options = com.example.data.model.ScheduleTimeUtils.computeUpcomingDateOptions("MIE", "11:00 - 12:00", count = 2)
        assertEquals(2, options.size)
        assertTrue(com.example.data.model.ScheduleTimeUtils.isIsoDateMatchingDayOfWeek(options[1].first, "MIE"))

        val wedSlot = ScheduleSlot(
            id = "101",
            blockId = 101,
            professorId = "EMP-1045",
            professorName = "Dr. Carlos Mendoza",
            subject = "Bases de Datos",
            subjectId = 1,
            cubiculo = "Cubículo 204",
            dayOfWeek = "MIE",
            dayLabel = "Miércoles",
            timeSlot = "11:00 - 12:00",
            startTimeRaw = "11:00:00",
            status = SlotStatus.DISPONIBLE.wireValue
        )

        val res = repo.bookAdvisorySlot(
            slot = wedSlot,
            topic = "Repaso de consultas SQL",
            studentName = "Jorge Daniel",
            studentEmail = "jgrandeq2400@alumno.ipn.mx",
            studentId = "15",
            studentBoleta = "2025601632",
            dateIsoOverride = options[1].first
        )
        assertTrue(res.isSuccess)
        assertTrue(calls.single().bodyJson.contains("\"fecha_asesoria\":\"${options[1].first}\""))
    }

    @Test
    fun `newly registered professor with empty horarios and 0 initial materias preserves data and persists materias`() = runTest {
        val (repo, calls) = buildRepository { call ->
            when {
                call.method == "POST" && call.path == "/api/register" -> {
                    201 to """
                        {
                          "ok": true,
                          "usuario": {
                            "id_usuario": 77,
                            "nombre_completo": "Dra. Elena Vázquez",
                            "correo_institucional": "evazquez@ipn.mx",
                            "rol": "Profesor",
                            "num_empleado": "EMP-7700",
                            "academia": "Informática",
                            "cubiculo": "Edif. A 102",
                            "materias": []
                          }
                        }
                    """.trimIndent()
                }
                call.method == "GET" && call.path == "/api/profesores/EMP-7700/horarios" -> {
                    200 to """
                        {
                          "ok": true,
                          "profesor": {
                            "id_usuario": 77,
                            "nombre_completo": "Dra. Elena Vázquez",
                            "correo_institucional": "evazquez@ipn.mx",
                            "rol": "Profesor",
                            "num_empleado": "EMP-7700",
                            "academia": "Informática",
                            "cubiculo": "Edif. A 102"
                          },
                          "materias": [],
                          "horarios": []
                        }
                    """.trimIndent()
                }
                call.method == "GET" && call.path == "/api/profesores" -> {
                    200 to """{"ok":true,"profesores":[]}"""
                }
                call.method == "PUT" && call.path == "/api/usuarios/77" -> {
                    200 to """
                        {
                          "ok": true,
                          "message": "Datos académicos actualizados correctamente",
                          "usuario": {
                            "id_usuario": 77,
                            "nombre_completo": "Dra. Elena Vázquez",
                            "correo_institucional": "evazquez@ipn.mx",
                            "rol": "Profesor",
                            "num_empleado": "EMP-7700",
                            "academia": "Informática",
                            "cubiculo": "Edif. A 102",
                            "materias": [
                              { "id_materia": 31, "nombre_materia": "Bases de Datos" },
                              { "id_materia": 32, "nombre_materia": "Ingeniería de Software" }
                            ]
                          }
                        }
                    """.trimIndent()
                }
                else -> 404 to """{"ok":false}"""
            }
        }

        val regRes = repo.registerProfessor(
            fullName = "Dra. Elena Vázquez",
            numeroEmpleado = "EMP-7700",
            email = "evazquez@ipn.mx",
            academia = "Informática",
            cubiculo = "Edif. A 102",
            materias = emptyList(),
            password = "password123"
        )
        assertTrue(regRes.isSuccess)
        val regProf = repo.buildProfessorFromProfile(regRes.getOrThrow())
        assertEquals("EMP-7700", regProf?.id)
        assertEquals("Dra. Elena Vázquez", regProf?.name)
        assertTrue(regProf?.subjects?.isEmpty() == true)

        val emptySlots = repo.observeSlotsForProfessor("EMP-7700").first()
        assertTrue(emptySlots.isEmpty())

        val updateRes = repo.updateProfessorMetadata(
            professorId = "EMP-7700",
            name = "Dra. Elena Vázquez",
            department = "Informática",
            cubiculo = "Edif. A 102",
            idUsuarioOverride = "77",
            materiasOverride = listOf("Bases de Datos", "Ingeniería de Software")
        )
        assertTrue(updateRes.isSuccess)
        val updatedProfile = updateRes.getOrThrow().profile
        assertEquals(listOf("Bases de Datos", "Ingeniería de Software"), updatedProfile.materias)
        val putCall = calls.first { it.method == "PUT" }
        assertTrue(putCall.bodyJson.contains("\"materias\":[\"Bases de Datos\",\"Ingeniería de Software\"]"))
    }
}
