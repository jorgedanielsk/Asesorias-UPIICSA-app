package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.network.CreateAdvisoryApiRequest
import com.example.data.network.CreateHorariosApiRequest
import com.example.data.network.UpdateAdvisoryStatusApiRequest
import com.example.data.network.UpdateHorarioApiRequest
import com.example.data.network.UpdateUserApiRequest

@Entity(tableName = "cached_accounts")
data class CachedAccountEntity(
    @PrimaryKey val accountKey: String,
    val userId: String,
    val role: String,
    val identifier: String,
    val token: String,
    val profileJson: String,
    val lastLoginAtMillis: Long
)

@Entity(tableName = "cached_professors")
data class CachedProfessorEntity(
    @PrimaryKey val professorId: String,
    val professorJson: String,
    val updatedAtMillis: Long
)

@Entity(tableName = "cached_slots")
data class CachedScheduleSlotEntity(
    @PrimaryKey val slotKey: String,
    val professorId: String,
    val slotId: String,
    val slotJson: String,
    val syncStatus: String,
    val updatedAtMillis: Long
)

@Entity(tableName = "cached_advisories")
data class CachedAdvisoryEntity(
    @PrimaryKey val advisoryKey: String,
    val scopeKey: String,
    val advisoryId: String,
    val advisoryJson: String,
    val syncStatus: String,
    val updatedAtMillis: Long
)

@Entity(tableName = "cached_notifications")
data class CachedNotificationEntity(
    @PrimaryKey val notificationKey: String,
    val userId: String,
    val notificationJson: String,
    val updatedAtMillis: Long
)

@Entity(tableName = "pending_sync_actions")
data class PendingSyncActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val actionType: String,
    val ownerUserId: String,
    val entityKey: String,
    val payloadJson: String,
    val displaySummary: String,
    val status: String,
    val errorMessage: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "cached_profile_photos")
data class CachedProfilePhotoEntity(
    @PrimaryKey val photoKey: String,
    val photoData: String,
    val updatedAtMillis: Long
)

object SyncActionType {
    const val CREATE_ADVISORY = "CREATE_ADVISORY"
    const val CREATE_HORARIOS = "CREATE_HORARIOS"
    const val UPDATE_HORARIO = "UPDATE_HORARIO"
    const val DELETE_HORARIO = "DELETE_HORARIO"
    const val UPDATE_USER_PROFILE = "UPDATE_USER_PROFILE"
    const val UPDATE_ADVISORY_STATUS = "UPDATE_ADVISORY_STATUS"
}

data class CreateAdvisoryQueuePayload(
    val scopeKey: String,
    val localAdvisoryId: String,
    val professorId: String,
    val slotId: String,
    val request: CreateAdvisoryApiRequest
)

data class CreateHorariosQueuePayload(
    val numEmpleado: String,
    val tempSlotId: String,
    val request: CreateHorariosApiRequest
)

data class UpdateHorarioQueuePayload(
    val professorId: String,
    val idBloque: Int,
    val request: UpdateHorarioApiRequest
)

data class DeleteHorarioQueuePayload(
    val professorId: String,
    val idBloque: Int
)

data class UpdateProfileQueuePayload(
    val idUsuario: String,
    val request: UpdateUserApiRequest
)

data class UpdateAdvisoryStatusQueuePayload(
    val scopeKey: String,
    val advisoryId: String,
    val boleta: String? = null,
    val numEmpleado: String? = null,
    val request: UpdateAdvisoryStatusApiRequest
)
