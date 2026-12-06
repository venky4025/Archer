package com.archer.mileage.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class Category { UNCLASSIFIED, BUSINESS, PERSONAL }

/**
 * One drive. While a trip is being recorded [endTime] is null and the end
 * coordinates / [lastPointTime] are updated as GPS fixes arrive, so a trip
 * survives the app being killed mid-drive.
 */
@Entity(tableName = "trips")
data class Trip(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTime: Long,
    val endTime: Long? = null,
    val lastPointTime: Long,
    val startLat: Double,
    val startLng: Double,
    val endLat: Double,
    val endLng: Double,
    val startAddress: String? = null,
    val endAddress: String? = null,
    val distanceMeters: Double = 0.0,
    val category: String = Category.UNCLASSIFIED.name,
    val purpose: String = "",
)

val Trip.km: Double get() = distanceMeters / 1000.0

val Trip.categoryEnum: Category
    get() = runCatching { Category.valueOf(category) }.getOrDefault(Category.UNCLASSIFIED)

val Trip.isBusiness: Boolean get() = categoryEnum == Category.BUSINESS
