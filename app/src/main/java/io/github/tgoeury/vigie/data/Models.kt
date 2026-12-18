package io.github.tgoeury.vigie.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Modèles réseau, calqués sur le contrat `openapi.json` du dépôt serveur. */

@Serializable
data class StateDto(
    val now: Double,
    val sensors: List<SensorDto> = emptyList(),
    val modes: List<ModeDto> = emptyList(),
    val weather: WeatherDto? = null,
    @SerialName("pending_alerts") val pendingAlerts: Int = 0,
    @SerialName("triage_count") val triageCount: Int = 0,
    val configured: Boolean = false,
)

@Serializable
data class SensorDto(
    val id: Int,
    val name: String,
    val room: String = "",
    val kind: String = "other",
    val enabled: Boolean = true,
    val state: Int? = null,
    @SerialName("state_since") val stateSince: Double? = null,
    @SerialName("state_label") val stateLabel: String = "",
    /** `numeric` : une mesure (température du réfrigérateur…), sans état ouvert/fermé. */
    @SerialName("value_type") val valueType: String = "binary",
    val category: String = "opening",
    val unit: String = "",
    val value: Double? = null,
    @SerialName("value_ts") val valueTs: Double? = null,
) {
    val isMeasure: Boolean get() = valueType == "numeric"
}

@Serializable
data class ModeDto(
    val id: Int,
    val name: String,
    val type: String = "armed",
    val active: Boolean = false,
    @SerialName("expires_at") val expiresAt: Double? = null,
)

@Serializable
data class WeatherDto(
    @SerialName("temp_c") val tempC: Double? = null,
    val raining: Boolean? = null,
)

@Serializable
data class ObservationDto(
    val id: Int,
    @SerialName("sensor_name") val sensorName: String,
    @SerialName("sensor_kind") val sensorKind: String = "other",
    @SerialName("sensor_room") val sensorRoom: String = "",
    @SerialName("episode_start") val episodeStart: Double,
    @SerialName("episode_end") val episodeEnd: Double? = null,
    val ts: Double,
    val score: Double,
    val threshold: Double,
    val explanation: String = "",
    @SerialName("sampling_reason") val samplingReason: String = "",
    @SerialName("alert_id") val alertId: Int? = null,
)

@Serializable
data class AlertDto(
    val id: Int,
    @SerialName("sensor_name") val sensorName: String,
    val ts: Double,
    val reason: String,
    val message: String,
    val status: String,
    val label: String? = null,
    /** `threat` : menace, relancée ; `reminder` : rappel, rien n'est attendu. */
    val severity: String = "threat",
)

@Serializable
data class LabelRequest(
    @SerialName("observation_id") val observationId: Int,
    val value: String,
    @SerialName("sampling_reason") val samplingReason: String = "",
    val source: String = "android",
    @SerialName("client_id") val clientId: String,
)

@Serializable
data class AnswerRequest(val value: String? = null)

@Serializable
data class ActivateRequest(@SerialName("duration_s") val durationS: Int? = null)

@Serializable
data class ModeCreateRequest(
    val name: String,
    val type: String = "armed",
    @SerialName("scope_all") val scopeAll: Boolean = true,
    @SerialName("sensor_ids") val sensorIds: List<Int> = emptyList(),
)

/** Verdict de classification. Les valeurs sont celles de l'API. */
enum class Verdict(val api: String) {
    NORMAL("normal"),
    ABNORMAL("abnormal"),
}

/** Label saisi sur le téléphone et pas encore accepté par le serveur. */
@Serializable
data class PendingLabel(
    val clientId: String,
    val observationId: Int,
    val value: String,
    val samplingReason: String,
)

/** Serveur appairé : adresse et jeton. */
data class Session(val baseUrl: String, val token: String)
