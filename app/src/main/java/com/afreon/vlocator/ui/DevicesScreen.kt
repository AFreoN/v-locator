package com.afreon.vlocator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.ShareLocation
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.afreon.vlocator.core.Describe
import com.afreon.vlocator.graph

@Composable
fun DevicesScreen(onPair: () -> Unit, onOpenDevice: (Long) -> Unit, onLocate: (Long) -> Unit) {
    val graph = LocalContext.current.graph
    val devices by graph.db.devices().observeAll().collectAsStateWithLifecycle(emptyList())
    val fixes by graph.db.requests().observeLatestFixPerDevice().collectAsStateWithLifecycle(emptyList())
    val paused by graph.settings.sharingPaused.collectAsStateWithLifecycle(false)
    val now = rememberNow(30_000)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ScreenTitle("People", "Phones you've paired with") }
            if (paused) item {
                InfoCard("All sharing is paused", "No one can locate you. Change this in Settings.", warning = true,
                    icon = Icons.Outlined.PauseCircle)
            }
            if (devices.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBadge(Icons.Outlined.GroupAdd, size = 88.dp)
                    Text("No one paired yet", style = MaterialTheme.typography.titleLarge)
                    Text("Tap Pair device. Both people need the app open, side by side.", textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(devices, key = { it.id }) { d ->
                val fix = fixes.firstOrNull { it.deviceId == d.id }
                val canLocateMe = d.shareWithThem && !paused && !d.removedByPeer
                Card(
                    onClick = { onOpenDevice(d.id) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(d.name, 48.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(d.name, style = MaterialTheme.typography.titleMedium)
                                Text(d.phone, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!d.removedByPeer) {
                                FilledTonalButton(onClick = { onLocate(d.id) }) { Text("Locate") }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            VerificationPill(d)
                            if (!d.removedByPeer) {
                                if (canLocateMe) Pill("Can locate you", Tone.Info, Icons.Outlined.ShareLocation)
                                else Pill("Can't locate you", Tone.Neutral, Icons.Outlined.Block)
                            }
                        }
                        fix?.fixTimeMs?.let {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(4.dp))
                                Text("Last location ${Describe.age(it, now)}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = onPair,
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            text = { Text("Pair device") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}
