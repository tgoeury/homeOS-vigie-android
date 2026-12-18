package io.github.tgoeury.vigie

import io.github.tgoeury.vigie.data.ModeDto
import io.github.tgoeury.vigie.data.NetworkRepository
import io.github.tgoeury.vigie.data.Session
import io.github.tgoeury.vigie.data.VigieException
import io.github.tgoeury.vigie.data.Verdict
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var store: MemoryStore
    private lateinit var repository: NetworkRepository

    private fun json(body: String, code: Int = 200) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        store = MemoryStore(Session(server.url("/").toString(), "vigie_secret"))
        repository = NetworkRepository(store)
    }

    @After
    fun tearDown() {
        runCatching { server.close() }
    }

    @Test
    fun `les requêtes portent le jeton et les champs inconnus sont ignorés`() = runTest {
        server.enqueue(json("""{"now": 1.0, "sensors": [{"id": 1, "name": "Porte", "champ_futur": true}], "triage_count": 2}"""))
        val state = repository.state()
        assertEquals(2, state.triageCount)
        assertEquals("Porte", state.sensors.single().name)
        val request = server.takeRequest()
        assertEquals("Bearer vigie_secret", request.headers["Authorization"])
        assertEquals("/api/v1/state", request.url.encodedPath)
    }

    @Test
    fun `un label saisi hors ligne reste en file puis est rejoué avec le même identifiant`() = runTest {
        server.close() // serveur injoignable
        repository.label(observation(7, reason = "alert"), Verdict.ABNORMAL)
        assertEquals(1, store.pendingLabels().size)
        val clientId = store.pendingLabels().single().clientId

        // Le serveur revient, à une nouvelle adresse.
        server = MockWebServer().apply { start() }
        store.saveSession(Session(server.url("/").toString(), "vigie_secret"))
        server.enqueue(json("{}", code = 201))
        assertEquals(1, repository.flushLabels())
        assertTrue(store.pendingLabels().isEmpty())

        val body = server.takeRequest().body?.utf8().orEmpty()
        assertTrue(body.contains("\"client_id\":\"$clientId\""))
        assertTrue(body.contains("\"observation_id\":7") && body.contains("\"value\":\"abnormal\""))
        assertTrue(body.contains("\"source\":\"android\"") && body.contains("\"sampling_reason\":\"alert\""))
    }

    @Test
    fun `une erreur serveur garde le label, une observation disparue le retire`() = runTest {
        server.enqueue(json("""{"title": "panne"}""", code = 500))
        repository.label(observation(1), Verdict.NORMAL)
        assertEquals(1, repository.pendingLabelCount.first())

        server.enqueue(json("""{"title": "Observation inconnue"}""", code = 404))
        assertEquals(0, repository.flushLabels())
        assertEquals(0, repository.pendingLabelCount.first())
    }

    @Test
    fun `l'appairage vérifie le jeton avant de l'enregistrer`() = runTest {
        val fresh = MemoryStore()
        val pairing = NetworkRepository(fresh)
        val session = Session(server.url("/").toString(), "faux")
        server.enqueue(json("""{"title": "Jeton invalide"}""", code = 401))
        val error = assertThrows(VigieException::class.java) { kotlinx.coroutines.runBlocking { pairing.pair(session) } }
        assertEquals("Jeton refusé par le serveur.", error.message)
        assertNull(fresh.currentSession)

        server.enqueue(json("""{"now": 1.0, "configured": true}"""))
        assertTrue(pairing.pair(session).configured)
        assertEquals(session, fresh.currentSession)
    }

    @Test
    fun `le mode Absent est créé s'il n'existe pas, puis activé`() = runTest {
        server.enqueue(json("""{"id": 4, "name": "Absent"}""", code = 201))
        server.enqueue(json("""{"id": 4, "name": "Absent", "active": true}"""))
        repository.setAwayMode(emptyList(), active = true)
        assertEquals("/api/v1/modes", server.takeRequest().url.encodedPath)
        assertEquals("/api/v1/modes/4/activate", server.takeRequest().url.encodedPath)

        server.enqueue(json("""{"id": 4, "name": "Absent", "active": false}"""))
        repository.setAwayMode(listOf(ModeDto(4, "Absent", active = true)), active = false)
        assertEquals("/api/v1/modes/4/deactivate", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `un serveur injoignable donne un message lisible`() = runTest {
        server.close()
        val error = assertThrows(VigieException::class.java) { kotlinx.coroutines.runBlocking { repository.state() } }
        assertTrue(error.message!!.contains("injoignable"))
    }
}
