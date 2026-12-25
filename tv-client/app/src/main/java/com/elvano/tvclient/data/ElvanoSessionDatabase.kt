package com.elvano.tvclient.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [SessionEntity::class], version = 1, exportSchema = true)
abstract class ElvanoSessionDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao

    companion object {
        @Volatile private var INSTANCE: ElvanoSessionDatabase? = null

        fun get(context: Context): ElvanoSessionDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ElvanoSessionDatabase::class.java,
                    "elvano_sessions.db"
                ).build().also { INSTANCE = it }
            }
    }
}
