package io.github.tgoeury.vigie.ui.triage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tgoeury.vigie.data.ObservationDto
import io.github.tgoeury.vigie.data.VigieException
import io.github.tgoeury.vigie.data.VigieRepository
import io.github.tgoeury.vigie.data.Verdict
import io.github.tgoeury.vigie.ui.Load
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TriageUi(
    val load: Load<List<ObservationDto>> = Load.Loading,
    val index: Int = 0,
    val classified: Int = 0,
    val error: String? = null,
) {
    val queue: List<ObservationDto> get() = (load as? Load.Ready)?.data ?: emptyList()
    val current: ObservationDto? get() = queue.getOrNull(index)
    val canGoBack: Boolean get() = index > 0
}

/**
 * File de classification. Un geste enregistre le label localement (file hors ligne) et
 * passe aussitôt à la carte suivante : l'interface n'attend jamais le réseau.
 */
class TriageViewModel(private val repository: VigieRepository) : ViewModel() {
    private val _ui = MutableStateFlow(TriageUi())
    val ui: StateFlow<TriageUi> = _ui
    val pendingLabels: StateFlow<Int> =
        repository.pendingLabelCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Observations déjà classées sur ce téléphone, y compris celles encore en file hors ligne. */
    private val decided = mutableSetOf<Int>()

    init {
        reload()
    }

    fun reload() {
        _ui.update { it.copy(load = Load.Loading, index = 0, error = null) }
        viewModelScope.launch { fetch() }
    }

    private suspend fun fetch() {
        _ui.update {
            try {
                // Le serveur ne connaît pas encore les labels en file : on les écarte ici,
                // sinon une carte classée hors ligne reviendrait.
                it.copy(load = Load.Ready(repository.triage().filterNot { o -> o.id in decided }), index = 0)
            } catch (e: VigieException) {
                it.copy(load = Load.Failed(e.message ?: "Erreur"))
            }
        }
    }

    fun decide(verdict: Verdict) {
        val observation = _ui.value.current ?: return
        decided += observation.id
        val exhausted = advance(classified = true)
        viewModelScope.launch {
            try {
                repository.label(observation, verdict)
            } catch (e: VigieException) {
                _ui.update { it.copy(error = e.message) }
            }
            // La file ne se recharge qu'une fois le label parti (ou mis en file).
            if (exhausted) fetch()
        }
    }

    fun skip() {
        if (_ui.value.current != null && advance(classified = false)) reload()
    }

    /** Revient à la carte précédente ; la reclasser crée un nouveau label, qui remplace l'ancien. */
    fun back() {
        _ui.update { if (it.canGoBack) it.copy(index = it.index - 1) else it }
    }

    /** Passe à la carte suivante. Renvoie vrai si la file est épuisée. */
    private fun advance(classified: Boolean): Boolean {
        _ui.update { it.copy(index = it.index + 1, classified = it.classified + if (classified) 1 else 0) }
        return _ui.value.current == null
    }
}
