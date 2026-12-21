package com.example.util

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.text.TextUtils
import android.util.LayoutDirection
import android.util.Log
import com.example.data.model.AppLanguage
import java.util.Locale

/**
 * Centralized, crash-safe locale management for JitPlay across all supported Android versions
 * (including Android 12 / API 31+).
 *
 * Key safety guarantees:
 * 1. Never replaces Compose [androidx.compose.ui.platform.LocalContext] with a detached
 *    non-Activity `ContextImpl` returned directly by `createConfigurationContext`. Instead,
 *    always wraps the hosting [Context] in [LocalizedResourcesContextWrapper] so `findActivity()`,
 *    `getSystemService()`, `startActivity()`, and visual window services remain bound to `MainActivity`.
 * 2. Never calls `activity.recreate()` during language switches (preventing restart loops and
 *    interrupted audio/video playback).
 * 3. Validates and auto-repairs invalid/unsupported/corrupted saved language values without
 *    clearing app data or other user preferences.
 */
object LocaleManagerHelper {

    private const val TAG = "LocaleManagerHelper"
    internal const val PREFS_NAME = "jitplay_locale_prefs"
    internal const val KEY_LANGUAGE = "language"

    data class ParsedLanguage(
        val language: AppLanguage,
        val needsRepair: Boolean
    )

    /**
     * Parses a persisted language value safely.
     * - `null` or blank -> [AppLanguage.SYSTEM] (no repair needed unless malformed whitespace).
     * - Valid enum name (case-insensitive) -> matching [AppLanguage].
     * - Supported BCP-47 tag (`en`, `en-US`, `hi`, `hi-IN`, etc.) -> matching [AppLanguage]
     *   and marked `needsRepair = true` to canonicalize to the enum name.
     * - Any unrecognized/unsupported/corrupted value -> falls back safely to [AppLanguage.ENGLISH]
     *   with `needsRepair = true` so startup recovers automatically without clearing app data.
     */
    fun parseLanguageWithStatus(raw: String?): ParsedLanguage {
        if (raw == null) {
            return ParsedLanguage(AppLanguage.SYSTEM, needsRepair = false)
        }
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ParsedLanguage(AppLanguage.SYSTEM, needsRepair = raw.isNotEmpty())
        }

        // Exact or case-insensitive enum name match
        val enumMatch = AppLanguage.entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
        if (enumMatch != null) {
            return ParsedLanguage(enumMatch, needsRepair = raw != enumMatch.name)
        }

        // BCP-47 language tag fallback (handles underscores and region suffixes)
        val normalizedTag = trimmed.replace('_', '-').lowercase(Locale.ROOT)
        val primarySubtag = normalizedTag.substringBefore('-')
        return when (primarySubtag) {
            "en" -> ParsedLanguage(AppLanguage.ENGLISH, needsRepair = true)
            "hi" -> ParsedLanguage(AppLanguage.HINDI, needsRepair = true)
            else -> ParsedLanguage(AppLanguage.ENGLISH, needsRepair = true)
        }
    }

    fun parseLanguage(raw: String?): AppLanguage = parseLanguageWithStatus(raw).language

    /**
     * Reads the synchronous mirror preference used by `MainActivity.attachBaseContext`.
     * Automatically repairs invalid/corrupted stored values in-place without touching other data.
     */
    fun readSavedLanguage(context: Context): AppLanguage {
        return runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_LANGUAGE, null)
            val parsed = parseLanguageWithStatus(raw)
            if (parsed.needsRepair) {
                prefs.edit().putString(KEY_LANGUAGE, parsed.language.name).apply()
                Log.w(TAG, "Recovered invalid saved locale '$raw' -> ${parsed.language.name}")
            }
            parsed.language
        }.getOrElse { err ->
            Log.w(TAG, "Failed to read saved locale preference; falling back to SYSTEM", err)
            AppLanguage.SYSTEM
        }
    }

    /**
     * Persists the validated language to the synchronous mirror preference used on cold startup.
     */
    fun saveLanguage(context: Context, language: AppLanguage) {
        runCatching {
            val safeLanguage = if (language in AppLanguage.entries) language else AppLanguage.ENGLISH
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE, safeLanguage.name)
                .apply()
        }.onFailure { err ->
            Log.w(TAG, "Failed to save locale preference '$language'", err)
        }
    }

    /**
     * Resolves a concrete, validated [Locale] for the given [AppLanguage].
     * Falls back safely to [Locale.ENGLISH] on any invalid tag or runtime error.
     */
    fun resolveLocale(language: AppLanguage, systemConfiguration: Configuration? = null): Locale {
        return runCatching {
            when (language) {
                AppLanguage.SYSTEM -> {
                    val sysConfig = systemConfiguration ?: runCatching {
                        Resources.getSystem().configuration
                    }.getOrNull()
                    extractPrimaryLocale(sysConfig) ?: Locale.getDefault()
                }
                AppLanguage.ENGLISH -> Locale.ENGLISH
                AppLanguage.HINDI -> {
                    val tagLocale = Locale.forLanguageTag(language.tag)
                    if (tagLocale.language.isNullOrBlank()) Locale.ENGLISH else tagLocale
                }
            }
        }.getOrElse { err ->
            Log.w(TAG, "Failed to resolve locale for $language; falling back to English", err)
            Locale.ENGLISH
        }
    }

    /**
     * Builds a new [Configuration] preserving display metrics, orientation, font scale, and UI mode
     * from [baseConfig] while overriding the locale cleanly across API levels.
     */
    fun buildLocalizedConfiguration(
        baseConfig: Configuration,
        language: AppLanguage,
        systemConfiguration: Configuration? = null
    ): Configuration {
        val targetLocale = resolveLocale(language, systemConfiguration)
        return runCatching {
            Configuration(baseConfig).apply {
                setLocale(targetLocale)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    setLocales(LocaleList(targetLocale))
                }
                setLayoutDirection(targetLocale)
            }
        }.getOrElse { err ->
            Log.w(TAG, "Failed to build localized configuration for $targetLocale; falling back to English", err)
            runCatching {
                Configuration(baseConfig).apply {
                    setLocale(Locale.ENGLISH)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        setLocales(LocaleList(Locale.ENGLISH))
                    }
                    setLayoutDirection(Locale.ENGLISH)
                }
            }.getOrDefault(baseConfig)
        }
    }

    /**
     * Builds a minimal delta [Configuration] containing only locale and layout direction,
     * safe for `Activity.applyOverrideConfiguration()` without freezing density, screen size,
     * orientation, or UI mode on Android 12+ / foldables / multi-window.
     */
    fun buildLocaleOverrideConfiguration(language: AppLanguage): Configuration {
        val targetLocale = resolveLocale(language)
        return runCatching {
            Configuration().apply {
                setLocale(targetLocale)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    setLocales(LocaleList(targetLocale))
                }
                setLayoutDirection(targetLocale)
            }
        }.getOrElse {
            Configuration().apply {
                setLocale(Locale.ENGLISH)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    setLocales(LocaleList(Locale.ENGLISH))
                }
                setLayoutDirection(Locale.ENGLISH)
            }
        }
    }

    /**
     * Creates a Compose-safe localized [Context] that ALWAYS keeps [base] in its [ContextWrapper]
     * chain so `findActivity()`, `getSystemService()`, `startActivity()`, and Android 12+ visual
     * window services continue to resolve to the real hosting `Activity`.
     *
     * Returns `(localizedContext, localizedConfiguration, targetLocale)`.
     */
    fun createLocalizedContextData(
        base: Context,
        language: AppLanguage
    ): Triple<Context, Configuration, Locale> {
        val systemConfig = runCatching {
            base.applicationContext?.resources?.configuration ?: Resources.getSystem().configuration
        }.getOrElse {
            runCatching { Resources.getSystem().configuration }.getOrNull()
        }
        val baseConfig = base.resources.configuration
        val targetLocale = resolveLocale(language, systemConfig)
        val localizedConfig = buildLocalizedConfiguration(baseConfig, language, systemConfig)

        val currentLocale = extractPrimaryLocale(baseConfig)
        if (localesMatch(currentLocale, targetLocale)) {
            return Triple(base, localizedConfig, targetLocale)
        }

        val wrappedContext = runCatching {
            val configContext = base.createConfigurationContext(localizedConfig)
            LocalizedResourcesContextWrapper(base, configContext.resources)
        }.getOrElse { err ->
            Log.w(TAG, "Localized resources creation failed for $language; falling back to English", err)
            runCatching {
                val englishConfig = buildLocalizedConfiguration(baseConfig, AppLanguage.ENGLISH, systemConfig)
                val englishContext = base.createConfigurationContext(englishConfig)
                LocalizedResourcesContextWrapper(base, englishContext.resources)
            }.getOrDefault(base)
        }

        return Triple(wrappedContext, localizedConfig, targetLocale)
    }

    /**
     * Convenience wrapper returning just the Activity-preserving localized [Context].
     */
    fun createLocalizedContext(base: Context, language: AppLanguage): Context {
        return createLocalizedContextData(base, language).first
    }

    /**
     * Returns `true` if the locale uses right-to-left layout direction.
     */
    fun isRtlLocale(locale: Locale): Boolean {
        return runCatching {
            TextUtils.getLayoutDirectionFromLocale(locale) == LayoutDirection.RTL
        }.getOrDefault(false)
    }

    /**
     * Extracts the primary locale from a [Configuration] safely on all API levels.
     */
    fun extractPrimaryLocale(config: Configuration?): Locale? {
        if (config == null) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val list = config.locales
                if (!list.isEmpty) list[0] else null
            } else {
                @Suppress("DEPRECATION")
                config.locale
            }
        }.getOrNull()
    }

    private fun localesMatch(a: Locale?, b: Locale?): Boolean {
        if (a == null || b == null) return false
        return a.language.equals(b.language, ignoreCase = true) &&
            (a.country.isEmpty() || b.country.isEmpty() || a.country.equals(b.country, ignoreCase = true))
    }

    /**
     * Wraps an existing [Activity] (or [Context]) to override ONLY [getResources] while preserving
     * full delegation of `getBaseContext()`, `getSystemService()`, `startActivity()`, and
     * `findActivity()` back to the original hosting [Context].
     */
    class LocalizedResourcesContextWrapper(
        base: Context,
        private val localizedResources: Resources
    ) : ContextWrapper(base) {

        override fun getResources(): Resources = localizedResources
    }
}
