package com.example.data.model

enum class UserRole(val wireValue: String) {
    ALUMNO("ALUMNO"),
    PROFESOR("PROFESOR");

    companion object {
        fun fromWire(value: String): UserRole =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: ALUMNO
    }
}

data class SubjectItem(
    val id: Int = 0,
    val name: String = ""
)

data class UserProfile(
    val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val institutionalEmail: String = "",
    val boleta: String = "",
    val carrera: String = "",
    val semestre: String = "",
    val numeroEmpleado: String = "",
    val academia: String = "",
    val cubiculo: String = "",
    val materias: List<String> = emptyList(),
    val subjectCatalog: List<SubjectItem> = emptyList(),
    val role: String = UserRole.ALUMNO.wireValue,
    val professorId: String = "",
    val photoUrl: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    val userRole: UserRole
        get() = UserRole.fromWire(role)

    val resolvedEmail: String
        get() = institutionalEmail.ifBlank { email }
}

data class Professor(
    val id: String = "",
    val name: String = "",
    val employeeNumber: String = "",
    val department: String = "",
    val subject: String = "",
    val subjects: List<String> = emptyList(),
    val subjectCatalog: List<SubjectItem> = emptyList(),
    val subjectId: Int = 1,
    val cubiculo: String = "",
    val email: String = "",
    val avatarInitials: String = "",
    val photoUrl: String = "",
    val ownerUid: String = ""
)

data class AppNotification(
    val id: String = "",
    val advisoryId: String = "",
    val title: String = "",
    val message: String = "",
    val subject: String = "",
    val professorName: String = "",
    val status: String = "",
    val scheduleText: String = "",
    val isRead: Boolean = false,
    val createdAtMillis: Long = 0L
)

enum class SlotStatus(val wireValue: String) {
    DISPONIBLE("DISPONIBLE"),
    OCUPADO("OCUPADO"),
    INHABILITADO("INHABILITADO");

    companion object {
        fun fromWire(value: String): SlotStatus =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: INHABILITADO
    }
}

data class ScheduleSlot(
    val id: String = "",
    val blockId: Int = 0,
    val professorId: String = "",
    val professorName: String = "",
    val subject: String = "",
    val subjectId: Int = 1,
    val cubiculo: String = "",
    val dayOfWeek: String = "LUN",
    val dayLabel: String = "Lunes",
    val timeSlot: String = "",
    val startTimeRaw: String = "",
    val endTimeRaw: String = "",
    val slotOrder: Long = 0L,
    val status: String = SlotStatus.DISPONIBLE.wireValue,
    val blockReason: String? = null,
    val bookedByUid: String = "",
    val advisoryId: String = "",
    val updatedAtMillis: Long = 0L,
    val syncStatus: String = SyncState.SYNCED.wireValue
) {
    val slotStatus: SlotStatus
        get() = SlotStatus.fromWire(status)
}

enum class SyncState(val wireValue: String, val label: String) {
    SYNCED("Sincronizado", "Sincronizado"),
    PENDING("Pendiente", "Pendiente"),
    CONFLICT("Conflicto", "Conflicto");

    companion object {
        fun fromWire(value: String?): SyncState =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: SYNCED
    }
}

data class SyncStatusSummary(
    val isOffline: Boolean = false,
    val pendingCount: Int = 0,
    val syncedCount: Int = 0,
    val isSyncing: Boolean = false,
    val lastEventMessage: String? = null,
    val hasConflict: Boolean = false
)

enum class AdvisoryStatus(val wireValue: String, val displayLabel: String) {
    PENDIENTE("Pendiente", "Pendiente"),
    CONFIRMADA("Agendada", "Confirmada / Agendada"),
    RECHAZADA("Rechazada", "Rechazada"),
    COMPLETADA("Completada", "Completada"),
    CANCELADA("Cancelada", "Cancelada");

    companion object {
        fun fromWire(value: String): AdvisoryStatus {
            return when (value.trim().lowercase()) {
                "pendiente" -> PENDIENTE
                "agendada", "confirmada", "confirmada / agendada" -> CONFIRMADA
                "rechazada" -> RECHAZADA
                "completada" -> COMPLETADA
                "cancelada" -> CANCELADA
                else -> PENDIENTE
            }
        }
    }
}

data class AdvisoryRequest(
    val id: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val studentBoleta: String = "",
    val studentCarrera: String = "",
    val studentSemestre: String = "",
    val studentEmail: String = "",
    val professorId: String = "",
    val professorName: String = "",
    val subject: String = "",
    val cubiculo: String = "",
    val dayOfWeek: String = "LUN",
    val dayLabel: String = "Lunes",
    val timeSlot: String = "",
    val slotId: String = "",
    val topic: String = "",
    val scheduledStartMillis: Long = 0L,
    val status: String = AdvisoryStatus.PENDIENTE.wireValue,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val syncStatus: String = SyncState.SYNCED.wireValue
) {
    val advisoryStatus: AdvisoryStatus
        get() = AdvisoryStatus.fromWire(status)

    val displayStatus: String
        get() = advisoryStatus.displayLabel

    val isActive: Boolean
        get() = advisoryStatus == AdvisoryStatus.PENDIENTE ||
            advisoryStatus == AdvisoryStatus.CONFIRMADA
}

class SlotAlreadyBookedException(
    message: String = "Horario no disponible, acaba de ser reservado"
) : Exception(message)

class ScheduleOverlapException(message: String) : Exception(message)

class InvalidTopicException(
    message: String = "Debes ingresar el motivo o tema de tu duda (mínimo 5 caracteres)."
) : Exception(message)

class CancellationWindowException(message: String) : Exception(message)
