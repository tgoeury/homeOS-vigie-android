package io.github.tgoeury.vigie

import androidx.compose.ui.geometry.Offset
import io.github.tgoeury.vigie.data.Session
import io.github.tgoeury.vigie.data.normalizeBaseUrl
import io.github.tgoeury.vigie.data.parsePairingLink
import io.github.tgoeury.vigie.data.SensorDto
import io.github.tgoeury.vigie.ui.alertKindLabel
import io.github.tgoeury.vigie.ui.cleanAlertMessage
import io.github.tgoeury.vigie.ui.formatDuration
import io.github.tgoeury.vigie.ui.formatWhen
import io.github.tgoeury.vigie.ui.triage.Swipe
import io.github.tgoeury.vigie.ui.triage.swipeOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

class PureLogicTest {
    @Test
    fun `le lien du QR code de la page web est compris`() {
        // Tel que produit par la page web : encodeURIComponent sur chaque paramètre.
        val link = "vigie://pair?url=http%3A%2F%2F192.168.1.10%3A8090&token=vigie_abc-DEF_123"
        assertEquals(Session("http://192.168.1.10:8090/", "vigie_abc-DEF_123"), parsePairingLink(link))
    }

    @Test
    fun `un QR code quelconque est refusé`() {
        assertNull(parsePairingLink("https://example.org/?url=http://x&token=t"))
        assertNull(parsePairingLink("vigie://pair?url=ftp%3A%2F%2Fx&token=t"))
        assertNull(parsePairingLink("vigie://pair?url=http%3A%2F%2Fx"))
        assertNull(parsePairingLink("n'importe quoi"))
    }

    @Test
    fun `une adresse saisie à la main est normalisée`() {
        assertEquals("http://192.168.1.10:8090/", normalizeBaseUrl(" 192.168.1.10:8090 "))
        assertEquals("https://nas.local/td/", normalizeBaseUrl("https://nas.local/td///"))
    }

    @Test
    fun `les durées suivent les paliers du serveur`() {
        assertEquals("45 s", formatDuration(45.0))
        assertEquals("30 min", formatDuration(1800.0))
        assertEquals("6 h 12", formatDuration(6 * 3600.0 + 12 * 60))
        assertEquals("1 j 1 h", formatDuration(90000.0))
    }

    @Test
    fun `l'heure seule suffit pour un évènement du jour`() {
        val paris = ZoneId.of("Europe/Paris")
        val now = 1794844800.0 // 16 novembre 2026, 17 h à Paris
        assertEquals("16:30", formatWhen(now - 1800, now, paris))
        assertEquals(true, formatWhen(now - 3 * 86400, now, paris).endsWith("17:00"))
    }

    @Test
    fun `gauche anormal, droite normal, haut passer`() {
        assertEquals(Swipe.LEFT, swipeOutcome(Offset(-200f, 10f), 100f))
        assertEquals(Swipe.RIGHT, swipeOutcome(Offset(150f, -40f), 100f))
        assertEquals(Swipe.UP, swipeOutcome(Offset(20f, -180f), 100f))
        // Un geste trop court, ou vers le bas, ne décide rien.
        assertNull(swipeOutcome(Offset(-60f, 0f), 100f))
        assertNull(swipeOutcome(Offset(0f, 300f), 100f))
    }

    @Test
    fun `une alerte de règle ou un rappel s'affichent sans la consigne du chat`() {
        val threat = "[#12] Règle « Réfrigérateur trop chaud ». Réfrigérateur : 10,8 °C depuis 30 min. " +
            "Il est 12 h 48. Répondez « vu » pour en accuser réception."
        assertEquals(
            "Règle « Réfrigérateur trop chaud ». Réfrigérateur : 10,8 °C depuis 30 min. Il est 12 h 48.",
            cleanAlertMessage(threat),
        )
        assertEquals("Rappel", alertKindLabel("rule", "reminder"))
        assertEquals("Capteur muet", alertKindLabel("silence", "threat"))
        assertEquals("Inhabituel", alertKindLabel("ml", "threat"))
    }

    @Test
    fun `un capteur de mesure se lit sans les champs nouveaux comme avec`() {
        val old = SensorDto(id = 1, name = "Chambre fenêtre")
        assertEquals(false, old.isMeasure)
        val fridge = SensorDto(id = 2, name = "Réfrigérateur", valueType = "numeric", unit = "°C", value = 4.9)
        assertEquals(true, fridge.isMeasure)
    }
}
