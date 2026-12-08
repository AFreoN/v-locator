package dev.fvlocator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fvlocator.core.Describe
import dev.fvlocator.graph

@Composable
fun DevicesScreen(onPair: () -> Unit, onOpenDevice: (Long) -> Unit, onLocate: (Long) -> Unit) {
    val graph = LocalContext.current.graph
    val devices by graph.db.devices().observeAll().collectAsStateWithLifecycle(emptyList())
    val fixes by graph.db.requests().observeLatestFixPerDevice().collectAsStateWithLifecycle(emptyList())
    val paused by graph.settings.sharingPaused.collectAsStateWithLifecycle(false)
    val now = rememberNow(30_000)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Text("Paired devices", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 16.dp)) }
            if (paused) item { InfoCard("All sharing is paused", "No one can locate you. Change this in Settings.", warning = true) }
            if (devices.isEmpty()) item {
                InfoCard("No devices yet", "Tap Pair device. Both people need the app open, side by side.")
            }
            items(devices, key = { it.id }) { d ->
                val fix = fixes.firstOrNull { it.deviceId == d.id }
                Card(Modifier.fillMaxWidth().clickable { onOpenDevice(d.id) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = MaterialTheme.typography.titleMedium)
                            Text(d.phone, style = MaterialTheme.typography.bodySmall)
                            if (d.lastHeardAt == null && !d.removedByPeer) {
                                Text("Not verified yet", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error)
                            }
                            Text(
                                when {
                                    d.removedByPeer -> "They removed this pairing"
                                    d.shareWithThem && !paused -> "Can locate you"
                                    else -> "Can't locate you"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (d.shareWithThem && !paused) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            fix?.fixTimeMs?.let {
                                Text("Last location: ${Describe.age(it, now)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (!d.removedByPeer) TextButton(onClick = { onLocate(d.id) }) { Text("Locate") }
                    }
                }
            }
            item { Box(Modifier.padding(40.dp)) }
        }
        ExtendedFloatingActionButton(
            onClick = onPair,
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            text = { Text("Pair device") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}
