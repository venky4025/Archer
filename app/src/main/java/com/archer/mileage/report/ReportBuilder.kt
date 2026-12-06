package com.archer.mileage.report

import android.content.Context
import com.archer.mileage.data.AppDatabase
import com.archer.mileage.data.AppSettings
import com.archer.mileage.data.Category
import com.archer.mileage.data.Trip
import com.archer.mileage.data.categoryEnum
import com.archer.mileage.data.km
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class WeeklyReport(
    val weekStart: LocalDate,
    val subject: String,
    val html: String,
    val text: String,
    val csv: String,
    val fileName: String,
)

/**
 * Builds a weekly mileage log with the fields the CRA expects in a logbook:
 * date, destination, purpose and kilometres for each trip.
 */
object ReportBuilder {
    private val money: NumberFormat = NumberFormat.getCurrencyInstance(Locale.CANADA)
    private val dayFmt = DateTimeFormatter.ofPattern("EEE MMM d", Locale.CANADA)
    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CANADA)
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.CANADA)
    private val rangeStartFmt = DateTimeFormatter.ofPattern("MMM d", Locale.CANADA)
    private val rangeEndFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)

    suspend fun build(context: Context, weekStart: LocalDate): WeeklyReport {
        val zone = ZoneId.systemDefault()
        val from = weekStart.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = weekStart.plusWeeks(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val dao = AppDatabase.get(context).tripDao()
        val rates = AppSettings(context).rates

        val trips = dao.completedBetween(from, to)
        val allowances = RateCalculator.allowances(dao, trips, rates)
        val byCategory = trips.groupBy { it.categoryEnum }
        fun kmOf(c: Category) = byCategory[c].orEmpty().sumOf { it.km }
        val businessKm = kmOf(Category.BUSINESS)
        val personalKm = kmOf(Category.PERSONAL)
        val unclassified = byCategory[Category.UNCLASSIFIED].orEmpty()
        val total = allowances.values.sum()
        val ytdKm = dao.businessMetersBetween(RateCalculator.yearStartMillis(to - 1, zone), to) / 1000.0

        val range = "${weekStart.format(rangeStartFmt)} – ${weekStart.plusDays(6).format(rangeEndFmt)}"
        val subject = "Mileage log $range: ${km(businessKm)} business km (${money.format(total)})"
        val rateLine = "CRA rate: ${money.format(rates.first)}/km for the first " +
            "${"%,.0f".format(Locale.CANADA, rates.thresholdKm)} business km in the year, " +
            "${money.format(rates.after)}/km after."

        // ---- CSV ----
        val csv = buildString {
            appendLine(
                listOf(
                    "Date", "Start", "End", "From", "To", "Distance (km)",
                    "Category", "Purpose", "Allowance (CAD)",
                ).joinToString(",")
            )
            trips.forEach { t ->
                val start = Instant.ofEpochMilli(t.startTime).atZone(zone)
                val end = Instant.ofEpochMilli(t.endTime ?: t.lastPointTime).atZone(zone)
                appendLine(
                    listOf(
                        start.format(dateFmt),
                        start.format(timeFmt),
                        end.format(timeFmt),
                        t.startAddress ?: coords(t.startLat, t.startLng),
                        t.endAddress ?: coords(t.endLat, t.endLng),
                        km(t.km),
                        label(t.categoryEnum),
                        t.purpose,
                        allowances[t.id]?.let { "%.2f".format(Locale.US, it) } ?: "",
                    ).joinToString(",") { csvField(it) }
                )
            }
            appendLine()
            appendLine("Business km this week,${km(businessKm)}")
            appendLine("Personal km this week,${km(personalKm)}")
            appendLine("Unclassified km this week,${km(kmOf(Category.UNCLASSIFIED))}")
            appendLine("Allowance this week (CAD),${"%.2f".format(Locale.US, total)}")
            appendLine("Business km year to date,${km(ytdKm)}")
        }

        // ---- Email body ----
        val rows = trips.joinToString("") { t ->
            val start = Instant.ofEpochMilli(t.startTime).atZone(zone)
            val bg = if (t.categoryEnum == Category.UNCLASSIFIED) " style=\"background:#fff4d6\"" else ""
            "<tr$bg>" +
                td(start.format(dayFmt) + " " + start.format(timeFmt)) +
                td(short(t.startAddress) ?: coords(t.startLat, t.startLng)) +
                td(short(t.endAddress) ?: coords(t.endLat, t.endLng)) +
                td(km(t.km), right = true) +
                td(label(t.categoryEnum)) +
                td(t.purpose) +
                td(allowances[t.id]?.let { money.format(it) } ?: "", right = true) +
                "</tr>"
        }
        val warning = if (unclassified.isEmpty()) "" else
            "<p style=\"color:#9a6700\"><b>${unclassified.size} trip(s) not yet marked Business or " +
                "Personal</b> (highlighted). Classify them in the app; they aren't counted in the allowance.</p>"
        val table = if (trips.isEmpty()) {
            "<p>No trips were recorded this week.</p>"
        } else {
            "<table cellpadding=\"6\" border=\"1\" style=\"border-collapse:collapse;font-size:13px\">" +
                "<tr style=\"background:#eee\"><th>When</th><th>From</th><th>To</th><th>km</th>" +
                "<th>Type</th><th>Purpose</th><th>Allowance</th></tr>" +
                rows + "</table>"
        }
        val html = "<div style=\"font-family:sans-serif;font-size:14px\">" +
            "<h2 style=\"margin:0 0 8px\">Mileage log: ${esc(range)}</h2>" +
            "<p>Business: <b>${km(businessKm)} km</b> &nbsp;·&nbsp; Allowance: <b>${money.format(total)}</b>" +
            " &nbsp;·&nbsp; Personal: ${km(personalKm)} km<br>" +
            "Business km so far this year: ${km(ytdKm)}</p>" +
            warning + table +
            "<p style=\"color:#666;font-size:12px\">${esc(rateLine)} The full log is attached as a CSV.</p>" +
            "</div>"

        val text = buildString {
            appendLine("Mileage log: $range")
            appendLine("Business: ${km(businessKm)} km, allowance ${money.format(total)}")
            appendLine("Personal: ${km(personalKm)} km")
            if (unclassified.isNotEmpty()) appendLine("${unclassified.size} trip(s) still need classifying.")
            appendLine("Business km so far this year: ${km(ytdKm)}")
            appendLine(rateLine)
        }

        return WeeklyReport(weekStart, subject, html, text, csv, "mileage-$weekStart.csv")
    }

    private fun km(v: Double) = "%.1f".format(Locale.US, v)
    private fun coords(lat: Double, lng: Double) = "%.5f, %.5f".format(Locale.US, lat, lng)
    private fun short(address: String?) = address?.split(',')?.take(2)?.joinToString(",")
    private fun label(c: Category) = when (c) {
        Category.BUSINESS -> "Business"
        Category.PERSONAL -> "Personal"
        Category.UNCLASSIFIED -> "Unclassified"
    }

    private fun td(s: String, right: Boolean = false) =
        "<td${if (right) " align=\"right\"" else ""}>${esc(s)}</td>"

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;")

    private fun csvField(s: String) =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"${s.replace("\"", "\"\"")}\"" else s
}
