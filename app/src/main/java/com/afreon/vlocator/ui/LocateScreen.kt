package com.afreon.vlocator.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.afreon.vlocator.core.Describe
import com.afreon.vlocator.core.Requester
import com.afreon.vlocator.data.DeviceEntity
import com.afreon.vlocator.data.RequestEntity
import com.afreon.vlocator.data.RequestState
import com.afreon.vlocator.graph
import com.afreon.vlocator.protocol.FixStatus
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun LocateScreen(selectedId: Long, onSelect: (Long) -> Unit, onPair: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val devices by graph.db.devices().observeAll().collectAsStateWithLifecycle(emptyList())
    val latest by graph.db.requests().observeLatestPerDevice().collectAsStateWithLifecycle(emptyList())
    val fixes by graph.db.requests().observeLatestFixPerDevice().collectAsStateWithLifecycle(emptyList())
    val now = rememberNow()

    LaunchedEffect(devices, selectedId) {
        if (devices.isNotEmpty() && devices.none { it.id == selectedId }) onSelect(devices.first().id)
    }
    val device = devices.firstOrNull { it.id == selectedId }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenTitle("Locate", "Ask a paired phone where it is right now")
        if (devices.isEmpty()) {
            EmptyState(onPair)
            return@Column
        }

        if (devices.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                devices.forEach { d -> PersonChip(d, d.id == selectedId) { onSelect(d.id) } }
            }
        }
        if (device == null) return@Column

        val current = latest.firstOrNull { it.deviceId == device.id }
        val pending = current != null && current.state in Requester.PENDING && now - current.createdAt < Requester.TIMEOUT_MS

        // Who, and the one action this screen is for.
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(device.name, 56.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(device.name, style = MaterialTheme.typography.titleLarge)
                        Text(device.phone, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        VerificationPill(device)
                    }
                }
                Button(
                    onClick = {
                        scope.launch {
                            val msg = when (val r = graph.requester.request(device.id)) {
                                is Requester.Start.Started -> null
                                Requester.Start.AlreadyPending -> "A request is already waiting for a reply"
                                Requester.Start.RateLimited -> "Limit reached: ${Requester.MAX_PER_HOUR} requests per hour"
                                is Requester.Start.Failed -> r.reason
                            }
                            msg?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                        }
                    },
                    enabled = !pending && !device.removedByPeer,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (pending) "Request in progress" else "Locate ${device.name}", style = MaterialTheme.typography.titleMedium)
                }
                AnimatedVisibility(current != null) {
                    current?.let { RequestStatus(it, now) }
                }
            }
        }

        if (device.removedByPeer) {
            InfoCard("${device.name} removed this pairing", "Pair again in person to locate them.", warning = true)
        } else if (device.lastHeardAt == null) {
            InfoCard("Pairing not verified yet",
                "${device.name}'s phone hasn't answered yet. Use Test connection on their page under People. If " +
                    "requests never get a reply, remove the pairing on both phones and pair again, each scanning " +
                    "the other's current code and checking the safety codes match.", warning = true)
        }

        val fix = fixes.firstOrNull { it.deviceId == device.id }
        if (fix != null) FixCard(fix, device.name, now)
        else InfoCard("No location yet", "Locations from ${device.name} will appear here.", tone = Tone.Neutral,
            icon = Icons.Outlined.Place)
    }
}

@Composable
private fun EmptyState(onPair: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(Icons.Outlined.GroupAdd, size = 88.dp)
        Text("No one paired yet", style = MaterialTheme.typography.titleLarge)
        Text("Pair with someone in person, side by side. After that you can ask for each other's location by SMS.",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onPair, modifier = Modifier.padding(top = 8.dp).height(48.dp)) { Text("Pair a device") }
    }
}

@Composable
private fun PersonChip(d: DeviceEntity, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Avatar(d.name, 28.dp)
            Text(d.name, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun VerificationPill(d: DeviceEntity) = when {
    d.removedByPeer -> Pill("Pairing removed", Tone.Warning, Icons.Outlined.ErrorOutline)
    d.lastHeardAt == null -> Pill("Not verified", Tone.Warning, Icons.Outlined.WarningAmber)
    else -> Pill("Verified", Tone.Success, Icons.Outlined.CheckCircle)
}

@Composable
private fun RequestStatus(r: RequestEntity, now: Long) {
    val elapsed = Describe.age(r.createdAt, now).removeSuffix(" ago")
    val (text, tone) = when (r.state) {
        RequestState.SENDING -> "Sending request…" to Tone.Info
        RequestState.AWAITING -> (if (r.delivered) "Delivered · waiting for reply ($elapsed)" else "Sent · waiting for reply ($elapsed)") to Tone.Info
        RequestState.RECEIVED -> {
            val status = FixStatus.of(r.fixStatus ?: 0)
            val base = if (status?.hasLocation == true) "Reply received ${Describe.age(r.receivedAt ?: now, now)}"
            else "Reply: ${Describe.statusLabel(status)}"
            (if (r.detail != null) "$base. ${r.detail}" else base) to (if (status?.hasLocation == true) Tone.Success else Tone.Neutral)
        }
        RequestState.TIMED_OUT -> "Timed out. ${r.detail ?: ""}" to Tone.Warning
        RequestState.FAILED -> "Failed: ${r.detail ?: "unknown error"}" to Tone.Warning
    }
    val busy = r.state in Requester.PENDING
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(
                when (tone) {
                    Tone.Success -> Icons.Outlined.CheckCircle
                    Tone.Warning -> Icons.Outlined.ErrorOutline
                    else -> Icons.AutoMirrored.Outlined.Send
                },
                contentDescription = null,
                tint = when (tone) {
                    Tone.Success -> MaterialTheme.colorScheme.tertiary
                    Tone.Warning -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun FixCard(r: RequestEntity, name: String, now: Long) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val status = FixStatus.of(r.fixStatus ?: 0)
    val lat = r.latitude ?: return
    val lon = r.longitude ?: return
    val fixTime = r.fixTimeMs ?: return
    val fresh = status == FixStatus.FRESH && now - fixTime < 2 * 60_000
    val coords = String.format(Locale.US, "%.6f, %.6f", lat, lon)

    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Outlined.Place, if (status == FixStatus.FRESH) Tone.Success else Tone.Warning, 48.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    // A snapshot is never presented as live: the title always carries its age.
                    Text(if (fresh) "$name was here" else "Last known location", style = MaterialTheme.typography.titleMedium)
                    Text(Describe.age(fixTime, now), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(Describe.statusLabel(status).substringBefore(" ("), if (status == FixStatus.FRESH) Tone.Success else Tone.Warning)
                Pill("±${r.accuracyM} m", Tone.Neutral)
            }

            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth()) {
                Text(coords, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
            }

            Column {
                LabelValue("Location from", Describe.time(fixTime))
                LabelValue("Received", r.receivedAt?.let { Describe.time(it) } ?: "—")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val label = Uri.encode("$name (${Describe.time(fixTime)})")
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon($label)")))
                    }.onFailure { Toast.makeText(context, "No maps app installed", Toast.LENGTH_SHORT).show() }
                }, modifier = Modifier.weight(1f).height(48.dp), shape = MaterialTheme.shapes.medium) {
                    Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open in Maps")
                }
                FilledTonalButton(onClick = {
                    scope.launch {
                        clipboard.setClipEntry(ClipData.newPlainText("Location", coords).toClipEntry())
                        Toast.makeText(context, "Coordinates copied", Toast.LENGTH_SHORT).show()
                    }
                }, modifier = Modifier.height(48.dp), shape = MaterialTheme.shapes.medium,
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Copy")
                }
            }
            Text("Opening a maps app shares this position with that app.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
