package com.lumina.tv.data.store

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lumina.tv.data.emby.ServerSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "lumina_prefs")

data class PlayerPreferences(
    val playerEngine: String = "exo", // "exo" (zero-copy Media3 default) or "mpv"
    val useHwDec: Boolean = true,
    val cacheSizeMb: Int = 80,
    val bufferDurationSec: Int = 120,
    val skipIntroOutroEnabled: Boolean = false,
    val defaultIntroSec: Int = 90,
    val defaultOutroSec: Int = 90,
    val subScale: Float = 1.0f,
    val defaultSubLang: String = "chi,zh,chs,sc,zho,cht,tc",
    val defaultAudioLang: String = "jpn,ja,chi,zh"
)

fun bufferTargetBytesForDuration(durationSec: Int): Int = when {
    durationSec <= 60 -> 48 * 1024 * 1024
    durationSec <= 120 -> 80 * 1024 * 1024
    durationSec <= 180 -> 112 * 1024 * 1024
    else -> 144 * 1024 * 1024
}

class ServerStore(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val SERVER_NAME = stringPreferencesKey("server_name")
        val USER_ID = stringPreferencesKey("user_id")
        val USERNAME = stringPreferencesKey("username")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val DEVICE_ID = stringPreferencesKey("device_id")

        val PLAYER_ENGINE = stringPreferencesKey("player_engine")
        val USE_HW_DEC = booleanPreferencesKey("use_hw_dec")
        val CACHE_SIZE_MB = intPreferencesKey("cache_size_mb")
        val BUFFER_DURATION_SEC = intPreferencesKey("buffer_duration_sec")
        val SKIP_INTRO_OUTRO = booleanPreferencesKey("skip_intro_outro")
        val DEFAULT_INTRO_SEC = intPreferencesKey("default_intro_sec")
        val DEFAULT_OUTRO_SEC = intPreferencesKey("default_outro_sec")
        val SUB_SCALE = floatPreferencesKey("sub_scale")
        val DEFAULT_SUB_LANG = stringPreferencesKey("default_sub_lang")
        val DEFAULT_AUDIO_LANG = stringPreferencesKey("default_audio_lang")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
    }

    val recentSearchesFlow: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[Keys.RECENT_SEARCHES]
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }

    val sessionFlow: Flow<ServerSession?> = context.dataStore.data.map { prefs ->
        val url = prefs[Keys.SERVER_URL]
        val userId = prefs[Keys.USER_ID]
        val token = prefs[Keys.ACCESS_TOKEN]
        if (url.isNullOrBlank() || userId.isNullOrBlank() || token.isNullOrBlank()) {
            null
        } else {
            ServerSession(
                serverUrl = url,
                serverName = prefs[Keys.SERVER_NAME] ?: url,
                userId = userId,
                username = prefs[Keys.USERNAME] ?: "",
                accessToken = token,
                deviceId = prefs[Keys.DEVICE_ID] ?: "lumina-tv-default"
            )
        }
    }

    val playerPrefsFlow: Flow<PlayerPreferences> = context.dataStore.data.map { prefs ->
        PlayerPreferences(
            playerEngine = prefs[Keys.PLAYER_ENGINE] ?: "exo",
            useHwDec = prefs[Keys.USE_HW_DEC] ?: true,
            cacheSizeMb = prefs[Keys.CACHE_SIZE_MB] ?: 80,
            bufferDurationSec = prefs[Keys.BUFFER_DURATION_SEC] ?: 120,
            skipIntroOutroEnabled = prefs[Keys.SKIP_INTRO_OUTRO] ?: false,
            defaultIntroSec = prefs[Keys.DEFAULT_INTRO_SEC] ?: 90,
            defaultOutroSec = prefs[Keys.DEFAULT_OUTRO_SEC] ?: 90,
            subScale = prefs[Keys.SUB_SCALE] ?: 1.0f,
            defaultSubLang = prefs[Keys.DEFAULT_SUB_LANG] ?: "chi,zh,chs,sc,zho,cht,tc",
            defaultAudioLang = prefs[Keys.DEFAULT_AUDIO_LANG] ?: "jpn,ja,chi,zh"
        )
    }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.dataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return existing
        val created = "lumina-tv-${UUID.randomUUID().toString().take(8)}"
        context.dataStore.edit { it[Keys.DEVICE_ID] = created }
        return created
    }

    suspend fun saveSession(session: ServerSession) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = session.serverUrl
            prefs[Keys.SERVER_NAME] = session.serverName
            prefs[Keys.USER_ID] = session.userId
            prefs[Keys.USERNAME] = session.username
            prefs[Keys.ACCESS_TOKEN] = session.accessToken
            prefs[Keys.DEVICE_ID] = session.deviceId
        }
    }

    suspend fun clearSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.SERVER_URL)
            prefs.remove(Keys.SERVER_NAME)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.USERNAME)
            prefs.remove(Keys.ACCESS_TOKEN)
        }
    }

    suspend fun updatePlayerEngine(engine: String) {
        context.dataStore.edit { it[Keys.PLAYER_ENGINE] = if (engine == "mpv") "mpv" else "exo" }
    }

    suspend fun updateUseHwDec(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_HW_DEC] = enabled }
    }

    suspend fun updateCacheSizeMb(mb: Int) {
        context.dataStore.edit { it[Keys.CACHE_SIZE_MB] = mb.coerceIn(32, 160) }
    }

    suspend fun updateBufferDurationSec(sec: Int) {
        val clamped = sec.coerceIn(30, 300)
        val capMb = bufferTargetBytesForDuration(clamped) / (1024 * 1024)
        context.dataStore.edit {
            it[Keys.BUFFER_DURATION_SEC] = clamped
            it[Keys.CACHE_SIZE_MB] = capMb
        }
    }

    suspend fun updateSubScale(scale: Float) {
        context.dataStore.edit { it[Keys.SUB_SCALE] = scale.coerceIn(0.6f, 1.8f) }
    }

    suspend fun updateSkipIntroOutroEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SKIP_INTRO_OUTRO] = enabled }
    }

    suspend fun updateDefaultSkipDurations(introSec: Int, outroSec: Int) {
        context.dataStore.edit {
            it[Keys.DEFAULT_INTRO_SEC] = introSec.coerceIn(0, 240)
            it[Keys.DEFAULT_OUTRO_SEC] = outroSec.coerceIn(0, 240)
        }
    }

    suspend fun getSeriesSkipOverride(seriesId: String): Pair<Int?, Int?> {
        val prefs = context.dataStore.data.first()
        val intro = prefs[intPreferencesKey("series_intro_$seriesId")]
        val outro = prefs[intPreferencesKey("series_outro_$seriesId")]
        return intro to outro
    }

    suspend fun saveSeriesSkipOverride(seriesId: String, introSec: Int, outroSec: Int) {
        context.dataStore.edit {
            it[intPreferencesKey("series_intro_$seriesId")] = introSec.coerceIn(0, 240)
            it[intPreferencesKey("series_outro_$seriesId")] = outroSec.coerceIn(0, 240)
        }
    }

    suspend fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && !it.equals(trimmed, ignoreCase = true) }
                .orEmpty()
            prefs[Keys.RECENT_SEARCHES] = (listOf(trimmed) + current).take(8).joinToString("\n")
        }
    }

    suspend fun clearRecentSearches() {
        context.dataStore.edit { it.remove(Keys.RECENT_SEARCHES) }
    }
}
