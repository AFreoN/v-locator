package com.afreon.vlocator.ui

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.ShareLocation
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.afreon.vlocator.core.Phone
import com.afreon.vlocator.data.ActivityKind
import com.afreon.vlocator.data.DeviceEntity
import com.afreon.vlocator.data.log
import com.afreon.vlocator.graph
import com.afreon.vlocator.protocol.Crypto
import com.afreon.vlocator.protocol.PairKeys
import com.afreon.vlocator.protocol.Pairing
import com.afreon.vlocator.protocol.PairingOffer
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
            error = "That isn't an V Locator pairing code."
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
    var text by remember { mutableStateOf("") }
    OutlinedTextField(text, { text = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Debug: paste pairing code") })
    OutlinedButton(onClick = { vm.onScanned(text) }, enabled = text.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
        Text("Debug: use pasted code")
    }
}

@Composable
private fun StepHeader(number: Int, title: String, done: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = CircleShape, color = if (done) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp)) {
            Box(contentAlignment = Alignment.Center) {
                if (done) Icon(Icons.Outlined.CheckCircle, contentDescription = "Done", tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(18.dp))
                else Text("$number", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun StepCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
    }
}

@Composable
fun PairScreen(onDone: () -> Unit, vm: PairingViewModel = viewModel()) {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val profile by graph.settings.profile.collectAsStateWithLifecycle(null)
    val devices by graph.db.devices().observeAll().collectAsStateWithLifecycle(emptyList())
    var name by remember(vm.peer) { mutableStateOf(vm.peer?.name ?: "") }
    var share by remember { mutableStateOf(false) }
    val peer = vm.peer

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        ScreenTitle("Pair a device", "Both phones open this screen, side by side. Keep it open until both have saved.")

        StepCard {
            StepHeader(1, "Let them scan your code", done = peer != null)
            val p = profile
            if (p != null && p.phone.isNotBlank()) {
                val code = PairingOffer(vm.publicKey, p.phone, p.name).encode()
                if (isDebuggable(context)) LaunchedEffect(code) { Log.d("VLocator", "Pairing code: $code") }
                // White quiet zone so the code scans in dark mode too.
                Surface(shape = MaterialTheme.shapes.medium, color = Color.White,
                    modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    QrCode(code, Modifier.padding(12.dp).size(220.dp))
                }
                Text("${p.name} · ${p.phone}", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
            }
        }

        StepCard {
            StepHeader(2, "Scan their code", done = peer != null)
            if (peer == null) {
                Button(onClick = {
                    GmsBarcodeScanning.getClient(
                        context,
                        GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
                    ).startScan()
                        .addOnSuccessListener { it.rawValue?.let(vm::onScanned) }
                        .addOnFailureListener { vm.error = "Scanner unavailable: ${it.message}" }
                }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Scan their code")
                }
                vm.error?.let { InfoCard("Couldn't use that code", it, warning = true) }
                if (isDebuggable(context)) DebugPasteCode(vm)
            } else {
                Text("Scanned ${peer.name} · ${peer.phone}", style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (peer != null) {
            StepCard {
                StepHeader(3, "Compare safety codes")
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(vm.keys?.safetyCode ?: "", fontFamily = FontFamily.Monospace,
                        fontSize = 34.sp, letterSpacing = 4.sp, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(vertical = 18.dp))
                }
                Text("Both phones must show the same code. If they differ, go back and pair again.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            devices.firstOrNull { Phone.same(it.phone, peer.phone) }?.let {
                InfoCard("Already paired with this number",
                    "Saving adds a new pairing. Remove the old \"${it.name}\" afterwards.", warning = true)
            }

            StepCard {
                StepHeader(4, "Save")
                OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") },
                    singleLine = true, shape = MaterialTheme.shapes.medium)
                SwitchRowPlain(
                    title = "Allow ${name.ifBlank { "them" }} to locate me",
                    subtitle = "Their requests are answered automatically, without asking each time. You're notified " +
                        "every time, and can turn this off at any time.",
                    checked = share, onCheckedChange = { share = it },
                )
                Button(onClick = {
                    scope.launch {
                        vm.save(name, share)
                        onDone()
                    }
                }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = MaterialTheme.shapes.medium) { Text("Save pairing") }
                Text("After saving, the phones send each other a test message. The pairing shows as verified once " +
                    "the other phone has answered.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SwitchRowPlain(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ShareLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        androidx.compose.material3.Switch(checked, onCheckedChange)
    }
}
