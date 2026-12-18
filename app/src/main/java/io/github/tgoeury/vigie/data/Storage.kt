package io.github.tgoeury.vigie.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Ce que le dépôt de données doit pouvoir mémoriser. Abstrait pour être remplacé dans les tests. */
interface LocalStore {
    val session: Flow<Session?>
    val notificationsEnabled: Flow<Boolean>
    suspend fun saveSession(session: Session?)
    suspend fun setNotificationsEnabled(enabled: Boolean)
    suspend fun pendingLabels(): List<PendingLabel>
    suspend fun savePendingLabels(labels: List<PendingLabel>)
    val pendingLabelCount: Flow<Int>
    suspend fun lastNotifiedCount(): Int
    suspend fun setLastNotifiedCount(count: Int)
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("td")

/** Chiffre le jeton avec une clé AES-GCM gardée par l'Android Keystore : elle ne quitte pas l'appareil. */
private object TokenCipher {
    private const val ALIAS = "vigie_token_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(spec)
            generateKey()
        }
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.iv + cipher.doFinal(plain.toByteArray())
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    fun decrypt(blob: String): String? = runCatching {
        val data = Base64.decode(blob, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        }
        String(cipher.doFinal(data, 12, data.size - 12))
    }.getOrNull()
}

class DataStoreLocalStore(private val context: Context) : LocalStore {
    private val keyUrl = stringPreferencesKey("server_url")
    private val keyToken = stringPreferencesKey("token_cipher")
    private val keyNotifications = booleanPreferencesKey("notifications")
    private val keyQueue = stringPreferencesKey("pending_labels")
    private val keyNotified = intPreferencesKey("last_notified")
    private val queueSerializer = ListSerializer(PendingLabel.serializer())

    override val session: Flow<Session?> = context.dataStore.data.map { prefs ->
        val url = prefs[keyUrl]
        val token = prefs[keyToken]?.let(TokenCipher::decrypt)
        if (url != null && token != null) Session(url, token) else null
    }

    override val notificationsEnabled: Flow<Boolean> = context.dataStore.data.map { it[keyNotifications] ?: true }

    override val pendingLabelCount: Flow<Int> = context.dataStore.data.map { decodeQueue(it[keyQueue]).size }

    override suspend fun saveSession(session: Session?) {
        context.dataStore.edit { prefs ->
            if (session == null) {
                prefs.remove(keyUrl)
                prefs.remove(keyToken)
            } else {
                prefs[keyUrl] = session.baseUrl
                prefs[keyToken] = TokenCipher.encrypt(session.token)
            }
        }
    }

    override suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[keyNotifications] = enabled }
    }

    override suspend fun pendingLabels(): List<PendingLabel> = decodeQueue(context.dataStore.data.first()[keyQueue])

    override suspend fun savePendingLabels(labels: List<PendingLabel>) {
        context.dataStore.edit { it[keyQueue] = VigieJson.encodeToString(queueSerializer, labels) }
    }

    override suspend fun lastNotifiedCount(): Int = context.dataStore.data.first()[keyNotified] ?: 0

    override suspend fun setLastNotifiedCount(count: Int) {
        context.dataStore.edit { it[keyNotified] = count }
    }

    private fun decodeQueue(raw: String?): List<PendingLabel> =
        raw?.let { runCatching { VigieJson.decodeFromString(queueSerializer, it) }.getOrNull() } ?: emptyList()
}
