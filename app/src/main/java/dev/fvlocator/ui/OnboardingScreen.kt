package dev.fvlocator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.fvlocator.data.Profile
import dev.fvlocator.graph
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("FV Locator", style = MaterialTheme.typography.headlineMedium)
        Text("Check where a trusted person is, on demand, using SMS. No account, no server, no internet needed.")

        InfoCard("How automatic sharing works",
            "You pair with someone in person by scanning each other's QR code. If you allow it, their phone can " +
                "then ask for your location and this phone answers automatically, even when it's locked. " +
                "It's a one-time snapshot, never continuous tracking.")
        InfoCard("You stay in control",
            "Sharing is off for every new pairing until you turn it on. You're notified every time your location " +
                "is shared, every request is listed under Activity, and you can stop sharing with anyone, or " +
                "everyone, at any time.")
        InfoCard("SMS charges may apply",
            "Each lookup uses one SMS from the requester and one reply SMS from the other phone, charged by your " +
                "carrier like normal SMS. Requests are limited to 12 per hour per person.")
        InfoCard("Privacy",
            "Messages are end-to-end encrypted. Locations stay on the two phones: the app has no internet " +
                "access and collects no data.")

        SectionTitle("About you")
        Text("Shown to people you pair with. Your number is how their phone reaches yours.",
            style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true)
        OutlinedTextField(
            phone, { phone = it.take(20) }, Modifier.fillMaxWidth(),
            label = { Text("Your phone number, with country code") },
            placeholder = { Text("+91 98765 43210") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
        )
        Button(
            onClick = { scope.launch { graph.settings.saveProfile(Profile(name, phone)); onDone() } },
            enabled = name.isNotBlank() && phone.count(Char::isDigit) >= 8,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Continue") }
    }
}
