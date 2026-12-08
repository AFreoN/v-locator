package dev.fvlocator.ui

import android.widget.Toast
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fvlocator.core.Describe
import dev.fvlocator.core.label
import dev.fvlocator.data.ActivityKind
import dev.fvlocator.data.Transport
import dev.fvlocator.data.log
import dev.fvlocator.graph
import dev.fvlocator.protocol.Payload
import kotlinx.coroutines.launch

@Composable
fun DeviceScreen(id: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val device by graph.db.devices().observe(id).collectAsStateWithLifecycle(null)
    var confirmRemove by remember { mutableStateOf(false) }
    val d = device ?: return

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(d.name, style = MaterialTheme.typography.headlineSmall)
        }
        if (d.removedByPeer) {
            InfoCard("${d.name} removed this pairing", "Neither of you can locate the other. Remove it and pair again if needed.", warning = true)
        }

        LabelValue("Number", d.phone)
        LabelValue("Paired", Describe.time(d.pairedAt))
        LabelValue("Safety code", d.safetyCode)
        LabelValue("Last heard", d.lastHeardAt?.let { Describe.age(it) } ?: "Not yet: pairing not verified")

        SectionTitle("Sharing")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Allow ${d.name} to locate me", style = MaterialTheme.typography.titleSmall)
                Text(if (d.shareWithThem) "Their requests are answered automatically." else "Their requests are refused.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(d.shareWithThem, enabled = !d.removedByPeer, onCheckedChange = { on ->
                scope.launch {
                    graph.db.devices().update(d.copy(shareWithThem = on))
                    graph.db.log(d, ActivityKind.SHARING_CHANGED,
                        if (on) "Allowed ${d.name} to locate this phone" else "Stopped sharing location with ${d.name}")
                }
            })
        }

        SectionTitle("Connection")
        Text("Data SMS is faster and stays out of the messaging app. Use text SMS if tests over data SMS fail.",
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Transport.entries.forEach { t ->
                FilterChip(d.transport == t, { scope.launch { graph.db.devices().update(d.copy(transport = t)) } },
                    { Text(t.label.replaceFirstChar { it.uppercase() }) })
            }
        }
        OutlinedButton(onClick = {
            scope.launch { Toast.makeText(context, graph.requester.ping(d.id), Toast.LENGTH_LONG).show() }
        }, enabled = !d.removedByPeer, modifier = Modifier.fillMaxWidth()) { Text("Test connection") }

        SectionTitle("Remove")
        Button(
            onClick = { confirmRemove = true },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Remove ${d.name}") }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove ${d.name}?") },
            text = {
                Text("Deletes the pairing keys and this device's location history. Neither phone will be able to " +
                    "locate the other until you pair again. ${d.name}'s phone is told by SMS.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    scope.launch {
                        // Best effort: removal goes ahead even if the SMS can't be sent.
                        if (!d.removedByPeer) try { graph.messenger.send(d, Payload.Unpair) } catch (_: Exception) { }
                        graph.db.log(d, ActivityKind.UNPAIRED, "Removed pairing with ${d.name}")
                        graph.db.devices().delete(d.id)
                        onBack()
                    }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}
