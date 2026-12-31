package dev.paperreader.app.reader

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.logic.domain.Annotation
import dev.paperreader.logic.reader.ReadablePaperDocument
import java.io.ByteArrayInputStream
import java.util.function.DoubleConsumer

@Suppress("DEPRECATION", "SetJavaScriptEnabled")
internal fun configureReadablePaperWebView(
    webView: ReadablePaperWebView,
    backgroundColor: Int,
    textZoom: Int,
    hasCurrentDocument: () -> Boolean,
    isPageLoaded: () -> Boolean,
    annotations: () -> List<Annotation>,
    onNavigation: (Uri) -> Boolean,
    onLocalAssetRequest: (Uri) -> WebResourceResponse?,
    onPageReady: () -> Unit,
    onProgressionChanged: DoubleConsumer,
    onReaderScroll: (scrollingTowardTop: Boolean) -> Unit,
    onReaderInteraction: () -> Unit,
    onHighlightSelectionRequested: () -> Unit,
    onShareQuoteRequested: () -> Unit,
) {
    webView.setBackgroundColor(backgroundColor)
    webView.settings.apply {
        javaScriptEnabled = false
        javaScriptCanOpenWindowsAutomatically = false
        allowFileAccess = false
        setAllowContentAccess(false)
        allowFileAccessFromFileURLs = false
        allowUniversalAccessFromFileURLs = false
        blockNetworkLoads = true
        domStorageEnabled = false
        databaseEnabled = false
        setGeolocationEnabled(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_NO_CACHE
        setSupportMultipleWindows(false)
        builtInZoomControls = true
        displayZoomControls = false
        setSupportZoom(true)
        loadsImagesAutomatically = true
        mediaPlaybackRequiresUserGesture = true
        saveFormData = false
        safeBrowsingEnabled = true
        this.textZoom = textZoom
    }
    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            onNavigation(request.url)

        @Suppress("DEPRECATION")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
            onNavigation(Uri.parse(url))

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val uri = request.url
            if (
                uri.scheme == "https" &&
                uri.host == LOCAL_RENDERER_HOST &&
                uri.path?.startsWith(READABLE_ASSET_PATH_PREFIX) == true
            ) {
                return onLocalAssetRequest(uri)
                    ?: WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
            }
            return if (uri.scheme in setOf("http", "https") && uri.host != LOCAL_RENDERER_HOST) {
                WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
            } else {
                null
            }
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (url != READABLE_LOCAL_RENDERER_URL || !hasCurrentDocument() || isPageLoaded()) return
            webView.applyAnnotations(annotations()) { onPageReady() }
        }
    }
    webView.onProgressionChanged = onProgressionChanged
    webView.onReaderScroll = onReaderScroll
    webView.onReaderInteraction = onReaderInteraction
    webView.onHighlightSelectionRequested = onHighlightSelectionRequested
    webView.onShareQuoteRequested = onShareQuoteRequested
}

internal const val READABLE_LOCAL_RENDERER_URL = "https://$LOCAL_RENDERER_HOST$LOCAL_RENDERER_PATH"

internal fun readableAssetIdFromUri(uri: Uri): String? {
    if (
        uri.scheme != "https" ||
        uri.host != LOCAL_RENDERER_HOST ||
        uri.port != -1 ||
        uri.query != null ||
        uri.fragment != null
    ) return null
    val segments = uri.pathSegments
    val assetId = segments.getOrNull(2) ?: return null
    return assetId.takeIf {
        segments.size == 3 &&
            segments[0] == "readable" &&
            segments[1] == "assets" &&
            it.matches(Regex("[0-9a-f]{64}"))
    }
}

internal fun readablePaperAssetResponse(
    app: PaperReaderApplication,
    document: ReadablePaperDocument?,
    uri: Uri,
): WebResourceResponse? {
    val current = document ?: return null
    val assetId = readableAssetIdFromUri(uri) ?: return null
    return app.logic.openReadablePaperAsset(current, assetId)?.let { content ->
        WebResourceResponse(content.mediaType, null, content.inputStream)
    }
}
