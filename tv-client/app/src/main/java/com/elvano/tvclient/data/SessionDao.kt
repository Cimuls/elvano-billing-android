package com.elvano.tvclient.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface SessionDao {
    @Query("SELECT * FROM billing_sessions WHERE unitId = :unitId LIMIT 1")
    suspend fun get(unitId: Int): SessionEntity?

    @Query("SELECT * FROM billing_sessions")
    suspend fun getAll(): List<SessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: SessionEntity)
}
