package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SipAccountDao {
    @Query("SELECT * FROM sip_accounts ORDER BY isDefault DESC, createdAtMs ASC")
    fun observeAll(): Flow<List<SipAccountEntity>>

    @Query("SELECT * FROM sip_accounts ORDER BY isDefault DESC, createdAtMs ASC")
    suspend fun getAllOnce(): List<SipAccountEntity>

    @Query("SELECT * FROM sip_accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SipAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: SipAccountEntity): Long

    @Update
    suspend fun update(account: SipAccountEntity)

    @Query("UPDATE sip_accounts SET isDefault = CASE WHEN id = :id THEN 1 ELSE 0 END")
    suspend fun setDefaultAccount(id: Long)

    @Query("UPDATE sip_accounts SET lastRegistrationState = :state, lastRegistrationMessage = :message, lastRegisteredAtMs = :timestamp WHERE id = :id")
    suspend fun updateRegistrationStatus(id: Long, state: String, message: String, timestamp: Long)

    @Query("DELETE FROM sip_accounts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM sip_accounts")
    suspend fun clearAll()
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY isFavorite DESC, displayName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts ORDER BY displayName COLLATE NOCASE ASC")
    suspend fun getAllOnce(): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE isFavorite = 1 ORDER BY displayName COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE speedDialSlot IS NOT NULL ORDER BY speedDialSlot ASC")
    fun observeSpeedDial(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE normalizedNumber = :normalized LIMIT 1")
    suspend fun findByNormalizedNumber(normalized: String): ContactEntity?

    @Query("SELECT * FROM contacts WHERE systemContactId = :systemId LIMIT 1")
    suspend fun findBySystemId(systemId: Long): ContactEntity?

    @Query("SELECT * FROM contacts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(contact: ContactEntity): Long

    @Update
    suspend fun update(contact: ContactEntity)

    @Query("UPDATE contacts SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: Long, isFavorite: Boolean)

    @Query("UPDATE contacts SET speedDialSlot = :slot WHERE id = :id")
    suspend fun setSpeedDialSlot(id: Long, slot: Int?)

    @Query("UPDATE contacts SET preferredMethod = :method, preferredSimSubId = :simSubId, preferredSipAccountId = :sipAccountId WHERE id = :id")
    suspend fun setPreferredRouting(id: Long, method: String, simSubId: Int?, sipAccountId: Long?)

    @Query("UPDATE contacts SET isBlocked = :blocked WHERE id = :id")
    suspend fun setBlocked(id: Long, blocked: Boolean)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM contacts")
    suspend fun clearAll()
}

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY timestampMs DESC")
    fun observeAll(): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs ORDER BY timestampMs DESC")
    suspend fun getAllOnce(): List<CallLogEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM call_logs WHERE normalizedNumber = :normalized AND ABS(timestampMs - :timestampMs) < 2000)")
    suspend fun existsNearTimestamp(normalized: String, timestampMs: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: CallLogEntity): Long

    @Query("UPDATE call_logs SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String)

    @Query("DELETE FROM call_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM call_logs")
    suspend fun clearAll()
}

@Dao
interface CallReminderDao {
    @Query("SELECT * FROM call_reminders ORDER BY isCompleted ASC, triggerAtMs ASC")
    fun observeAll(): Flow<List<CallReminderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: CallReminderEntity): Long

    @Query("UPDATE call_reminders SET isCompleted = :completed WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean)

    @Query("DELETE FROM call_reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM call_reminders")
    suspend fun clearAll()
}

@Dao
interface SpamRuleDao {
    @Query("SELECT * FROM spam_rules ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<SpamRuleEntity>>

    @Query("SELECT * FROM spam_rules")
    suspend fun getAllOnce(): List<SpamRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: SpamRuleEntity): Long

    @Query("DELETE FROM spam_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM spam_rules")
    suspend fun clearAll()
}

@Dao
interface SipEventDao {
    @Query("SELECT * FROM sip_events ORDER BY timestampMs DESC LIMIT 100")
    fun observeRecent(): Flow<List<SipEventEntity>>

    @Query("SELECT COUNT(*) FROM sip_events WHERE eventType = 'REGISTRATION_FAILED'")
    fun observeRegistrationFailureCount(): Flow<Int>

    @Insert
    suspend fun insert(event: SipEventEntity): Long

    @Query("DELETE FROM sip_events")
    suspend fun clearAll()
}

@Dao
interface CallQualityDao {
    @Query("SELECT * FROM call_quality_records ORDER BY timestampMs DESC LIMIT 60")
    fun observeRecent(): Flow<List<CallQualityRecordEntity>>

    @Insert
    suspend fun insert(record: CallQualityRecordEntity): Long

    @Query("DELETE FROM call_quality_records")
    suspend fun clearAll()
}
