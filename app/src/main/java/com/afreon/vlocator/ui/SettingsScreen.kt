package com.afreon.vlocator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ShareLocation
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.afreon.vlocator.core.Describe
import com.afreon.vlocator.core.SetupChecks
import com.afreon.vlocator.data.ActivityKind
import com.afreon.vlocator.data.Profile
import com.afreon.vlocator.graph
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

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { ScreenTitle("Settings") }

        item {
            SectionCard {
                SwitchRow("Pause all sharing", if (paused) "No one can locate you right now." else "Paired people you allow can locate you.",
                    paused, { scope.launch { graph.settings.setSharingPaused(it) } },
                    Icons.Outlined.PauseCircle, if (paused) Tone.Warning else Tone.Info)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth()) {
                    Card(onClick = onSetup, modifier = Modifier.fillMaxWidth(), shape = RectangleShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        ListRow(
                            "Permissions and setup",
                            if (setupOk) "Everything detectable is set up" else "Something may stop automatic replies",
                            if (setupOk) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                            if (setupOk) Tone.Success else Tone.Warning,
                        ) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) }
                    }
                }
            }
        }

        item { SectionTitle("About you") }
        item {
            SectionCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Your name") },
                        singleLine = true, shape = MaterialTheme.shapes.medium)
                    OutlinedTextField(phone, { phone = it.take(20) }, Modifier.fillMaxWidth(),
                        label = { Text("Your phone number, with country code") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), shape = MaterialTheme.shapes.medium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Used for new pairings. Existing pairings keep the number they scanned.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        val changed = profile?.let { it.name != name || it.phone != phone } ?: false
                        FilledTonalButton(onClick = { scope.launch { graph.settings.saveProfile(Profile(name, phone)) } },
                            enabled = changed && name.isNotBlank() && phone.count(Char::isDigit) >= 8) { Text("Save") }
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionTitle("Activity")
                    Text("Everything the app did on your behalf", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
                }
                if (activity.isNotEmpty()) TextButton(onClick = { confirmClear = true }) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear")
                }
            }
        }
        if (activity.isEmpty()) item {
            InfoCard("Nothing yet", "Requests, replies and pairing changes will be listed here.", tone = Tone.Neutral)
        }
        if (activity.isNotEmpty()) item {
            SectionCard {
                activity.forEachIndexed { i, a ->
                    val (icon, tone) = when (a.kind) {
                        ActivityKind.REQUEST_ANSWERED -> Icons.Outlined.ShareLocation to Tone.Info
                        ActivityKind.REQUEST_REFUSED, ActivityKind.REQUEST_IGNORED -> Icons.Outlined.Block to Tone.Neutral
                        ActivityKind.UNKNOWN_MESSAGE, ActivityKind.REPLAY_REJECTED -> Icons.Outlined.ErrorOutline to Tone.Warning
                        ActivityKind.PAIRED -> Icons.Outlined.Link to Tone.Success
                        ActivityKind.UNPAIRED, ActivityKind.PEER_UNPAIRED -> Icons.Outlined.LinkOff to Tone.Neutral
                        ActivityKind.SHARING_CHANGED -> Icons.Outlined.Tune to Tone.Info
                        ActivityKind.CONNECTION_TEST -> Icons.Outlined.NetworkCheck to Tone.Success
                    }
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                        IconBadge(icon, tone, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.detail, style = MaterialTheme.typography.bodyMedium)
                            Text("${a.deviceName} · ${Describe.time(a.time)}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            icon = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null) },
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
