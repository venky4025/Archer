package com.archer.mileage.data

import android.content.Context
import androidx.core.content.edit
import com.archer.mileage.report.RateCalculator
import java.time.LocalDate

/** Simple preferences wrapper. Stored in the app's private storage. */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoTracking: Boolean
        get() = prefs.getBoolean("autoTracking", true)
        set(v) = prefs.edit { putBoolean("autoTracking", v) }

    /** Category given to newly recorded trips. */
    var defaultCategory: Category
        get() = runCatching { Category.valueOf(prefs.getString("defaultCategory", null)!!) }
            .getOrDefault(Category.UNCLASSIFIED)
        set(v) = prefs.edit { putString("defaultCategory", v.name) }

    var reportEmail: String by stringPref("reportEmail", "")
    var smtpHost: String by stringPref("smtpHost", "smtp.gmail.com")
    var smtpUser: String by stringPref("smtpUser", "")
    var smtpPassword: String by stringPref("smtpPassword", "")

    var smtpPort: Int
        get() = prefs.getInt("smtpPort", 587)
        set(v) = prefs.edit { putInt("smtpPort", v) }

    var rateFirst: Double by doublePref("rateFirst", CRA_2026_FIRST)
    var rateAfter: Double by doublePref("rateAfter", CRA_2026_AFTER)
    var rateThresholdKm: Double by doublePref("rateThresholdKm", CRA_THRESHOLD_KM)

    /** Monday of the last week that was emailed (or handed to the share sheet). */
    var lastReportedWeekStart: LocalDate?
        get() = prefs.getString("lastReportedWeekStart", null)?.let { LocalDate.parse(it) }
        set(v) = prefs.edit { putString("lastReportedWeekStart", v?.toString()) }

    val emailConfigured: Boolean
        get() = reportEmail.isNotBlank() && smtpHost.isNotBlank() &&
            smtpUser.isNotBlank() && smtpPassword.isNotBlank()

    val rates: RateCalculator.Rates
        get() = RateCalculator.Rates(rateFirst, rateAfter, rateThresholdKm)

    private fun stringPref(key: String, default: String) =
        object : kotlin.properties.ReadWriteProperty<Any?, String> {
            override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) =
                prefs.getString(key, default) ?: default

            override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String) =
                prefs.edit { putString(key, value.trim()) }
        }

    private fun doublePref(key: String, default: Double) =
        object : kotlin.properties.ReadWriteProperty<Any?, Double> {
            override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) =
                prefs.getString(key, null)?.toDoubleOrNull() ?: default

            override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Double) =
                prefs.edit { putString(key, value.toString()) }
        }

    companion object {
        // CRA reasonable per-km allowance rates for 2026 (provinces).
        const val CRA_2026_FIRST = 0.73
        const val CRA_2026_AFTER = 0.67
        // Yukon, Northwest Territories and Nunavut get 4 cents more.
        const val CRA_2026_TERRITORIES_FIRST = 0.77
        const val CRA_2026_TERRITORIES_AFTER = 0.71
        const val CRA_THRESHOLD_KM = 5000.0
    }
}
