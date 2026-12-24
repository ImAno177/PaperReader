package dev.paperreader.app

import android.content.Context
import android.content.res.Resources
import android.os.LocaleList
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
        useAppLanguage("vi", expectedLanguage = "vi")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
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
        useAppLanguage("vi", expectedLanguage = "vi")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals("vi", activity.resources.configuration.locales[0].language)
            }
        }
        useAppLanguage(null, expectedLanguage = Resources.getSystem().configuration.locales[0].language)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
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

    private fun useAppLanguage(tag: String?, expectedLanguage: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.setAppLanguage(tag)
        val deadline = SystemClock.uptimeMillis() + LOCALE_CHANGE_TIMEOUT_MILLIS
        while (
            context.currentAppLanguageTag() != tag ||
            context.resources.configuration.locales[0].language != expectedLanguage
        ) {
            check(SystemClock.uptimeMillis() < deadline) { "App language did not change to $tag" }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            SystemClock.sleep(LOCALE_POLL_MILLIS)
        }
    }

    private companion object {
        const val LOCALE_CHANGE_TIMEOUT_MILLIS = 10_000L
        const val LOCALE_POLL_MILLIS = 50L
    }
}
