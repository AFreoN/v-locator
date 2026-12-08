package dev.fvlocator.ui

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.fvlocator.core.Phone
import dev.fvlocator.data.ActivityKind
import dev.fvlocator.data.DeviceEntity
import dev.fvlocator.data.log
import dev.fvlocator.graph
import dev.fvlocator.protocol.Crypto
import dev.fvlocator.protocol.PairKeys
import dev.fvlocator.protocol.Pairing
import dev.fvlocator.protocol.PairingOffer
import kotlinx.coroutines.launch

/**
 * Holds this pairing session's key pair. It lives as long as the screen, so the QR code stays
 * the same while both phones scan; leaving the screen discards it.
 */
class PairingViewModel(app: Application) : AndroidViewModel(app) {
    private val keyPair = Crypto.generateKeyPair()
    val publicKey: ByteArray = Crypto.encodePublicKey(keyPair.public)

    var peer by mutableStateOf<PairingOffer?>(null)
        private set
    var keys by mutableStateOf<PairKeys?>(null)
        private set
    var error by mutableStateOf<String?>(null)

    fun onScanned(text: String) {
        val offer = PairingOffer.decode(text)
        if (offer == null) {
            error = "That isn't an FV Locator pairing code."
            return
        }
        try {
            keys = Pairing.derive(keyPair, offer.publicKey)
            peer = offer
            error = null
        } catch (e: IllegalArgumentException) {
            error = e.message
        }
    }

    suspend fun save(name: String, share: Boolean) {
        val g = getApplication<Application>().graph
        val peer = peer ?: return
        val keys = keys ?: return
        val device = DeviceEntity(
            name = name.trim().ifBlank { peer.name },
            phone = peer.phone,
            sendKeyWrapped = g.vault.wrap(keys.sendKey),
            receiveKeyWrapped = g.vault.wrap(keys.receiveKey),
            safetyCode = keys.safetyCode,
            shareWithThem = share,
            pairedAt = System.currentTimeMillis(),
        )
        val id = g.db.devices().insert(device)
        val saved = device.copy(id = id)
        g.db.log(saved, ActivityKind.PAIRED, "Paired with ${saved.name} (${saved.phone})")
        if (share) g.db.log(saved, ActivityKind.SHARING_CHANGED, "Allowed ${saved.name} to locate this phone")
        // Confirms the pairing: once the other phone has saved too, its answer marks this device verified.
        // (If it hasn't saved yet, its own test after saving verifies both phones.)
        g.requester.ping(id)
    }
}

private fun isDebuggable(context: Context) =
    context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

/** Debug builds only: lets two emulators pair without a camera. Never shown in release builds. */
@Composable
private fun DebugPasteCode(vm: PairingViewModel) {
    var text by androidx.compose.runtime.remember { mutableStateOf("") }
    OutlinedTextField(text, { text = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Debug: paste pairing code") })
    OutlinedButton(onClick = { vm.onScanned(text) }, enabled = text.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
        Text("Debug: use pasted code")
    }
}

@Composable
fun PairScreen(onDone: () -> Unit, vm: PairingViewModel = viewModel()) {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val profile by graph.settings.profile.collectAsStateWithLifecycle(null)
    val devices by graph.db.devices().observeAll().collectAsStateWithLifecycle(emptyList())
    var name by androidx.compose.runtime.remember(vm.peer) { mutableStateOf(vm.peer?.name ?: "") }
    var share by androidx.compose.runtime.remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Pair a device", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.fillMaxWidth())
        Text("Both phones open this screen. Each scans the other's code. Keep this screen open until both are done.",
            modifier = Modifier.fillMaxWidth())

        val p = profile
        if (p != null && p.phone.isNotBlank()) {
            val code = PairingOffer(vm.publicKey, p.phone, p.name).encode()
            if (isDebuggable(context)) androidx.compose.runtime.LaunchedEffect(code) { Log.d("FVLocator", "Pairing code: $code") }
            QrCode(code, Modifier.size(260.dp))
            Text("${p.name} · ${p.phone}", style = MaterialTheme.typography.bodySmall)
        }

        val peer = vm.peer
        if (peer == null) {
            Button(onClick = {
                GmsBarcodeScanning.getClient(
                    context,
                    GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
                ).startScan()
                    .addOnSuccessListener { it.rawValue?.let(vm::onScanned) }
                    .addOnFailureListener { vm.error = "Scanner unavailable: ${it.message}" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Scan their code") }
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (isDebuggable(context)) DebugPasteCode(vm)
            OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            return@Column
        }

        SectionTitle("Scanned", Modifier.fillMaxWidth())
        LabelValue("Number", peer.phone)
        LabelValue("Safety code", vm.keys?.safetyCode ?: "")
        Text("Both phones should show the same safety code.", style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth())
        devices.firstOrNull { Phone.same(it.phone, peer.phone) }?.let {
            InfoCard("Already paired with this number",
                "Saving adds a new pairing. Remove the old \"${it.name}\" afterwards.", warning = true)
        }
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Allow ${name.ifBlank { "them" }} to locate me", style = MaterialTheme.typography.titleSmall)
                Text("Their requests will be answered automatically, without asking you each time. You'll be " +
                    "notified each time, and can turn this off at any time.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(share, { share = it })
        }

        Button(onClick = {
            scope.launch {
                vm.save(name, share)
                onDone()
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Save pairing") }
        Text("After saving, the phones send each other a test message. The device shows as verified once " +
            "the other phone has answered.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
    }
}
