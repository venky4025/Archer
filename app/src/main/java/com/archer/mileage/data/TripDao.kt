package com.archer.mileage.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Insert
    suspend fun insert(trip: Trip): Long

    @Update
    suspend fun update(trip: Trip)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM trips WHERE id = :id")
    suspend fun get(id: Long): Trip?

    @Query(
        "UPDATE trips SET distanceMeters = :meters, endLat = :lat, endLng = :lng, " +
            "lastPointTime = :time WHERE id = :id"
    )
    suspend fun updateProgress(id: Long, meters: Double, lat: Double, lng: Double, time: Long)

    @Query("SELECT * FROM trips WHERE endTime IS NOT NULL ORDER BY startTime DESC")
    fun observeCompleted(): Flow<List<Trip>>

    @Query("SELECT * FROM trips WHERE endTime IS NULL ORDER BY startTime DESC LIMIT 1")
    fun observeActive(): Flow<Trip?>

    @Query("SELECT * FROM trips WHERE endTime IS NULL")
    suspend fun activeTrips(): List<Trip>

    @Query(
        "SELECT * FROM trips WHERE endTime IS NOT NULL AND startTime >= :from AND startTime < :to " +
            "ORDER BY startTime"
    )
    suspend fun completedBetween(from: Long, to: Long): List<Trip>

    @Query(
        "SELECT COALESCE(SUM(distanceMeters), 0) FROM trips WHERE category = 'BUSINESS' " +
            "AND endTime IS NOT NULL AND startTime >= :from AND startTime < :to"
    )
    suspend fun businessMetersBetween(from: Long, to: Long): Double
}
