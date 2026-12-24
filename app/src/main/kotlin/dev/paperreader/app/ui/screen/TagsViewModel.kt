package dev.paperreader.app.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.ui.model.TagSummaryUi
import dev.paperreader.app.ui.model.toTagSummaryUi
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.state.asLoadState
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.repository.DeleteTagResult
import dev.paperreader.logic.domain.repository.RenameTagResult
import kotlinx.coroutines.flow.StateFlow

class TagsViewModel(
    private val logic: PaperReaderLogic,
) : ViewModel() {
    val uiState: StateFlow<LoadState<List<TagSummaryUi>>> = logic.useCases.observeTags
        .subscribe()
        .asLoadState(viewModelScope) { tags -> tags.map { it.toTagSummaryUi() } }

    suspend fun renameTag(id: Long, name: String): RenameTagResult = logic.useCases.renameTag.await(TagId(id), name)

    suspend fun deleteTag(id: Long): DeleteTagResult = logic.useCases.deleteTag.await(TagId(id))
}
