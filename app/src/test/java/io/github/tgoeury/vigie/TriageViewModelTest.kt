package io.github.tgoeury.vigie

import io.github.tgoeury.vigie.data.Verdict
import io.github.tgoeury.vigie.ui.Load
import io.github.tgoeury.vigie.ui.triage.TriageViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TriageViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `chaque geste enregistre un label et passe à la carte suivante`() {
        val repository = FakeRepository(mutableListOf(listOf(observation(1), observation(2), observation(3))))
        val model = TriageViewModel(repository)
        assertEquals(1, model.ui.value.current?.id)

        model.decide(Verdict.ABNORMAL)
        model.skip()
        assertEquals(3, model.ui.value.current?.id)
        assertEquals(listOf(1 to Verdict.ABNORMAL), repository.labels)
        assertEquals(1, model.ui.value.classified) // passer ne compte pas comme une classification
    }

    @Test
    fun `revenir en arrière permet de corriger`() {
        val repository = FakeRepository(mutableListOf(listOf(observation(1), observation(2))))
        val model = TriageViewModel(repository)
        assertFalse(model.ui.value.canGoBack)

        model.decide(Verdict.NORMAL)
        model.back()
        assertEquals(1, model.ui.value.current?.id)
        model.decide(Verdict.ABNORMAL)
        // Deux labels pour la même observation : côté serveur, le dernier fait foi.
        assertEquals(listOf(1 to Verdict.NORMAL, 1 to Verdict.ABNORMAL), repository.labels)
    }

    @Test
    fun `la file se recharge quand elle est épuisée`() {
        val repository = FakeRepository(mutableListOf(listOf(observation(1)), listOf(observation(9))))
        val model = TriageViewModel(repository)
        model.decide(Verdict.NORMAL)
        assertEquals(9, model.ui.value.current?.id)
        assertEquals(0, model.ui.value.index)

        model.decide(Verdict.NORMAL)
        assertNull(model.ui.value.current) // plus rien : écran vide, pas d'erreur
        assertTrue(model.ui.value.load is Load.Ready)
    }

    @Test
    fun `une carte classée ne revient pas, même si le serveur la propose encore`() {
        // Hors ligne, le label est en file : le serveur renvoie donc encore l'observation 1.
        val repository = FakeRepository(mutableListOf(listOf(observation(1)), listOf(observation(1), observation(2))))
        val model = TriageViewModel(repository)
        model.decide(Verdict.ABNORMAL)
        assertEquals(listOf(2), model.ui.value.queue.map { it.id })
        assertEquals(listOf(1 to Verdict.ABNORMAL), repository.labels)
    }

    @Test
    fun `une panne au chargement est signalée, puis réessayable`() {
        val repository = FakeRepository(mutableListOf(listOf(observation(5)))).apply { failTriage = true }
        val model = TriageViewModel(repository)
        assertEquals(Load.Failed("Serveur injoignable."), model.ui.value.load)

        repository.failTriage = false
        model.reload()
        assertEquals(5, model.ui.value.current?.id)
    }
}
