package com.archer.mileage.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.archer.mileage.Permissions
import com.archer.mileage.data.AppSettings
import com.archer.mileage.tracking.ActivityTransitions

private data class SetupStatus(
    val foreground: Boolean,
    val background: Boolean,
    val battery: Boolean,
    val email: Boolean,
) {
    val allDone get() = foreground && background && battery && email

    companion object {
        fun read(context: Context) = SetupStatus(
            foreground = Permissions.hasLocation(context) &&
                Permissions.hasActivityRecognition(context) &&
                Permissions.hasNotifications(context),
            background = Permissions.hasBackgroundLocation(context),
            battery = Permissions.ignoringBatteryOptimizations(context),
            email = AppSettings(context).emailConfigured,
        )
    }
}

/** Checklist of what's needed for hands-free tracking. Hidden once everything is done. */
@SuppressLint("BatteryLife")
@Composable
fun SetupCard(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }
    val foregroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refresh++ }
    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refresh++ }

    val status = remember(refresh) { SetupStatus.read(context) }

    // Turn on drive detection as soon as the permissions allow it.
    LaunchedEffect(status.foreground, status.background) {
        if (AppSettings(context).autoTracking && Permissions.canAutoTrack(context)) {
            ActivityTransitions.register(context)
        }
    }

    if (status.allDone) return

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Finish setup", style = MaterialTheme.typography.titleMedium)

            SetupStep(
                done = status.foreground,
                title = "1. Location, activity & notifications",
                detail = "Lets the app notice when you're driving and record the route.",
                action = "Allow",
            ) { foregroundLauncher.launch(Permissions.foregroundPermissions()) }

            SetupStep(
                done = status.background,
                title = "2. Location: \"Allow all the time\"",
                detail = "Needed to record drives while the app is closed. On the next screen pick " +
                    "\"Allow all the time\".",
                action = "Open",
                enabled = status.foreground,
                secondary = "App settings" to {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    )
                },
            ) { backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }

            SetupStep(
                done = status.battery,
                title = "3. Battery: don't restrict",
                detail = "Stops Android from pausing the app between drives.",
                action = "Allow",
            ) {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                )
            }

            SetupStep(
                done = status.email,
                title = "4. Weekly email",
                detail = "Where to send your report every Monday morning.",
                action = "Set up",
                onClick = onOpenSettings,
            )
        }
    }
}

@Composable
private fun SetupStep(
    done: Boolean,
    title: String,
    detail: String,
    action: String,
    enabled: Boolean = true,
    secondary: Pair<String, () -> Unit>? = null,
    onClick: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text((if (done) "✓ " else "") + title, style = MaterialTheme.typography.bodyLarge)
            if (!done) Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        if (!done) {
            Column(horizontalAlignment = Alignment.End) {
                Button(onClick = onClick, enabled = enabled) { Text(action) }
                secondary?.let { (label, go) ->
                    TextButton(onClick = go, enabled = enabled) { Text(label) }
                }
            }
        }
    }
}
