package dev.paperreader.app.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.paperreader.app.reader.PdfPageLayout
import dev.paperreader.app.ui.TabletUiMode
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.PaperDateFormat
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.paperReaderSettings by preferencesDataStore(name = "paper-reader-settings")

class PaperReaderPreferences(context: Context) {
    private val dataStore = context.applicationContext.paperReaderSettings
    private val preferences = dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val themeKey: Flow<String> = preferences.map { values ->
        values[THEME_KEY] ?: PaperThemePreset.WARM_PAPER.storageKey
    }.distinctUntilChanged()

    val theme: Flow<PaperThemePreset> = themeKey.map(PaperThemePreset::fromStorageKey).distinctUntilChanged()

    val themeMode: Flow<PaperThemeMode> = preferences.map { values ->
        PaperThemeMode.fromStorageKey(values[THEME_MODE_KEY])
    }.distinctUntilChanged()

    val libraryLayout: Flow<LibraryLayout> = preferences.map { values ->
        LibraryLayout.fromStorageKey(values[LIBRARY_LAYOUT_KEY])
    }.distinctUntilChanged()

    val dateFormat: Flow<PaperDateFormat> = preferences.map { values ->
        PaperDateFormat.fromStorageKey(values[DATE_FORMAT_KEY])
    }.distinctUntilChanged()

    val relativeTime: Flow<Boolean> = preferences.map { values ->
        values[RELATIVE_TIME_KEY] ?: false
    }.distinctUntilChanged()

    val tabletUiMode: Flow<TabletUiMode> = preferences.map { values ->
        TabletUiMode.fromStorageKey(values[TABLET_UI_MODE_KEY])
    }.distinctUntilChanged()

    val showImagesInDescription: Flow<Boolean> = preferences.map { values ->
        values[SHOW_IMAGES_IN_DESCRIPTION_KEY] ?: true
    }.distinctUntilChanged()

    val automaticSavedSearchRefreshEnabled: Flow<Boolean> = preferences.map { values ->
        values[AUTOMATIC_SAVED_SEARCH_REFRESH_KEY] ?: false
    }.distinctUntilChanged()

    val pdfPageLayout: Flow<PdfPageLayout> = preferences.map { values ->
        PdfPageLayout.fromStorageKey(values[PDF_PAGE_LAYOUT_KEY])
    }.distinctUntilChanged()

    val disabledProviderIds: Flow<Set<String>> = preferences.map { values ->
        values[DISABLED_PROVIDER_IDS_KEY].orEmpty()
    }.distinctUntilChanged()

    val recentSearchQueries: Flow<List<String>> = preferences.map { values ->
        values[RECENT_SEARCH_QUERIES_KEY]
            .orEmpty()
            .split(RECENT_SEARCH_SEPARATOR)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinctBy(String::lowercase)
            .take(MAX_RECENT_SEARCHES)
    }.distinctUntilChanged()

    suspend fun setTheme(preset: PaperThemePreset) {
        setThemeKey(preset.storageKey)
    }

    suspend fun setThemeKey(storageKey: String) {
        require(
            storageKey in VALID_BUILTIN_THEME_KEYS ||
                COMMUNITY_THEME_KEY_PATTERN.matches(storageKey),
        ) { "Invalid theme storage key" }
        dataStore.edit { values -> values[THEME_KEY] = storageKey }
    }

    suspend fun setThemeMode(mode: PaperThemeMode) {
        dataStore.edit { values -> values[THEME_MODE_KEY] = mode.storageKey }
    }

    suspend fun setLibraryLayout(layout: LibraryLayout) {
        dataStore.edit { values -> values[LIBRARY_LAYOUT_KEY] = layout.storageKey }
    }

    suspend fun setDateFormat(format: PaperDateFormat) {
        dataStore.edit { values -> values[DATE_FORMAT_KEY] = format.storageKey }
    }

    suspend fun setRelativeTime(enabled: Boolean) {
        dataStore.edit { values -> values[RELATIVE_TIME_KEY] = enabled }
    }

    suspend fun setTabletUiMode(mode: TabletUiMode) {
        dataStore.edit { values -> values[TABLET_UI_MODE_KEY] = mode.storageKey }
    }

    suspend fun setShowImagesInDescription(enabled: Boolean) {
        dataStore.edit { values -> values[SHOW_IMAGES_IN_DESCRIPTION_KEY] = enabled }
    }

    suspend fun setAutomaticSavedSearchRefreshEnabled(enabled: Boolean) {
        dataStore.edit { values -> values[AUTOMATIC_SAVED_SEARCH_REFRESH_KEY] = enabled }
    }

    suspend fun setPdfPageLayout(layout: PdfPageLayout) {
        dataStore.edit { values -> values[PDF_PAGE_LAYOUT_KEY] = layout.storageKey }
    }

    suspend fun setProviderEnabled(providerId: String, enabled: Boolean) {
        require(providerId.isNotBlank())
        dataStore.edit { values ->
            val disabled = values[DISABLED_PROVIDER_IDS_KEY].orEmpty().toMutableSet()
            if (enabled) disabled.remove(providerId) else disabled.add(providerId)
            values[DISABLED_PROVIDER_IDS_KEY] = disabled
        }
    }

    suspend fun setRecentSearchQueries(queries: List<String>) {
        val normalized = queries
            .map { it.trim().replace(WHITESPACE_PATTERN, " ") }
            .filter(String::isNotEmpty)
            .distinctBy(String::lowercase)
            .take(MAX_RECENT_SEARCHES)
        dataStore.edit { values ->
            if (normalized.isEmpty()) {
                values.remove(RECENT_SEARCH_QUERIES_KEY)
            } else {
                values[RECENT_SEARCH_QUERIES_KEY] = normalized.joinToString(RECENT_SEARCH_SEPARATOR)
            }
        }
    }

    private companion object {
        val THEME_KEY = stringPreferencesKey("theme_preset")
        val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
        val LIBRARY_LAYOUT_KEY = stringPreferencesKey("library_layout")
        val DATE_FORMAT_KEY = stringPreferencesKey("date_format")
        val RELATIVE_TIME_KEY = booleanPreferencesKey("relative_time")
        val TABLET_UI_MODE_KEY = stringPreferencesKey("tablet_ui_mode")
        val SHOW_IMAGES_IN_DESCRIPTION_KEY = booleanPreferencesKey("show_images_in_description")
        val AUTOMATIC_SAVED_SEARCH_REFRESH_KEY = booleanPreferencesKey("automatic_saved_search_refresh")
        val PDF_PAGE_LAYOUT_KEY = stringPreferencesKey("pdf_page_layout")
        val DISABLED_PROVIDER_IDS_KEY = stringSetPreferencesKey("disabled_provider_ids")
        val RECENT_SEARCH_QUERIES_KEY = stringPreferencesKey("recent_search_queries")
        val COMMUNITY_THEME_KEY_PATTERN = Regex("community:[a-zA-Z0-9._-]+:[a-z0-9][a-z0-9._-]{1,63}")
        val WHITESPACE_PATTERN = Regex("\\s+")
        val VALID_BUILTIN_THEME_KEYS = PaperThemePreset.entries.mapTo(hashSetOf(), PaperThemePreset::storageKey)
        const val RECENT_SEARCH_SEPARATOR = "\u0000"
        const val MAX_RECENT_SEARCHES = 8
    }
}
