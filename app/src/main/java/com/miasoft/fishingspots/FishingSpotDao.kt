package com.miasoft.fishingspots

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FishingSpotDao {
    @Insert
    suspend fun insert(spot: FishingSpot)

    @Query("SELECT * FROM fishing_spots ORDER BY timestamp DESC")
    fun getAllSpots(): Flow<List<FishingSpot>>

    @Delete
    suspend fun delete(spot: FishingSpot)
}