package io.github.tgoeury.vigie.ui.triage

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tgoeury.vigie.data.ObservationDto
import io.github.tgoeury.vigie.data.Verdict
import io.github.tgoeury.vigie.ui.CenteredMessage
import io.github.tgoeury.vigie.ui.KIND_LABELS
import io.github.tgoeury.vigie.ui.LoadContent
import io.github.tgoeury.vigie.ui.SAMPLING_LABELS
import io.github.tgoeury.vigie.ui.formatDuration
import io.github.tgoeury.vigie.ui.formatWhen
import io.github.tgoeury.vigie.ui.repositoryFactory
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Sens du geste : gauche = anormal, droite = normal, haut = passer. */
enum class Swipe { LEFT, RIGHT, UP }

/** Décide de l'issue d'un glissement relâché à `offset`, pour un seuil donné (en pixels). */
fun swipeOutcome(offset: Offset, threshold: Float): Swipe? = when {
    abs(offset.x) >= threshold && abs(offset.x) >= abs(offset.y) -> if (offset.x < 0) Swipe.LEFT else Swipe.RIGHT
    offset.y <= -threshold -> Swipe.UP
    else -> null
}

@Composable
fun TriageScreen(contentPadding: PaddingValues) {
    val model: TriageViewModel = viewModel(factory = repositoryFactory(::TriageViewModel))
    val ui by model.ui.collectAsStateWithLifecycle()
    val pending by model.pendingLabels.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().padding(contentPadding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Classification", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            if (ui.queue.isNotEmpty() && ui.current != null) {
                Text("${ui.index + 1} / ${ui.queue.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (pending > 0) {
            Text(
                if (pending == 1) "1 classification attend le réseau pour être envoyée."
                else "$pending classifications attendent le réseau pour être envoyées.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            LoadContent(ui.load, onRetry = model::reload) {
                val current = ui.current
                if (current == null) {
                    CenteredMessage(
                        "Rien à classer pour le moment",
                        "Les alertes restées sans réponse et les situations incertaines apparaîtront ici.",
                        "Actualiser",
                        model::reload,
                    )
                } else {
                    // `key` : chaque carte repart du centre, sans hériter du geste précédent.
                    key(current.id, ui.index) {
                        SwipeCard(
                            observation = current,
                            onSwipe = { swipe ->
                                when (swipe) {
                                    Swipe.LEFT -> model.decide(Verdict.ABNORMAL)
                                    Swipe.RIGHT -> model.decide(Verdict.NORMAL)
                                    Swipe.UP -> model.skip()
                                }
                            },
                        )
                    }
                }
            }
        }

        if (ui.current != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { model.decide(Verdict.ABNORMAL) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                    Text("  Anormal")
                }
                Button(onClick = { model.decide(Verdict.NORMAL) }, modifier = Modifier.weight(1f)) {
                    Text("Normal  ")
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = model::back, enabled = ui.canGoBack) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null)
                    Text("  Précédente")
                }
                TextButton(onClick = model::skip) { Text("Passer") }
            }
        }
    }
}

@Composable
private fun SwipeCard(observation: ObservationDto, onSwipe: (Swipe) -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val threshold = with(LocalDensity.current) { 110.dp.toPx() }
    val drag = offset.value
    val hint = swipeOutcome(drag, threshold)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = drag.x
                translationY = drag.y.coerceAtMost(0f)
                rotationZ = (drag.x / 40f).coerceIn(-8f, 8f)
            }
            .pointerInput(observation.id) {
                detectDragGestures(
                    onDrag = { change, amount ->
                        change.consume()
                        scope.launch { offset.snapTo(offset.value + amount) }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(Offset.Zero) } },
                    onDragEnd = {
                        val outcome = swipeOutcome(offset.value, threshold)
                        if (outcome == null) scope.launch { offset.animateTo(Offset.Zero) } else onSwipe(outcome)
                    },
                )
            }
            // Le geste a toujours un équivalent : boutons à l'écran et actions d'accessibilité.
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Classer comme anormal") { onSwipe(Swipe.LEFT); true },
                    CustomAccessibilityAction("Classer comme normal") { onSwipe(Swipe.RIGHT); true },
                    CustomAccessibilityAction("Passer") { onSwipe(Swipe.UP); true },
                )
            },
        colors = CardDefaults.cardColors(
            containerColor = when (hint) {
                Swipe.LEFT -> MaterialTheme.colorScheme.errorContainer
                Swipe.RIGHT -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AssistChip(
                onClick = {},
                enabled = false,
                label = { Text(SAMPLING_LABELS[observation.samplingReason] ?: "À classer") },
            )
            Text(observation.sensorName, style = MaterialTheme.typography.headlineSmall)
            Text(
                observation.sensorRoom.ifBlank { "Pièce non renseignée" },
                style = MaterialTheme.typography.titleMedium,
            )
            val elapsed = observation.ts - observation.episodeStart
            Text(
                buildString {
                    append(KIND_LABELS[observation.sensorKind] ?: observation.sensorKind)
                    append(" · ")
                    append(formatWhen(observation.ts, System.currentTimeMillis() / 1000.0))
                    if (elapsed >= 60) append(" · dans cet état depuis ${formatDuration(elapsed)}")
                    observation.episodeEnd?.let { end ->
                        append(" · a duré ${formatDuration(end - observation.episodeStart)} au total")
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                observation.explanation.substringAfter(": ").replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodyLarge,
            )
            LinearProgressIndicator(
                progress = { observation.score.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Plus inhabituel que ${(observation.score * 100).roundToInt()} % de l'historique · " +
                    "seuil d'alerte à ${(observation.threshold * 100).roundToInt()} %",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                when (hint) {
                    Swipe.LEFT -> "Relâchez : anormal"
                    Swipe.RIGHT -> "Relâchez : normal"
                    Swipe.UP -> "Relâchez : passer"
                    null -> "Glissez à gauche si c'est anormal, à droite si c'est normal."
                },
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
