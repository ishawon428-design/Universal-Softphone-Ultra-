package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SipAccountEntity::class,
        ContactEntity::class,
        CallLogEntity::class,
        CallReminderEntity::class,
        SpamRuleEntity::class,
        SipEventEntity::class,
        CallQualityRecordEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SoftphoneDatabase : RoomDatabase() {
    abstract fun sipAccountDao(): SipAccountDao
    abstract fun contactDao(): ContactDao
    abstract fun callLogDao(): CallLogDao
    abstract fun callReminderDao(): CallReminderDao
    abstract fun spamRuleDao(): SpamRuleDao
    abstract fun sipEventDao(): SipEventDao
    abstract fun callQualityDao(): CallQualityDao

    companion object {
        @Volatile
        private var INSTANCE: SoftphoneDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reserved schema migration hook for future database upgrades
            }
        }

        fun getInstance(context: Context): SoftphoneDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SoftphoneDatabase::class.java,
                    "universal_softphone.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
