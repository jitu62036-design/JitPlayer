package com.example

import android.app.Activity
import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppLanguage
import com.example.data.model.ThemeMode
import com.example.ui.theme.AuraPlayTheme
import com.example.util.LocaleManagerHelper
import com.example.util.findActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocaleSwitchingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun parseLanguageWithStatus_handlesValidTagsAndCorruptedValues() {
        // Default / blank
        assertEquals(
            LocaleManagerHelper.ParsedLanguage(AppLanguage.SYSTEM, needsRepair = false),
            LocaleManagerHelper.parseLanguageWithStatus(null)
        )
        assertEquals(
            LocaleManagerHelper.ParsedLanguage(AppLanguage.SYSTEM, needsRepair = false),
            LocaleManagerHelper.parseLanguageWithStatus("")
        )
        assertEquals(
            LocaleManagerHelper.ParsedLanguage(AppLanguage.SYSTEM, needsRepair = true),
            LocaleManagerHelper.parseLanguageWithStatus("   ")
        )

        // Exact & mixed-case enum names
        assertEquals(
            LocaleManagerHelper.ParsedLanguage(AppLanguage.ENGLISH, needsRepair = false),
            LocaleManagerHelper.parseLanguageWithStatus("ENGLISH")
        )
        assertEquals(
            LocaleManagerHelper.ParsedLanguage(AppLanguage.HINDI, needsRepair = false),
            LocaleManagerHelper.parseLanguageWithStatus("HINDI")
        )
        assertEquals(
            LocaleManagerHelper.ParsedLanguage(AppLanguage.HINDI, needsRepair = true),
            LocaleManagerHelper.parseLanguageWithStatus("  hindi ")
        )

        // BCP-47 tags
        assertEquals(
            LocaleManagerHelper.ParsedLanguage(AppLanguage.ENGLISH, needsRepair = true),
            LocaleManagerHelper.parseLanguageWithStatus("en-US")
        )
        assertEquals(
            LocaleManagerHelper.ParsedLanguage(AppLanguage.HINDI, needsRepair = true),
            LocaleManagerHelper.parseLanguageWithStatus("hi_IN")
        )

        // Corrupted / unsupported values safely recover to ENGLISH
        listOf("zz_INVALID", "fr-FR", "???", "12345", "null").forEach { bad ->
            val parsed = LocaleManagerHelper.parseLanguageWithStatus(bad)
            assertEquals("Expected English fallback for '$bad'", AppLanguage.ENGLISH, parsed.language)
            assertTrue("Expected needsRepair=true for '$bad'", parsed.needsRepair)
        }
    }

    @Test
    fun readSavedLanguage_repairsCorruptedValueWithoutClearingOtherPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences(LocaleManagerHelper.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(LocaleManagerHelper.KEY_LANGUAGE, "corrupt_locale_value")
            .putString("unrelated_user_key", "keep_me_safe")
            .commit()

        val recovered = LocaleManagerHelper.readSavedLanguage(context)
        assertEquals(AppLanguage.ENGLISH, recovered)
        assertEquals(AppLanguage.ENGLISH.name, prefs.getString(LocaleManagerHelper.KEY_LANGUAGE, null))
        assertEquals("keep_me_safe", prefs.getString("unrelated_user_key", null))
    }

    @Test
    fun createLocalizedContextData_alwaysPreservesHostingActivityAndResolvesStrings() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

        val (sysCtx, _, _) = LocaleManagerHelper.createLocalizedContextData(activity, AppLanguage.SYSTEM)
        assertSame(activity, sysCtx.findActivity())

        val (enCtx, enConfig, enLocale) = LocaleManagerHelper.createLocalizedContextData(activity, AppLanguage.ENGLISH)
        assertSame(activity, enCtx.findActivity())
        assertEquals("en", enLocale.language)
        assertEquals("en", LocaleManagerHelper.extractPrimaryLocale(enConfig)?.language)
        assertEquals("Settings", enCtx.getString(R.string.nav_settings))
        assertEquals("⏪ 2× Rewind", enCtx.getString(R.string.hold_rewind_2x))

        val (hiCtx, hiConfig, hiLocale) = LocaleManagerHelper.createLocalizedContextData(activity, AppLanguage.HINDI)
        assertSame(activity, hiCtx.findActivity())
        assertEquals("hi", hiLocale.language)
        assertEquals("hi", LocaleManagerHelper.extractPrimaryLocale(hiConfig)?.language)
        assertEquals("सेटिंग्स", hiCtx.getString(R.string.nav_settings))
        assertEquals("⏪ 2× पीछे", hiCtx.getString(R.string.hold_rewind_2x))
        assertEquals("⏩ 2× आगे", hiCtx.getString(R.string.hold_forward_2x))
        assertEquals("क्या नया है", hiCtx.getString(R.string.update_whats_new))
        assertEquals("इंस्टॉल करने के लिए नया संस्करण तैयार है", hiCtx.getString(R.string.update_dialog_subtitle))
        assertFalse(LocaleManagerHelper.isRtlLocale(hiLocale))
    }

    private class HindiOverriddenActivity : Activity() {
        override fun attachBaseContext(newBase: Context) {
            super.attachBaseContext(newBase)
            applyOverrideConfiguration(
                LocaleManagerHelper.buildLocaleOverrideConfiguration(AppLanguage.HINDI)
            )
        }
    }

    @Test
    fun createLocalizedContextData_switchesFromHindiOverrideBackToSystemDefault() {
        val previousDefault = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        try {
            val activity = Robolectric.buildActivity(HindiOverriddenActivity::class.java).create().get()
            assertEquals("सेटिंग्स", activity.getString(R.string.nav_settings))

            // Switching to SYSTEM in the same session must still recover to system language (English)
            val (sysCtx, _, sysLocale) = LocaleManagerHelper.createLocalizedContextData(activity, AppLanguage.SYSTEM)
            assertSame(activity, sysCtx.findActivity())
            assertEquals("en", sysLocale.language)
            assertEquals("Settings", sysCtx.getString(R.string.nav_settings))
        } finally {
            Locale.setDefault(previousDefault)
        }
    }

    @Test
    fun composeLiveLanguageSwitching_roundTripsRepeatedlyWithDynamicColor() {
        var currentLanguage by mutableStateOf(AppLanguage.ENGLISH)
        var resolvedActivityDuringCompose: Activity? = null

        composeRule.setContent {
            val baseContext = LocalContext.current
            val (localizedContext, localizedConfig, targetLocale) = remember(baseContext, currentLanguage) {
                LocaleManagerHelper.createLocalizedContextData(baseContext, currentLanguage)
            }
            val layoutDirection = if (LocaleManagerHelper.isRtlLocale(targetLocale)) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig,
                LocalLayoutDirection provides layoutDirection
            ) {
                resolvedActivityDuringCompose = LocalContext.current.findActivity()
                AuraPlayTheme(
                    themeMode = ThemeMode.AMOLED,
                    useDynamicColor = true
                ) {
                    Text(text = stringResource(R.string.nav_settings))
                }
            }
        }

        // ENGLISH -> HINDI -> SYSTEM -> HINDI -> ENGLISH
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertTrue(resolvedActivityDuringCompose != null)

        composeRule.runOnIdle { currentLanguage = AppLanguage.HINDI }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("सेटिंग्स").assertIsDisplayed()
        assertTrue(resolvedActivityDuringCompose != null)

        composeRule.runOnIdle { currentLanguage = AppLanguage.SYSTEM }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertTrue(resolvedActivityDuringCompose != null)

        composeRule.runOnIdle { currentLanguage = AppLanguage.HINDI }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("सेटिंग्स").assertIsDisplayed()
        assertTrue(resolvedActivityDuringCompose != null)

        composeRule.runOnIdle { currentLanguage = AppLanguage.ENGLISH }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertTrue(resolvedActivityDuringCompose != null)
    }

    @Test
    fun mainActivity_coldStartsCleanlyWithHindiAndWithCorruptedSavedLocale() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Case 1: Saved valid HINDI
        LocaleManagerHelper.saveLanguage(context, AppLanguage.HINDI)
        val hindiActivity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertEquals("सेटिंग्स", hindiActivity.getString(R.string.nav_settings))
        assertEquals("hi", LocaleManagerHelper.extractPrimaryLocale(hindiActivity.resources.configuration)?.language)

        // Case 2: Corrupted saved value recovers automatically to ENGLISH without crashing
        val prefs = context.getSharedPreferences(LocaleManagerHelper.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(LocaleManagerHelper.KEY_LANGUAGE, "???invalid???").commit()
        val recoveredActivity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertEquals("Settings", recoveredActivity.getString(R.string.nav_settings))
        assertEquals(AppLanguage.ENGLISH.name, prefs.getString(LocaleManagerHelper.KEY_LANGUAGE, null))

        // Restore default cleanly
        LocaleManagerHelper.saveLanguage(context, AppLanguage.SYSTEM)
    }
}
