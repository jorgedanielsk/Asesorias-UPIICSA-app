package com.example.data.local

import com.example.data.model.AdvisoryRequest
import com.example.data.model.AppNotification
import com.example.data.model.Professor
import com.example.data.model.ScheduleSlot
import com.example.data.model.SyncState
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.network.ApiClient
import com.example.data.preferences.AuthSession
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

interface OfflineLocalStore {
    suspend fun saveAccountSnapshot(role: UserRole, identifier: String, token: String, profile: UserProfile)
    suspend fun findSavedAccount(role: UserRole, identifier: String): AuthSession?
    suspend fun updateAccountProfileSnapshot(profile: UserProfile)

    suspend fun saveProfessors(professors: List<Professor>)
    suspend fun getCachedProfessors(): List<Professor>

    suspend fun saveSlotsFromServer(professorId: String, serverSlots: List<ScheduleSlot>)
    suspend fun upsertLocalSlot(professorId: String, slot: ScheduleSlot)
    suspend fun deleteLocalSlot(professorId: String, slotId: String)
    suspend fun getCachedSlotsForProfessor(professorId: String): List<ScheduleSlot>

    suspend fun saveAdvisoriesFromServer(scopeKey: String, serverAdvisories: List<AdvisoryRequest>)
    suspend fun upsertLocalAdvisory(scopeKey: String, advisory: AdvisoryRequest)
    suspend fun deleteLocalAdvisory(scopeKey: String, advisoryId: String)
    suspend fun getCachedAdvisories(scopeKey: String): List<AdvisoryRequest>

    suspend fun saveNotifications(userId: String, notifications: List<AppNotification>)
    suspend fun getCachedNotifications(userId: String): List<AppNotification>

    fun observeAllSyncActions(): Flow<List<PendingSyncActionEntity>>
    suspend fun getPendingActions(): List<PendingSyncActionEntity>
    suspend fun findPendingAction(actionType: String, entityKey: String): PendingSyncActionEntity?
    suspend fun enqueueAction(action: PendingSyncActionEntity): Long
    suspend fun updateAction(action: PendingSyncActionEntity)
    suspend fun deleteActionById(id: Long)

    suspend fun saveProfilePhoto(photoKey: String, photoData: String)
    suspend fun getProfilePhoto(photoKey: String): String?
    suspend fun deleteProfilePhoto(photoKey: String)
}

class RoomOfflineLocalStore(
    private val dao: OfflineCacheDao,
    private val moshi: Moshi = ApiClient.moshi
) : OfflineLocalStore {

    private val profileAdapter = moshi.adapter(UserProfile::class.java)
    private val professorAdapter = moshi.adapter(Professor::class.java)
    private val slotAdapter = moshi.adapter(ScheduleSlot::class.java)
    private val advisoryAdapter = moshi.adapter(AdvisoryRequest::class.java)
    private val notificationAdapter = moshi.adapter(AppNotification::class.java)

    override suspend fun saveAccountSnapshot(
        role: UserRole,
        identifier: String,
        token: String,
        profile: UserProfile
    ) {
        val normId = normalizeIdentifier(role, identifier)
        if (normId.isBlank()) return
        val key = accountKey(role, normId)
        val now = System.currentTimeMillis()
        dao.upsertAccount(
            CachedAccountEntity(
                accountKey = key,
                userId = profile.userId.ifBlank { profile.id },
                role = role.wireValue,
                identifier = normId,
                token = token,
                profileJson = profileAdapter.toJson(profile),
                lastLoginAtMillis = now
            )
        )
    }

    override suspend fun findSavedAccount(role: UserRole, identifier: String): AuthSession? {
        val normId = normalizeIdentifier(role, identifier)
        if (normId.isBlank()) return null
        val entity = dao.getAccountByKey(accountKey(role, normId)) ?: return null
        val profile = try {
            profileAdapter.fromJson(entity.profileJson)
        } catch (_: Exception) {
            null
        } ?: return null
        return AuthSession(token = entity.token, profile = profile)
    }

    override suspend fun updateAccountProfileSnapshot(profile: UserProfile) {
        val userId = profile.userId.ifBlank { profile.id }.trim()
        val role = profile.userRole
        val existingByUser = if (userId.isNotBlank()) dao.getAccountsByUserId(userId) else emptyList()
        val now = System.currentTimeMillis()
        val json = profileAdapter.toJson(profile)

        existingByUser.forEach { entity ->
            dao.upsertAccount(
                entity.copy(
                    profileJson = json,
                    lastLoginAtMillis = now
                )
            )
        }

        val currentIdentifier = when (role) {
            UserRole.ALUMNO -> profile.boleta
            UserRole.PROFESOR -> profile.resolvedEmail
        }
        val normId = normalizeIdentifier(role, currentIdentifier)
        if (normId.isNotBlank()) {
            val existingToken = existingByUser.firstOrNull()?.token?.takeIf { it.isNotBlank() }
                ?: "pg-session-${userId.ifBlank { normId }}"
            dao.upsertAccount(
                CachedAccountEntity(
                    accountKey = accountKey(role, normId),
                    userId = userId.ifBlank { normId },
                    role = role.wireValue,
                    identifier = normId,
                    token = existingToken,
                    profileJson = json,
                    lastLoginAtMillis = now
                )
            )
        }
    }

    override suspend fun saveProfessors(professors: List<Professor>) {
        val now = System.currentTimeMillis()
        val entities = professors.mapNotNull { prof ->
            val key = prof.id.trim().uppercase()
            if (key.isEmpty()) null
            else CachedProfessorEntity(
                professorId = key,
                professorJson = professorAdapter.toJson(prof),
                updatedAtMillis = now
            )
        }
        dao.clearProfessors()
        if (entities.isNotEmpty()) {
            dao.insertProfessors(entities)
        }
    }

    override suspend fun getCachedProfessors(): List<Professor> {
        return dao.getAllProfessors().mapNotNull { entity ->
            try {
                professorAdapter.fromJson(entity.professorJson)
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun saveSlotsFromServer(professorId: String, serverSlots: List<ScheduleSlot>) {
        val normProf = professorId.trim().uppercase()
        if (normProf.isBlank()) return
        val now = System.currentTimeMillis()
        dao.deleteSyncedSlotsForProfessor(normProf, SyncState.PENDING.wireValue)
        val pendingExistingIds = dao.getSlotsForProfessor(normProf)
            .filter { it.syncStatus == SyncState.PENDING.wireValue }
            .map { it.slotId }
            .toSet()

        val entities = serverSlots.mapNotNull { slot ->
            if (slot.id in pendingExistingIds) {
                // Keep locally modified pending version until synced
                null
            } else {
                CachedScheduleSlotEntity(
                    slotKey = "$normProf:${slot.id}",
                    professorId = normProf,
                    slotId = slot.id,
                    slotJson = slotAdapter.toJson(slot.copy(syncStatus = SyncState.SYNCED.wireValue)),
                    syncStatus = SyncState.SYNCED.wireValue,
                    updatedAtMillis = now
                )
            }
        }
        if (entities.isNotEmpty()) {
            dao.insertSlots(entities)
        }
    }

    override suspend fun upsertLocalSlot(professorId: String, slot: ScheduleSlot) {
        val normProf = professorId.trim().uppercase()
        if (normProf.isBlank()) return
        dao.upsertSlot(
            CachedScheduleSlotEntity(
                slotKey = "$normProf:${slot.id}",
                professorId = normProf,
                slotId = slot.id,
                slotJson = slotAdapter.toJson(slot),
                syncStatus = slot.syncStatus,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    override suspend fun deleteLocalSlot(professorId: String, slotId: String) {
        val normProf = professorId.trim().uppercase()
        if (normProf.isBlank()) return
        dao.deleteSlotByKey("$normProf:$slotId")
    }

    override suspend fun getCachedSlotsForProfessor(professorId: String): List<ScheduleSlot> {
        val normProf = professorId.trim().uppercase()
        if (normProf.isBlank()) return emptyList()
        return dao.getSlotsForProfessor(normProf).mapNotNull { entity ->
            try {
                slotAdapter.fromJson(entity.slotJson)?.copy(syncStatus = entity.syncStatus)
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun saveAdvisoriesFromServer(
        scopeKey: String,
        serverAdvisories: List<AdvisoryRequest>
    ) {
        if (scopeKey.isBlank()) return
        val now = System.currentTimeMillis()
        dao.deleteNonPendingAdvisoriesForScope(scopeKey, SyncState.PENDING.wireValue)
        val pendingIds = dao.getAdvisoriesByScope(scopeKey)
            .filter { it.syncStatus == SyncState.PENDING.wireValue }
            .map { it.advisoryId }
            .toSet()

        val entities = serverAdvisories.mapNotNull { adv ->
            if (adv.id in pendingIds) {
                null
            } else {
                CachedAdvisoryEntity(
                    advisoryKey = "$scopeKey:${adv.id}",
                    scopeKey = scopeKey,
                    advisoryId = adv.id,
                    advisoryJson = advisoryAdapter.toJson(adv.copy(syncStatus = SyncState.SYNCED.wireValue)),
                    syncStatus = SyncState.SYNCED.wireValue,
                    updatedAtMillis = now
                )
            }
        }
        if (entities.isNotEmpty()) {
            dao.insertAdvisories(entities)
        }
    }

    override suspend fun upsertLocalAdvisory(scopeKey: String, advisory: AdvisoryRequest) {
        if (scopeKey.isBlank()) return
        dao.upsertAdvisory(
            CachedAdvisoryEntity(
                advisoryKey = "$scopeKey:${advisory.id}",
                scopeKey = scopeKey,
                advisoryId = advisory.id,
                advisoryJson = advisoryAdapter.toJson(advisory),
                syncStatus = advisory.syncStatus,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    override suspend fun deleteLocalAdvisory(scopeKey: String, advisoryId: String) {
        if (scopeKey.isBlank()) return
        dao.deleteAdvisoryByKey("$scopeKey:$advisoryId")
    }

    override suspend fun getCachedAdvisories(scopeKey: String): List<AdvisoryRequest> {
        if (scopeKey.isBlank()) return emptyList()
        return dao.getAdvisoriesByScope(scopeKey).mapNotNull { entity ->
            try {
                advisoryAdapter.fromJson(entity.advisoryJson)?.copy(syncStatus = entity.syncStatus)
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun saveNotifications(userId: String, notifications: List<AppNotification>) {
        val cleanId = userId.trim()
        if (cleanId.isBlank()) return
        val now = System.currentTimeMillis()
        dao.clearNotificationsForUser(cleanId)
        val entities = notifications.map { notif ->
            val nid = notif.id.ifBlank { "${notif.advisoryId}_${notif.createdAtMillis}" }
            CachedNotificationEntity(
                notificationKey = "$cleanId:$nid",
                userId = cleanId,
                notificationJson = notificationAdapter.toJson(notif),
                updatedAtMillis = now
            )
        }
        if (entities.isNotEmpty()) {
            dao.insertNotifications(entities)
        }
    }

    override suspend fun getCachedNotifications(userId: String): List<AppNotification> {
        val cleanId = userId.trim()
        if (cleanId.isBlank()) return emptyList()
        return dao.getNotificationsForUser(cleanId).mapNotNull { entity ->
            try {
                notificationAdapter.fromJson(entity.notificationJson)
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun observeAllSyncActions(): Flow<List<PendingSyncActionEntity>> =
        dao.observeAllSyncActions()

    override suspend fun getPendingActions(): List<PendingSyncActionEntity> =
        dao.getActionsByStatus(SyncState.PENDING.wireValue)

    override suspend fun findPendingAction(
        actionType: String,
        entityKey: String
    ): PendingSyncActionEntity? =
        dao.findActionByTypeAndKey(actionType, entityKey, SyncState.PENDING.wireValue)

    override suspend fun enqueueAction(action: PendingSyncActionEntity): Long =
        dao.insertSyncAction(action)

    override suspend fun updateAction(action: PendingSyncActionEntity) =
        dao.updateSyncAction(action)

    override suspend fun deleteActionById(id: Long) =
        dao.deleteSyncActionById(id)

    override suspend fun saveProfilePhoto(photoKey: String, photoData: String) {
        val cleanKey = photoKey.trim()
        if (cleanKey.isBlank()) return
        if (photoData.isBlank()) {
            dao.deleteProfilePhotoByKey(cleanKey)
        } else {
            dao.upsertProfilePhoto(
                CachedProfilePhotoEntity(
                    photoKey = cleanKey,
                    photoData = photoData,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun getProfilePhoto(photoKey: String): String? {
        val cleanKey = photoKey.trim()
        if (cleanKey.isBlank()) return null
        return dao.getProfilePhotoByKey(cleanKey)?.photoData?.takeIf { it.isNotBlank() }
    }

    override suspend fun deleteProfilePhoto(photoKey: String) {
        val cleanKey = photoKey.trim()
        if (cleanKey.isBlank()) return
        dao.deleteProfilePhotoByKey(cleanKey)
    }

    companion object {
        fun normalizeIdentifier(role: UserRole, identifier: String): String = when (role) {
            UserRole.ALUMNO -> identifier.trim()
            UserRole.PROFESOR -> identifier.trim().lowercase()
        }

        fun accountKey(role: UserRole, normalizedIdentifier: String): String =
            "${role.wireValue}:$normalizedIdentifier"
    }
}

/**
 * Lightweight in-memory OfflineLocalStore implementation for JVM unit tests
 * that do not spin up SQLite.
 */
class InMemoryOfflineLocalStore : OfflineLocalStore {
    private val accounts = linkedMapOf<String, AuthSession>()
    private val professors = mutableListOf<Professor>()
    private val slotsByProf = linkedMapOf<String, MutableMap<String, ScheduleSlot>>()
    private val advisoriesByScope = linkedMapOf<String, MutableMap<String, AdvisoryRequest>>()
    private val notificationsByUser = linkedMapOf<String, List<AppNotification>>()
    private val profilePhotos = linkedMapOf<String, String>()
    private val actions = mutableListOf<PendingSyncActionEntity>()
    private val actionsFlow = MutableStateFlow<List<PendingSyncActionEntity>>(emptyList())
    private var nextActionId = 1L

    override suspend fun saveAccountSnapshot(
        role: UserRole,
        identifier: String,
        token: String,
        profile: UserProfile
    ) {
        val norm = RoomOfflineLocalStore.normalizeIdentifier(role, identifier)
        if (norm.isBlank()) return
        accounts[RoomOfflineLocalStore.accountKey(role, norm)] = AuthSession(token, profile)
    }

    override suspend fun findSavedAccount(role: UserRole, identifier: String): AuthSession? {
        val norm = RoomOfflineLocalStore.normalizeIdentifier(role, identifier)
        return accounts[RoomOfflineLocalStore.accountKey(role, norm)]
    }

    override suspend fun updateAccountProfileSnapshot(profile: UserProfile) {
        val role = profile.userRole
        val id = when (role) {
            UserRole.ALUMNO -> profile.boleta
            UserRole.PROFESOR -> profile.resolvedEmail
        }
        val norm = RoomOfflineLocalStore.normalizeIdentifier(role, id)
        val uid = profile.userId.ifBlank { profile.id }
        accounts.entries.filter { it.value.profile.userId == uid }.forEach { entry ->
            accounts[entry.key] = entry.value.copy(profile = profile)
        }
        if (norm.isNotBlank()) {
            val key = RoomOfflineLocalStore.accountKey(role, norm)
            val token = accounts[key]?.token ?: "pg-session-$uid"
            accounts[key] = AuthSession(token, profile)
        }
    }

    override suspend fun saveProfessors(professors: List<Professor>) {
        this.professors.clear()
        this.professors.addAll(professors)
    }

    override suspend fun getCachedProfessors(): List<Professor> = professors.toList()

    override suspend fun saveSlotsFromServer(professorId: String, serverSlots: List<ScheduleSlot>) {
        val key = professorId.trim().uppercase()
        val map = slotsByProf.getOrPut(key) { linkedMapOf() }
        val pending = map.filterValues { it.syncStatus == SyncState.PENDING.wireValue }
        map.clear()
        serverSlots.forEach { slot ->
            map[slot.id] = slot.copy(syncStatus = SyncState.SYNCED.wireValue)
        }
        pending.forEach { (id, slot) -> map[id] = slot }
    }

    override suspend fun upsertLocalSlot(professorId: String, slot: ScheduleSlot) {
        val key = professorId.trim().uppercase()
        slotsByProf.getOrPut(key) { linkedMapOf() }[slot.id] = slot
    }

    override suspend fun deleteLocalSlot(professorId: String, slotId: String) {
        val key = professorId.trim().uppercase()
        slotsByProf[key]?.remove(slotId)
    }

    override suspend fun getCachedSlotsForProfessor(professorId: String): List<ScheduleSlot> {
        val key = professorId.trim().uppercase()
        return slotsByProf[key]?.values?.toList().orEmpty()
    }

    override suspend fun saveAdvisoriesFromServer(scopeKey: String, serverAdvisories: List<AdvisoryRequest>) {
        val map = advisoriesByScope.getOrPut(scopeKey) { linkedMapOf() }
        val pending = map.filterValues { it.syncStatus == SyncState.PENDING.wireValue }
        map.clear()
        serverAdvisories.forEach { adv ->
            map[adv.id] = adv.copy(syncStatus = SyncState.SYNCED.wireValue)
        }
        pending.forEach { (id, adv) -> map[id] = adv }
    }

    override suspend fun upsertLocalAdvisory(scopeKey: String, advisory: AdvisoryRequest) {
        advisoriesByScope.getOrPut(scopeKey) { linkedMapOf() }[advisory.id] = advisory
    }

    override suspend fun deleteLocalAdvisory(scopeKey: String, advisoryId: String) {
        advisoriesByScope[scopeKey]?.remove(advisoryId)
    }

    override suspend fun getCachedAdvisories(scopeKey: String): List<AdvisoryRequest> {
        return advisoriesByScope[scopeKey]?.values?.toList().orEmpty()
    }

    override suspend fun saveNotifications(userId: String, notifications: List<AppNotification>) {
        notificationsByUser[userId.trim()] = notifications
    }

    override suspend fun getCachedNotifications(userId: String): List<AppNotification> {
        return notificationsByUser[userId.trim()].orEmpty()
    }

    override fun observeAllSyncActions(): Flow<List<PendingSyncActionEntity>> = actionsFlow.asStateFlow()

    override suspend fun getPendingActions(): List<PendingSyncActionEntity> =
        actions.filter { it.status == SyncState.PENDING.wireValue }

    override suspend fun findPendingAction(actionType: String, entityKey: String): PendingSyncActionEntity? =
        actions.firstOrNull {
            it.actionType == actionType &&
                it.entityKey == entityKey &&
                it.status == SyncState.PENDING.wireValue
        }

    override suspend fun enqueueAction(action: PendingSyncActionEntity): Long {
        val assigned = if (action.id == 0L) action.copy(id = nextActionId++) else action
        val idx = actions.indexOfFirst { it.id == assigned.id }
        if (idx >= 0) actions[idx] = assigned else actions.add(assigned)
        actionsFlow.value = actions.toList()
        return assigned.id
    }

    override suspend fun updateAction(action: PendingSyncActionEntity) {
        val idx = actions.indexOfFirst { it.id == action.id }
        if (idx >= 0) {
            actions[idx] = action
            actionsFlow.value = actions.toList()
        }
    }

    override suspend fun deleteActionById(id: Long) {
        actions.removeAll { it.id == id }
        actionsFlow.value = actions.toList()
    }

    override suspend fun saveProfilePhoto(photoKey: String, photoData: String) {
        val cleanKey = photoKey.trim()
        if (cleanKey.isBlank()) return
        if (photoData.isBlank()) {
            profilePhotos.remove(cleanKey)
        } else {
            profilePhotos[cleanKey] = photoData
        }
    }

    override suspend fun getProfilePhoto(photoKey: String): String? {
        return profilePhotos[photoKey.trim()]?.takeIf { it.isNotBlank() }
    }

    override suspend fun deleteProfilePhoto(photoKey: String) {
        profilePhotos.remove(photoKey.trim())
    }
}
