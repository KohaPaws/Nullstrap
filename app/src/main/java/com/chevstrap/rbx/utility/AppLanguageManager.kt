package com.chevstrap.rbx.utility

import android.content.Context
import android.content.res.Resources
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.chevstrap.rbx.App
import com.chevstrap.rbx.R
import java.util.Locale

object AppLanguageManager {
    data class Language(val tag: String, val labelId: Int)

    val languages = listOf(
        Language("auto", R.string.language_auto),
        Language("en", R.string.language_english),
        Language("pt-BR", R.string.language_portuguese_brazil),
        Language("es", R.string.language_spanish),
        Language("fr", R.string.language_french),
        Language("de", R.string.language_german)
    )

    fun label(context: Context, tag: String): String = context.getString(languages.firstOrNull { it.tag == tag }?.labelId ?: R.string.language_auto)

    fun apply(context: Context, selected: String = App.config.data.appLanguage) {
        val tag = if (selected == "auto") detectDefault() else languages.firstOrNull { it.tag == selected }?.tag ?: "en"
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    }

    private fun detectDefault(): String {
        val locale = Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()
        return when (locale.language.lowercase(Locale.ROOT)) {
            "pt" -> "pt-BR"
            "es" -> "es"
            "fr" -> "fr"
            "de" -> "de"
            "en" -> "en"
            else -> if (locale.country.uppercase(Locale.ROOT) in ENGLISH_COUNTRIES) "en" else "en"
        }
    }

    private val ENGLISH_COUNTRIES = setOf("US", "GB", "CA", "AU", "NZ", "IE", "ZA", "SG", "IN", "NG", "KE", "GH", "PH")
}
