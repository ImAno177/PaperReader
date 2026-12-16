package dev.paperreader.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.FileInputStream
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    private val targetPackage: String =
        requireNotNull(InstrumentationRegistry.getArguments().getString("targetAppId")) {
            "Missing targetAppId instrumentation argument"
        }

    @Test
    fun generate() {
        rule.collect(packageName = targetPackage, includeInStartupProfile = true) {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.text("Papers").pkg(packageName)), TIMEOUT_MS)
            if (device.hasObject(By.text("Your library is empty"))) importSeedLibrary()
            scrollLibrary()
            visitTabs()
            openFirstPaper()
        }
    }

    private fun MacrobenchmarkScope.importSeedLibrary() {
        writeSeedBibtex()
        clickDescription("More")
        clickText("Backup")
        repeat(5) {
            if (device.hasObject(By.text("Import BibTeX"))) return@repeat
            device.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.8f)
        }
        clickText("Import BibTeX")
        device.wait(Until.hasObject(By.pkg(DOCUMENTS_UI)), TIMEOUT_MS)
        if (!device.wait(Until.hasObject(By.text(SEED_FILE)), SHORT_TIMEOUT_MS)) {
            clickDescription("Show roots")
            clickText("Downloads")
        }
        clickText(SEED_FILE)
        device.wait(Until.hasObject(By.text("Import bibliography?")), TIMEOUT_MS)
        clickText("Import")
        device.wait(Until.hasObject(By.textContains("exact matches")), IMPORT_TIMEOUT_MS)
        device.pressBack()
        device.pressBack()
        clickDescription("Library")
        device.wait(Until.hasObject(By.text("Papers")), TIMEOUT_MS)
    }

    private fun writeSeedBibtex() {
        val bibtex = buildString {
            repeat(SEED_PAPERS) { index ->
                append("@article{seed$index,\n")
                append("  title = {Seed paper $index on attention and sparse retrieval},\n")
                append("  author = {Author, Ada and Writer, Grace},\n")
                append("  year = {${2000 + index % 26}},\n")
                append("  journal = {Journal of Baseline Profiles},\n")
                append("  doi = {10.5555/seed.$index}\n")
                append("}\n\n")
            }
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val descriptors = automation.executeShellCommandRw("tee /sdcard/Download/$SEED_FILE")
        FileOutputStream(descriptors[1].fileDescriptor).use { it.write(bibtex.toByteArray()) }
        descriptors[1].close()
        FileInputStream(descriptors[0].fileDescriptor).use { it.readBytes() }
        descriptors[0].close()
    }

    private fun MacrobenchmarkScope.scrollLibrary() {
        val list = device.findObject(By.scrollable(true)) ?: return
        list.setGestureMargin(device.displayWidth / 5)
        repeat(3) { list.fling(Direction.DOWN) }
        repeat(3) { list.fling(Direction.UP) }
    }

    private fun MacrobenchmarkScope.visitTabs() {
        listOf("Search", "Updates", "History", "More", "Library").forEach { tab ->
            clickDescription(tab)
            device.waitForIdle()
        }
    }

    private fun MacrobenchmarkScope.openFirstPaper() {
        val paper = device.wait(Until.findObject(By.textStartsWith("Seed paper")), TIMEOUT_MS) ?: return
        paper.click()
        device.waitForIdle()
        device.findObject(By.scrollable(true))?.fling(Direction.DOWN)
        device.pressBack()
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.clickText(text: String) = click(By.text(text))

    private fun MacrobenchmarkScope.clickDescription(description: String) = click(By.desc(description))

    private fun MacrobenchmarkScope.click(selector: BySelector) {
        repeat(CLICK_ATTEMPTS) { attempt ->
            val target: UiObject2 = checkNotNull(device.wait(Until.findObject(selector), TIMEOUT_MS)) {
                "Missing UI element: $selector"
            }
            try {
                target.click()
                device.waitForIdle()
                return
            } catch (stale: StaleObjectException) {
                if (attempt == CLICK_ATTEMPTS - 1) throw stale
            }
        }
    }

    private companion object {
        const val DOCUMENTS_UI = "com.google.android.documentsui"
        const val SEED_FILE = "paperreader-baseline-seed.bib"
        const val SEED_PAPERS = 300
        const val CLICK_ATTEMPTS = 3
        const val TIMEOUT_MS = 10_000L
        const val SHORT_TIMEOUT_MS = 3_000L
        const val IMPORT_TIMEOUT_MS = 120_000L
    }
}
