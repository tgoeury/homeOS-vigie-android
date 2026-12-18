package io.github.tgoeury.vigie.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

/** Mêmes paliers que les messages d'alerte du serveur et que la page web. */
fun formatDuration(seconds: Double): String {
    val s = max(0L, seconds.roundToLong())
    if (s < 60) return "$s s"
    val minutes = s / 60
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    if (hours < 24) return "$hours h ${(minutes % 60).toString().padStart(2, '0')}"
    return "${hours / 24} j ${hours % 24} h"
}

private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
private val dayClock = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.FRANCE)

fun formatWhen(ts: Double, now: Double, zone: ZoneId = ZoneId.systemDefault()): String {
    val moment = Instant.ofEpochMilli((ts * 1000).toLong()).atZone(zone)
    val today = Instant.ofEpochMilli((now * 1000).toLong()).atZone(zone).toLocalDate()
    return if (moment.toLocalDate() == today) clock.format(moment) else dayClock.format(moment)
}

/** Le texte d'une alerte sans son numéro ni la question qui s'adresse au chat. */
fun cleanAlertMessage(message: String): String =
    message.replace(Regex("^\\[#\\d+]\\s*"), "")
        .removeSuffix(" Normal ou anormal ?")
        .removeSuffix(" Répondez « vu » pour en accuser réception.")

private val REASON_LABELS = mapOf(
    "ml" to "Inhabituel",
    "rule" to "Règle",
    "override" to "Mode",
    "silence" to "Capteur muet",
)

/** « Rappel » pour une règle de rappel ; sinon la raison de l'alerte. */
fun alertKindLabel(reason: String, severity: String): String =
    if (severity == "reminder") "Rappel" else REASON_LABELS[reason] ?: reason

val KIND_LABELS = mapOf(
    "door_exterior" to "Porte extérieure",
    "door_interior" to "Porte intérieure",
    "window" to "Fenêtre",
    "motion" to "Mouvement",
    "other" to "Autre",
)

val SAMPLING_LABELS = mapOf(
    "alert" to "Alerte restée sans réponse",
    "uncertain" to "Cas incertain pour le modèle",
    "top_score" to "Parmi les plus inhabituels",
    "random" to "Tirage au hasard",
)
