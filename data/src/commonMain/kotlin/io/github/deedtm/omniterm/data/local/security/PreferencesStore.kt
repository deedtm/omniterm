package io.github.deedtm.omniterm.data.local.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.deedtm.omniterm.data.local.db.dataJson
import io.github.deedtm.omniterm.data.platform.secureRandomBytes
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class PreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) {
    private val dbKeyMutex = Mutex()
    private val profileKey = stringPreferencesKey("student_profile_json")
    private val llmConfigKey = stringPreferencesKey("llm_config_json")
    private val telegramConfigKey = stringPreferencesKey("telegram_config_json")
    private val telegramApiHashKey = stringPreferencesKey("encrypted_telegram_api_hash")
    private val telegramDbKey = stringPreferencesKey("encrypted_telegram_db_key")
    private val telegramWatermarksKey = stringPreferencesKey("telegram_watermarks_json")
    private val notifiedKeysKey = stringPreferencesKey("notified_keys_json")

    private fun apiKeyPreference(provider: ProviderType) =
        stringPreferencesKey("encrypted_api_key_${provider.name.lowercase()}")

    fun observeProfile(): Flow<StudentProfile> = dataStore.data.map { prefs ->
        prefs[profileKey]?.let { raw ->
            runCatching { dataJson.decodeFromString<StudentProfile>(raw) }.getOrNull()
        } ?: StudentProfile()
    }

    suspend fun saveProfile(profile: StudentProfile) {
        dataStore.edit { prefs ->
            prefs[profileKey] = dataJson.encodeToString(profile)
        }
    }

    fun observeLlmConfig(): Flow<LlmProviderConfig> = dataStore.data.map { prefs ->
        prefs[llmConfigKey]?.let { raw ->
            decodeLlmConfigSafely(raw)
        } ?: LlmProviderConfig()
    }

    companion object {
        private val validProviderNames = ProviderType.entries.map { it.name }.toSet()

        /**
         * Safely decodes stored LlmProviderConfig JSON, stripping removed legacy providers
         * (e.g. KIMI_GLOBAL / KIMI_CN) so existing user configs migrate cleanly without reset.
         */
        fun decodeLlmConfigSafely(raw: String): LlmProviderConfig {
            runCatching { dataJson.decodeFromString<LlmProviderConfig>(raw) }.getOrNull()?.let { return it }
            return runCatching {
                val obj = dataJson.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonObject
                    ?: return LlmProviderConfig()
                val patched = obj.toMutableMap()
                val activeRaw = (obj["activeProvider"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                if (activeRaw != null && activeRaw !in validProviderNames) {
                    patched["activeProvider"] = kotlinx.serialization.json.JsonPrimitive(ProviderType.DEEPSEEK.name)
                }
                val modelsObj = obj["selectedModelByProvider"] as? kotlinx.serialization.json.JsonObject
                if (modelsObj != null) {
                    val filtered = modelsObj.filterKeys { it in validProviderNames }
                    patched["selectedModelByProvider"] = kotlinx.serialization.json.JsonObject(filtered)
                }
                dataJson.decodeFromString<LlmProviderConfig>(
                    kotlinx.serialization.json.JsonObject(patched).toString(),
                )
            }.getOrDefault(LlmProviderConfig())
        }
    }

    suspend fun saveLlmConfig(config: LlmProviderConfig) {
        dataStore.edit { prefs ->
            prefs[llmConfigKey] = dataJson.encodeToString(config)
        }
    }

    suspend fun saveApiKey(provider: ProviderType, plainApiKey: String) {
        dataStore.edit { prefs ->
            val key = apiKeyPreference(provider)
            val previous = prefs[key]
            if (plainApiKey.isBlank()) {
                prefs.remove(key)
            } else {
                prefs[key] = cipher.encrypt(plainApiKey.trim())
            }
            if (!previous.isNullOrBlank()) {
                runCatching { cipher.delete(previous) }
            }
        }
    }

    suspend fun getApiKey(provider: ProviderType): String {
        val encrypted = dataStore.data.first()[apiKeyPreference(provider)] ?: return ""
        return runCatching { cipher.decrypt(encrypted) }.getOrDefault("")
    }

    fun observeTelegramConfig(): Flow<TelegramConfig> = dataStore.data.map { prefs ->
        prefs[telegramConfigKey]?.let { raw ->
            runCatching { dataJson.decodeFromString<TelegramConfig>(raw) }.getOrNull()
        } ?: TelegramConfig()
    }

    suspend fun saveTelegramConfig(config: TelegramConfig) {
        dataStore.edit { prefs ->
            prefs[telegramConfigKey] = dataJson.encodeToString(config)
        }
    }

    suspend fun saveTelegramApiHash(plainHash: String) {
        dataStore.edit { prefs ->
            val previous = prefs[telegramApiHashKey]
            if (plainHash.isBlank()) {
                prefs.remove(telegramApiHashKey)
            } else {
                prefs[telegramApiHashKey] = cipher.encrypt(plainHash.trim())
            }
            if (!previous.isNullOrBlank()) {
                runCatching { cipher.delete(previous) }
            }
        }
    }

    suspend fun getTelegramApiHash(): String {
        val encrypted = dataStore.data.first()[telegramApiHashKey] ?: return ""
        return runCatching { cipher.decrypt(encrypted) }.getOrDefault("")
    }

    @OptIn(ExperimentalEncodingApi::class)
    suspend fun getOrCreateTelegramDbKey(): ByteArray = dbKeyMutex.withLock {
        val existing = dataStore.data.first()[telegramDbKey]
        if (!existing.isNullOrBlank()) {
            val decrypted = cipher.decrypt(existing)
            if (decrypted.isNotBlank()) {
                val decoded = runCatching { Base64.decode(decrypted) }.getOrNull()
                if (decoded != null && decoded.isNotEmpty()) return@withLock decoded
            }
            error("Не удалось расшифровать ключ базы Telegram; переподключите Telegram в настройках")
        }
        val bytes = secureRandomBytes(32)
        val encoded = Base64.encode(bytes)
        dataStore.edit { prefs ->
            val current = prefs[telegramDbKey]
            if (current.isNullOrBlank()) {
                prefs[telegramDbKey] = cipher.encrypt(encoded)
            }
        }
        return@withLock bytes
    }

    suspend fun getTelegramWatermarks(): Map<String, Long> {
        val raw = dataStore.data.first()[telegramWatermarksKey] ?: return emptyMap()
        return runCatching { dataJson.decodeFromString<Map<String, Long>>(raw) }.getOrDefault(emptyMap())
    }

    suspend fun saveTelegramWatermarks(watermarks: Map<String, Long>) {
        dataStore.edit { prefs ->
            prefs[telegramWatermarksKey] = dataJson.encodeToString(watermarks)
        }
    }

    suspend fun clearTelegramSessionData() {
        dataStore.edit { prefs ->
            prefs[telegramApiHashKey]?.let { runCatching { cipher.delete(it) } }
            prefs[telegramDbKey]?.let { runCatching { cipher.delete(it) } }
            prefs.remove(telegramWatermarksKey)
            prefs.remove(telegramConfigKey)
            prefs.remove(telegramApiHashKey)
            prefs.remove(telegramDbKey)
        }
    }

    suspend fun getNotifiedKeys(): Set<String> {
        val raw = dataStore.data.first()[notifiedKeysKey] ?: return emptySet()
        return runCatching { dataJson.decodeFromString<List<String>>(raw).toSet() }.getOrDefault(emptySet())
    }

    suspend fun markNotifiedKeys(newKeys: Collection<String>) {
        if (newKeys.isEmpty()) return
        dataStore.edit { prefs ->
            val existing = prefs[notifiedKeysKey]?.let { raw ->
                runCatching { dataJson.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
            }.orEmpty()
            val merged = (existing + newKeys).distinct().takeLast(200)
            prefs[notifiedKeysKey] = dataJson.encodeToString(merged)
        }
    }
}
