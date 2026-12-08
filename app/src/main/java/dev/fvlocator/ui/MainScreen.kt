package dev.fvlocator.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

private enum class Tab(val label: String, val icon: ImageVector) {
    LOCATE("Locate", Icons.Default.LocationOn),
    DEVICES("Devices", Icons.Default.Person),
    SETTINGS("Settings", Icons.Default.Settings),
}

@Composable
fun MainScreen(onPair: () -> Unit, onOpenDevice: (Long) -> Unit, onSetup: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selectedDevice by rememberSaveable { mutableLongStateOf(-1L) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (Tab.entries[tab]) {
                Tab.LOCATE -> LocateScreen(selectedDevice, onSelect = { selectedDevice = it }, onPair = onPair)
                Tab.DEVICES -> DevicesScreen(onPair = onPair, onOpenDevice = onOpenDevice,
                    onLocate = { selectedDevice = it; tab = Tab.LOCATE.ordinal })
                Tab.SETTINGS -> SettingsScreen(onSetup = onSetup)
            }
        }
    }
}
