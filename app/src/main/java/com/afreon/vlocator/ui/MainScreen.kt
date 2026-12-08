package com.afreon.vlocator.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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

private enum class Tab(val label: String, val icon: ImageVector, val outlined: ImageVector) {
    LOCATE("Locate", Icons.Filled.NearMe, Icons.Outlined.NearMe),
    DEVICES("People", Icons.Filled.Group, Icons.Outlined.Group),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
}

@Composable
fun MainScreen(onPair: () -> Unit, onOpenDevice: (Long) -> Unit, onSetup: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selectedDevice by rememberSaveable { mutableLongStateOf(-1L) }
    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(if (tab == i) t.icon else t.outlined, contentDescription = null) },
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
