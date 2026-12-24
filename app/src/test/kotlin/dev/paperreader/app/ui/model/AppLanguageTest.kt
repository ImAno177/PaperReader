package dev.paperreader.app.ui.model

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun `default comes first and languages sort by their own names`() {
        val options = appLanguageOptions(
            supportedTags = listOf("vi", "en-US"),
            currentLocale = Locale.ENGLISH,
            defaultTitle = "Default",
            defaultSubtitle = "Follow the system language",
        )

        assertEquals(listOf(null, "en-US", "vi"), options.map { it.tag })
        assertEquals(AppLanguageOption(null, "Default", "Follow the system language"), options.first())
        assertEquals(AppLanguageOption("en-US", "English (United States)", "English (United States)"), options[1])
        assertEquals(AppLanguageOption("vi", "Tiếng Việt", "Vietnamese"), options[2])
    }

    @Test
    fun `subtitles name each language in the current language`() {
        val options = appLanguageOptions(
            supportedTags = listOf("en-US", "vi"),
            currentLocale = Locale.forLanguageTag("vi"),
            defaultTitle = "Mặc định",
            defaultSubtitle = "Theo ngôn ngữ hệ thống",
        )

        assertEquals("Tiếng Anh (Hoa Kỳ)", options[1].subtitle)
        assertEquals("Tiếng Việt", options[2].subtitle)
    }

    @Test
    fun `summary names the chosen language or the default`() {
        assertEquals("Tiếng Việt", appLanguageSummary(selectedTag = "vi", defaultTitle = "Default"))
        assertEquals("Default", appLanguageSummary(selectedTag = null, defaultTitle = "Default"))
    }
}
