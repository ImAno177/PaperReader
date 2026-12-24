package dev.paperreader.app

import android.content.Context
import android.os.LocaleList
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLocaleTest {
    @get:Rule(order = Int.MIN_VALUE)
    val detectLeaks = DetectLeaksAfterTestSuccess()

    @After
    fun followSystemLocale() {
        ApplicationProvider.getApplicationContext<Context>().setAppLanguage(null)
    }

    @Test
    fun chosenAppLanguageSelectsVietnameseResourcesAndPlurals() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setAppLanguage("vi") }
            scenario.recreate()
            scenario.onActivity { activity ->
                assertEquals("vi", activity.currentAppLanguageTag())
                assertEquals("vi", activity.resources.configuration.locales[0].language)
                assertEquals(
                    "1 bài báo đã lưu",
                    activity.resources.getQuantityString(R.plurals.saved_papers_count, 1, 1),
                )
                assertEquals(
                    "3 giờ trước",
                    activity.getString(
                        R.string.relative_time_ago,
                        activity.resources.getQuantityString(R.plurals.relative_time_hours, 3, 3),
                    ),
                )
            }
        }
    }

    @Test
    fun defaultChoiceFollowsTheSystemLocale() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setAppLanguage("vi") }
            scenario.recreate()
            scenario.onActivity { activity -> activity.setAppLanguage(null) }
            scenario.recreate()
            scenario.onActivity { activity ->
                assertNull(activity.currentAppLanguageTag())
                assertEquals(
                    LocaleList.getDefault()[0].language,
                    activity.resources.configuration.locales[0].language,
                )
            }
        }
    }

    @Test
    fun generatedLocaleConfigListsEnglishAndVietnamese() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tags = context.resources.supportedAppLanguageTags()
        assertTrue(tags.toString(), tags.containsAll(listOf("en-US", "vi")))
    }
}
