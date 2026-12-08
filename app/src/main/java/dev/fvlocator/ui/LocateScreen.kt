package dev.fvlocator.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fvlocator.core.Describe
import dev.fvlocator.core.Requester
import dev.fvlocator.data.RequestEntity
import dev.fvlocator.data.RequestState
import dev.fvlocator.graph
import dev.fvlocator.protocol.FixStatus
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Locate", style = MaterialTheme.typography.headlineMedium)
        if (devices.isEmpty()) {
            InfoCard("No paired devices yet", "Pair with someone in person to request their location.")
            Button(onClick = onPair, modifier = Modifier.fillMaxWidth()) { Text("Pair a device") }
            return@Column
        }

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            devices.forEach { d -> FilterChip(d.id == selectedId, { onSelect(d.id) }, { Text(d.name) }) }
        }
        if (device == null) return@Column

        if (device.lastHeardAt == null) {
            InfoCard("Pairing not verified yet",
                "${device.name}'s phone hasn't answered yet. Use Test connection on the Devices tab. If requests " +
                    "never get a reply, remove the pairing on both phones and pair again, each scanning the " +
                    "other's current code and checking the safety codes match.", warning = true)
        }

        val current = latest.firstOrNull { it.deviceId == device.id }
        val pending = current != null && current.state in Requester.PENDING && now - current.createdAt < Requester.TIMEOUT_MS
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
        ) { Text("Locate ${device.name}") }

        current?.let { RequestStatus(it, now) }

        val fix = fixes.firstOrNull { it.deviceId == device.id }
        if (fix != null) FixCard(fix, device.name, now)
        else Text("No location received from ${device.name} yet.", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun RequestStatus(r: RequestEntity, now: Long) {
    val (text, busy) = when (r.state) {
        RequestState.SENDING -> "Sending request…" to true
        RequestState.AWAITING -> (if (r.delivered) "Delivered. Waiting for reply…" else "Sent. Waiting for reply…") +
            " (${Describe.age(r.createdAt, now).removeSuffix(" ago")})" to true
        RequestState.RECEIVED -> {
            val status = FixStatus.of(r.fixStatus ?: 0)
            val base = if (status?.hasLocation == true) "Reply received ${Describe.age(r.receivedAt ?: now, now)}"
            else "Reply: ${Describe.statusLabel(status)}"
            (if (r.detail != null) "$base. ${r.detail}" else base) to false
        }
        RequestState.TIMED_OUT -> "Timed out. ${r.detail ?: ""}" to false
        RequestState.FAILED -> "Failed: ${r.detail ?: "unknown error"}" to false
    }
    val error = r.state == RequestState.FAILED || r.state == RequestState.TIMED_OUT
    Card(colors = if (error) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    else CardDefaults.cardColors()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(text)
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

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // A snapshot is never presented as live: the title always carries its age.
            Text(
                if (fresh) "$name was here ${Describe.age(fixTime, now)}" else "Last known: ${Describe.age(fixTime, now)}",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(Describe.statusLabel(status), color = if (status == FixStatus.FRESH)
                MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            LabelValue("Position", coords)
            LabelValue("Accuracy", "±${r.accuracyM} m")
            LabelValue("Location from", Describe.time(fixTime))
            LabelValue("Received", r.receivedAt?.let { Describe.time(it) } ?: "—")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Button(onClick = {
                    val label = Uri.encode("$name (${Describe.time(fixTime)})")
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon($label)")))
                    }.onFailure { Toast.makeText(context, "No maps app installed", Toast.LENGTH_SHORT).show() }
                }) { Text("Open in maps app") }
                OutlinedButton(onClick = {
                    scope.launch { clipboard.setClipEntry(ClipData.newPlainText("Location", coords).toClipEntry()) }
                }) { Text("Copy") }
            }
            Text("Opening a maps app shares this position with that app.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
