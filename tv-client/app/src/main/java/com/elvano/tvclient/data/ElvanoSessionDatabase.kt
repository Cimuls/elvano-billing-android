package com.elvano.tvclient.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [SessionEntity::class], version = 2, exportSchema = true)
abstract class ElvanoSessionDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao

    companion object {
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE billing_sessions ADD COLUMN mode TEXT NOT NULL DEFAULT 'PAKET'")
                database.execSQL("ALTER TABLE billing_sessions ADD COLUMN accumulatedPausedMillis INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE billing_sessions ADD COLUMN pausedAtEpoch INTEGER NOT NULL DEFAULT 0")
                // Legacy Admin OPEN TIME was represented as a synthetic 24-hour package.
                // Preserve those active sessions as OPEN during migration instead of expiring them.
                database.execSQL("UPDATE billing_sessions SET mode = 'OPEN', endAtEpoch = 0, totalDurationMs = 0, pausedAtEpoch = CASE WHEN status = 'PAUSED' THEN CAST(strftime('%s','now') AS INTEGER) * 1000 ELSE 0 END WHERE status IN ('RUNNING','PAUSED') AND totalDurationMs = 86400000 AND endAtEpoch - startedAtEpoch = 86400000")
            }
        }
        @Volatile private var INSTANCE: ElvanoSessionDatabase? = null

        fun get(context: Context): ElvanoSessionDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ElvanoSessionDatabase::class.java,
                    "elvano_sessions.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}
