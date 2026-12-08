package dev.fvlocator.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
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
import dev.fvlocator.core.SetupChecks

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
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Setup", style = MaterialTheme.typography.headlineMedium)
        Text("These let this phone answer requests automatically while locked or not in use. " +
            "Work through them top to bottom.")

        key(refresh) {
            SetupChecks.checks(context).forEach { check ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (check.ok) {
                                true -> Icons.Default.CheckCircle
                                false -> Icons.Default.Warning
                                null -> Icons.Default.Info
                            },
                            contentDescription = when (check.ok) { true -> "Done"; false -> "Needs action"; null -> "Check manually" },
                            tint = when (check.ok) {
                                true -> MaterialTheme.colorScheme.primary
                                false -> MaterialTheme.colorScheme.error
                                null -> MaterialTheme.colorScheme.tertiary
                            },
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(check.title, style = MaterialTheme.typography.titleSmall)
                            Text(check.explanation, style = MaterialTheme.typography.bodySmall)
                        }
                        if (check.ok != true) {
                            OutlinedButton(onClick = {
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
                                        try { context.startActivity(it) } catch (_: Exception) { }
                                    }
                                }
                            }) { Text(if (check.ok == null) "Open" else "Fix") }
                        }
                    }
                }
            }
        }

        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
            Text(if (firstRun) "Continue" else "Done")
        }
        if (firstRun) {
            Text("You can come back to this from Settings at any time.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
