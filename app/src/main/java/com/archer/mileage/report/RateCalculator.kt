package com.archer.mileage.report

import com.archer.mileage.data.Trip
import com.archer.mileage.data.TripDao
import com.archer.mileage.data.isBusiness
import com.archer.mileage.data.km
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * CRA-style tiered per-kilometre allowance: [Rates.first] for the first
 * [Rates.thresholdKm] business km driven in a calendar year, [Rates.after]
 * for every km beyond that. The count restarts every January 1.
 */
object RateCalculator {
    data class Rates(val first: Double, val after: Double, val thresholdKm: Double)

    fun allowance(km: Double, businessKmEarlierThisYear: Double, rates: Rates): Double {
        val atFirstRate = (rates.thresholdKm - businessKmEarlierThisYear).coerceIn(0.0, km)
        return atFirstRate * rates.first + (km - atFirstRate) * rates.after
    }

    /** Allowance for each business trip in [trips], keyed by trip id. */
    suspend fun allowances(dao: TripDao, trips: List<Trip>, rates: Rates): Map<Long, Double> =
        trips.filter { it.isBusiness }.associate { trip ->
            val earlierKm = dao.businessMetersBetween(yearStartMillis(trip.startTime), trip.startTime) / 1000.0
            trip.id to allowance(trip.km, earlierKm, rates)
        }

    fun yearStartMillis(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val year = Instant.ofEpochMilli(epochMillis).atZone(zone).year
        return LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}
