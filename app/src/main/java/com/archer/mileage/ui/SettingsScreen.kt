package com.archer.mileage.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.archer.mileage.Permissions
import com.archer.mileage.data.AppSettings
import com.archer.mileage.data.Category
import com.archer.mileage.report.DeliveryResult
import com.archer.mileage.report.Reports
import com.archer.mileage.tracking.ActivityTransitions
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val scope = rememberCoroutineScope()

    var autoTracking by remember { mutableStateOf(settings.autoTracking) }
    var defaultBusiness by remember { mutableStateOf(settings.defaultCategory == Category.BUSINESS) }
    var reportEmail by remember { mutableStateOf(settings.reportEmail) }
    var smtpHost by remember { mutableStateOf(settings.smtpHost) }
    var smtpPort by remember { mutableStateOf(settings.smtpPort.toString()) }
    var smtpUser by remember { mutableStateOf(settings.smtpUser) }
    var smtpPassword by remember { mutableStateOf(settings.smtpPassword) }
    var rateFirst by remember { mutableStateOf(settings.rateFirst.toString()) }
    var rateAfter by remember { mutableStateOf(settings.rateAfter.toString()) }
    var threshold by remember { mutableStateOf(settings.rateThresholdKm.toInt().toString()) }
    var status by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }

    fun save(): Boolean {
        val port = smtpPort.toIntOrNull()
        val first = rateFirst.toDoubleOrNull()
        val after = rateAfter.toDoubleOrNull()
        val limit = threshold.toDoubleOrNull()
        if (port == null || first == null || after == null || limit == null) {
            status = "Check the port and rate fields: they must be numbers."
            return false
        }
        settings.autoTracking = autoTracking
        settings.defaultCategory = if (defaultBusiness) Category.BUSINESS else Category.UNCLASSIFIED
        settings.reportEmail = reportEmail
        settings.smtpHost = smtpHost
        settings.smtpPort = port
        settings.smtpUser = smtpUser
        settings.smtpPassword = smtpPassword.replace(" ", "")
        settings.rateFirst = first
        settings.rateAfter = after
        settings.rateThresholdKm = limit
        if (autoTracking && Permissions.canAutoTrack(context)) {
            ActivityTransitions.register(context)
        } else if (!autoTracking) {
            ActivityTransitions.unregister(context)
        }
        status = "Saved."
        return true
    }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section("Tracking")
        SwitchRow("Detect drives automatically", autoTracking) { autoTracking = it }
        SwitchRow("Mark new trips as Business (you can still change each one)", defaultBusiness) {
            defaultBusiness = it
        }

        HorizontalDivider()
        Section("Weekly email (Mondays, around 8:00)")
        Field("Send report to", reportEmail, KeyboardType.Email) { reportEmail = it }
        Text(
            "The app sends the email from your own account. For Gmail or Google Workspace, " +
                "turn on 2-step verification and create an app password at " +
                "myaccount.google.com/apppasswords, then paste it below.",
            style = MaterialTheme.typography.bodySmall,
        )
        Field("Your email address (sends the report)", smtpUser, KeyboardType.Email) { smtpUser = it }
        OutlinedTextField(
            value = smtpPassword,
            onValueChange = { smtpPassword = it },
            label = { Text("App password") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row {
            OutlinedTextField(
                value = smtpHost,
                onValueChange = { smtpHost = it },
                label = { Text("SMTP server") },
                singleLine = true,
                modifier = Modifier.weight(2f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = smtpPort,
                onValueChange = { smtpPort = it },
                label = { Text("Port") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }

        HorizontalDivider()
        Section("CRA kilometre rate (CAD)")
        Row {
            FilterChip(
                selected = rateFirst == AppSettings.CRA_2026_FIRST.toString() &&
                    rateAfter == AppSettings.CRA_2026_AFTER.toString(),
                onClick = {
                    rateFirst = AppSettings.CRA_2026_FIRST.toString()
                    rateAfter = AppSettings.CRA_2026_AFTER.toString()
                    threshold = AppSettings.CRA_THRESHOLD_KM.toInt().toString()
                },
                label = { Text("2026 provinces") },
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = rateFirst == AppSettings.CRA_2026_TERRITORIES_FIRST.toString() &&
                    rateAfter == AppSettings.CRA_2026_TERRITORIES_AFTER.toString(),
                onClick = {
                    rateFirst = AppSettings.CRA_2026_TERRITORIES_FIRST.toString()
                    rateAfter = AppSettings.CRA_2026_TERRITORIES_AFTER.toString()
                    threshold = AppSettings.CRA_THRESHOLD_KM.toInt().toString()
                },
                label = { Text("2026 territories") },
            )
        }
        Row {
            Field("Rate up to limit", rateFirst, KeyboardType.Decimal, Modifier.weight(1f)) { rateFirst = it }
            Spacer(Modifier.width(8.dp))
            Field("Rate after", rateAfter, KeyboardType.Decimal, Modifier.weight(1f)) { rateAfter = it }
        }
        Field("Limit (business km per year)", threshold, KeyboardType.Number) { threshold = it }
        Text(
            "CRA publishes new rates each January. Update them here when they change.",
            style = MaterialTheme.typography.bodySmall,
        )

        HorizontalDivider()
        Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        OutlinedButton(
            enabled = !sending,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (!save()) return@OutlinedButton
                sending = true
                status = "Sending…"
                scope.launch {
                    val week = Reports.currentWeekStart().minusWeeks(1)
                    status = when (val r = Reports.deliver(context, week, shareOnFailure = false)) {
                        is DeliveryResult.Emailed -> "Sent last week's report to ${r.to}."
                        DeliveryResult.ShareNotificationPosted ->
                            "Email isn't set up yet. Check your notifications to share the report."
                        is DeliveryResult.Failed -> "Couldn't send: ${r.reason}"
                    }
                    sending = false
                }
            },
        ) { Text("Send last week's report now") }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    keyboard: KeyboardType,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        singleLine = true,
        modifier = modifier,
    )
}
