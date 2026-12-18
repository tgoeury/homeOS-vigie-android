package io.github.tgoeury.vigie.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.tgoeury.vigie.VigieApplication
import io.github.tgoeury.vigie.data.LocalNetwork
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val container = (context.applicationContext as VigieApplication).container
    val scope = rememberCoroutineScope()
    val session by container.store.session.collectAsState(initial = null)
    val notifications by container.store.notificationsEnabled.collectAsState(initial = true)
    val pending by container.store.pendingLabelCount.collectAsState(initial = 0)
    // L'autorisation système n'est pas un état observable : on la relit au retour au premier plan
    // (l'utilisateur a pu la changer dans les réglages Android) et après la demande d'autorisation.
    var systemAllowed by remember { mutableStateOf(notificationsAllowed(context)) }
    var refused by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        systemAllowed = notificationsAllowed(context)
        if (systemAllowed) refused = false
        onPauseOrDispose {}
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        systemAllowed = notificationsAllowed(context)
        refused = !systemAllowed
        scope.launch { container.store.setNotificationsEnabled(granted) }
    }

    Column(
        Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Réglages", style = MaterialTheme.typography.headlineMedium)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Serveur", style = MaterialTheme.typography.titleMedium)
                Text(session?.baseUrl ?: "—", style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (LocalNetwork.granted(context)) "Accès au réseau local autorisé."
                    else "Accès au réseau local refusé : l'application ne peut pas joindre le serveur. " +
                        "Autorisez « Appareils à proximité » dans les réglages Android de l'application.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (LocalNetwork.granted(context)) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.error,
                )
                Text(
                    "Hors du domicile, l'application ne fonctionne que par VPN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (pending > 0) {
                    Text(
                        "$pending classification(s) en attente d'envoi.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedButton(onClick = { scope.launch { container.repository.unpair() } }) { Text("Dissocier ce téléphone") }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Notifications", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Un rappel quand des situations attendent votre avis, vérifié toutes les 15 minutes environ. " +
                                "Les alertes immédiates passent par le chat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = notifications && systemAllowed,
                        onCheckedChange = { wanted ->
                            when {
                                !wanted -> scope.launch { container.store.setNotificationsEnabled(false) }
                                systemAllowed -> scope.launch { container.store.setNotificationsEnabled(true) }
                                else -> askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    )
                }
                // Après deux refus, Android ne montre plus la demande : seuls ses réglages peuvent l'accorder.
                if (refused) {
                    Text(
                        "Android bloque les notifications de l'application.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { context.startActivity(notificationSettingsIntent(context.packageName)) }) {
                        Text("Ouvrir les réglages Android")
                    }
                }
            }
        }
    }
}

private fun notificationsAllowed(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun notificationSettingsIntent(packageName: String): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
