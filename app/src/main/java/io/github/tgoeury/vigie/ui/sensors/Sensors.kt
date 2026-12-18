package io.github.tgoeury.vigie.ui.sensors

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tgoeury.vigie.data.AWAY_MODE
import io.github.tgoeury.vigie.data.AlertDto
import io.github.tgoeury.vigie.data.SensorDto
import io.github.tgoeury.vigie.data.StateDto
import io.github.tgoeury.vigie.data.VigieException
import io.github.tgoeury.vigie.data.VigieRepository
import io.github.tgoeury.vigie.data.Verdict
import io.github.tgoeury.vigie.ui.Load
import io.github.tgoeury.vigie.ui.LoadContent
import io.github.tgoeury.vigie.ui.cleanAlertMessage
import io.github.tgoeury.vigie.ui.formatDuration
import io.github.tgoeury.vigie.ui.repositoryFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class Home(val state: StateDto, val openAlerts: List<AlertDto>)

data class SensorsUi(val load: Load<Home> = Load.Loading, val refreshing: Boolean = false, val error: String? = null)

private val OPEN_STATUSES = setOf("pending", "sent", "reminded", "unanswered")

class SensorsViewModel(private val repository: VigieRepository) : ViewModel() {
    private val _ui = MutableStateFlow(SensorsUi())
    val ui: StateFlow<SensorsUi> = _ui
    private var polling: Job? = null

    /** Rafraîchit tant que l'écran est visible : l'état du logement doit rester à jour. */
    fun startPolling() {
        polling?.cancel()
        polling = viewModelScope.launch {
            while (isActive) {
                refresh(silent = true)
                delay(10_000)
            }
        }
    }

    fun stopPolling() {
        polling?.cancel()
    }

    fun refresh(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _ui.update { it.copy(refreshing = true) }
            try {
                val state = repository.state()
                val alerts = repository.alerts().filter { it.status in OPEN_STATUSES }
                _ui.value = SensorsUi(Load.Ready(Home(state, alerts)))
            } catch (e: VigieException) {
                // Une erreur de rafraîchissement ne doit pas effacer un état déjà affiché.
                _ui.update {
                    if (it.load is Load.Ready) it.copy(refreshing = false, error = e.message)
                    else SensorsUi(Load.Failed(e.message ?: "Erreur"))
                }
            }
        }
    }

    fun setAway(active: Boolean) = act { home -> repository.setAwayMode(home.state.modes, active) }

    fun answer(alert: AlertDto, verdict: Verdict?) = act { repository.answerAlert(alert.id, verdict) }

    private fun act(block: suspend (Home) -> Unit) {
        val home = (_ui.value.load as? Load.Ready)?.data ?: return
        viewModelScope.launch {
            try {
                block(home)
            } catch (e: VigieException) {
                _ui.update { it.copy(error = e.message) }
            }
            refresh(silent = true)
        }
    }
}

@Composable
fun SensorsScreen(contentPadding: PaddingValues) {
    val model: SensorsViewModel = viewModel(factory = repositoryFactory(::SensorsViewModel))
    val ui by model.ui.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        model.startPolling()
        onPauseOrDispose { model.stopPolling() }
    }

    PullToRefreshBox(isRefreshing = ui.refreshing, onRefresh = { model.refresh() }, modifier = Modifier.padding(contentPadding)) {
        LoadContent(ui.load, onRetry = { model.refresh() }) { home ->
            val sensors = home.state.sensors.filter { it.enabled }
            val open = sensors.count { !it.isMeasure && it.state == 1 }
            val away = home.state.modes.firstOrNull { it.name == AWAY_MODE }?.active == true
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        when (open) {
                            0 -> "Tout est fermé"
                            1 -> "1 capteur actif"
                            else -> "$open capteurs actifs"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    home.state.weather?.tempC?.let {
                        Text(
                            "${Math.round(it)} °C dehors",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ui.error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item { AwayCard(away, onChange = model::setAway) }
                items(home.openAlerts, key = { "alert-${it.id}" }) { alert ->
                    AlertCard(alert, onAnswer = { model.answer(alert, it) })
                }
                val rooms = sensors.groupBy { it.room.ifBlank { "Sans pièce" } }
                rooms.forEach { (room, list) ->
                    item(key = "room-$room") { RoomCard(room, list, home.state.now) }
                }
            }
        }
    }
}

@Composable
private fun AwayCard(active: Boolean, onChange: (Boolean) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mode Absent", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (active) "Toute ouverture est signalée immédiatement." else "Seules les situations inhabituelles sont signalées.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Switch(checked = active, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun AlertCard(alert: AlertDto, onAnswer: (Verdict?) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(cleanAlertMessage(alert.message), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (alert.reason == "ml") {
                    OutlinedButton(onClick = { onAnswer(Verdict.ABNORMAL) }) { Text("Anormal") }
                    Button(onClick = { onAnswer(Verdict.NORMAL) }) { Text("Normal") }
                } else {
                    Button(onClick = { onAnswer(null) }) { Text("Vu") }
                }
            }
        }
    }
}

@Composable
private fun RoomCard(room: String, sensors: List<SensorDto>, now: Double) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                room,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
            sensors.forEach { sensor ->
                HorizontalDivider()
                val active = !sensor.isMeasure && sensor.state == 1
                // Un détecteur de sécurité actif (fumée, fuite…) se voit en rouge.
                val alarm = active && sensor.category == "security"
                val accent = if (alarm) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dot = Modifier.size(10.dp)
                    Box(
                        when {
                            sensor.isMeasure -> dot
                            active -> dot.background(accent, CircleShape)
                            else -> dot.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        },
                    )
                    Text(sensor.name, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            sensor.stateLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (active || sensor.isMeasure) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val since = if (sensor.isMeasure) sensor.valueTs else sensor.stateSince
                        since?.let {
                            Text(
                                if (sensor.isMeasure) "relevé il y a ${formatDuration(now - it)}" else "depuis ${formatDuration(now - it)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
