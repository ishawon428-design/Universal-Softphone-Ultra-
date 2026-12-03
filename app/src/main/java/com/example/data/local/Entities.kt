package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.CallTransport
import com.example.domain.model.CallType
import com.example.domain.model.CallingMethod
import com.example.domain.model.NetworkQualityRating
import com.example.domain.model.SipRegistrationState
import com.example.domain.model.SipTransport

@Entity(tableName = "sip_accounts")
data class SipAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val label: String,
    val username: String,
    val authId: String = "",
    val domain: String,
    val registrar: String = "",
    val outboundProxy: String = "",
    val port: Int = 5060,
    val transport: String = SipTransport.UDP.name,
    val encryptedPassword: String = "",
    val passwordIv: String = "",
    val stunServer: String = "stun.l.google.com:19302",
    val turnServer: String = "",
    val turnUsername: String = "",
    val encryptedTurnPassword: String = "",
    val turnPasswordIv: String = "",
    val srtpEnabled: Boolean = false,
    val iceEnabled: Boolean = true,
    val keepAliveSeconds: Int = 30,
    val codecPriority: String = "PCMU,PCMA,OPUS",
    val isEnabled: Boolean = true,
    val isDefault: Boolean = false,
    val lastRegistrationState: String = SipRegistrationState.UNREGISTERED.name,
    val lastRegistrationMessage: String = "Not registered",
    val lastRegisteredAtMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "contacts",
    indices = [Index(value = ["normalizedNumber"]), Index(value = ["systemContactId"])]
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val systemContactId: Long? = null,
    val displayName: String,
    val primaryNumber: String,
    val secondaryNumber: String = "",
    val normalizedNumber: String,
    val photoUri: String? = null,
    val groupName: String = "General",
    val isFavorite: Boolean = false,
    val speedDialSlot: Int? = null,
    val preferredMethod: String = CallingMethod.ASK_EVERY_TIME.name,
    val preferredSimSubId: Int? = null,
    val preferredSipAccountId: Long? = null,
    val notes: String = "",
    val isBlocked: Boolean = false,
    val isSpamFlagged: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "call_logs",
    indices = [Index(value = ["timestampMs"]), Index(value = ["normalizedNumber"])]
)
data class CallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val number: String,
    val normalizedNumber: String,
    val contactName: String = "",
    val callType: String = CallType.OUTGOING.name,
    val transport: String = CallTransport.SIM.name,
    val accountLabel: String = "SIM 1",
    val sipAccountId: Long? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val durationSeconds: Long = 0L,
    val qualityRating: String = NetworkQualityRating.GOOD.name,
    val rttMs: Int = 0,
    val jitterMs: Float = 0f,
    val packetLossPercent: Float = 0f,
    val codecUsed: String = "",
    val note: String = "",
    val isSpam: Boolean = false,
    val failureReason: String? = null
)

@Entity(tableName = "call_reminders")
data class CallReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val number: String,
    val contactName: String,
    val note: String,
    val triggerAtMs: Long,
    val isCompleted: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "spam_rules")
data class SpamRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pattern: String,
    val label: String,
    val isBlocked: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "sip_events")
data class SipEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: Long,
    val accountLabel: String,
    val eventType: String,
    val detail: String,
    val rttMs: Int? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "call_quality_records")
data class CallQualityRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val callLogId: Long? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val transport: String,
    val rttMs: Int,
    val jitterMs: Float,
    val packetLossPercent: Float,
    val rating: String,
    val isLiveRtp: Boolean
)
