package io.github.tgoeury.vigie.data

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface VigieApi {
    @GET("api/v1/state")
    suspend fun state(): StateDto

    @GET("api/v1/alerts")
    suspend fun alerts(@Query("limit") limit: Int = 50): List<AlertDto>

    @POST("api/v1/alerts/{id}/answer")
    suspend fun answerAlert(@Path("id") id: Int, @Body body: AnswerRequest): AlertDto

    @GET("api/v1/triage/next")
    suspend fun triage(@Query("limit") limit: Int = 20): List<ObservationDto>

    @POST("api/v1/labels")
    suspend fun label(@Body body: LabelRequest)

    @POST("api/v1/modes")
    suspend fun createMode(@Body body: ModeCreateRequest): ModeDto

    @POST("api/v1/modes/{id}/activate")
    suspend fun activateMode(@Path("id") id: Int, @Body body: ActivateRequest): ModeDto

    @POST("api/v1/modes/{id}/deactivate")
    suspend fun deactivateMode(@Path("id") id: Int): ModeDto
}

val VigieJson = Json {
    ignoreUnknownKeys = true // le serveur peut ajouter des champs sans casser l'application
    encodeDefaults = true // sinon `source = "android"` ne partirait pas, et le serveur lirait « web »
    explicitNulls = false
}

/** Normalise une adresse saisie ou scannée : schéma par défaut, barre finale. */
fun normalizeBaseUrl(raw: String): String {
    var url = raw.trim()
    if (url.isEmpty()) return url
    if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://$url"
    return url.trimEnd('/') + "/"
}

fun buildApi(session: Session): VigieApi {
    val client = OkHttpClient.Builder()
        // Sans la permission réseau local, Android 17 fait échouer la connexion par
        // expiration : un délai court évite de laisser l'utilisateur attendre.
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("Authorization", "Bearer ${session.token}")
                    .build(),
            )
        }
        .build()
    return Retrofit.Builder()
        .baseUrl(session.baseUrl)
        .client(client)
        .addConverterFactory(VigieJson.asConverterFactory("application/json; charset=UTF-8".toMediaType()))
        .build()
        .create(VigieApi::class.java)
}
