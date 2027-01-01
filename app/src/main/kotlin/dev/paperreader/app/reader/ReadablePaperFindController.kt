package dev.paperreader.app.reader

import android.content.Context
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import java.net.URI
import androidx.core.content.getSystemService
import androidx.core.widget.doAfterTextChanged
import dev.paperreader.app.R

internal const val LOCAL_RENDERER_HOST = "appassets.androidplatform.net"
internal const val LOCAL_RENDERER_PATH = "/readable/"
internal const val READABLE_ASSET_PATH_PREFIX = "/readable/assets/"
internal const val READABLE_ANNOTATION_PATH_PREFIX = "/annotation/"
internal const val CITATION_SCHEME = "paperreader-citation"
internal const val ANCHOR_SCHEME = "paperreader-anchor"
private const val FIND_DEBOUNCE_MILLIS = 150L
private const val FIND_SCROLL_SETTLE_MILLIS = 48L
private const val FIND_TOP_INSET_DP = 24
private val SAFE_BIBLIOGRAPHY_ANCHOR = Regex("bib\\.[A-Za-z0-9._:-]{1,150}", RegexOption.IGNORE_CASE)

internal class ReadablePaperFindController(
    private val context: Context,
    private val webView: ReadablePaperWebView,
    private val container: View,
    private val queryInput: EditText,
    private val resultLabel: TextView,
    private val previousButton: ImageButton,
    private val nextButton: ImageButton,
    private val closeButton: ImageButton,
) {
    private var pendingSearch: Runnable? = null
    private var currentQuery = ""
    private var dispatchedQuery: String? = null
    private var findRequestId = 0L
    private var scrollYBeforeFind = 0

    val isVisible: Boolean
        get() = container.visibility == View.VISIBLE

    init {
        previousButton.setOnClickListener { findNext(forward = false) }
        nextButton.setOnClickListener { findNext(forward = true) }
        closeButton.setOnClickListener { hide(clearQuery = true) }
        queryInput.doAfterTextChanged { search(it?.toString().orEmpty()) }
        queryInput.setOnEditorActionListener { _, _, _ ->
            if (nextButton.isEnabled) findNext(forward = true)
            true
        }
        webView.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            if (isDoneCounting && dispatchedQuery == currentQuery && currentQuery.isNotEmpty()) {
                showResult(activeMatchOrdinal, numberOfMatches)
                if (numberOfMatches > 0) keepActiveMatchBelowTopEdge(findRequestId)
            }
        }
    }

    fun show() {
        if (isVisible) {
            queryInput.requestFocus()
            showKeyboard()
            return
        }
        container.visibility = View.VISIBLE
        queryInput.requestFocus()
        queryInput.setSelection(queryInput.text.length)
        showKeyboard()
        search(queryInput.text.toString())
    }

    fun hide(clearQuery: Boolean) {
        findRequestId += 1
        pendingSearch?.let(queryInput::removeCallbacks)
        pendingSearch = null
        dispatchedQuery = null
        container.visibility = View.GONE
        if (clearQuery) queryInput.text?.clear() else webView.clearMatches()
        previousButton.isEnabled = false
        nextButton.isEnabled = false
        resultLabel.text = ""
        context.getSystemService<InputMethodManager>()?.hideSoftInputFromWindow(queryInput.windowToken, 0)
        webView.requestFocus()
    }

    private fun search(rawQuery: String) {
        findRequestId += 1
        val query = rawQuery.trim()
        currentQuery = query
        dispatchedQuery = null
        pendingSearch?.let(queryInput::removeCallbacks)
        pendingSearch = null
        if (query.isEmpty()) {
            webView.clearMatches()
            previousButton.isEnabled = false
            nextButton.isEnabled = false
            resultLabel.text = ""
            resultLabel.contentDescription = null
            return
        }
        webView.clearMatches()
        previousButton.isEnabled = false
        nextButton.isEnabled = false
        resultLabel.setText(R.string.readable_reader_searching)
        resultLabel.contentDescription = context.getString(R.string.searching_title)
        pendingSearch = Runnable {
            pendingSearch = null
            if (query != currentQuery || !isVisible) return@Runnable
            dispatchedQuery = query
            scrollYBeforeFind = webView.scrollY
            webView.findAllAsync(query)
        }.also { queryInput.postDelayed(it, FIND_DEBOUNCE_MILLIS) }
    }

    private fun findNext(forward: Boolean) {
        findRequestId += 1
        scrollYBeforeFind = webView.scrollY
        webView.findNext(forward)
    }

    private fun keepActiveMatchBelowTopEdge(requestId: Long) {
        webView.postDelayed(
            {
                if (isVisible && requestId == findRequestId && webView.scrollY < scrollYBeforeFind) {
                    val inset = (FIND_TOP_INSET_DP * webView.resources.displayMetrics.density).toInt()
                    webView.scrollBy(0, -inset)
                }
            },
            FIND_SCROLL_SETTLE_MILLIS,
        )
    }

    private fun showResult(activeMatchOrdinal: Int, numberOfMatches: Int) {
        val hasMatches = numberOfMatches > 0
        previousButton.isEnabled = hasMatches
        nextButton.isEnabled = hasMatches
        resultLabel.text = if (hasMatches) {
            context.getString(
                R.string.readable_reader_search_count_short,
                activeMatchOrdinal + 1,
                numberOfMatches,
            )
        } else {
            context.getString(R.string.readable_reader_search_no_results_short)
        }
        resultLabel.contentDescription = if (hasMatches) {
            context.getString(R.string.readable_reader_search_count, activeMatchOrdinal + 1, numberOfMatches)
        } else {
            resultLabel.text
        }
    }

    private fun showKeyboard() {
        queryInput.post {
            context.getSystemService<InputMethodManager>()?.showSoftInput(queryInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }
}

internal fun isBibliographyAnchor(fragment: String?): Boolean =
    fragment?.matches(SAFE_BIBLIOGRAPHY_ANCHOR) == true

internal fun bibliographyAnchorFromCitationTarget(target: String?): String? {
    val uri = target?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    val anchor = uri.path?.removePrefix("/") ?: return null
    return anchor.takeIf {
        uri.scheme == CITATION_SCHEME && uri.host == "anchor" && isBibliographyAnchor(it)
    }
}

internal fun inPageAnchorFromReaderTarget(target: String?): String? {
    val uri = target?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    val anchor = uri.path?.removePrefix("/") ?: return null
    return anchor.takeIf {
        uri.scheme == ANCHOR_SCHEME &&
            uri.host == "anchor" &&
            uri.port == -1 &&
            uri.userInfo == null &&
            uri.query == null &&
            uri.fragment == null &&
            SAFE_READER_ELEMENT_ID.matches(it)
    }
}

internal fun annotationIdFromReaderTarget(target: String?): String? {
    val uri = target?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    val id = uri.path?.removePrefix(READABLE_ANNOTATION_PATH_PREFIX) ?: return null
    return id.takeIf {
        uri.scheme == "https" &&
            uri.host == LOCAL_RENDERER_HOST &&
            uri.port == -1 &&
            uri.userInfo == null &&
            uri.query == null &&
            uri.fragment == null &&
            uri.path == "$READABLE_ANNOTATION_PATH_PREFIX$id" &&
            SAFE_READER_ELEMENT_ID.matches(id)
    }
}
