package com.afreon.vlocator.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.afreon.vlocator.core.SetupChecks

@Composable
fun SetupScreen(onDone: () -> Unit, firstRun: Boolean) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Setup", "Lets this phone answer requests while locked or not in use. Work through it top to bottom.")

        key(refresh) {
            val checks = SetupChecks.checks(context)
            val detectable = checks.filter { it.ok != null }
            val done = detectable.count { it.ok == true }
            Card(
                Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (done == detectable.size) "All set" else "$done of ${detectable.size} done",
                        style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    LinearProgressIndicator(
                        progress = { if (detectable.isEmpty()) 1f else done / detectable.size.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        drawStopIndicator = {},
                    )
                    val manual = checks.size - detectable.size
                    if (manual > 0) Text("Plus $manual to check by hand, marked with ?", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }

            checks.forEach { check ->
                Card(
                    Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                        IconBadge(
                            when (check.ok) {
                                true -> Icons.Outlined.CheckCircle
                                false -> Icons.Outlined.WarningAmber
                                null -> Icons.Outlined.HelpOutline
                            },
                            when (check.ok) { true -> Tone.Success; false -> Tone.Warning; null -> Tone.Info },
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(check.title, style = MaterialTheme.typography.titleSmall)
                            Text(check.explanation, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (check.ok != true) {
                                val onClick: () -> Unit = {
                                    when (check.fix) {
                                        SetupChecks.Fix.REQUEST_BASE_PERMISSIONS -> launcher.launch(SetupChecks.basePermissions)
                                        // Android only offers "Allow all the time" once foreground location is granted.
                                        SetupChecks.Fix.REQUEST_BACKGROUND_LOCATION ->
                                            if (SetupChecks.has(context, Manifest.permission.ACCESS_FINE_LOCATION)) {
                                                launcher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                                            } else {
                                                launcher.launch(SetupChecks.basePermissions)
                                            }
                                        SetupChecks.Fix.OPEN_INTENT -> check.intent?.let {
                                            try { context.startActivity(it) } catch (_: Exception) { }; Unit
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                if (check.ok == false) FilledTonalButton(onClick = onClick) { Text("Fix") }
                                else OutlinedButton(onClick = onClick) { Text("Open settings") }
                            }
                        }
                    }
                }
            }
        }

        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(52.dp).padding(top = 4.dp),
            shape = MaterialTheme.shapes.medium) {
            Text(if (firstRun) "Continue" else "Done")
        }
        if (firstRun) {
            Text("You can come back to this from Settings at any time.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
