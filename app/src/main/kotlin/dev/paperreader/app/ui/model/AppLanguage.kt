package dev.paperreader.app.ui.model

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
data class AppLanguageOption(
    val tag: String?,
    val title: String,
    val subtitle: String,
)

fun appLanguageOptions(
    supportedTags: List<String>,
    currentLocale: Locale,
    defaultTitle: String,
    defaultSubtitle: String,
): List<AppLanguageOption> {
    val languages = supportedTags
        .map { tag ->
            val locale = Locale.forLanguageTag(tag)
            AppLanguageOption(
                tag = tag,
                title = locale.getDisplayName(locale),
                subtitle = locale.getDisplayName(currentLocale),
            )
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { option -> option.title })
    return listOf(AppLanguageOption(tag = null, title = defaultTitle, subtitle = defaultSubtitle)) + languages
}

fun appLanguageSummary(selectedTag: String?, defaultTitle: String): String =
    selectedTag?.let { tag ->
        val locale = Locale.forLanguageTag(tag)
        locale.getDisplayName(locale)
    } ?: defaultTitle
