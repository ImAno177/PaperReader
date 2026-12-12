package dev.paperreader.app.ui.screen

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paperreader.app.settings.PaperReaderPreferences
import dev.paperreader.app.ui.TabletUiMode
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.PaperDateFormat
import dev.paperreader.app.ui.theme.PaperThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class AppearanceUiState(
    val themeKey: String = "neobrutalism",
    val themeMode: PaperThemeMode = PaperThemeMode.SYSTEM,
    val libraryLayout: LibraryLayout = LibraryLayout.LIST,
    val dateFormat: PaperDateFormat = PaperDateFormat.DEFAULT,
    val relativeTimeEnabled: Boolean = false,
    val tabletUiMode: TabletUiMode = TabletUiMode.AUTOMATIC,
    val showImagesInDescription: Boolean = true,
)

sealed interface AppearanceAction {
    data class SetThemeKey(val value: String) : AppearanceAction
    data class SetThemeMode(val value: PaperThemeMode) : AppearanceAction
    data class SetLibraryLayout(val value: LibraryLayout) : AppearanceAction
    data class SetDateFormat(val value: PaperDateFormat) : AppearanceAction
    data class SetRelativeTime(val value: Boolean) : AppearanceAction
    data class SetTabletUiMode(val value: TabletUiMode) : AppearanceAction
    data class SetShowImagesInDescription(val value: Boolean) : AppearanceAction
}

private data class AppearanceDisplaySnapshot(
    val themeKey: String,
    val themeMode: PaperThemeMode,
    val libraryLayout: LibraryLayout,
    val dateFormat: PaperDateFormat,
)

class AppearanceViewModel(
    private val preferences: PaperReaderPreferences,
) : ViewModel() {
    val uiState: StateFlow<AppearanceUiState> = combine(
        combine(
            preferences.themeKey,
            preferences.themeMode,
            preferences.libraryLayout,
            preferences.dateFormat,
        ) { themeKey, themeMode, libraryLayout, dateFormat ->
            AppearanceDisplaySnapshot(themeKey, themeMode, libraryLayout, dateFormat)
        },
        combine(
            preferences.relativeTime,
            preferences.tabletUiMode,
            preferences.showImagesInDescription,
        ) { relativeTimeEnabled, tabletUiMode, showImagesInDescription ->
            Triple(relativeTimeEnabled, tabletUiMode, showImagesInDescription)
        },
    ) { display, (relativeTimeEnabled, tabletUiMode, showImagesInDescription) ->
        AppearanceUiState(
            themeKey = display.themeKey,
            themeMode = display.themeMode,
            libraryLayout = display.libraryLayout,
            dateFormat = display.dateFormat,
            relativeTimeEnabled = relativeTimeEnabled,
            tabletUiMode = tabletUiMode,
            showImagesInDescription = showImagesInDescription,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = AppearanceUiState(),
    )

    fun onAction(action: AppearanceAction) {
        when (action) {
            is AppearanceAction.SetThemeKey -> set { preferences.setThemeKey(action.value) }
            is AppearanceAction.SetThemeMode -> set { preferences.setThemeMode(action.value) }
            is AppearanceAction.SetLibraryLayout -> set { preferences.setLibraryLayout(action.value) }
            is AppearanceAction.SetDateFormat -> set { preferences.setDateFormat(action.value) }
            is AppearanceAction.SetRelativeTime -> set { preferences.setRelativeTime(action.value) }
            is AppearanceAction.SetTabletUiMode -> set { preferences.setTabletUiMode(action.value) }
            is AppearanceAction.SetShowImagesInDescription -> set { preferences.setShowImagesInDescription(action.value) }
        }
    }

    private fun set(action: suspend () -> Unit) {
        viewModelScope.launch { action() }
    }
}
