package dev.paperreader.app.ui.screen

import androidx.compose.runtime.Immutable
import dev.paperreader.app.library.PendingPaperRemoval
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.LibrarySortOrder
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.logic.domain.ReadingStatus

@Immutable
data class LibraryUiState(
    val papers: LoadState<List<PaperUi>> = LoadState.Loading,
    val collections: LoadState<List<PaperCollectionUi>> = LoadState.Loading,
    val layout: LibraryLayout = LibraryLayout.LIST,
    val query: String = "",
    val statusFilter: LibraryStatusFilter = LibraryStatusFilter.ALL,
    val selectedCollectionId: Long? = null,
    val selectedTagIds: Set<Long> = emptySet(),
    val sortOrder: LibrarySortOrder = LibrarySortOrder.RECENTLY_SAVED,
    val collectionAddFailed: Boolean = false,
    val pendingRemoval: PendingPaperRemoval? = null,
    val notice: LibraryNotice? = null,
)

enum class LibraryNoticeKind { REMOVAL_KEPT, REMOVAL_BLOCKED, TAGS_ADDED, TAGS_LIMITED, STATUS_SET, FAILED }

data class LibraryNotice(val kind: LibraryNoticeKind, val count: Int = 0)

sealed interface LibraryAction {
    data object ClearFilters : LibraryAction
    data class SetLayout(val layout: LibraryLayout) : LibraryAction
    data class SetQuery(val query: String) : LibraryAction
    data class SetStatusFilter(val filter: LibraryStatusFilter) : LibraryAction
    data class SetCollection(val id: Long?) : LibraryAction
    data class SetTagFilter(val ids: Set<Long>) : LibraryAction
    data class SetSortOrder(val sortOrder: LibrarySortOrder) : LibraryAction
    data class AddToCollection(val papers: List<PaperUi>, val collectionId: Long) : LibraryAction
    data object DismissCollectionAddFailure : LibraryAction
    data class RemoveSelected(val ids: List<String>) : LibraryAction
    data class AddTagToSelected(val ids: List<String>, val name: String) : LibraryAction
    data class SetStatusForSelected(val ids: List<String>, val status: ReadingStatus) : LibraryAction
    data class UndoRemoval(val token: Long) : LibraryAction
    data class CommitRemoval(val token: Long) : LibraryAction
    data object DismissNotice : LibraryAction
}
