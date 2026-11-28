package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflineCacheDao {

    // Saved accounts for Offline / Airplane mode login
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: CachedAccountEntity)

    @Query("SELECT * FROM cached_accounts WHERE accountKey = :accountKey LIMIT 1")
    suspend fun getAccountByKey(accountKey: String): CachedAccountEntity?

    @Query("SELECT * FROM cached_accounts WHERE userId = :userId")
    suspend fun getAccountsByUserId(userId: String): List<CachedAccountEntity>

    // Professors cache
    @Query("SELECT * FROM cached_professors")
    suspend fun getAllProfessors(): List<CachedProfessorEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfessors(items: List<CachedProfessorEntity>)

    @Query("DELETE FROM cached_professors")
    suspend fun clearProfessors()

    // Schedule slots cache
    @Query("SELECT * FROM cached_slots WHERE professorId = :professorId")
    suspend fun getSlotsForProfessor(professorId: String): List<CachedScheduleSlotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlots(items: List<CachedScheduleSlotEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSlot(item: CachedScheduleSlotEntity)

    @Query("DELETE FROM cached_slots WHERE slotKey = :slotKey")
    suspend fun deleteSlotByKey(slotKey: String)

    @Query("DELETE FROM cached_slots WHERE professorId = :professorId AND syncStatus != :keepStatus")
    suspend fun deleteSyncedSlotsForProfessor(professorId: String, keepStatus: String)

    @Query("DELETE FROM cached_slots WHERE professorId = :professorId")
    suspend fun clearSlotsForProfessor(professorId: String)

    // Advisories cache
    @Query("SELECT * FROM cached_advisories WHERE scopeKey = :scopeKey")
    suspend fun getAdvisoriesByScope(scopeKey: String): List<CachedAdvisoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdvisories(items: List<CachedAdvisoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAdvisory(item: CachedAdvisoryEntity)

    @Query("DELETE FROM cached_advisories WHERE advisoryKey = :advisoryKey")
    suspend fun deleteAdvisoryByKey(advisoryKey: String)

    @Query("DELETE FROM cached_advisories WHERE scopeKey = :scopeKey AND syncStatus != :keepStatus")
    suspend fun deleteNonPendingAdvisoriesForScope(scopeKey: String, keepStatus: String)

    // Notifications cache
    @Query("SELECT * FROM cached_notifications WHERE userId = :userId")
    suspend fun getNotificationsForUser(userId: String): List<CachedNotificationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotifications(items: List<CachedNotificationEntity>)

    @Query("DELETE FROM cached_notifications WHERE userId = :userId")
    suspend fun clearNotificationsForUser(userId: String)

    // Pending Sync Queue
    @Query("SELECT * FROM pending_sync_actions ORDER BY id ASC")
    fun observeAllSyncActions(): Flow<List<PendingSyncActionEntity>>

    @Query("SELECT * FROM pending_sync_actions WHERE status = :status ORDER BY id ASC")
    suspend fun getActionsByStatus(status: String): List<PendingSyncActionEntity>

    @Query("SELECT * FROM pending_sync_actions WHERE actionType = :actionType AND entityKey = :entityKey AND status = :status LIMIT 1")
    suspend fun findActionByTypeAndKey(actionType: String, entityKey: String, status: String): PendingSyncActionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncAction(action: PendingSyncActionEntity): Long

    @Update
    suspend fun updateSyncAction(action: PendingSyncActionEntity)

    @Query("DELETE FROM pending_sync_actions WHERE id = :id")
    suspend fun deleteSyncActionById(id: Long)

    @Query("DELETE FROM pending_sync_actions WHERE status = :status AND updatedAtMillis < :olderThanMillis")
    suspend fun pruneActionsByStatus(status: String, olderThanMillis: Long)

    // Profile photos cache (local + offline persistence)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfilePhoto(entity: CachedProfilePhotoEntity)

    @Query("SELECT * FROM cached_profile_photos WHERE photoKey = :photoKey LIMIT 1")
    suspend fun getProfilePhotoByKey(photoKey: String): CachedProfilePhotoEntity?

    @Query("DELETE FROM cached_profile_photos WHERE photoKey = :photoKey")
    suspend fun deleteProfilePhotoByKey(photoKey: String)
}

@Database(
    entities = [
        CachedAccountEntity::class,
        CachedProfessorEntity::class,
        CachedScheduleSlotEntity::class,
        CachedAdvisoryEntity::class,
        CachedNotificationEntity::class,
        PendingSyncActionEntity::class,
        CachedProfilePhotoEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun offlineCacheDao(): OfflineCacheDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_profile_photos` (
                        `photoKey` TEXT NOT NULL,
                        `photoData` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`photoKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "asesorias_upiicsa_offline.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
