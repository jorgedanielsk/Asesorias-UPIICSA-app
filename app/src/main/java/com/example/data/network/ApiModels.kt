package com.example.data.network

import com.example.data.model.AdvisoryRequest
import com.example.data.model.AdvisoryStatus
import com.example.data.model.AppNotification
import com.example.data.model.Professor
import com.example.data.model.ScheduleSlot
import com.example.data.model.ScheduleTimeUtils
import com.example.data.model.SlotStatus
import com.example.data.model.SubjectItem
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.squareup.moshi.FromJson
import com.squareup.moshi.Json
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.ToJson
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class HealthResponse(
    val ok: Boolean = false,
    val message: String? = null
)

data class LoginApiRequest(
    val rol: String, // "Alumno" | "Profesor"
    val identificador: String,
    val contrasena: String
)

data class RegisterApiRequest(
    val rol: String, // "Alumno" | "Profesor"
    @param:Json(name = "nombre_completo") val nombreCompleto: String,
    @param:Json(name = "correo_institucional") val correoInstitucional: String,
    val contrasena: String,
    val boleta: String? = null,
    val carrera: String? = null,
    val semestre: Int? = null,
    @param:Json(name = "num_empleado") val numEmpleado: String? = null,
    val academia: String? = null,
    val cubiculo: String? = null,
    val materias: List<String>? = null
)

data class UpdateUserApiRequest(
    val rol: String, // "Alumno" | "Profesor"
    @param:Json(name = "nombre_completo") val nombreCompleto: String,
    val boleta: String? = null,
    val carrera: String? = null,
    val semestre: Int? = null,
    @param:Json(name = "num_empleado") val numEmpleado: String? = null,
    val academia: String? = null,
    val cubiculo: String? = null,
    val materias: List<String>? = null,
    @param:Json(name = "foto_perfil") val fotoPerfil: String? = null
)

data class MateriaItemDto(
    val idMateria: Int = 0,
    val nombre: String = ""
)

class MateriaItemDtoAdapter {
    @FromJson
    fun fromJson(reader: JsonReader): MateriaItemDto? {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Unit>()
                null
            }
            JsonReader.Token.STRING -> {
                val text = reader.nextString().trim()
                if (text.isEmpty()) null else MateriaItemDto(idMateria = 0, nombre = text)
            }
            JsonReader.Token.BEGIN_OBJECT -> {
                var id = 0
                var nombre = ""
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "id_materia", "id" -> {
                            id = when (reader.peek()) {
                                JsonReader.Token.NUMBER -> reader.nextInt()
                                JsonReader.Token.STRING -> reader.nextString().toIntOrNull() ?: 0
                                else -> {
                                    reader.skipValue()
                                    0
                                }
                            }
                        }
                        "nombre_materia", "nombre", "materia", "name" -> {
                            nombre = if (reader.peek() == JsonReader.Token.STRING) {
                                reader.nextString().trim()
                            } else {
                                reader.skipValue()
                                ""
                            }
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (nombre.isBlank() && id <= 0) null else MateriaItemDto(idMateria = id, nombre = nombre)
            }
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    @ToJson
    fun toJson(writer: JsonWriter, value: MateriaItemDto?) {
        if (value == null) {
            writer.nullValue()
        } else {
            writer.beginObject()
            writer.name("id_materia").value(value.idMateria)
            writer.name("nombre_materia").value(value.nombre)
            writer.endObject()
        }
    }
}

data class UsuarioDto(
    @param:Json(name = "id_usuario") val idUsuario: Long = 0L,
    @param:Json(name = "nombre_completo") val nombreCompleto: String = "",
    @param:Json(name = "correo_institucional") val correoInstitucional: String = "",
    val rol: String = "Alumno",
    val boleta: String? = null,
    val carrera: String? = null,
    val semestre: Int? = null,
    @param:Json(name = "num_empleado") val numEmpleado: String? = null,
    val academia: String? = null,
    val cubiculo: String? = null,
    val materias: List<MateriaItemDto> = emptyList(),
    val materia: String? = null,
    @param:Json(name = "id_materia") val idMateria: Int? = null,
    @param:Json(name = "foto_perfil") val fotoPerfil: String? = null,
    @param:Json(name = "foto_url") val fotoUrl: String? = null,
    @param:Json(name = "avatar_url") val avatarUrl: String? = null
) {
    fun resolvedPhotoUrl(): String {
        return fotoPerfil?.trim()?.takeIf { it.isNotEmpty() }
            ?: fotoUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: ""
    }
    fun resolveSubjectCatalog(extraMaterias: List<MateriaItemDto> = emptyList()): List<SubjectItem> {
        val rawList = buildList {
            addAll(materias)
            addAll(extraMaterias)
            val single = materia?.trim().orEmpty()
            if (single.isNotEmpty()) {
                add(MateriaItemDto(idMateria = idMateria ?: 0, nombre = single))
            }
        }
        val byName = linkedMapOf<String, SubjectItem>()
        for (item in rawList) {
            val cleanName = item.nombre.trim()
            if (cleanName.isEmpty()) continue
            val key = cleanName.lowercase()
            val existing = byName[key]
            if (existing == null) {
                byName[key] = SubjectItem(id = item.idMateria, name = cleanName)
            } else if (existing.id <= 0 && item.idMateria > 0) {
                byName[key] = existing.copy(id = item.idMateria)
            }
        }
        return byName.values.toList()
    }

    fun toUserProfile(): UserProfile {
        val mappedRole = if (rol.equals("Profesor", ignoreCase = true)) {
            UserRole.PROFESOR
        } else {
            UserRole.ALUMNO
        }
        val cleanEmployee = numEmpleado.orEmpty().trim()
        val idStr = when {
            idUsuario > 0L -> idUsuario.toString()
            mappedRole == UserRole.PROFESOR && cleanEmployee.isNotBlank() -> cleanEmployee
            !boleta.isNullOrBlank() -> boleta
            else -> correoInstitucional
        }
        val catalog = resolveSubjectCatalog()
        return UserProfile(
            id = idStr,
            userId = idStr,
            displayName = nombreCompleto.trim(),
            email = correoInstitucional.trim(),
            institutionalEmail = correoInstitucional.trim(),
            boleta = boleta.orEmpty().trim(),
            carrera = carrera.orEmpty().trim(),
            semestre = semestre?.toString().orEmpty(),
            numeroEmpleado = cleanEmployee,
            academia = academia.orEmpty().trim(),
            cubiculo = cubiculo.orEmpty().trim(),
            materias = catalog.map { it.name },
            subjectCatalog = catalog,
            role = mappedRole.wireValue,
            professorId = if (mappedRole == UserRole.PROFESOR) cleanEmployee else "",
            photoUrl = resolvedPhotoUrl()
        )
    }

    fun toProfessor(extraMaterias: List<MateriaItemDto> = emptyList()): Professor? {
        val cleanEmployee = numEmpleado.orEmpty().trim()
        if (cleanEmployee.isBlank()) return null
        val cleanName = nombreCompleto.trim()
        val catalog = resolveSubjectCatalog(extraMaterias)
        val subjectNames = catalog.map { it.name }
        val primarySubject = subjectNames.firstOrNull() ?: ""
        val primarySubjectId = catalog.firstOrNull { it.id > 0 }?.id ?: idMateria ?: 1
        val initials = cleanName
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { cleanEmployee.take(2).uppercase() }

        return Professor(
            id = cleanEmployee,
            name = cleanName.ifBlank { cleanEmployee },
            employeeNumber = cleanEmployee,
            department = academia.orEmpty().trim(),
            subject = primarySubject.ifBlank { "Sin materias asignadas" },
            subjects = subjectNames,
            subjectCatalog = catalog,
            subjectId = primarySubjectId,
            cubiculo = cubiculo.orEmpty().trim(),
            email = correoInstitucional.trim(),
            avatarInitials = initials,
            photoUrl = resolvedPhotoUrl(),
            ownerUid = if (idUsuario > 0L) idUsuario.toString() else cleanEmployee
        )
    }
}

data class AuthApiResponse(
    val ok: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val token: String? = null,
    val usuario: UsuarioDto? = null
)

data class ProfesoresApiResponse(
    val ok: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val profesores: List<UsuarioDto> = emptyList()
)

data class HorarioBloqueDto(
    @param:Json(name = "id_bloque") val idBloque: Int = 0,
    @param:Json(name = "num_empleado") val numEmpleado: String = "",
    @param:Json(name = "dia_semana") val diaSemana: String = "Lunes",
    @param:Json(name = "hora_inicio") val horaInicio: String = "09:00:00",
    @param:Json(name = "hora_fin") val horaFin: String = "10:00:00",
    @param:Json(name = "estado_bloque") val estadoBloque: String = "Disponible",
    @param:Json(name = "motivo_bloqueo") val motivoBloqueo: String? = null,
    @param:Json(name = "id_materia") val idMateria: Int? = null,
    @param:Json(name = "nombre_materia") val nombreMateria: String? = null
) {
    fun toScheduleSlot(
        requestedNumEmpleado: String,
        professor: Professor?
    ): ScheduleSlot {
        val dayCode = mapDayNameToCode(diaSemana)
        val dayLabel = mapDayCodeToLabel(dayCode)
        val startShort = formatShortTime(horaInicio)
        val endShort = formatShortTime(horaFin)
        val timeRange = "$startShort - $endShort"
        val resolvedEmp = numEmpleado.ifBlank { requestedNumEmpleado }
        val resolvedSubject = nombreMateria?.takeIf { it.isNotBlank() }
            ?: professor?.subjects?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: professor?.subject?.takeIf { it.isNotBlank() }
            ?: ""
        val resolvedSubjectId = idMateria?.takeIf { it > 0 }
            ?: professor?.subjectCatalog?.firstOrNull { it.id > 0 }?.id
            ?: professor?.subjectId
            ?: 1

        return ScheduleSlot(
            id = idBloque.toString(),
            blockId = idBloque,
            professorId = resolvedEmp,
            professorName = professor?.name.orEmpty().ifBlank { resolvedEmp },
            subject = resolvedSubject,
            subjectId = resolvedSubjectId,
            cubiculo = professor?.cubiculo.orEmpty(),
            dayOfWeek = dayCode,
            dayLabel = dayLabel,
            timeSlot = timeRange,
            startTimeRaw = normalizeTimeWithSeconds(horaInicio),
            endTimeRaw = normalizeTimeWithSeconds(horaFin),
            slotOrder = computeSlotOrder(horaInicio),
            status = mapBlockStatus(estadoBloque).wireValue,
            blockReason = motivoBloqueo,
            bookedByUid = if (estadoBloque.equals("Ocupado", ignoreCase = true)) "system_occupied" else ""
        )
    }
}

data class HorariosApiResponse(
    val ok: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val profesor: UsuarioDto? = null,
    val materias: List<MateriaItemDto> = emptyList(),
    val horarios: List<HorarioBloqueDto> = emptyList()
)

data class CreateHorariosApiRequest(
    val dias: List<String>,
    @param:Json(name = "dia_semana") val diaSemana: String? = null,
    @param:Json(name = "hora_inicio") val horaInicio: String,
    @param:Json(name = "hora_fin") val horaFin: String,
    @param:Json(name = "estado_bloque") val estadoBloque: String,
    @param:Json(name = "motivo_bloqueo") val motivoBloqueo: String? = null
)

data class UpdateHorarioApiRequest(
    @param:Json(name = "dia_semana") val diaSemana: String,
    @param:Json(name = "hora_inicio") val horaInicio: String,
    @param:Json(name = "hora_fin") val horaFin: String,
    @param:Json(name = "estado_bloque") val estadoBloque: String,
    @param:Json(name = "motivo_bloqueo") val motivoBloqueo: String? = null
)

data class HorarioMutationApiResponse(
    val ok: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val horario: HorarioBloqueDto? = null,
    val horarios: List<HorarioBloqueDto>? = null
)

data class CreateAdvisoryApiRequest(
    @param:Json(name = "boleta_alumno") val boletaAlumno: String,
    @param:Json(name = "num_empleado_profesor") val numEmpleadoProfesor: String,
    @param:Json(name = "id_materia") val idMateria: Int,
    @param:Json(name = "id_bloque") val idBloque: Int,
    @param:Json(name = "fecha_asesoria") val fechaAsesoria: String,
    @param:Json(name = "hora_asesoria") val horaAsesoria: String,
    @param:Json(name = "motivo_duda") val motivoDuda: String
)

data class UpdateAdvisoryStatusApiRequest(
    @param:Json(name = "estado_asesoria") val estadoAsesoria: String,
    @param:Json(name = "motivo_rechazo") val motivoRechazo: String? = null,
    @param:Json(name = "id_usuario_accion") val idUsuarioAccion: Long? = null
)

data class AsesoriaDto(
    @param:Json(name = "id_asesoria") val idAsesoria: Long = 0L,
    val id: Long? = null,
    @param:Json(name = "id_usuario_alumno") val idUsuarioAlumno: Long? = null,
    @param:Json(name = "boleta_alumno") val boletaAlumno: String = "",
    @param:Json(name = "nombre_alumno") val nombreAlumno: String? = null,
    @param:Json(name = "alumno_nombre") val alumnoNombre: String? = null,
    @param:Json(name = "correo_alumno") val correoAlumno: String? = null,
    @param:Json(name = "carrera_alumno") val carreraAlumno: String? = null,
    val carrera: String? = null,
    @param:Json(name = "semestre_alumno") val semestreAlumno: String? = null,
    val semestre: String? = null,
    @param:Json(name = "num_empleado_profesor") val numEmpleadoProfesor: String = "",
    @param:Json(name = "nombre_profesor") val nombreProfesor: String? = null,
    @param:Json(name = "profesor_nombre") val profesorNombre: String? = null,
    val cubiculo: String? = null,
    @param:Json(name = "id_materia") val idMateria: Int = 1,
    @param:Json(name = "nombre_materia") val nombreMateria: String? = null,
    val materia: String? = null,
    @param:Json(name = "id_bloque") val idBloque: Int = 0,
    @param:Json(name = "dia_semana") val diaSemana: String? = null,
    @param:Json(name = "hora_inicio") val horaInicio: String? = null,
    @param:Json(name = "hora_fin") val horaFin: String? = null,
    @param:Json(name = "fecha_asesoria") val fechaAsesoria: String = "",
    @param:Json(name = "hora_asesoria") val horaAsesoria: String = "",
    @param:Json(name = "motivo_duda") val motivoDuda: String = "",
    @param:Json(name = "estado_asesoria") val estadoAsesoria: String? = null,
    val estado: String? = null,
    val status: String? = null,
    @param:Json(name = "created_at") val createdAt: String? = null,
    @param:Json(name = "updated_at") val updatedAt: String? = null
) {
    fun toAdvisoryRequest(
        slot: ScheduleSlot,
        studentId: String,
        studentName: String,
        studentBoleta: String,
        studentCarrera: String,
        studentSemestre: String,
        studentEmail: String,
        fallbackSubject: String,
        fallbackTopic: String,
        scheduledStartMillis: Long
    ): AdvisoryRequest {
        val resolvedId = (idAsesoria.takeIf { it > 0L } ?: id ?: System.currentTimeMillis()).toString()
        val rawStatus = estadoAsesoria?.takeIf { it.isNotBlank() }
            ?: estado?.takeIf { it.isNotBlank() }
            ?: status?.takeIf { it.isNotBlank() }
            ?: AdvisoryStatus.PENDIENTE.wireValue
        val normalizedStatus = AdvisoryStatus.fromWire(rawStatus).wireValue
        val resolvedSubject = nombreMateria?.takeIf { it.isNotBlank() }
            ?: materia?.takeIf { it.isNotBlank() }
            ?: fallbackSubject.takeIf { it.isNotBlank() }
            ?: slot.subject

        return AdvisoryRequest(
            id = resolvedId,
            studentId = studentId,
            studentName = nombreAlumno?.takeIf { it.isNotBlank() }
                ?: alumnoNombre?.takeIf { it.isNotBlank() }
                ?: studentName,
            studentBoleta = boletaAlumno.ifBlank { studentBoleta },
            studentCarrera = carreraAlumno?.takeIf { it.isNotBlank() }
                ?: carrera?.takeIf { it.isNotBlank() }
                ?: studentCarrera,
            studentSemestre = semestreAlumno?.takeIf { it.isNotBlank() }
                ?: semestre?.takeIf { it.isNotBlank() }
                ?: studentSemestre,
            studentEmail = correoAlumno?.takeIf { it.isNotBlank() } ?: studentEmail,
            professorId = numEmpleadoProfesor.ifBlank { slot.professorId },
            professorName = nombreProfesor?.takeIf { it.isNotBlank() }
                ?: profesorNombre?.takeIf { it.isNotBlank() }
                ?: slot.professorName,
            subject = resolvedSubject,
            cubiculo = cubiculo?.takeIf { it.isNotBlank() } ?: slot.cubiculo,
            dayOfWeek = slot.dayOfWeek,
            dayLabel = slot.dayLabel,
            timeSlot = slot.timeSlot,
            slotId = (idBloque.takeIf { it > 0 } ?: slot.blockId).toString(),
            topic = motivoDuda.ifBlank { fallbackTopic },
            scheduledStartMillis = scheduledStartMillis,
            status = normalizedStatus,
            createdAtMillis = parseIsoMillis(createdAt) ?: System.currentTimeMillis(),
            updatedAtMillis = parseIsoMillis(updatedAt) ?: System.currentTimeMillis()
        )
    }

    fun toAdvisoryRequestFromServer(professors: List<Professor>): AdvisoryRequest {
        val resolvedId = (idAsesoria.takeIf { it > 0L } ?: id ?: 0L).toString()
        val rawStatus = estadoAsesoria?.takeIf { it.isNotBlank() }
            ?: estado?.takeIf { it.isNotBlank() }
            ?: status?.takeIf { it.isNotBlank() }
            ?: AdvisoryStatus.PENDIENTE.wireValue
        val normalizedStatus = AdvisoryStatus.fromWire(rawStatus).wireValue

        val matchedProf = professors.firstOrNull {
            it.employeeNumber.equals(numEmpleadoProfesor, ignoreCase = true) ||
                it.id.equals(numEmpleadoProfesor, ignoreCase = true)
        }

        val resolvedSubject = nombreMateria?.takeIf { it.isNotBlank() }
            ?: materia?.takeIf { it.isNotBlank() }
            ?: matchedProf?.subjectCatalog?.firstOrNull { it.id == idMateria && idMateria > 0 }?.name
            ?: matchedProf?.subjects?.firstOrNull()
            ?: matchedProf?.subject?.takeIf { it.isNotBlank() && it != "Sin materias asignadas" }
            ?: "Materia #$idMateria"

        val dayCode = when {
            !diaSemana.isNullOrBlank() -> mapDayNameToCode(diaSemana)
            fechaAsesoria.isNotBlank() -> dayCodeFromIsoDate(fechaAsesoria) ?: "LUN"
            else -> "LUN"
        }
        val dayLabel = mapDayCodeToLabel(dayCode)

        val startTime = horaInicio?.takeIf { it.isNotBlank() } ?: horaAsesoria
        val startShort = formatShortTime(startTime)
        val endShort = horaFin?.takeIf { it.isNotBlank() }?.let { formatShortTime(it) }.orEmpty()
        val timeRange = if (endShort.isNotBlank()) "$startShort - $endShort" else startShort

        val scheduledStartMillis = parseDateAndTimeMillis(fechaAsesoria, startTime)
            ?: ScheduleTimeUtils.computeNextSlotStartMillis(dayCode, timeRange)

        val fallbackMillis = scheduledStartMillis.coerceAtLeast(1L)

        return AdvisoryRequest(
            id = resolvedId,
            studentId = idUsuarioAlumno?.toString().orEmpty().ifBlank { boletaAlumno },
            studentName = nombreAlumno?.takeIf { it.isNotBlank() }
                ?: alumnoNombre?.takeIf { it.isNotBlank() }
                ?: boletaAlumno.ifBlank { "Alumno UPIICSA" },
            studentBoleta = boletaAlumno,
            studentCarrera = carreraAlumno?.takeIf { it.isNotBlank() }
                ?: carrera?.takeIf { it.isNotBlank() }
                ?: "",
            studentSemestre = semestreAlumno?.takeIf { it.isNotBlank() }
                ?: semestre?.takeIf { it.isNotBlank() }
                ?: "",
            studentEmail = correoAlumno?.takeIf { it.isNotBlank() } ?: "",
            professorId = numEmpleadoProfesor,
            professorName = nombreProfesor?.takeIf { it.isNotBlank() }
                ?: profesorNombre?.takeIf { it.isNotBlank() }
                ?: matchedProf?.name
                ?: numEmpleadoProfesor,
            subject = resolvedSubject,
            cubiculo = cubiculo?.takeIf { it.isNotBlank() }
                ?: matchedProf?.cubiculo
                ?: "",
            dayOfWeek = dayCode,
            dayLabel = dayLabel,
            timeSlot = timeRange,
            slotId = idBloque.toString(),
            topic = motivoDuda,
            scheduledStartMillis = scheduledStartMillis,
            status = normalizedStatus,
            createdAtMillis = parseIsoMillis(createdAt) ?: fallbackMillis,
            updatedAtMillis = parseIsoMillis(updatedAt) ?: fallbackMillis
        )
    }
}

data class CreateAdvisoryApiResponse(
    val ok: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val asesoria: AsesoriaDto? = null
)

data class AdvisoriesApiResponse(
    val ok: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val asesorias: List<AsesoriaDto> = emptyList()
)

data class NotificacionDto(
    @param:Json(name = "id_notificacion") val idNotificacion: Long = 0L,
    val id: Long? = null,
    @param:Json(name = "id_asesoria") val idAsesoria: Long? = null,
    val titulo: String? = null,
    val mensaje: String? = null,
    @param:Json(name = "estado_asesoria") val estadoAsesoria: String? = null,
    val estado: String? = null,
    val materia: String? = null,
    @param:Json(name = "nombre_materia") val nombreMateria: String? = null,
    @param:Json(name = "nombre_profesor") val nombreProfesor: String? = null,
    val horario: String? = null,
    val leida: Boolean = false,
    @param:Json(name = "created_at") val createdAt: String? = null
) {
    fun toAppNotification(): AppNotification {
        val resolvedId = (idNotificacion.takeIf { it > 0L } ?: id ?: 0L).toString()
        val resolvedSubject = nombreMateria?.takeIf { it.isNotBlank() }
            ?: materia?.takeIf { it.isNotBlank() }
            ?: ""
        return AppNotification(
            id = resolvedId,
            advisoryId = idAsesoria?.toString().orEmpty(),
            title = titulo.orEmpty(),
            message = mensaje.orEmpty(),
            subject = resolvedSubject,
            professorName = nombreProfesor.orEmpty(),
            status = estadoAsesoria?.takeIf { it.isNotBlank() } ?: estado.orEmpty(),
            scheduleText = horario.orEmpty(),
            isRead = leida,
            createdAtMillis = parseIsoMillis(createdAt) ?: 0L
        )
    }
}

data class NotificacionesApiResponse(
    val ok: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val notificaciones: List<NotificacionDto> = emptyList()
)

data class ApiErrorResponse(
    val ok: Boolean? = null,
    val message: String? = null,
    val error: String? = null
)

private fun mapDayNameToCode(diaSemana: String): String {
    return ScheduleTimeUtils.normalizeDayCode(diaSemana)
}

private fun mapDayCodeToLabel(dayCode: String): String = when (dayCode) {
    "LUN" -> "Lunes"
    "MAR" -> "Martes"
    "MIE" -> "Miércoles"
    "JUE" -> "Jueves"
    "VIE" -> "Viernes"
    else -> "Lunes"
}

private fun mapBlockStatus(estadoBloque: String): SlotStatus {
    return when (estadoBloque.trim().lowercase()) {
        "disponible" -> SlotStatus.DISPONIBLE
        "ocupado" -> SlotStatus.OCUPADO
        else -> SlotStatus.INHABILITADO
    }
}

private fun formatShortTime(rawTime: String): String {
    val parts = rawTime.trim().split(":")
    val hour = parts.getOrNull(0)?.padStart(2, '0') ?: "09"
    val minute = parts.getOrNull(1)?.padStart(2, '0') ?: "00"
    return "$hour:$minute"
}

private fun normalizeTimeWithSeconds(rawTime: String): String {
    val parts = rawTime.trim().split(":")
    val hour = parts.getOrNull(0)?.padStart(2, '0') ?: "09"
    val minute = parts.getOrNull(1)?.padStart(2, '0') ?: "00"
    val second = parts.getOrNull(2)?.padStart(2, '0') ?: "00"
    return "$hour:$minute:$second"
}

private fun computeSlotOrder(rawTime: String): Long {
    val (hour, minute) = ScheduleTimeUtils.parseStartHourMinute(rawTime)
    return (hour * 60L) + minute
}

private fun dayCodeFromIsoDate(rawDate: String): String? {
    val dateOnly = rawDate.trim().substringBefore("T").takeIf { it.length >= 10 } ?: return null
    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateOnly) ?: return null
        val cal = Calendar.getInstance().apply { time = parsed }
        when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "LUN"
            Calendar.TUESDAY -> "MAR"
            Calendar.WEDNESDAY -> "MIE"
            Calendar.THURSDAY -> "JUE"
            Calendar.FRIDAY -> "VIE"
            else -> "LUN"
        }
    } catch (_: Exception) {
        null
    }
}

private fun parseDateAndTimeMillis(rawDate: String, rawTime: String): Long? {
    val dateOnly = rawDate.trim().substringBefore("T").takeIf { it.length >= 10 } ?: return null
    return try {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateOnly) ?: return null
        val (hour, minute) = ScheduleTimeUtils.parseStartHourMinute(rawTime)
        val cal = Calendar.getInstance().apply {
            time = date
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        cal.timeInMillis
    } catch (_: Exception) {
        null
    }
}

private fun parseIsoMillis(rawIso: String?): Long? {
    val clean = rawIso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )
    for (pattern in patterns) {
        try {
            val sdf = SimpleDateFormat(pattern, Locale.US)
            val parsed = sdf.parse(clean)
            if (parsed != null) return parsed.time
        } catch (_: Exception) {
        }
    }
    return null
}
