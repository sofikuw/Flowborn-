package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.ApiProvider
import com.example.domain.model.NovelReaderTheme
import com.example.domain.model.ReaderMode
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "flowborn_settings")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.FLOWBORN_DARK,
    val accentPreset: AccentPreset = AccentPreset.MINT,
    val useDynamicColor: Boolean = false,
    val readerMode: ReaderMode = ReaderMode.WEBTOON,
    val dataSaver: Boolean = true,
    val preferredLanguage: String = "en",
    val disabledSources: Set<String> = emptySet(),
    val preferredProvider: ApiProvider = ApiProvider.ANILIST,
    val activeProvider: ApiProvider = ApiProvider.ANILIST,
    val autoFallbackEnabled: Boolean = true,
    val autoTrackerSync: Boolean = true,
    val lastTrackerSyncMs: Long = 0L,
    val novelFontSizeSp: Float = 17f,
    val novelSerif: Boolean = true,
    val novelTheme: NovelReaderTheme = NovelReaderTheme.DARK,
)

class SettingsPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val READER_MODE = stringPreferencesKey("reader_mode")
        val DATA_SAVER = booleanPreferencesKey("data_saver")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val DISABLED_SOURCES = stringSetPreferencesKey("disabled_sources")
        val PREFERRED_PROVIDER = stringPreferencesKey("preferred_api_provider")
        val ACTIVE_PROVIDER = stringPreferencesKey("active_api_provider")
        val AUTO_FALLBACK = booleanPreferencesKey("auto_fallback_enabled")
        val AUTO_TRACKER_SYNC = booleanPreferencesKey("auto_tracker_sync")
        val LAST_TRACKER_SYNC_MS = longPreferencesKey("last_tracker_sync_ms")
        val NOVEL_FONT_SIZE = floatPreferencesKey("novel_font_size_sp")
        val NOVEL_SERIF = booleanPreferencesKey("novel_serif")
        val NOVEL_THEME = stringPreferencesKey("novel_reader_theme")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.key == prefs[Keys.THEME_MODE] }
                ?: ThemeMode.FLOWBORN_DARK,
            accentPreset = AccentPreset.entries.firstOrNull { it.key == prefs[Keys.ACCENT_PRESET] }
                ?: AccentPreset.MINT,
            useDynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            readerMode = ReaderMode.fromKey(prefs[Keys.READER_MODE]),
            dataSaver = prefs[Keys.DATA_SAVER] ?: true,
            preferredLanguage = prefs[Keys.PREFERRED_LANGUAGE] ?: "en",
            disabledSources = prefs[Keys.DISABLED_SOURCES] ?: emptySet(),
            preferredProvider = ApiProvider.fromId(prefs[Keys.PREFERRED_PROVIDER]),
            activeProvider = ApiProvider.fromId(prefs[Keys.ACTIVE_PROVIDER] ?: prefs[Keys.PREFERRED_PROVIDER]),
            autoFallbackEnabled = prefs[Keys.AUTO_FALLBACK] ?: true,
            autoTrackerSync = prefs[Keys.AUTO_TRACKER_SYNC] ?: true,
            lastTrackerSyncMs = prefs[Keys.LAST_TRACKER_SYNC_MS] ?: 0L,
            novelFontSizeSp = (prefs[Keys.NOVEL_FONT_SIZE] ?: 17f).coerceIn(13f, 26f),
            novelSerif = prefs[Keys.NOVEL_SERIF] ?: true,
            novelTheme = NovelReaderTheme.fromKey(prefs[Keys.NOVEL_THEME]),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.dataStore.edit { it[Keys.ACCENT_PRESET] = preset.key }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setReaderMode(mode: ReaderMode) {
        context.dataStore.edit { it[Keys.READER_MODE] = mode.key }
    }

    suspend fun setDataSaver(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DATA_SAVER] = enabled }
    }

    suspend fun setPreferredLanguage(lang: String) {
        context.dataStore.edit { it[Keys.PREFERRED_LANGUAGE] = lang }
    }

    suspend fun setPreferredProvider(provider: ApiProvider) {
        context.dataStore.edit { it[Keys.PREFERRED_PROVIDER] = provider.id }
    }

    suspend fun setActiveProvider(provider: ApiProvider) {
        context.dataStore.edit { it[Keys.ACTIVE_PROVIDER] = provider.id }
    }

    suspend fun setAutoFallbackEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_FALLBACK] = enabled }
    }

    suspend fun setAutoTrackerSync(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_TRACKER_SYNC] = enabled }
    }

    suspend fun setLastTrackerSyncMs(timestampMs: Long) {
        context.dataStore.edit { it[Keys.LAST_TRACKER_SYNC_MS] = timestampMs }
    }

    suspend fun setNovelFontSize(sizeSp: Float) {
        context.dataStore.edit { it[Keys.NOVEL_FONT_SIZE] = sizeSp.coerceIn(13f, 26f) }
    }

    suspend fun setNovelSerif(serif: Boolean) {
        context.dataStore.edit { it[Keys.NOVEL_SERIF] = serif }
    }

    suspend fun setNovelTheme(theme: NovelReaderTheme) {
        context.dataStore.edit { it[Keys.NOVEL_THEME] = theme.key }
    }

    suspend fun toggleSource(sourceId: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.DISABLED_SOURCES] ?: emptySet()
            prefs[Keys.DISABLED_SOURCES] = if (enabled) current - sourceId else current + sourceId
        }
    }
}
