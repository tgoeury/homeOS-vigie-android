package io.github.tgoeury.vigie

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.tgoeury.vigie.data.Session
import io.github.tgoeury.vigie.ui.alerts.AlertsScreen
import io.github.tgoeury.vigie.ui.pairing.PairingScreen
import io.github.tgoeury.vigie.ui.sensors.SensorsScreen
import io.github.tgoeury.vigie.ui.settings.SettingsScreen
import io.github.tgoeury.vigie.ui.theme.VigieTheme
import io.github.tgoeury.vigie.ui.triage.TriageScreen
import kotlinx.coroutines.flow.map

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    SENSORS("sensors", "Capteurs", Icons.Outlined.Sensors),
    TRIAGE("triage", "Classer", Icons.Outlined.Checklist),
    ALERTS("alerts", "Alertes", Icons.Outlined.Notifications),
    SETTINGS("settings", "Réglages", Icons.Outlined.Settings),
}

class MainActivity : ComponentActivity() {
    /** Lien d'appairage reçu par l'intention (QR code lu par l'appareil photo). */
    private val pairingLink = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readLink(intent)
        val store = (application as VigieApplication).container.store
        setContent {
            VigieTheme {
                Surface(Modifier.fillMaxSize()) {
                    // Trois états : inconnu (lecture du stockage), non appairé, appairé.
                    val session by produceState<Result<Session?>?>(initialValue = null) {
                        store.session.map { Result.success(it) }.collect { value = it }
                    }
                    when (val known = session) {
                        null -> Box(Modifier.fillMaxSize())
                        else -> if (known.getOrNull() == null) {
                            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                                PairingScreen(pairingLink.value, onLinkConsumed = { pairingLink.value = null })
                            }
                        } else {
                            MainScreen()
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readLink(intent)
    }

    private fun readLink(intent: Intent?) {
        intent?.data?.takeIf { it.scheme == "vigie" }?.let { pairingLink.value = it.toString() }
    }
}

@Composable
private fun MainScreen() {
    val navigation = rememberNavController()
    val entry by navigation.currentBackStackEntryAsState()
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = entry?.destination?.route == tab.route,
                        onClick = {
                            navigation.navigate(tab.route) {
                                popUpTo(navigation.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(navigation, startDestination = Tab.SENSORS.route) {
            composable(Tab.SENSORS.route) { SensorsScreen(padding) }
            composable(Tab.TRIAGE.route) { TriageScreen(padding) }
            composable(Tab.ALERTS.route) { AlertsScreen(padding) }
            composable(Tab.SETTINGS.route) { SettingsScreen(padding) }
        }
    }
}
