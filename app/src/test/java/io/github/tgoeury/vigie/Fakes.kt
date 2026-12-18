package io.github.tgoeury.vigie

import io.github.tgoeury.vigie.data.AlertDto
import io.github.tgoeury.vigie.data.LocalStore
import io.github.tgoeury.vigie.data.ModeDto
import io.github.tgoeury.vigie.data.ObservationDto
import io.github.tgoeury.vigie.data.PendingLabel
import io.github.tgoeury.vigie.data.Session
import io.github.tgoeury.vigie.data.StateDto
import io.github.tgoeury.vigie.data.VigieException
import io.github.tgoeury.vigie.data.VigieRepository
import io.github.tgoeury.vigie.data.Verdict
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Stockage en mémoire, pour tester le dépôt sans Android. */
class MemoryStore(session: Session? = null) : LocalStore {
    private val sessionFlow = MutableStateFlow(session)
    private val queue = MutableStateFlow<List<PendingLabel>>(emptyList())
    private var notified = 0
    override val session: Flow<Session?> = sessionFlow
    override val notificationsEnabled: Flow<Boolean> = MutableStateFlow(true)
    override val pendingLabelCount: Flow<Int> = queue.map { it.size }
    override suspend fun saveSession(session: Session?) { sessionFlow.value = session }
    override suspend fun setNotificationsEnabled(enabled: Boolean) = Unit
    override suspend fun pendingLabels(): List<PendingLabel> = queue.value
    override suspend fun savePendingLabels(labels: List<PendingLabel>) { queue.value = labels }
    override suspend fun lastNotifiedCount(): Int = notified
    override suspend fun setLastNotifiedCount(count: Int) { notified = count }
    val currentSession: Session? get() = sessionFlow.value
}

fun observation(id: Int, reason: String = "uncertain") = ObservationDto(
    id = id, sensorName = "Fenêtre $id", episodeStart = 1000.0, ts = 1600.0,
    score = 0.7, threshold = 0.85, explanation = "Fenêtre $id : ouverte.", samplingReason = reason,
)

/** Dépôt factice : sert des files de classification préparées et note ce qu'on lui demande. */
class FakeRepository(private val batches: MutableList<List<ObservationDto>>) : VigieRepository {
    val labels = mutableListOf<Pair<Int, Verdict>>()
    var failTriage = false
    override val session: Flow<Session?> = MutableStateFlow(Session("http://x/", "t"))
    override val pendingLabelCount: Flow<Int> = MutableStateFlow(0)
    override suspend fun pair(session: Session): StateDto = StateDto(now = 0.0)
    override suspend fun unpair() = Unit
    override suspend fun state(): StateDto = StateDto(now = 0.0)
    override suspend fun alerts(): List<AlertDto> = emptyList()
    override suspend fun answerAlert(id: Int, verdict: Verdict?) = Unit
    override suspend fun triage(): List<ObservationDto> {
        if (failTriage) throw VigieException("Serveur injoignable.")
        return if (batches.isEmpty()) emptyList() else batches.removeAt(0)
    }
    override suspend fun label(observation: ObservationDto, verdict: Verdict) { labels += observation.id to verdict }
    override suspend fun flushLabels(): Int = 0
    override suspend fun setAwayMode(modes: List<ModeDto>, active: Boolean) = Unit
}
