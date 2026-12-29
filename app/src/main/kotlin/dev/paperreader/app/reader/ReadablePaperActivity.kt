package dev.paperreader.app.reader

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.app.R
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.CommunityPaperTheme
import dev.paperreader.app.ui.theme.PaperIconSet
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.paperIconSet
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.reader.ReadablePaperDocument
import dev.paperreader.logic.reader.ReadablePaperFailure
import dev.paperreader.logic.reader.ReadablePaperResult
import dev.paperreader.logic.reader.ReadablePaperSection
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReadablePaperActivity : AppCompatActivity() {
    private lateinit var readerArgs: ReadableReaderArgs
    private lateinit var toolbar: Toolbar
    private lateinit var webView: ReadablePaperWebView
    private lateinit var progressViews: ReadablePaperProgressViews
    private lateinit var loading: View
    private lateinit var errorContainer: LinearLayout
    private lateinit var errorBody: TextView
    private lateinit var findController: ReadablePaperFindController
    private lateinit var annotationController: ReadablePaperAnnotationController
    private lateinit var readAloud: ReadableReadAloud
    private lateinit var citationReturnButton: MaterialButton
    private val sessionState: ReaderSessionViewModel by viewModels()
    private var currentDocument: ReadablePaperDocument? = null
    private var loadJob: Job? = null
    private var pendingRestoreProgression = 0.0
    private var restoredInstanceProgression: Double? = null
    private var restoredDocumentSha256: String? = null
    private var documentLoaded = false
    private var restorationReady = false
    private var readerResumed = false
    private var readerChromeVisible = true
    private var readerLayout = DEFAULT_READER_LAYOUT
    private var communityTheme: CommunityPaperTheme? = null
    private lateinit var readerIcons: PaperIconSet
    private val returnPoint = ReaderReturnPoint()
    private var restoredCitationReturnProgressions: DoubleArray? = null
    private lateinit var progressCoordinator: ReadablePaperProgressCoordinator
    private lateinit var statusAction: ReadablePaperStatusAction

    override fun onCreate(savedInstanceState: Bundle?) {
        val requestedTheme = PaperThemePreset.fromStorageKey(intent?.getStringExtra(READABLE_EXTRA_THEME_PRESET))
        delegate.localNightMode = PaperThemeMode.fromStorageKey(
            intent?.getStringExtra(EXTRA_THEME_MODE),
        ).toAppCompatNightMode()
        setTheme(readerThemeStyle(requestedTheme))
        super.onCreate(savedInstanceState)
        val parsedArgs = parseReadableReaderArgs(intent, getString(R.string.app_name))
        if (parsedArgs == null) {
            Toast.makeText(this, R.string.reader_invalid_request, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        readerArgs = parsedArgs
        val app = application as PaperReaderApplication
        progressCoordinator = ReadablePaperProgressCoordinator(
            persistence = ReaderStatePersistence(app, readerArgs.workId),
            scope = lifecycleScope,
            workId = readerArgs.workId,
            manifestationId = readerArgs.manifestationId,
        )
        communityTheme = app.themeExtensionManager.theme(readerArgs.themeKey)
        readerIcons = communityTheme?.let { PaperIconSet.community(it.iconPaths) }
            ?: paperIconSet(readerArgs.themePreset)
        val restored = restoreReadableInstanceState(savedInstanceState, readerArgs.manifestationId)
        restoredInstanceProgression = restored.progression
        restoredDocumentSha256 = restored.documentSha256
        restoredCitationReturnProgressions = restored.citationReturnProgressions
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_readable_paper)
        applyReaderSystemBarInsets(findViewById(R.id.readable_reader_root))
        bindViews()
        applyReadablePaperCommunityChrome(
            root = findViewById(R.id.readable_reader_root),
            toolbar = toolbar,
            theme = communityTheme,
        )
        configureToolbar()
        configureWebView()
        onBackPressedDispatcher.addCallback(this) { navigateBackWithinReader() }
        findViewById<Button>(R.id.readable_reader_retry).setOnClickListener { loadDocument() }
        findViewById<Button>(R.id.readable_reader_original_pdf).setOnClickListener {
            openOriginalPaperPdf(application as PaperReaderApplication, readerArgs)
        }
        loadDocument()
    }

    override fun onResume() {
        super.onResume()
        applyReaderKeepScreenOn()
        readerResumed = true
        if (documentLoaded) sessionState.resume(SystemClock.elapsedRealtime())
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        (documentLoaded && !readAloud.isActive && webView.turnPageWithVolumeKey(keyCode)) || super.onKeyDown(keyCode, event)

    override fun onPause() {
        readerResumed = false
        sessionState.pause(SystemClock.elapsedRealtime())
        super.onPause()
    }

    override fun onStop() {
        flushReaderState(includeSession = !isChangingConfigurations)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        currentDocument?.let {
            outState.saveReadableInstanceState(
                readerArgs.manifestationId,
                it.documentSha256,
                if (restorationReady) webView.currentProgression() else pendingRestoreProgression,
                restoredCitationReturnProgressions ?: returnPoint.progressions(),
            )
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        loadJob?.cancel()
        if (::progressCoordinator.isInitialized) progressCoordinator.cancel()
        if (::annotationController.isInitialized) annotationController.cancel()
        if (::webView.isInitialized) {
            webView.cancelAppOwnedCommand()
            webView.onProgressionChanged = null
            webView.onReaderScroll = null
            webView.onReaderInteraction = null
            webView.onHighlightSelectionRequested = null
            webView.webViewClient = WebViewClient()
            webView.stopLoading()
            webView.removeAllViews()
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun bindViews() {
        toolbar = findViewById(R.id.readable_reader_toolbar)
        webView = findViewById(R.id.readable_reader_webview)
        if (Build.VERSION.SDK_INT >= 35) webView.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
        progressViews = ReadablePaperProgressViews(toolbar, findViewById(R.id.readable_reader_position), webView)
        loading = findViewById(R.id.readable_reader_loading)
        errorContainer = findViewById(R.id.readable_reader_error)
        errorBody = findViewById(R.id.readable_reader_error_body)
        val previous = findViewById<ImageButton>(R.id.readable_reader_find_previous)
        val next = findViewById<ImageButton>(R.id.readable_reader_find_next)
        val close = findViewById<ImageButton>(R.id.readable_reader_find_close)
        previous.setImageDrawable(readerIcons.drawable(this, PaperIconKey.BACK))
        next.setImageDrawable(readerIcons.drawable(this, PaperIconKey.FORWARD))
        close.setImageDrawable(readerIcons.drawable(this, PaperIconKey.CLOSE))
        val actionColor = resolveReadablePaperActionColor(this, communityTheme)
        val actionTint = ColorStateList.valueOf(actionColor)
        previous.imageTintList = actionTint
        next.imageTintList = actionTint
        close.imageTintList = actionTint
        findController = ReadablePaperFindController(
            context = this,
            webView = webView,
            container = findViewById(R.id.readable_reader_find_bar),
            queryInput = findViewById(R.id.readable_reader_find_query),
            resultLabel = findViewById(R.id.readable_reader_find_result),
            previousButton = previous,
            nextButton = next,
            closeButton = close,
        )
        val citationStyle = resolveReadablePaperPrimaryActionStyle(this, communityTheme)
        citationReturnButton = findViewById<MaterialButton>(R.id.readable_reader_citation_return).apply {
            configureReadableCitationReturn(readerIcons, citationStyle) { returnFromCitation() }
        }
        annotationController = ReadablePaperAnnotationController(
            activity = this,
            toolbar = toolbar,
            webView = webView,
            workId = { readerArgs.workId },
            document = { currentDocument },
            documentLoaded = { documentLoaded },
            jumpWithReturn = ::jumpWithReturn,
        )
        readAloud = ReadableReadAloud(
            this, webView, findViewById(R.id.readable_reader_read_aloud),
        ) { toolbar.menu.findItem(R.id.action_read_aloud) }
    }

    private fun configureToolbar() {
        configureReadablePaperToolbar(
            toolbar = toolbar,
            icons = readerIcons,
            actions = ReadablePaperToolbarActions(
                navigateBack = ::navigateBackWithinReader,
                search = { if (documentLoaded) findController.show() },
                showContents = {
                    if (documentLoaded) showReadablePaperContents(currentDocument?.sections.orEmpty(), ::navigateToSection)
                },
                showFigures = ::showFigureList,
                annotateSelection = annotationController::captureSelection,
                showAnnotations = annotationController::showAnnotations,
                changeLayout = ::showReadingLayoutDialog,
                openOriginalPdf = { openOriginalPaperPdf(application as PaperReaderApplication, readerArgs) },
                openReadableSource = { currentDocument?.sourceUrl?.let(::openSafeReaderExternalUri) },
                toggleFinished = { statusAction.toggle() },
                stepSection = ::stepSection,
                toggleReadAloud = { if (documentLoaded) readAloud.toggleListening() },
            ),
        )
        statusAction = ReadablePaperStatusAction(
            context = this,
            logic = (application as PaperReaderApplication).logic,
            workId = readerArgs.workId,
            scope = lifecycleScope,
            menuItem = { toolbar.menu.findItem(R.id.action_toggle_finished) },
        ).also { it.observe(this) }
        tintReaderToolbarIcons(toolbar, resolveReadablePaperActionColor(this, communityTheme))
    }

    private fun configureWebView() {
        readerLayout = ReadablePaperLayoutPreferences(this).load()
        val webBackground = resolveReadablePaperSurfaceMuted(this, communityTheme)
        configureReadablePaperWebView(
            webView = webView,
            backgroundColor = webBackground,
            textZoom = readerLayout.textZoom,
            hasCurrentDocument = { currentDocument != null },
            isPageLoaded = { documentLoaded },
            annotations = annotationController::annotations,
            onNavigation = ::handleNavigation,
            onLocalAssetRequest = { uri ->
                readablePaperAssetResponse(application as PaperReaderApplication, currentDocument, uri)
            },
            onPageReady = ::finishReadablePageLoad,
            onProgressionChanged = { progression ->
                if (readerChromeVisible) progressViews.show(progression)
                if (restorationReady) {
                    currentDocument?.let { document ->
                        progressCoordinator.scheduleProgressSave(document, progression)
                    }
                }
            },
            onReaderScroll = { towardTop ->
                if (!documentLoaded || findController.isVisible) return@configureReadablePaperWebView
                if (towardTop) showReaderChrome() else hideReaderChrome()
            },
            onReaderInteraction = ::openFigureOrShowChrome,
            onHighlightSelectionRequested = annotationController::captureSelection,
            onShareQuoteRequested = annotationController::shareSelection,
        )
    }

    private fun handleNavigation(uri: Uri): Boolean {
        annotationIdFromReaderTarget(uri.toString())?.let { annotationId ->
            annotationController.openAnnotation(annotationId)
            return true
        }
        bibliographyAnchorFromCitationTarget(uri.toString())?.let { anchor ->
            previewCitation(anchor)
            return true
        }
        inPageAnchorFromReaderTarget(uri.toString())?.let { anchor -> jumpWithReturn({ webView.scrollToDocumentAnchor(anchor, it) }); return true }
        if (uri.scheme == "https" && uri.host == LOCAL_RENDERER_HOST && uri.path == LOCAL_RENDERER_PATH) {
            if (isBibliographyAnchor(uri.fragment)) {
                returnPoint.rememberIfAbsent(webView.scrollY, webView.currentProgression())
                citationReturnButton.showReadableCitationReturn()
            }
            return false
        }
        if (uri.scheme in setOf("https", "mailto") && uri.userInfo == null) {
            openSafeReaderExternalUri(uri.toString())
        }
        return true
    }

    private fun showFigureList() {
        if (!documentLoaded) return
        webView.listFigures { entries ->
            if (isDestroyed) return@listFigures
            showReadableFigureList(entries) { entry ->
                findController.hide(clearQuery = true)
                jumpWithReturn({ onResult -> webView.scrollToDocumentAnchor(entry.anchor, onResult) })
            }?.dismissOnDestroy(this)
        }
    }

    private fun previewCitation(anchor: String) {
        val goToReference = { jumpWithReturn({ onResult -> webView.scrollToDocumentAnchor(anchor, onResult) }) }
        webView.readCitation(anchor) { text ->
            if (isDestroyed) return@readCitation
            if (text == null) return@readCitation goToReference()
            showReadableCitationPreview(this, text, goToReference).dismissOnDestroy(this)
        }
    }

    private fun loadDocument() {
        loadJob?.cancel()
        annotationController.reset()
        documentLoaded = false
        restorationReady = false
        currentDocument = null
        readerChromeVisible = true
        setReadableReaderChromeVisible(
            toolbar = toolbar,
            visible = true,
            animate = false,
        )
        findController.hide(clearQuery = true)
        clearCitationReturn()
        readAloud.stop()
        webView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        errorContainer.visibility = View.GONE
        loading.visibility = View.VISIBLE
        setReadablePaperActionsEnabled(toolbar, source = false, document = false, contents = false)
        loadJob = lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    (application as PaperReaderApplication).logic.useCases.loadReadablePaper.await(
                        readerArgs.workId,
                        readerArgs.manifestationId,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ReadablePaperResult.Unavailable(ReadablePaperFailure.OFFLINE_OR_UNAVAILABLE)
            }
            when (result) {
                is ReadablePaperResult.Ready -> showDocument(result.document)
                is ReadablePaperResult.Unavailable -> showFailure(result.reason)
            }
        }
    }

    private suspend fun showDocument(document: ReadablePaperDocument) {
        val databaseProgress = progressCoordinator.prepareOpen(document)
        annotationController.loadInitial(document)
        val exactRestoredProgression = restoredInstanceProgression
            ?.takeIf { restoredDocumentSha256 == document.documentSha256 }
        if (restoredDocumentSha256 != document.documentSha256) restoredCitationReturnProgressions = null
        pendingRestoreProgression = exactRestoredProgression ?: databaseProgress ?: 0.0
        restoredInstanceProgression = null
        restoredDocumentSha256 = null
        currentDocument = document
        setReadablePaperActionsEnabled(
            toolbar,
            source = true,
            document = true,
            contents = document.sections.isNotEmpty(),
        )
        annotationController.updateMenu()
        loadRenderedDocument(document)
    }

    private fun finishReadablePageLoad() {
        if (isDestroyed || currentDocument == null || documentLoaded) return
        webView.afterFirstRender { if (!isDestroyed) loading.visibility = View.GONE }
        webView.visibility = View.VISIBLE
        webView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        documentLoaded = true
        webView.restoreProgression(pendingRestoreProgression)
        progressViews.show(pendingRestoreProgression)
        restoredCitationReturnProgressions?.let { progressions ->
            returnPoint.restore(progressions)
            citationReturnButton.showReadableCitationReturn()
            restoredCitationReturnProgressions = null
        }
        webView.postDelayed({
            if (isDestroyed || !documentLoaded) return@postDelayed
            restorationReady = true
        }, RESTORE_SETTLE_MILLIS)
        if (readerResumed) sessionState.resume(SystemClock.elapsedRealtime())
        annotationController.observe(checkNotNull(currentDocument))
    }

    private suspend fun loadRenderedDocument(document: ReadablePaperDocument) {
        val palette = resolveReadablePaperPalette(this, communityTheme)
        val dark = isReaderDarkMode()
        val layout = ReadablePaperLayout(readerLayout.textSpacing, readerLayout.sideMargin)
        val authorDetailsSummary = getString(R.string.show_details)
        val renderedHtml = withContext(Dispatchers.Default) {
            renderReadablePaperHtml(
                sanitizedBodyHtml = document.bodyHtml,
                palette = palette,
                dark = dark,
                layout = layout,
                showImages = readerArgs.showImagesInDescription,
                authorDetailsSummary = authorDetailsSummary,
            )
        }
        webView.loadDataWithBaseURL(
            READABLE_LOCAL_RENDERER_URL,
            renderedHtml,
            "text/html",
            "UTF-8",
            null,
        )
    }

    private fun showFailure(reason: ReadablePaperFailure) {
        loading.visibility = View.GONE
        errorContainer.visibility = View.VISIBLE
        errorBody.setText(readableFailureMessageRes(reason))
        errorContainer.contentDescription = "${getString(R.string.readable_reader_failed_title)}. ${errorBody.text}"
        errorContainer.requestFocus()
    }

    private fun flushReaderState(includeSession: Boolean) {
        if (!::progressCoordinator.isInitialized) return
        val document = currentDocument.takeIf { restorationReady }
        val progression = document?.let { webView.currentProgression() }
        val sessionDuration = if (includeSession) {
            sessionState.drain(MINIMUM_READING_SESSION_MILLIS)
        } else {
            null
        }
        progressCoordinator.flush(document, progression, sessionDuration)
    }

    private fun openFigureOrShowChrome() {
        val document = currentDocument?.takeIf { documentLoaded } ?: return showReaderChrome()
        val queried = webView.resolveLastTap(allowPageTurn = !readAloud.isActive) { assetId ->
            if (assetId == null || currentDocument != document) showReaderChrome() else openFigure(document, assetId)
        }
        if (!queried) showReaderChrome()
    }

    private fun openFigure(document: ReadablePaperDocument, assetId: String) {
        val logic = (application as PaperReaderApplication).logic
        lifecycleScope.launch {
            val metrics = resources.displayMetrics
            val figure = logic.loadReadableFigure(
                document,
                assetId,
                figureMaxEdgePx(maxOf(metrics.widthPixels, metrics.heightPixels)),
            )
            if (isDestroyed || currentDocument != document) return@launch
            if (figure == null) return@launch showReaderChrome()
            showReadableFigure(this@ReadablePaperActivity, figure, readerIcons, this@ReadablePaperActivity)
        }
    }

    private fun showReaderChrome() {
        if (readerChromeVisible) return
        readerChromeVisible = true
        progressViews.show(webView.currentProgression())
        setReadableReaderChromeVisible(toolbar = toolbar, visible = true)
    }

    private fun hideReaderChrome() {
        if (!readerChromeVisible || !documentLoaded) return
        readerChromeVisible = false
        setReadableReaderChromeVisible(toolbar = toolbar, visible = false)
    }

    private fun returnFromCitation() {
        readAloud.stop()
        when (val target = returnPoint.take() ?: return) {
            is ReaderReturnTarget.ScrollY -> webView.scrollTo(0, target.value)
            is ReaderReturnTarget.Progression -> webView.restoreProgression(target.value)
        }
        if (!returnPoint.active) citationReturnButton.hideReadableCitationReturn(true)
    }

    private fun jumpWithReturn(scroll: ((Boolean) -> Unit) -> Unit, onResult: (Boolean) -> Unit = {}) {
        val origin = returnPoint.capture(webView.scrollY, webView.currentProgression())
        val resumeListening = readAloud.stopForJump()
        scroll { found ->
            if (found && !isDestroyed && returnPoint.jumpSucceeded(origin)) citationReturnButton.showReadableCitationReturn()
            resumeListening()
            onResult(found)
        }
    }

    private fun clearCitationReturn(animate: Boolean = false) {
        returnPoint.clear()
        citationReturnButton.hideReadableCitationReturn(animate)
    }

    private fun navigateBackWithinReader() {
        when {
            findController.isVisible -> findController.hide(clearQuery = true)
            readAloud.isActive -> readAloud.stop()
            returnPoint.active -> returnFromCitation()
            else -> finish()
        }
    }

    private fun navigateToSection(section: ReadablePaperSection) {
        findController.hide(clearQuery = true)
        jumpWithReturn({ onResult -> webView.scrollToDocumentAnchor(section.anchor, onResult) }) { found ->
            if (!found && !isDestroyed) {
                Toast.makeText(this, R.string.readable_reader_contents_empty, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun stepSection(forward: Boolean) {
        val anchors = currentDocument?.sections.orEmpty().map { it.anchor }
        if (!documentLoaded || anchors.isEmpty()) return
        findController.hide(clearQuery = true)
        jumpWithReturn({ onResult -> webView.stepSection(anchors, forward, onResult) }) { moved ->
            if (!moved && !isDestroyed) {
                Toast.makeText(
                    this,
                    if (forward) R.string.readable_reader_last_section else R.string.readable_reader_first_section,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private fun showReadingLayoutDialog() {
        if (!documentLoaded) return
        showReadablePaperLayoutDialog(readerLayout) { selected ->
            if (selected == readerLayout) return@showReadablePaperLayoutDialog
            val layoutChanged = selected.textSpacing != readerLayout.textSpacing || selected.sideMargin != readerLayout.sideMargin
            readerLayout = selected
            webView.settings.textZoom = readerLayout.textZoom
            ReadablePaperLayoutPreferences(this).save(selected)
            returnPoint.forgetScrollOffset()
            if (layoutChanged) {
                webView.applyLayout(ReadablePaperLayout(selected.textSpacing, selected.sideMargin)) { applied ->
                    if (!applied && !isDestroyed) reloadReadableLayout()
                }
            }
        }
    }

    private fun reloadReadableLayout() {
        val document = currentDocument?.takeIf { documentLoaded && !isDestroyed } ?: return
        findController.hide(clearQuery = true)
        clearCitationReturn()
        pendingRestoreProgression = webView.currentProgression()
        progressCoordinator.cancel()
        documentLoaded = false
        restorationReady = false
        webView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        loading.visibility = View.VISIBLE
        loadJob?.cancel()
        loadJob = lifecycleScope.launch { loadRenderedDocument(document) }
    }

    companion object {
        internal const val EXTRA_THEME_MODE = READABLE_EXTRA_THEME_MODE
        private const val RESTORE_SETTLE_MILLIS = 120L
        private const val MINIMUM_READING_SESSION_MILLIS = 1_000L

        fun createIntent(
            context: Context,
            workId: WorkId,
            manifestationId: ManifestationId,
            title: String,
            themePreset: PaperThemePreset,
            themeKey: String = themePreset.storageKey,
            themeMode: PaperThemeMode = PaperThemeMode.SYSTEM,
            showImagesInDescription: Boolean = true,
        ): Intent = createReadablePaperIntent(
            context = context,
            workId = workId,
            manifestationId = manifestationId,
            title = title,
            themePreset = themePreset,
            themeKey = themeKey,
            themeMode = themeMode,
            showImagesInDescription = showImagesInDescription,
        )
    }
}
