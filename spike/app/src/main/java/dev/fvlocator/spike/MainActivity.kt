package dev.fvlocator.spike

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) { SpikeScreen() }
            }
        }
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun SpikeScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val log by EventLog.lines.collectAsStateWithLifecycle()

    // Bumped on resume and after permission results so the status rows re-read system state.
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refresh++ }

    var autoRespond by remember { mutableStateOf(prefs.autoRespond) }
    var allowed by remember { mutableStateOf(prefs.allowedNumbers) }
    var target by remember { mutableStateOf(prefs.targetNumber) }
    var mode by remember { mutableStateOf(Protocol.Mode.FUSED) }

    LazyColumn(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("FV Locator spike", style = MaterialTheme.typography.headlineSmall) }
        item {
            Text(
                "Test build. Messages are NOT encrypted. Only numbers in the allow list get a reply.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        // ---- Setup status
        item {
            key(refresh) { // re-read system state whenever refresh changes
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Section("Setup")
                StatusRow("SMS send/receive", Diagnostics.hasSms(ctx))
                StatusRow("Precise location", Diagnostics.hasFine(ctx))
                StatusRow("Location: Allow all the time", Diagnostics.hasBackground(ctx))
                StatusRow("Notifications", Diagnostics.hasNotifications(ctx))
                StatusRow("Battery optimisation off", Diagnostics.ignoresBatteryOptimizations(ctx))
                StatusRow("Location services on", Diagnostics.locationEnabled(ctx))
                Text("Standby bucket: ${Diagnostics.standbyBucket(ctx)} (10 = active, 40 = rare, 45 = restricted)",
                    style = MaterialTheme.typography.bodySmall)
            }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button({
                    permissionLauncher.launch(buildList {
                        add(Manifest.permission.SEND_SMS)
                        add(Manifest.permission.RECEIVE_SMS)
                        add(Manifest.permission.ACCESS_FINE_LOCATION)
                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }.toTypedArray())
                }, Modifier.fillMaxWidth()) { Text("1. Grant SMS, location, notifications") }
                Button({
                    // Android only offers "Allow all the time" after foreground location is granted.
                    permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                }, Modifier.fillMaxWidth()) { Text("2. Allow location all the time") }
                Button({
                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${ctx.packageName}")))
                }, Modifier.fillMaxWidth()) { Text("3. Turn off battery optimisation") }
                OutlinedButton({
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${ctx.packageName}")))
                }, Modifier.fillMaxWidth()) { Text("Open app settings") }
            }
        }

        // ---- Responder
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Section("This phone answers requests")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-respond", Modifier.weight(1f))
                    Switch(autoRespond, { autoRespond = it; prefs.autoRespond = it })
                }
                OutlinedTextField(
                    allowed,
                    { allowed = it; prefs.allowedNumbers = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("Allowed requester numbers (comma-separated)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }
        }

        // ---- Requester
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Section("Request another phone's location")
                OutlinedTextField(
                    target,
                    { target = it; prefs.targetNumber = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("Target phone number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Fix type:")
                    FilterChip(mode == Protocol.Mode.FUSED, { mode = Protocol.Mode.FUSED }, { Text("Fused") })
                    FilterChip(mode == Protocol.Mode.GPS, { mode = Protocol.Mode.GPS }, { Text("Raw GPS") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ sendRequest(ctx, prefs, target, mode, Protocol.Transport.TEXT) },
                        Modifier.weight(1f), enabled = target.isNotBlank()) { Text("Send (text SMS)") }
                    Button({ sendRequest(ctx, prefs, target, mode, Protocol.Transport.DATA) },
                        Modifier.weight(1f), enabled = target.isNotBlank()) { Text("Send (data SMS)") }
                }
                OutlinedButton({
                    val id = Protocol.newId()
                    EventLog.add("LOCAL TEST $id queued (mode $mode)")
                    WorkManager.getInstance(ctx).enqueue(
                        OneTimeWorkRequestBuilder<LocationWorker>()
                            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                            .setInputData(LocationWorker.input(null, id, mode, Protocol.Transport.TEXT,
                                System.currentTimeMillis()))
                            .build()
                    )
                }, Modifier.fillMaxWidth()) { Text("Get this phone's location now (no SMS)") }
            }
        }

        // ---- Log
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Section("Log (newest first)", Modifier.weight(1f))
                OutlinedButton({ EventLog.clear() }) { Text("Clear") }
            }
        }
        items(log.asReversed()) { line ->
            Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
        }
        item { Text(" ") }
    }
}

private fun sendRequest(
    ctx: android.content.Context, prefs: Prefs, target: String, mode: Protocol.Mode, transport: Protocol.Transport,
) {
    val id = Protocol.newId()
    prefs.markSent(id, System.currentTimeMillis())
    SmsSender.send(ctx, target.trim(), Protocol.request(id, mode), transport, "request $id")
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 8.dp)) {
        HorizontalDivider()
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean) {
    Text((if (ok) "✅ " else "❌ ") + label)
}
