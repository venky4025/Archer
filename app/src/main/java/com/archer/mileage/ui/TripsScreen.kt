package com.archer.mileage.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.archer.mileage.data.AppDatabase
import com.archer.mileage.data.AppSettings
import com.archer.mileage.data.Category
import com.archer.mileage.data.Trip
import com.archer.mileage.data.categoryEnum
import com.archer.mileage.data.isBusiness
import com.archer.mileage.data.km
import com.archer.mileage.report.RateCalculator
import com.archer.mileage.report.Reports
import com.archer.mileage.tracking.TripRecordingService
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("EEE MMM d", Locale.CANADA)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.CANADA)
private val money = NumberFormat.getCurrencyInstance(Locale.CANADA)

private fun Double.km1() = String.format(Locale.CANADA, "%.1f km", this)

@Composable
fun TripsScreen(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).tripDao() }
    val trips by remember { dao.observeCompleted() }.collectAsState(initial = emptyList())
    val activeTrip by remember { dao.observeActive() }.collectAsState(initial = null)
    val recording by TripRecordingService.isRunning.collectAsState()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Trip?>(null) }

    val zone = ZoneId.systemDefault()
    val weekStartMillis = Reports.currentWeekStart().atStartOfDay(zone).toInstant().toEpochMilli()
    val thisWeek = trips.filter { it.startTime >= weekStartMillis }
    val weekAllowance by produceState(0.0, thisWeek) {
        value = RateCalculator.allowances(dao, thisWeek, AppSettings(context).rates).values.sum()
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SetupCard(onOpenSettings) }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (recording) {
                        Text("Recording a trip", style = MaterialTheme.typography.titleMedium)
                        Text((activeTrip?.km ?: 0.0).km1())
                        OutlinedButton(onClick = { TripRecordingService.stop(context) }) { Text("End trip now") }
                    } else {
                        Text("This week", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Business ${thisWeek.filter { it.isBusiness }.sumOf { it.km }.km1()} · " +
                                money.format(weekAllowance)
                        )
                        val unclassified = thisWeek.count { it.categoryEnum == Category.UNCLASSIFIED }
                        if (unclassified > 0) {
                            Text(
                                "$unclassified trip(s) to classify",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            "Drives are detected automatically. If one is missed, start it by hand:",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(onClick = { TripRecordingService.start(context) }) { Text("Start trip now") }
                    }
                }
            }
        }

        if (trips.isEmpty()) {
            item {
                Text(
                    "No trips yet. Once setup is complete, drives are recorded automatically.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }

        items(trips, key = { it.id }) { trip ->
            TripRow(
                trip = trip,
                zone = zone,
                onClick = { editing = trip },
                onCategory = { c -> scope.launch { dao.update(trip.copy(category = c.name)) } },
            )
        }
    }

    editing?.let { trip ->
        EditTripDialog(
            trip = trip,
            onDismiss = { editing = null },
            onSave = { updated -> scope.launch { dao.update(updated) }; editing = null },
            onDelete = { scope.launch { dao.delete(trip.id) }; editing = null },
        )
    }
}

@Composable
private fun TripRow(trip: Trip, zone: ZoneId, onClick: () -> Unit, onCategory: (Category) -> Unit) {
    val start = Instant.ofEpochMilli(trip.startTime).atZone(zone)
    val end = Instant.ofEpochMilli(trip.endTime ?: trip.lastPointTime).atZone(zone)
    val needsReview = trip.categoryEnum == Category.UNCLASSIFIED
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = if (needsReview) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
        } else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${start.format(dayFmt)}  ${start.format(timeFmt)}–${end.format(timeFmt)}",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(trip.km.km1(), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "${shortAddress(trip.startAddress)} → ${shortAddress(trip.endAddress)}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (trip.purpose.isNotBlank()) {
                Text(trip.purpose, style = MaterialTheme.typography.bodySmall)
            }
            Row {
                FilterChip(
                    selected = trip.categoryEnum == Category.BUSINESS,
                    onClick = { onCategory(Category.BUSINESS) },
                    label = { Text("Business") },
                )
                Spacer(Modifier.width(8.dp))
                FilterChip(
                    selected = trip.categoryEnum == Category.PERSONAL,
                    onClick = { onCategory(Category.PERSONAL) },
                    label = { Text("Personal") },
                )
            }
        }
    }
}

private fun shortAddress(address: String?) =
    address?.split(',')?.firstOrNull()?.trim()?.ifBlank { null } ?: "Unknown"

@Composable
private fun EditTripDialog(
    trip: Trip,
    onDismiss: () -> Unit,
    onSave: (Trip) -> Unit,
    onDelete: () -> Unit,
) {
    var purpose by remember { mutableStateOf(trip.purpose) }
    var kmText by remember { mutableStateOf(String.format(Locale.US, "%.1f", trip.km)) }
    var category by remember { mutableStateOf(trip.categoryEnum) }
    var confirmDelete by remember { mutableStateOf(false) }
    val kmValue = kmText.toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trip details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "From: ${trip.startAddress ?: "Unknown"}\nTo: ${trip.endAddress ?: "Unknown"}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row {
                    FilterChip(
                        selected = category == Category.BUSINESS,
                        onClick = { category = Category.BUSINESS },
                        label = { Text("Business") },
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = category == Category.PERSONAL,
                        onClick = { category = Category.PERSONAL },
                        label = { Text("Personal") },
                    )
                }
                OutlinedTextField(
                    value = purpose,
                    onValueChange = { purpose = it },
                    label = { Text("Business purpose (e.g. client visit – Acme)") },
                )
                OutlinedTextField(
                    value = kmText,
                    onValueChange = { kmText = it },
                    label = { Text("Distance (km)") },
                    isError = kmValue == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = kmValue != null,
                onClick = {
                    onSave(
                        trip.copy(
                            purpose = purpose.trim(),
                            category = category.name,
                            distanceMeters = (kmValue ?: trip.km) * 1000.0,
                        )
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                    Text(if (confirmDelete) "Really delete?" else "Delete", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
