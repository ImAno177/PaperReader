package dev.paperreader.app.reader

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.util.SparseArray
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.EditText
import android.text.InputType
import android.content.DialogInterface
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.pdf.view.PdfView
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.app.R
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.CommunityPaperTheme
import dev.paperreader.app.ui.theme.PaperIconSet
import dev.paperreader.app.ui.theme.paperIconSet
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.task.DownloadedPaper
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PdfReaderActivity : AppCompatActivity() {
    private lateinit var readerArgs: PdfReaderArgs
    private var pdfFragment: PaperPdfViewerFragment? = null
    private var pdfView: PdfView? = null
    private var pageCount: Int = 0
    private var documentLoaded = false
    private var restorationReady = false
    private var artifactVerified = false
    private var restoreRead = false
    private var restorePageAtOpen: Int? = null
    private var latestPosition: ReaderPosition? = null
    private var progressSaveJob: Job? = null
    private val sessionState: ReaderSessionViewModel by viewModels()
    private var errorDialog: AlertDialog? = null
    private var jumpPageDialog: AlertDialog? = null
    private lateinit var toolbar: Toolbar
    private lateinit var loadingIndicator: ProgressBar
    private lateinit var pageIndicator: TextView
    private var readerResumed = false
    private var communityTheme: CommunityPaperTheme? = null
    private lateinit var readerIcons: PaperIconSet
    private lateinit var bookmarkController: PdfReaderBookmarkController
    private lateinit var contentsController: PdfReaderContentsController
    private var pageLayout = PdfPageLayout.SINGLE_PAGE
    private lateinit var readerStatePersistence: ReaderStatePersistence
    private var renderedIndicatorPage = -1
    private var renderedIndicatorPageCount = -1
    private var lastScheduledPosition: ReaderPosition? = null

    private val viewportListener = object : PdfView.OnViewportChangedListener {
        override fun onViewportChanged(
            firstVisiblePage: Int,
            visiblePagesCount: Int,
            pageLocations: SparseArray<RectF>,
            zoomLevel: Float,
        ) {
            val view = pdfView
            val locations = buildList(pageLocations.size()) {
                for (index in 0 until pageLocations.size()) {
                    val bounds = pageLocations.valueAt(index)
                    add(
                        ReaderPageLocation(
                            pageIndex = pageLocations.keyAt(index),
                            left = bounds.left,
                            top = bounds.top,
                            right = bounds.right,
                            bottom = bounds.bottom,
                        ),
                    )
                }
            }
            val position = calculateDominantReaderPosition(
                firstVisiblePage = firstVisiblePage,
                pageCount = pageCount,
                viewportWidth = view?.width ?: 0,
                viewportHeight = view?.height ?: 0,
                pageLocations = locations,
            )?.let { dominant ->
                calculateReaderPosition(anchorPageForLayout(dominant.pageIndex, activePageLayout()), pageCount)
            } ?: return
            latestPosition = position
            updatePageIndicator(position)
            bookmarkController.updateActions()
            if (restorationReady) schedulePositionSave(position)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val requestedTheme = PaperThemePreset.fromStorageKey(intent?.getStringExtra(EXTRA_THEME_PRESET))
        delegate.localNightMode = PaperThemeMode.fromStorageKey(
            intent?.getStringExtra(EXTRA_THEME_MODE),
        ).toAppCompatNightMode()
        setTheme(readerThemeStyle(requestedTheme))
        super.onCreate(savedInstanceState)
        val parsedArgs = parsePdfReaderArgs(intent, packageName, getString(R.string.app_name))
        if (parsedArgs == null) {
            Toast.makeText(this, R.string.reader_invalid_request, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        readerArgs = parsedArgs
        val app = application as PaperReaderApplication
        readerStatePersistence = ReaderStatePersistence(app, readerArgs.workId)
        communityTheme = app.themeExtensionManager.theme(readerArgs.themeKey)
        readerIcons = communityTheme?.let { PaperIconSet.community(it.iconPaths) }
            ?: paperIconSet(readerArgs.themePreset)
        bookmarkController = PdfReaderBookmarkController(
            activity = this,
            args = readerArgs,
            icons = readerIcons,
            toolbarProvider = { if (::toolbar.isInitialized) toolbar else null },
            documentLoaded = { documentLoaded },
            writesAllowed = { artifactVerified },
            pageCount = { pageCount },
            latestPosition = { latestPosition },
            onJumpToPage = ::jumpToPage,
        )
        contentsController = PdfReaderContentsController(this, readerArgs.contentUri, onJumpToPage = ::jumpToPage)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_pdf_reader)
        val readerRoot = findViewById<View>(R.id.reader_root)
        applyReaderSystemBarInsets(readerRoot)
        loadingIndicator = findViewById(R.id.reader_loading)
        pageIndicator = findViewById(R.id.reader_page_indicator)
        pageIndicator.setOnClickListener { showJumpToPageDialog() }
        configureToolbar(findViewById(R.id.reader_toolbar))
        applyPdfCommunityChrome(readerRoot, toolbar, pageIndicator, communityTheme)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                (application as PaperReaderApplication).preferences.pdfPageLayout.collect { layout ->
                    pageLayout = layout
                    applyPageLayout()
                }
            }
        }
        verifyArtifactAndConfigureReader()
    }

    override fun onResume() {
        super.onResume()
        applyReaderKeepScreenOn()
        readerResumed = true
        if (documentLoaded) startReaderSession()
    }

    override fun onPause() {
        readerResumed = false
        pauseReaderSession()
        super.onPause()
    }

    override fun onStop() {
        flushReaderState(includeSession = !isChangingConfigurations)
        super.onStop()
    }

    override fun onDestroy() {
        errorDialog?.dismiss()
        if (::bookmarkController.isInitialized) bookmarkController.dismissDialog()
        if (::contentsController.isInitialized) contentsController.dismiss()
        jumpPageDialog?.dismiss()
        pdfView?.removeOnViewportChangedListener(viewportListener)
        pdfView = null
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val view = pdfView?.takeIf { documentLoaded && ReadablePaperLayoutPreferences(this).volumeKeysTurnPages() }
        val direction = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> 1
            KeyEvent.KEYCODE_VOLUME_UP -> -1
            else -> 0
        }
        if (view == null || direction == 0) return super.onKeyDown(keyCode, event)
        view.scrollBy(0, direction * (view.height * PDF_PAGE_TURN_FRACTION).toInt())
        return true
    }

    internal fun onPdfViewCreated(view: PdfView) {
        pdfView?.removeOnViewportChangedListener(viewportListener)
        pdfView = view.apply {
            isFormFillingEnabled = false
            addOnViewportChangedListener(viewportListener)
        }
        applyPageLayout()
        pageIndicator.bringToFront()
    }

    internal fun onPdfDocumentLoaded(loadedPageCount: Int) {
        if (loadedPageCount <= 0) {
            onPdfDocumentError()
            return
        }
        pageCount = loadedPageCount
        documentLoaded = true
        restorationReady = false
        latestPosition = null
        renderedIndicatorPage = -1
        renderedIndicatorPageCount = -1
        lastScheduledPosition = null
        loadingIndicator.visibility = View.GONE
        pageIndicator.bringToFront()
        pageIndicator.visibility = View.GONE
        setReaderActionsEnabled(searchEnabled = true, externalEnabled = true, contentsEnabled = true)
        if (readerResumed) startReaderSession()
        readSavedReaderPage()
    }

    internal fun onPdfDocumentError() {
        documentLoaded = false
        renderedIndicatorPage = -1
        renderedIndicatorPageCount = -1
        lastScheduledPosition = null
        pageIndicator.visibility = View.GONE
        jumpPageDialog?.dismiss()
        pauseReaderSession()
        loadingIndicator.visibility = View.GONE
        setReaderActionsEnabled(searchEnabled = false, externalEnabled = true, contentsEnabled = false)
        flushReaderState(includeSession = true)
        if (isFinishing || errorDialog?.isShowing == true) return
        errorDialog = AlertDialog.Builder(this)
            .setTitle(R.string.reader_open_failed_title)
            .setMessage(R.string.reader_open_failed_body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.reader_open_external) { _, _ -> openInAnotherApp() }
            .show()
    }

    private fun configureToolbar(toolbar: Toolbar) {
        this.toolbar = toolbar
        configurePdfReaderToolbar(
            toolbar = toolbar,
            title = readerArgs.title,
            icons = readerIcons,
            onBack = ::finish,
            onSearch = { pdfFragment?.let { it.isTextSearchActive = !it.isTextSearchActive } },
            onOpenExternal = ::openInAnotherApp,
            onToggleBookmark = bookmarkController::toggleCurrentPage,
            onViewBookmarks = bookmarkController::showList,
            onContents = contentsController::showContents,
            onPageLayout = ::showPageLayoutDialog,
        )
        toolbar.menu.findItem(R.id.action_page_layout)?.isVisible =
            isWideReaderWidth(resources.configuration.screenWidthDp)
        setReaderActionsEnabled(searchEnabled = false, externalEnabled = false, contentsEnabled = false)
    }

    private fun setReaderActionsEnabled(searchEnabled: Boolean, externalEnabled: Boolean, contentsEnabled: Boolean) {
        toolbar.menu.findItem(R.id.action_search_pdf)?.isEnabled = searchEnabled
        toolbar.menu.findItem(R.id.action_open_external)?.isEnabled = externalEnabled
        toolbar.menu.findItem(R.id.action_contents)?.isEnabled = contentsEnabled
        bookmarkController.updateActions()
    }

    private fun activePageLayout(): PdfPageLayout =
        if (isWideReaderWidth(resources.configuration.screenWidthDp)) pageLayout else PdfPageLayout.SINGLE_PAGE

    private fun applyPageLayout() {
        val view = pdfView ?: return
        val pagesPerRow = activePageLayout().pagesPerRow
        if (view.pagesPerRow != pagesPerRow) view.pagesPerRow = pagesPerRow
        if (documentLoaded) latestPosition?.pageIndex?.let(::jumpToPage)
    }

    private fun showPageLayoutDialog() {
        contentsController.showPageLayout(pageLayout) { layout ->
            pageLayout = layout
            applyPageLayout()
            lifecycleScope.launch {
                (application as PaperReaderApplication).preferences.setPdfPageLayout(layout)
            }
        }
    }

    private fun updatePageIndicator(position: ReaderPosition?) {
        if (!::pageIndicator.isInitialized || position == null || !documentLoaded) return
        if (position.pageIndex == renderedIndicatorPage && pageCount == renderedIndicatorPageCount) return
        renderedIndicatorPage = position.pageIndex
        renderedIndicatorPageCount = pageCount
        pageIndicator.text = getString(R.string.reader_page_indicator, position.pageIndex + 1, pageCount)
        pageIndicator.contentDescription = getString(
            R.string.reader_page_indicator_action,
            position.pageIndex + 1,
            pageCount,
        )
    }

    private fun showJumpToPageDialog() {
        if (!documentLoaded || pageCount <= 0 || isFinishing) return
        jumpPageDialog?.dismiss()
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.reader_jump_page_hint)
            contentDescription = hint
            setSingleLine(true)
            setSelectAllOnFocus(true)
            setText((latestPosition?.pageIndex?.plus(1) ?: 1).toString())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.reader_jump_to_page)
            .setView(input)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.reader_jump_to_page, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val pageIndex = readerPageIndexFromInput(input.text.toString(), pageCount)
                if (pageIndex == null) {
                    input.error = getString(R.string.reader_jump_page_invalid, pageCount)
                    input.requestFocus()
                    return@setOnClickListener
                }
                jumpToPage(pageIndex)
                dialog.dismiss()
            }
            input.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        dialog.setOnDismissListener {
            if (jumpPageDialog === dialog) jumpPageDialog = null
        }
        jumpPageDialog = dialog
        dialog.show()
    }

    private fun jumpToPage(pageIndex: Int) {
        if (!documentLoaded || pageIndex !in 0 until pageCount) return
        pdfView?.scrollToPage(pageIndex)
        calculateReaderPosition(anchorPageForLayout(pageIndex, activePageLayout()), pageCount)?.let { position ->
            latestPosition = position
            updatePageIndicator(position)
            bookmarkController.updateActions()
            if (restorationReady) schedulePositionSave(position)
        }
    }

    private fun verifyArtifactAndConfigureReader() {
        lifecycleScope.launch {
            val recorded = currentArtifact(full = false)?.takeIf(::matchesRequest)
            if (recorded == null) {
                if (!matchesRequest(currentArtifact(full = true))) {
                    rejectArtifact()
                    return@launch
                }
                artifactVerified = true
            }
            bookmarkController.observe()
            try {
                configurePdfFragment()
            } catch (_: RuntimeException) {
                onPdfDocumentError()
            } catch (_: LinkageError) {
                onPdfDocumentError()
            }
            if (recorded != null) {
                lifecycleScope.launch {
                    if (!matchesRequest(currentArtifact(full = true))) {
                        rejectArtifact()
                        return@launch
                    }
                    artifactVerified = true
                    if (documentLoaded && restoreRead) prepareReaderState()
                }
            }
        }
    }

    private suspend fun currentArtifact(full: Boolean): DownloadedPaper? = try {
        withContext(Dispatchers.IO) {
            val downloads = (application as PaperReaderApplication).logic.downloads
            if (full) {
                downloads.downloadedPaper(readerArgs.manifestationId)
            } else {
                downloads.recordedPaper(readerArgs.manifestationId)
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun matchesRequest(verified: DownloadedPaper?): Boolean = verified != null &&
        verified.manifestationId == readerArgs.manifestationId &&
        verified.sha256.equals(readerArgs.documentSha256, ignoreCase = true) &&
        verified.contentUri == readerArgs.contentUri.toString()

    private fun rejectArtifact() {
        loadingIndicator.visibility = View.GONE
        Toast.makeText(this, R.string.reader_invalid_request, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun configurePdfFragment() {
        if (isFinishing || isDestroyed || supportFragmentManager.isStateSaved) return
        val restored = supportFragmentManager.findFragmentByTag(PDF_FRAGMENT_TAG) as? PaperPdfViewerFragment
        val fragment = restored ?: PaperPdfViewerFragment().also { created ->
            supportFragmentManager.beginTransaction()
                .replace(R.id.pdf_fragment_container, created, PDF_FRAGMENT_TAG)
                .commitNow()
        }
        pdfFragment = fragment
        if (fragment.documentUri != readerArgs.contentUri) {
            fragment.documentUri = readerArgs.contentUri
        }
    }

    private fun readSavedReaderPage() {
        restoreRead = false
        restorePageAtOpen = null
        lifecycleScope.launch {
            restorePageAtOpen = readerStatePersistence.read { existing ->
                restorableReaderPage(
                    state = existing,
                    manifestationId = readerArgs.manifestationId,
                    documentSha256 = readerArgs.documentSha256,
                    pageCount = pageCount,
                )
            }
            restoreRead = true
            restorePageAtOpen?.let(::jumpToPage)
            if (artifactVerified && documentLoaded) prepareReaderState()
        }
    }

    private fun prepareReaderState() {
        lifecycleScope.launch {
            readerStatePersistence.open(
                restore = { null },
                stateForOpen = { existing, now ->
                    readerStateForOpen(
                        existing = existing,
                        workId = readerArgs.workId,
                        manifestationId = readerArgs.manifestationId,
                        documentSha256 = readerArgs.documentSha256,
                        now = now,
                    )
                },
            )
            restorationReady = true
            if (restorePageAtOpen == null) {
                selectInitialReaderPosition(
                    observedPosition = latestPosition,
                    firstVisiblePage = pdfView?.firstVisiblePage ?: 0,
                    pageCount = pageCount,
                )?.let { position ->
                    latestPosition = position
                    schedulePositionSave(position)
                }
            }
            if (latestPosition == null) {
                latestPosition = calculateReaderPosition(0, pageCount)
            }
            pageIndicator.visibility = View.VISIBLE
            updatePageIndicator(latestPosition)
            bookmarkController.updateActions()
        }
    }

    private fun schedulePositionSave(position: ReaderPosition) {
        if (position == lastScheduledPosition) return
        lastScheduledPosition = position
        progressSaveJob?.cancel()
        progressSaveJob = lifecycleScope.launch {
            delay(PROGRESS_SAVE_DEBOUNCE_MILLIS)
            persistPosition(position)
        }
    }

    private suspend fun persistPosition(position: ReaderPosition) {
        readerStatePersistence.persist { existing, now ->
            readerStateForPosition(
                existing = existing,
                workId = readerArgs.workId,
                manifestationId = readerArgs.manifestationId,
                documentSha256 = readerArgs.documentSha256,
                position = position,
                now = now,
            )
        }
    }

    private fun flushReaderState(includeSession: Boolean) {
        progressSaveJob?.cancel()
        if (!::readerStatePersistence.isInitialized || !artifactVerified) return
        val position = latestPosition.takeIf { restorationReady }
        val sessionDuration = if (includeSession) {
            sessionState.drain(MINIMUM_READING_SESSION_MILLIS)
        } else {
            null
        }
        readerStatePersistence.flush(
            stateForUpdate = position?.let { savedPosition ->
                { existing, now ->
                    readerStateForPosition(
                        existing = existing,
                        workId = readerArgs.workId,
                        manifestationId = readerArgs.manifestationId,
                        documentSha256 = readerArgs.documentSha256,
                        position = savedPosition,
                        now = now,
                    )
                }
            },
            sessionDuration = sessionDuration,
        )
    }

    private fun startReaderSession() {
        if (!documentLoaded) return
        sessionState.resume(SystemClock.elapsedRealtime())
    }

    private fun pauseReaderSession() {
        sessionState.pause(SystemClock.elapsedRealtime())
    }

    private fun openInAnotherApp() {
        val viewIntent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(readerArgs.contentUri, PDF_MIME_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        viewIntent.clipData = ClipData.newRawUri("Local PDF", readerArgs.contentUri)
        try {
            startActivity(Intent.createChooser(viewIntent, getString(R.string.open_pdf_with)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.reader_external_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val PDF_FRAGMENT_TAG = "paper_pdf_viewer"
        internal const val EXTRA_THEME_PRESET = PDF_READER_EXTRA_THEME_PRESET
        internal const val EXTRA_THEME_MODE = PDF_READER_EXTRA_THEME_MODE
        private const val PROGRESS_SAVE_DEBOUNCE_MILLIS = 750L
        private const val MINIMUM_READING_SESSION_MILLIS = 1_000L

        fun createIntent(
            context: Context,
            downloadedPaper: DownloadedPaper,
            workId: WorkId,
            title: String,
            themePreset: PaperThemePreset,
            themeKey: String = themePreset.storageKey,
            themeMode: PaperThemeMode = PaperThemeMode.SYSTEM,
        ): Intent {
            return createPdfReaderIntent(context, downloadedPaper, workId, title, themePreset, themeKey, themeMode)
        }
    }
}

private const val PDF_PAGE_TURN_FRACTION = 0.9f
