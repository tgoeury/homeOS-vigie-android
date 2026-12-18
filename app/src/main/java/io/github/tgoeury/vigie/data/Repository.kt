package io.github.tgoeury.vigie.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID

/** Erreur présentable telle quelle à l'utilisateur. */
class VigieException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Accès aux données de l'application. Une interface, pour être remplacée dans les tests. */
interface VigieRepository {
    val session: Flow<Session?>
    val pendingLabelCount: Flow<Int>
    suspend fun pair(session: Session): StateDto
    suspend fun unpair()
    suspend fun state(): StateDto
    suspend fun alerts(): List<AlertDto>
    suspend fun answerAlert(id: Int, verdict: Verdict?)
    suspend fun triage(): List<ObservationDto>
    suspend fun label(observation: ObservationDto, verdict: Verdict)
    suspend fun flushLabels(): Int
    suspend fun setAwayMode(modes: List<ModeDto>, active: Boolean)
}

const val AWAY_MODE = "Absent"

class NetworkRepository(
    private val store: LocalStore,
    private val apiFactory: (Session) -> VigieApi = ::buildApi,
) : VigieRepository {
    override val session: Flow<Session?> = store.session
    override val pendingLabelCount: Flow<Int> = store.pendingLabelCount

    private var cached: Pair<Session, VigieApi>? = null
    private val queueLock = Mutex()

    private suspend fun api(): VigieApi {
        val current = store.session.first() ?: throw VigieException("Aucun serveur appairé.")
        cached?.takeIf { it.first == current }?.let { return it.second }
        return apiFactory(current).also { cached = current to it }
    }

    /** Traduit les erreurs réseau en messages lisibles. */
    private suspend fun <T> call(block: suspend (VigieApi) -> T): T = try {
        block(api())
    } catch (e: HttpException) {
        throw VigieException(
            when (e.code()) {
                401 -> "Jeton refusé par le serveur."
                403 -> "Ce jeton n'a pas les droits nécessaires."
                else -> "Le serveur a répondu par une erreur ${e.code()}."
            },
            e,
        )
    } catch (e: IOException) {
        throw VigieException("Serveur injoignable. Vérifiez le réseau ou le VPN.", e)
    }

    override suspend fun pair(session: Session): StateDto {
        // On vérifie l'adresse et le jeton avant de les enregistrer.
        val state = try {
            apiFactory(session).state()
        } catch (e: HttpException) {
            throw VigieException(if (e.code() == 401) "Jeton refusé par le serveur." else "Erreur ${e.code()}.", e)
        } catch (e: IOException) {
            throw VigieException("Serveur injoignable à cette adresse.", e)
        } catch (e: IllegalArgumentException) {
            throw VigieException("Adresse du serveur invalide.", e)
        }
        store.saveSession(session)
        return state
    }

    override suspend fun unpair() {
        cached = null
        store.saveSession(null)
        store.savePendingLabels(emptyList())
    }

    override suspend fun state(): StateDto = call { it.state() }

    override suspend fun alerts(): List<AlertDto> = call { it.alerts() }

    override suspend fun answerAlert(id: Int, verdict: Verdict?) {
        call { it.answerAlert(id, AnswerRequest(verdict?.api)) }
    }

    override suspend fun triage(): List<ObservationDto> = call { it.triage() }

    /**
     * Enregistre le label dans la file locale, puis tente l'envoi. Hors ligne, il reste
     * en file et sera rejoué : l'identifiant client rend l'envoi idempotent côté serveur.
     */
    override suspend fun label(observation: ObservationDto, verdict: Verdict) {
        queueLock.withLock {
            val label = PendingLabel(
                clientId = UUID.randomUUID().toString(),
                observationId = observation.id,
                value = verdict.api,
                samplingReason = observation.samplingReason,
            )
            store.savePendingLabels(store.pendingLabels() + label)
        }
        flushLabels()
    }

    /** Envoie la file. Renvoie le nombre de labels acceptés par le serveur. */
    override suspend fun flushLabels(): Int = queueLock.withLock {
        var sent = 0
        val remaining = store.pendingLabels().toMutableList()
        val api = runCatching { api() }.getOrNull() ?: return@withLock 0
        while (remaining.isNotEmpty()) {
            val label = remaining.first()
            try {
                api.label(LabelRequest(label.observationId, label.value, label.samplingReason, clientId = label.clientId))
                sent++
            } catch (e: IOException) {
                break // hors ligne : on réessaiera
            } catch (e: HttpException) {
                // 404 ou 422 : l'observation n'existe plus, réessayer ne servirait à rien.
                if (e.code() !in setOf(404, 422)) break
            }
            remaining.removeAt(0)
            store.savePendingLabels(remaining)
        }
        sent
    }

    override suspend fun setAwayMode(modes: List<ModeDto>, active: Boolean) {
        call { api ->
            val mode = modes.firstOrNull { it.name == AWAY_MODE } ?: api.createMode(ModeCreateRequest(AWAY_MODE))
            if (active) api.activateMode(mode.id, ActivateRequest()) else api.deactivateMode(mode.id)
        }
    }
}
