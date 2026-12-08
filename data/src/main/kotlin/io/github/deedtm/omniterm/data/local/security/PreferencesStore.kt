package io.github.deedtm.omniterm.data.local.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.deedtm.omniterm.data.local.db.dataJson
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import java.security.SecureRandom
import java.util.Base64

private val Context.omniTermDataStore: DataStore<Preferences> by preferencesDataStore(name = "omniterm_prefs")

class PreferencesStore(
    private val context: Context,
    private val cipher: SecretCipher,
) {
    private val profileKey = stringPreferencesKey("student_profile_json")
    private val llmConfigKey = stringPreferencesKey("llm_config_json")
    private val telegramConfigKey = stringPreferencesKey("telegram_config_json")
    private val telegramApiHashKey = stringPreferencesKey("encrypted_telegram_api_hash")
    private val telegramDbKey = stringPreferencesKey("encrypted_telegram_db_key")
    private val telegramWatermarksKey = stringPreferencesKey("telegram_watermarks_json")
    private val notifiedKeysKey = stringPreferencesKey("notified_keys_json")

    private fun apiKeyPreference(provider: ProviderType) =
        stringPreferencesKey("encrypted_api_key_${provider.name.lowercase()}")

    fun observeProfile(): Flow<StudentProfile> = context.omniTermDataStore.data.map { prefs ->
        prefs[profileKey]?.let { raw ->
            runCatching { dataJson.decodeFromString<StudentProfile>(raw) }.getOrNull()
        } ?: StudentProfile()
    }

    suspend fun saveProfile(profile: StudentProfile) {
        context.omniTermDataStore.edit { prefs ->
            prefs[profileKey] = dataJson.encodeToString(profile)
        }
    }

    fun observeLlmConfig(): Flow<LlmProviderConfig> = context.omniTermDataStore.data.map { prefs ->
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
        context.omniTermDataStore.edit { prefs ->
            prefs[llmConfigKey] = dataJson.encodeToString(config)
        }
    }

    suspend fun saveApiKey(provider: ProviderType, plainApiKey: String) {
        context.omniTermDataStore.edit { prefs ->
            val key = apiKeyPreference(provider)
            if (plainApiKey.isBlank()) {
                prefs.remove(key)
            } else {
                prefs[key] = cipher.encrypt(plainApiKey.trim())
            }
        }
    }

    suspend fun getApiKey(provider: ProviderType): String {
        val encrypted = context.omniTermDataStore.data.first()[apiKeyPreference(provider)] ?: return ""
        return cipher.decrypt(encrypted)
    }

    fun observeTelegramConfig(): Flow<TelegramConfig> = context.omniTermDataStore.data.map { prefs ->
        prefs[telegramConfigKey]?.let { raw ->
            runCatching { dataJson.decodeFromString<TelegramConfig>(raw) }.getOrNull()
        } ?: TelegramConfig()
    }

    suspend fun saveTelegramConfig(config: TelegramConfig) {
        context.omniTermDataStore.edit { prefs ->
            prefs[telegramConfigKey] = dataJson.encodeToString(config)
        }
    }

    suspend fun saveTelegramApiHash(plainHash: String) {
        context.omniTermDataStore.edit { prefs ->
            if (plainHash.isBlank()) {
                prefs.remove(telegramApiHashKey)
            } else {
                prefs[telegramApiHashKey] = cipher.encrypt(plainHash.trim())
            }
        }
    }

    suspend fun getTelegramApiHash(): String {
        val encrypted = context.omniTermDataStore.data.first()[telegramApiHashKey] ?: return ""
        return cipher.decrypt(encrypted)
    }

    suspend fun getOrCreateTelegramDbKey(): ByteArray {
        val existing = context.omniTermDataStore.data.first()[telegramDbKey]
        if (!existing.isNullOrBlank()) {
            val decrypted = cipher.decrypt(existing)
            if (decrypted.isNotBlank()) {
                val decoded = runCatching { Base64.getDecoder().decode(decrypted) }.getOrNull()
                if (decoded != null && decoded.isNotEmpty()) return decoded
            }
        }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val encoded = Base64.getEncoder().encodeToString(bytes)
        context.omniTermDataStore.edit { prefs ->
            prefs[telegramDbKey] = cipher.encrypt(encoded)
        }
        return bytes
    }

    suspend fun getTelegramWatermarks(): Map<String, Long> {
        val raw = context.omniTermDataStore.data.first()[telegramWatermarksKey] ?: return emptyMap()
        return runCatching { dataJson.decodeFromString<Map<String, Long>>(raw) }.getOrDefault(emptyMap())
    }

    suspend fun saveTelegramWatermarks(watermarks: Map<String, Long>) {
        context.omniTermDataStore.edit { prefs ->
            prefs[telegramWatermarksKey] = dataJson.encodeToString(watermarks)
        }
    }

    suspend fun clearTelegramSessionData() {
        context.omniTermDataStore.edit { prefs ->
            prefs.remove(telegramWatermarksKey)
            prefs.remove(telegramConfigKey)
            prefs.remove(telegramApiHashKey)
        }
    }

    suspend fun getNotifiedKeys(): Set<String> {
        val raw = context.omniTermDataStore.data.first()[notifiedKeysKey] ?: return emptySet()
        return runCatching { dataJson.decodeFromString<List<String>>(raw).toSet() }.getOrDefault(emptySet())
    }

    suspend fun markNotifiedKeys(newKeys: Collection<String>) {
        if (newKeys.isEmpty()) return
        val merged = (getNotifiedKeys().toList() + newKeys).distinct().takeLast(200)
        context.omniTermDataStore.edit { prefs ->
            prefs[notifiedKeysKey] = dataJson.encodeToString(merged)
        }
    }
}
