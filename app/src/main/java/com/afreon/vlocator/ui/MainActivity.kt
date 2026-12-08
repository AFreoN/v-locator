package com.afreon.vlocator.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.afreon.vlocator.graph

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VlTheme {
                Surface(Modifier.fillMaxSize()) { AppRoot() }
            }
        }
    }
}

object Routes {
    const val ONBOARDING = "onboarding"
    const val MAIN = "main"
    const val SETUP = "setup"
    const val PAIR = "pair"
    const val DEVICE = "device/{id}"
    fun device(id: Long) = "device/$id"
}

@Composable
private fun AppRoot() {
    val graph = LocalContext.current.graph
    val onboarded by graph.settings.onboarded.collectAsStateWithLifecycle(initialValue = null)
    when (onboarded) {
        null -> Box(Modifier.fillMaxSize()) // reading settings, a few ms
        else -> {
            val nav = rememberNavController()
            // Decided once: finishing onboarding must not rebuild the graph mid-navigation.
            val start = remember { if (onboarded == true) Routes.MAIN else Routes.ONBOARDING }
            NavHost(nav, startDestination = start) {
                composable(Routes.ONBOARDING) {
                    OnboardingScreen(onDone = {
                        nav.navigate(Routes.SETUP) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                    })
                }
                composable(Routes.SETUP) {
                    val firstRun = nav.previousBackStackEntry == null
                    SetupScreen(onDone = {
                        if (firstRun) {
                            nav.navigate(Routes.MAIN) { popUpTo(Routes.SETUP) { inclusive = true } }
                        } else {
                            nav.popBackStack()
                        }
                    }, firstRun = firstRun)
                }
                composable(Routes.MAIN) {
                    MainScreen(
                        onPair = { nav.navigate(Routes.PAIR) },
                        onOpenDevice = { nav.navigate(Routes.device(it)) },
                        onSetup = { nav.navigate(Routes.SETUP) },
                    )
                }
                composable(Routes.PAIR) { PairScreen(onDone = { nav.popBackStack() }) }
                composable(Routes.DEVICE, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                    DeviceScreen(it.arguments?.getLong("id") ?: 0, onBack = { nav.popBackStack() })
                }
            }
        }
    }
}
