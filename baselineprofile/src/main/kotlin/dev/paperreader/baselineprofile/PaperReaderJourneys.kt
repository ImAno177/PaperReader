package dev.paperreader.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.concurrent.thread

internal val targetPackage: String
    get() = requireNotNull(InstrumentationRegistry.getArguments().getString("targetAppId")) {
        "Missing targetAppId instrumentation argument"
    }

internal fun MacrobenchmarkScope.openSeededLibrary() {
    pressHome()
    startActivityAndWait()
    waitForLibrary()
    if (device.hasObject(By.text(LIBRARY_EMPTY))) importSeedLibrary()
}

private fun MacrobenchmarkScope.waitForLibrary() {
    val deadline = System.nanoTime() + TIMEOUT_MS * 1_000_000
    while (System.nanoTime() < deadline) {
        if (device.wait(Until.hasObject(By.desc(LIBRARY_READY).pkg(packageName)), POLL_MS) == true) return
        if (device.hasObject(By.text(LIBRARY_EMPTY))) return
    }
}

internal fun MacrobenchmarkScope.scrollLibrary() {
    repeat(3) { flingList(Direction.DOWN) }
    repeat(3) { flingList(Direction.UP) }
}

internal fun MacrobenchmarkScope.visitTabs() {
    listOf("Search", "Updates", "History", "More", "Library").forEach { tab ->
        clickDescription(tab)
        device.waitForIdle()
    }
}

internal fun MacrobenchmarkScope.openFirstPaper() {
    val paper = device.wait(Until.findObject(By.textStartsWith("Seed paper")), TIMEOUT_MS) ?: return
    paper.click()
    device.waitForIdle()
    flingList(Direction.DOWN)
    device.pressBack()
    device.waitForIdle()
}

private fun MacrobenchmarkScope.importSeedLibrary() {
    writeSeedBibtex()
    clickDescription("More")
    clickText("Settings")
    clickText("Data and backup")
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
    repeat(3) { device.pressBack() }
    clickDescription("Library")
    device.wait(Until.hasObject(By.desc(LIBRARY_READY)), TIMEOUT_MS)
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
    val drain = thread { FileInputStream(descriptors[0].fileDescriptor).use { it.readBytes() } }
    FileOutputStream(descriptors[1].fileDescriptor).use { it.write(bibtex.toByteArray()) }
    descriptors[1].close()
    drain.join()
    descriptors[0].close()
}

private fun MacrobenchmarkScope.flingList(direction: Direction) {
    repeat(CLICK_ATTEMPTS) { attempt ->
        val list = device.wait(Until.findObject(By.scrollable(true)), TIMEOUT_MS) ?: return
        try {
            list.setGestureMargin(device.displayWidth / 5)
            list.fling(direction)
            return
        } catch (stale: StaleObjectException) {
            if (attempt == CLICK_ATTEMPTS - 1) throw stale
        }
    }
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

private const val DOCUMENTS_UI = "com.google.android.documentsui"
private const val LIBRARY_READY = "Sort library"
private const val LIBRARY_EMPTY = "Your library is empty"
private const val POLL_MS = 250L
private const val SEED_FILE = "paperreader-baseline-seed.bib"
private const val SEED_PAPERS = 2000
private const val CLICK_ATTEMPTS = 3
private const val TIMEOUT_MS = 10_000L
private const val SHORT_TIMEOUT_MS = 3_000L
private const val IMPORT_TIMEOUT_MS = 180_000L
