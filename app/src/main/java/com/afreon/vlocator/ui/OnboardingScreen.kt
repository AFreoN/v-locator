package com.afreon.vlocator.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.afreon.vlocator.R
import com.afreon.vlocator.data.Profile
import com.afreon.vlocator.graph
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(painterResource(R.drawable.app_logo), contentDescription = null,
                modifier = Modifier.size(88.dp).clip(MaterialTheme.shapes.extraLarge))
            Spacer(Modifier.height(4.dp))
            Text("V Locator", style = MaterialTheme.typography.headlineLarge)
            Text("Find a trusted person on demand, over SMS.\nNo account, no server, no internet.",
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionCard {
            ListRow("Pair in person", "Scan each other's QR code once. Only paired phones can ask for your location.",
                Icons.Outlined.QrCode2)
            ListRow("Answers automatically", "If you allow it, your phone replies even when locked. A one-time " +
                "snapshot, never continuous tracking.", Icons.Outlined.Sms)
            ListRow("You stay in control", "Sharing is off until you turn it on. You're notified every time, and " +
                "can stop sharing with anyone at any time.", Icons.Outlined.NotificationsActive, Tone.Success)
            ListRow("Private by design", "End-to-end encrypted. Locations stay on the two phones; the app has no " +
                "internet access.", Icons.Outlined.Lock, Tone.Success)
        }
        Text("Each lookup uses one SMS each way, charged by your carrier like normal SMS. Limited to 12 requests " +
            "per hour per person.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))

        SectionTitle("About you")
        Text("Shown to people you pair with. Your number is how their phone reaches yours.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp))
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Your name") },
            singleLine = true, shape = MaterialTheme.shapes.medium)
        OutlinedTextField(
            phone, { phone = it.take(20) }, Modifier.fillMaxWidth(),
            label = { Text("Your phone number, with country code") },
            placeholder = { Text("+91 98765 43210") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true, shape = MaterialTheme.shapes.medium,
        )
        Button(
            onClick = { scope.launch { graph.settings.saveProfile(Profile(name, phone)); onDone() } },
            enabled = name.isNotBlank() && phone.count(Char::isDigit) >= 8,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = MaterialTheme.shapes.medium,
        ) { Text("Continue") }
    }
}
