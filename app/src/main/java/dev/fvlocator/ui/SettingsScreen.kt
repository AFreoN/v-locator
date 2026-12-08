package dev.fvlocator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fvlocator.core.Describe
import dev.fvlocator.core.SetupChecks
import dev.fvlocator.data.ActivityKind
import dev.fvlocator.data.Profile
import dev.fvlocator.graph
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onSetup: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val paused by graph.settings.sharingPaused.collectAsStateWithLifecycle(false)
    val profile by graph.settings.profile.collectAsStateWithLifecycle(null)
    val activity by graph.db.activity().observeRecent().collectAsStateWithLifecycle(emptyList())
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(profile) { profile?.let { name = it.name; phone = it.phone } }
    val setupOk = remember { SetupChecks.allDetectableOk(context) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 16.dp)) }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Pause all sharing", style = MaterialTheme.typography.titleSmall)
                    Text("No one can locate you while this is on.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(paused, { scope.launch { graph.settings.setSharingPaused(it) } })
            }
        }
        item {
            if (!setupOk) InfoCard("Setup needs attention", "Something may stop this phone from answering automatically.", warning = true)
            OutlinedButton(onClick = onSetup, modifier = Modifier.fillMaxWidth()) { Text("Permissions and setup status") }
        }

        item { SectionTitle("About you") }
        item {
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true)
        }
        item {
            OutlinedTextField(phone, { phone = it.take(20) }, Modifier.fillMaxWidth(),
                label = { Text("Your phone number, with country code") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        }
        item {
            val changed = profile?.let { it.name != name || it.phone != phone } ?: false
            OutlinedButton(onClick = { scope.launch { graph.settings.saveProfile(Profile(name, phone)) } },
                enabled = changed && name.isNotBlank() && phone.count(Char::isDigit) >= 8) { Text("Save") }
            Text("Used for new pairings. Existing pairings keep the number they scanned.",
                style = MaterialTheme.typography.bodySmall)
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Activity", Modifier.weight(1f))
                TextButton(onClick = { confirmClear = true }) { Text("Clear history") }
            }
            Text("Everything the app did on your behalf.", style = MaterialTheme.typography.bodySmall)
        }
        if (activity.isEmpty()) item { Text("Nothing yet.", style = MaterialTheme.typography.bodyMedium) }
        items(activity, key = { it.id }) { a ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(
                    "${Describe.time(a.time)} · ${a.deviceName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = when (a.kind) {
                        ActivityKind.REQUEST_ANSWERED -> MaterialTheme.colorScheme.primary
                        ActivityKind.UNKNOWN_MESSAGE, ActivityKind.REPLAY_REJECTED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(a.detail, style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider(Modifier.padding(top = 4.dp))
            }
        }
        item { Text(" ") }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("Deletes all received locations, request history and the activity log on this phone. " +
                "Pairings are kept. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch {
                        graph.db.requests().deleteAll()
                        graph.db.activity().deleteAll()
                    }
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}
