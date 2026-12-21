package com.example.data.prefs

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AccentPreset
import com.example.data.model.AppLanguage
import com.example.data.model.DecoderMode
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.ThemeMode
import com.example.util.LocaleManagerHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.auraDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "auraplay_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler(
        produceNewData = {
            Log.w("UserPrefs", "Recovered corrupted DataStore file with empty preferences")
            emptyPreferences()
        }
    )
)

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.AMOLED,
    val accentPreset: AccentPreset = AccentPreset.CYAN,
    val useDynamicColor: Boolean = false,
    val dynamicArtworkColors: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val defaultDecoder: DecoderMode = DecoderMode.HW_PLUS,
    val resumePlayback: Boolean = true,
    val backgroundPlayback: Boolean = true,
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val eqEnabled: Boolean = false,
    val eqPreset: String = "Flat",
    val bassBoost: Int = 0,
    val virtualizer: Int = 0,
    val hasVaultPin: Boolean = false,
    val githubRepo: String = "",
    val lastUpdateCheckMs: Long = 0L,
    val dismissedUpdateTag: String = "",
    val lastNotifiedUpdateTag: String = "",
    val hasPromptedMediaPermission: Boolean = false
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DYNAMIC_ARTWORK_COLORS = booleanPreferencesKey("dynamic_artwork_colors")
        val LANGUAGE = stringPreferencesKey("language")
        val DECODER_MODE = stringPreferencesKey("decoder_mode")
        val RESUME_PLAYBACK = booleanPreferencesKey("resume_playback")
        val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
        val SUBTITLE_FONT_SIZE = floatPreferencesKey("subtitle_font_size")
        val SUBTITLE_TEXT_COLOR = longPreferencesKey("subtitle_text_color")
        val SUBTITLE_BG_OPACITY = floatPreferencesKey("subtitle_bg_opacity")
        val SUBTITLE_EDGE_STYLE = stringPreferencesKey("subtitle_edge_style")
        val SUBTITLE_SYNC_OFFSET = longPreferencesKey("subtitle_sync_offset")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val BASS_BOOST = intPreferencesKey("bass_boost")
        val VIRTUALIZER = intPreferencesKey("virtualizer")
        val VAULT_PIN_HASH = stringPreferencesKey("vault_pin_hash")
        val VAULT_PIN_SALT = stringPreferencesKey("vault_pin_salt")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val DISMISSED_UPDATE_TAG = stringPreferencesKey("dismissed_update_tag")
        val LAST_NOTIFIED_UPDATE_TAG = stringPreferencesKey("last_notified_update_tag")
        val HAS_PROMPTED_MEDIA_PERMISSION = booleanPreferencesKey("has_prompted_media_permission")
    }

    private val safeDataFlow: Flow<Preferences> = context.auraDataStore.data.catch { err ->
        if (err is IOException) {
            Log.w("UserPrefs", "Failed reading preferences DataStore; emitting defaults", err)
            emit(emptyPreferences())
        } else {
            throw err
        }
    }

    val settingsFlow: Flow<UserSettings> = safeDataFlow.map { prefs ->
        UserSettings(
            themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.AMOLED.name) }
                .getOrDefault(ThemeMode.AMOLED),
            accentPreset = runCatching { AccentPreset.valueOf(prefs[Keys.ACCENT_PRESET] ?: AccentPreset.CYAN.name) }
                .getOrDefault(AccentPreset.CYAN),
            useDynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            dynamicArtworkColors = prefs[Keys.DYNAMIC_ARTWORK_COLORS] ?: true,
            language = LocaleManagerHelper.parseLanguage(prefs[Keys.LANGUAGE]),
            defaultDecoder = runCatching { DecoderMode.valueOf(prefs[Keys.DECODER_MODE] ?: DecoderMode.HW_PLUS.name) }
                .getOrDefault(DecoderMode.HW_PLUS),
            resumePlayback = prefs[Keys.RESUME_PLAYBACK] ?: true,
            backgroundPlayback = prefs[Keys.BACKGROUND_PLAYBACK] ?: true,
            subtitleStyle = SubtitleStyleConfig(
                fontSizeSp = prefs[Keys.SUBTITLE_FONT_SIZE] ?: 18f,
                textColorArgb = prefs[Keys.SUBTITLE_TEXT_COLOR] ?: 0xFFFFFFFF,
                backgroundOpacity = prefs[Keys.SUBTITLE_BG_OPACITY] ?: 0.65f,
                edgeStyle = runCatching {
                    SubtitleEdgeStyle.valueOf(prefs[Keys.SUBTITLE_EDGE_STYLE] ?: SubtitleEdgeStyle.DROP_SHADOW.name)
                }.getOrDefault(SubtitleEdgeStyle.DROP_SHADOW),
                syncOffsetMs = prefs[Keys.SUBTITLE_SYNC_OFFSET] ?: 0L
            ),
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: false,
            eqPreset = prefs[Keys.EQ_PRESET] ?: "Flat",
            bassBoost = prefs[Keys.BASS_BOOST] ?: 0,
            virtualizer = prefs[Keys.VIRTUALIZER] ?: 0,
            hasVaultPin = !prefs[Keys.VAULT_PIN_HASH].isNullOrBlank(),
            githubRepo = prefs[Keys.GITHUB_REPO] ?: "",
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            dismissedUpdateTag = prefs[Keys.DISMISSED_UPDATE_TAG] ?: "",
            lastNotifiedUpdateTag = prefs[Keys.LAST_NOTIFIED_UPDATE_TAG] ?: "",
            hasPromptedMediaPermission = prefs[Keys.HAS_PROMPTED_MEDIA_PERMISSION] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.auraDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.auraDataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setDynamicArtworkColors(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.DYNAMIC_ARTWORK_COLORS] = enabled }
    }

    suspend fun setLanguage(language: AppLanguage) {
        val safeLanguage = if (language in AppLanguage.entries) language else AppLanguage.ENGLISH
        LocaleManagerHelper.saveLanguage(context, safeLanguage)
        runCatching {
            context.auraDataStore.edit { it[Keys.LANGUAGE] = safeLanguage.name }
        }.onFailure { err ->
            Log.w("UserPrefs", "Failed persisting language '$safeLanguage' to DataStore", err)
        }
    }

    /**
     * Validates the stored DataStore language preference on startup and auto-repairs any
     * invalid/unsupported/corrupted value to [AppLanguage.ENGLISH] without clearing other data.
     * Also keeps the synchronous cold-start mirror preference in sync.
     */
    suspend fun repairLanguageIfInvalid() {
        runCatching {
            val prefs = safeDataFlow.first()
            val raw = prefs[Keys.LANGUAGE]
            val parsed = LocaleManagerHelper.parseLanguageWithStatus(raw)
            if (parsed.needsRepair) {
                context.auraDataStore.edit { it[Keys.LANGUAGE] = parsed.language.name }
                Log.w("UserPrefs", "Repaired invalid DataStore language '$raw' -> ${parsed.language.name}")
            }
            LocaleManagerHelper.saveLanguage(context, parsed.language)
        }.onFailure { err ->
            Log.w("UserPrefs", "Skipped language preference repair due to storage error", err)
        }
    }

    suspend fun setDefaultDecoder(mode: DecoderMode) {
        context.auraDataStore.edit { it[Keys.DECODER_MODE] = mode.name }
    }

    suspend fun setResumePlayback(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.RESUME_PLAYBACK] = enabled }
    }

    suspend fun setBackgroundPlayback(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.BACKGROUND_PLAYBACK] = enabled }
    }

    suspend fun updateSubtitleStyle(config: SubtitleStyleConfig) {
        context.auraDataStore.edit {
            it[Keys.SUBTITLE_FONT_SIZE] = config.fontSizeSp
            it[Keys.SUBTITLE_TEXT_COLOR] = config.textColorArgb
            it[Keys.SUBTITLE_BG_OPACITY] = config.backgroundOpacity
            it[Keys.SUBTITLE_EDGE_STYLE] = config.edgeStyle.name
            it[Keys.SUBTITLE_SYNC_OFFSET] = config.syncOffsetMs
        }
    }

    suspend fun updateAudioFx(enabled: Boolean, preset: String, bassBoost: Int, virtualizer: Int) {
        context.auraDataStore.edit {
            it[Keys.EQ_ENABLED] = enabled
            it[Keys.EQ_PRESET] = preset
            it[Keys.BASS_BOOST] = bassBoost
            it[Keys.VIRTUALIZER] = virtualizer
        }
    }

    suspend fun saveVaultPinHash(hashBase64: String, saltBase64: String) {
        context.auraDataStore.edit {
            it[Keys.VAULT_PIN_HASH] = hashBase64
            it[Keys.VAULT_PIN_SALT] = saltBase64
        }
    }

    suspend fun getVaultPinCredentials(): Pair<String, String>? {
        val prefs = safeDataFlow.first()
        val hash = prefs[Keys.VAULT_PIN_HASH] ?: return null
        val salt = prefs[Keys.VAULT_PIN_SALT] ?: return null
        return hash to salt
    }

    suspend fun setGithubRepo(repo: String) {
        context.auraDataStore.edit { it[Keys.GITHUB_REPO] = repo.trim() }
    }

    suspend fun setLastUpdateCheckMs(timestampMs: Long) {
        context.auraDataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setDismissedUpdateTag(tag: String) {
        context.auraDataStore.edit { it[Keys.DISMISSED_UPDATE_TAG] = tag }
    }

    suspend fun setLastNotifiedUpdateTag(tag: String) {
        context.auraDataStore.edit { it[Keys.LAST_NOTIFIED_UPDATE_TAG] = tag }
    }

    suspend fun setHasPromptedMediaPermission(prompted: Boolean) {
        context.auraDataStore.edit { it[Keys.HAS_PROMPTED_MEDIA_PERMISSION] = prompted }
    }
}
