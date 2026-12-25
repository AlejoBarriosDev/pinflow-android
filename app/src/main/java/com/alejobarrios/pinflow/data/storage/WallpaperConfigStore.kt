package com.alejobarrios.pinflow.data.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.alejobarrios.pinflow.domain.contract.WallpaperConfigRepository
import com.alejobarrios.pinflow.domain.model.ActiveWallpaperConfig
import com.alejobarrios.pinflow.domain.model.AppPreferences
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WallpaperConfigStore @JvmOverloads constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
) : WallpaperConfigRepository {

    override val activeConfigFlow: Flow<ActiveWallpaperConfig> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { preferences -> decodeActiveConfig(preferences[KEY_ACTIVE_CONFIG]) }
            .distinctUntilChanged()

    override val appPreferencesFlow: Flow<AppPreferences> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { preferences -> decodeAppPreferences(preferences[KEY_APP_PREFERENCES]) }
            .distinctUntilChanged()

    override suspend fun updateActiveConfig(config: ActiveWallpaperConfig) {
        val sanitized = config.copy(
            playbackSettings = sanitizePlaybackSettings(config.playbackSettings),
            updatedAtEpochMs = if (config.updatedAtEpochMs > 0L) {
                config.updatedAtEpochMs
            } else {
                System.currentTimeMillis()
            },
        )
        dataStore.edit { preferences ->
            preferences[KEY_ACTIVE_CONFIG] = json.encodeToString(sanitized)
        }
    }

    override suspend fun updateActiveConfigAtomically(
        transform: (ActiveWallpaperConfig) -> ActiveWallpaperConfig,
    ) {
        dataStore.edit { preferences ->
            val current = decodeActiveConfig(preferences[KEY_ACTIVE_CONFIG])
            val transformed = transform(current)
            val sanitized = transformed.copy(
                playbackSettings = sanitizePlaybackSettings(transformed.playbackSettings),
                updatedAtEpochMs = if (transformed.updatedAtEpochMs > 0L) {
                    transformed.updatedAtEpochMs
                } else {
                    System.currentTimeMillis()
                },
            )
            preferences[KEY_ACTIVE_CONFIG] = json.encodeToString(sanitized)
        }
    }

    override suspend fun updatePlaybackSettings(transform: (PlaybackSettings) -> PlaybackSettings) {
        dataStore.edit { preferences ->
            val current = decodeActiveConfig(preferences[KEY_ACTIVE_CONFIG])
            val updatedPlayback = sanitizePlaybackSettings(transform(current.playbackSettings))
            val updatedConfig = current.copy(
                playbackSettings = updatedPlayback,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            preferences[KEY_ACTIVE_CONFIG] = json.encodeToString(updatedConfig)
        }
    }

    override suspend fun updateAppPreferences(transform: (AppPreferences) -> AppPreferences) {
        dataStore.edit { preferences ->
            val current = decodeAppPreferences(preferences[KEY_APP_PREFERENCES])
            val transformed = transform(current)
            val updated = transformed.copy(
                defaultPlaybackSettings = sanitizePlaybackSettings(transformed.defaultPlaybackSettings),
            )
            preferences[KEY_APP_PREFERENCES] = json.encodeToString(updated)
        }
    }

    private fun decodeActiveConfig(raw: String?): ActiveWallpaperConfig {
        if (raw.isNullOrBlank()) return ActiveWallpaperConfig()
        return try {
            val decoded = json.decodeFromString<ActiveWallpaperConfig>(raw)
            decoded.copy(playbackSettings = sanitizePlaybackSettings(decoded.playbackSettings))
        } catch (_: SerializationException) {
            ActiveWallpaperConfig()
        } catch (_: IllegalArgumentException) {
            ActiveWallpaperConfig()
        }
    }

    private fun decodeAppPreferences(raw: String?): AppPreferences {
        if (raw.isNullOrBlank()) return AppPreferences()
        return try {
            val decoded = json.decodeFromString<AppPreferences>(raw)
            decoded.copy(
                defaultPlaybackSettings = sanitizePlaybackSettings(decoded.defaultPlaybackSettings),
            )
        } catch (_: SerializationException) {
            AppPreferences()
        } catch (_: IllegalArgumentException) {
            AppPreferences()
        }
    }

    private fun sanitizePlaybackSettings(settings: PlaybackSettings): PlaybackSettings {
        val rawSpeed = settings.playbackSpeed
        val safeSpeed = PlaybackSettings.clampSpeed(rawSpeed)
        return if (safeSpeed == rawSpeed) settings else settings.copy(playbackSpeed = safeSpeed)
    }

    companion object {
        val KEY_ACTIVE_CONFIG = stringPreferencesKey("active_wallpaper_config_json")
        val KEY_APP_PREFERENCES = stringPreferencesKey("app_preferences_json")
        const val DATASTORE_NAME: String = "pinflow_preferences"
    }
}
