package com.lidesheng.hyperlyric.common.enhancement

import com.lidesheng.hyperlyric.common.RootConstants

import android.content.SharedPreferences
import java.util.Locale

object AiTranslationLanguageSettings {
    fun getSkipLanguages(prefs: SharedPreferences): Set<String> {
        val storedLanguages = runCatching {
            prefs.getStringSet(
                RootConstants.KEY_HOOK_AI_TRANS_SKIP_LANGUAGES,
                RootConstants.DEFAULT_HOOK_AI_TRANS_SKIP_LANGUAGES
            )
        }.getOrNull().orEmpty()

        val normalizedLanguages = storedLanguages
            .mapNotNullTo(linkedSetOf(), ::normalizeLanguageCode)
        val enabled = prefs.getBoolean(
            RootConstants.KEY_HOOK_AI_TRANS_SKIP_LANGUAGES_ENABLED,
            false
        )
        return if (enabled) normalizedLanguages else emptySet()
    }

    private fun normalizeLanguageCode(languageCode: String): String? {
        val normalized = Locale.forLanguageTag(languageCode.trim().replace('_', '-'))
            .language
            .lowercase(Locale.ROOT)
        return normalized.takeIf { it.isNotBlank() }
    }
}
