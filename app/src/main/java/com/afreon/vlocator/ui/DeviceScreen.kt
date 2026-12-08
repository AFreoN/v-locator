package com.afreon.vlocator.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShareLocation
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.afreon.vlocator.core.Describe
import com.afreon.vlocator.core.label
import com.afreon.vlocator.data.ActivityKind
import com.afreon.vlocator.data.Transport
import com.afreon.vlocator.data.log
import com.afreon.vlocator.graph
import com.afreon.vlocator.protocol.Payload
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
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 0.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Avatar(d.name, 88.dp)
            Spacer(Modifier.height(4.dp))
            Text(d.name, style = MaterialTheme.typography.headlineSmall)
            VerificationPill(d)
        }
        if (d.removedByPeer) {
            InfoCard("${d.name} removed this pairing", "Neither of you can locate the other. Remove it and pair again if needed.", warning = true)
        }

        SectionTitle("Details")
        SectionCard {
            ListRow("Phone number", d.phone, Icons.Outlined.Phone)
            ListRow("Safety code", d.safetyCode, Icons.Outlined.Key)
            ListRow("Paired", Describe.time(d.pairedAt), Icons.Outlined.Schedule)
            ListRow("Last heard", d.lastHeardAt?.let { Describe.age(it) } ?: "Not yet: pairing not verified",
                Icons.Outlined.Verified, if (d.lastHeardAt == null) Tone.Warning else Tone.Success)
        }

        SectionTitle("Sharing")
        SectionCard {
            SwitchRow(
                title = "Allow ${d.name} to locate me",
                subtitle = if (d.shareWithThem) "Their requests are answered automatically." else "Their requests are refused.",
                checked = d.shareWithThem,
                icon = Icons.Outlined.ShareLocation,
                enabled = !d.removedByPeer,
                onCheckedChange = { on ->
                    scope.launch {
                        graph.db.devices().update(d.copy(shareWithThem = on))
                        graph.db.log(d, ActivityKind.SHARING_CHANGED,
                            if (on) "Allowed ${d.name} to locate this phone" else "Stopped sharing location with ${d.name}")
                    }
                },
            )
        }

        SectionTitle("Connection")
        SectionCard {
            ListRow("Message type", "Data SMS is faster and stays out of the messaging app. Use text SMS if tests " +
                "over data SMS fail.", Icons.Outlined.Sms)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Transport.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = d.transport == t,
                        onClick = { scope.launch { graph.db.devices().update(d.copy(transport = t)) } },
                        shape = SegmentedButtonDefaults.itemShape(i, Transport.entries.size),
                    ) { Text(t.label.replaceFirstChar { it.uppercase() }) }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            ListRow("Test connection", "Sends a test message and notifies you when ${d.name}'s phone answers.",
                Icons.Outlined.NetworkCheck) {
                TextButton(onClick = {
                    scope.launch { Toast.makeText(context, graph.requester.ping(d.id), Toast.LENGTH_LONG).show() }
                }, enabled = !d.removedByPeer) { Text("Test") }
            }
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(
            onClick = { confirmRemove = true },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Remove ${d.name}")
        }
        Spacer(Modifier.height(16.dp))
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            icon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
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
                }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}
