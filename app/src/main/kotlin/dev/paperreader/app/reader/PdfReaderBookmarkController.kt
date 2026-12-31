package dev.paperreader.app.reader

import android.graphics.drawable.Drawable
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.app.R
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperIconSet
import dev.paperreader.logic.domain.repository.ToggleReadingBookmarkResult
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private data class RenderedBookmarkMenu(
    val loaded: Boolean,
    val toggleEnabled: Boolean,
    val bookmarked: Boolean,
)

internal class PdfReaderBookmarkController(
    private val activity: AppCompatActivity,
    private val args: PdfReaderArgs,
    private val icons: PaperIconSet,
    private val toolbarProvider: () -> Toolbar?,
    private val documentLoaded: () -> Boolean,
    private val writesAllowed: () -> Boolean,
    private val pageCount: () -> Int,
    private val latestPosition: () -> ReaderPosition?,
    private val onJumpToPage: (Int) -> Unit,
) {
    private var bookmarkDialog: AlertDialog? = null
    private var bookmarkedPages = IntArray(0)
    private var actionRunning = false
    private var lastRenderedMenu: RenderedBookmarkMenu? = null
    private var addDrawable: Drawable? = null
    private var removeDrawable: Drawable? = null

    fun observe() {
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                (activity.application as PaperReaderApplication).logic.useCases.observeReadingBookmarks
                    .subscribe(
                        workId = args.workId,
                        manifestationId = args.manifestationId,
                        documentSha256 = args.documentSha256,
                    )
                    .map { bookmarks ->
                        IntArray(bookmarks.size) { bookmarks[it].pageIndex }.apply { sort() }
                    }
                    .flowOn(Dispatchers.Default)
                    .collect { pages ->
                        bookmarkedPages = pages
                        updateActions()
                    }
            }
        }
    }

    fun updateActions() {
        val toolbar = toolbarProvider() ?: return
        val currentPage = latestPosition()?.pageIndex
        val loaded = documentLoaded()
        val toggleEnabled = loaded && writesAllowed() && currentPage != null && !actionRunning
        val isBookmarked = currentPage != null && bookmarkedPages.binarySearch(currentPage) >= 0
        val desired = RenderedBookmarkMenu(
            loaded = loaded,
            toggleEnabled = toggleEnabled,
            bookmarked = isBookmarked,
        )
        if (desired == lastRenderedMenu) return
        lastRenderedMenu = desired
        toolbar.menu.findItem(R.id.action_toggle_bookmark)?.apply {
            isEnabled = toggleEnabled
            title = activity.getString(
                if (isBookmarked) R.string.reader_remove_bookmark else R.string.reader_add_bookmark,
            )
            icon = bookmarkIcon(isBookmarked)
        }
        toolbar.menu.findItem(R.id.action_view_bookmarks)?.isEnabled = loaded
    }

    private fun bookmarkIcon(bookmarked: Boolean): Drawable = if (bookmarked) {
        removeDrawable ?: icons.drawable(activity, PaperIconKey.BOOKMARK_REMOVE).also { removeDrawable = it }
    } else {
        addDrawable ?: icons.drawable(activity, PaperIconKey.BOOKMARK_ADD).also { addDrawable = it }
    }

    fun toggleCurrentPage() {
        val totalPages = pageCount()
        val position = latestPosition()?.takeIf { documentLoaded() && it.pageIndex in 0 until totalPages } ?: return
        if (actionRunning || !writesAllowed()) return
        actionRunning = true
        updateActions()
        val app = activity.application as PaperReaderApplication
        app.applicationIoScope.launch {
            val result = try {
                app.readerWriteMutex.withLock {
                    app.logic.useCases.toggleReadingBookmark.await(
                        workId = args.workId,
                        manifestationId = args.manifestationId,
                        documentSha256 = args.documentSha256,
                        pageIndex = position.pageIndex,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            withContext(Dispatchers.Main.immediate) {
                if (activity.isDestroyed) return@withContext
                actionRunning = false
                updateActions()
                val message = when (result) {
                    is ToggleReadingBookmarkResult.Added -> activity.getString(
                        R.string.reader_bookmark_added,
                        position.pageIndex + 1,
                    )

                    ToggleReadingBookmarkResult.Removed -> activity.getString(
                        R.string.reader_bookmark_removed,
                        position.pageIndex + 1,
                    )

                    else -> activity.getString(R.string.reader_bookmark_failed)
                }
                Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun showList() {
        if (!documentLoaded() || activity.isFinishing) return
        bookmarkDialog?.dismiss()
        val pages = bookmarkedPages
        val totalPages = pageCount()
        val visibleCount = pages.count { it < totalPages }
        val builder = AlertDialog.Builder(activity)
            .setTitle(R.string.reader_bookmarks_title)
            .setNegativeButton(R.string.reader_close, null)
        if (visibleCount == 0) {
            builder.setMessage(R.string.reader_bookmarks_empty)
        } else {
            builder.setItems(
                Array(visibleCount) { activity.getString(R.string.reader_bookmark_page, pages[it] + 1) },
            ) { dialog, index ->
                onJumpToPage(pages[index])
                dialog.dismiss()
            }
        }
        bookmarkDialog = builder.show()
    }

    fun dismissDialog() {
        bookmarkDialog?.dismiss()
        bookmarkDialog = null
    }
}
