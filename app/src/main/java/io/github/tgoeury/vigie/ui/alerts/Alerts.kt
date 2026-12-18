package io.github.tgoeury.vigie.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tgoeury.vigie.data.AlertDto
import io.github.tgoeury.vigie.data.VigieException
import io.github.tgoeury.vigie.data.VigieRepository
import io.github.tgoeury.vigie.ui.CenteredMessage
import io.github.tgoeury.vigie.ui.Load
import io.github.tgoeury.vigie.ui.LoadContent
import io.github.tgoeury.vigie.ui.alertKindLabel
import io.github.tgoeury.vigie.ui.cleanAlertMessage
import io.github.tgoeury.vigie.ui.formatWhen
import io.github.tgoeury.vigie.ui.repositoryFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class AlertsViewModel(private val repository: VigieRepository) : ViewModel() {
    private val _alerts = MutableStateFlow<Load<List<AlertDto>>>(Load.Loading)
    val alerts: StateFlow<Load<List<AlertDto>>> = _alerts
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    fun refresh(pulled: Boolean = false) {
        viewModelScope.launch {
            _refreshing.value = pulled
            _alerts.value = try {
                Load.Ready(repository.alerts())
            } catch (e: VigieException) {
                Load.Failed(e.message ?: "Erreur")
            }
            _refreshing.value = false
        }
    }
}

private val STATUSES = mapOf(
    "pending" to "Envoi en cours",
    "sent" to "En attente de réponse",
    "reminded" to "Relancée",
    "unanswered" to "Sans réponse",
    "answered" to "Répondue",
    "notified" to "Rappel envoyé",
)

@Composable
fun AlertsScreen(contentPadding: PaddingValues) {
    val model: AlertsViewModel = viewModel(factory = repositoryFactory(::AlertsViewModel))
    val alerts by model.alerts.collectAsStateWithLifecycle()
    val refreshing by model.refreshing.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        model.refresh()
        onPauseOrDispose { }
    }

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { model.refresh(pulled = true) }, modifier = Modifier.padding(contentPadding)) {
        LoadContent(alerts, onRetry = { model.refresh() }) { list ->
            if (list.isEmpty()) {
                CenteredMessage("Aucune alerte", "Les alertes passées apparaîtront ici.")
            } else {
                val now = System.currentTimeMillis() / 1000.0
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Text("Alertes", style = MaterialTheme.typography.headlineMedium) }
                    items(list, key = { it.id }) { alert ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row {
                                    Text(alert.sensorName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        formatWhen(alert.ts, now),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(cleanAlertMessage(alert.message), style = MaterialTheme.typography.bodyMedium)
                                val verdict = when (alert.label) {
                                    "abnormal" -> "Classée anormale"
                                    "normal" -> "Classée normale"
                                    else -> STATUSES[alert.status] ?: alert.status
                                }
                                Text(
                                    "${alertKindLabel(alert.reason, alert.severity)} · $verdict",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (alert.label == "abnormal") MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
