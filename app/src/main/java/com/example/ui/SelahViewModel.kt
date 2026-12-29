package com.example.ui

import com.example.model.DailyVerse
import com.example.model.SelahPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import com.example.widget.WidgetVerses
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BibleCorpus
import com.example.data.SelahPreferencesRepository
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.BibleTranslation
import com.example.model.VerseTheme
import com.example.model.WidgetColorStyle
import com.example.model.WidgetFontStyle
import com.example.model.WidgetShape
import com.example.model.WidgetSize
import com.example.model.WidgetTextScale
import com.example.widget.DailyVerseScheduler
import com.example.widget.SelahWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryFilter {
    ALL,
    SAVED
}

data class SelahUiState(
    val todayVerse: DailyVerse = BibleCorpus.getDailyVerse(),
    val todayDateFull: String = BibleCorpus.formattedDateFull(),
    val todayDateShort: String = BibleCorpus.formattedDateShort(),
    val preferences: SelahPreferences = SelahPreferences(),
    val allVerses: List<DailyVerse> = BibleCorpus.verses,
    val searchQuery: String = "",
    val libraryFilter: LibraryFilter = LibraryFilter.ALL,
    val selectedThemeFilter: VerseTheme? = null,
    val selectedPreviewSize: WidgetSize = WidgetSize.MEDIUM,
    val activeReaderVerseId: String? = null
) {
    val activeReaderVerse: DailyVerse?
        get() = BibleCorpus.getById(activeReaderVerseId)

    val filteredVerses: List<DailyVerse>
        get() {
            val base = when {
                libraryFilter == LibraryFilter.SAVED ->
                    allVerses.filter { it.id in preferences.favoriteVerseIds }
                selectedThemeFilter != null ->
                    allVerses.filter { it.theme == selectedThemeFilter }
                else -> allVerses
            }
            val query = searchQuery.trim()
            if (query.isEmpty()) return base
            val appLang = preferences.appLanguage
            val transLang = preferences.translation.language
            return base.filter { verse ->
                verse.reference.contains(query, ignoreCase = true) ||
                    verse.referenceFor(appLang).contains(query, ignoreCase = true) ||
                    verse.referenceFor(transLang).contains(query, ignoreCase = true) ||
                    verse.book.contains(query, ignoreCase = true) ||
                    verse.bookFor(appLang).contains(query, ignoreCase = true) ||
                    verse.chapterHeading.contains(query, ignoreCase = true) ||
                    verse.chapterHeadingFor(appLang).contains(query, ignoreCase = true) ||
                    verse.theme.label.contains(query, ignoreCase = true) ||
                    preferences.bibleBracketMode.apply(verse.textFor(preferences.translation)).contains(query, ignoreCase = true)
            }
        }
}

class SelahViewModel(application: Application) : AndroidViewModel(application) {

    init {
        BibleCorpus.ensureLoaded(application.applicationContext)
    }

    private val repository = SelahPreferencesRepository(application.applicationContext)

    private val initialHomeWidgets = SelahWidgetUpdater.detectActiveHomeWidgets(application.applicationContext)
    private var lastActiveHomeWidgets: List<SelahWidgetUpdater.ActiveHomeWidget> = initialHomeWidgets
    private var userManuallySelectedSize = false

    private val searchQuery = MutableStateFlow("")
    private val libraryFilter = MutableStateFlow(LibraryFilter.ALL)
    private val selectedThemeFilter = MutableStateFlow<VerseTheme?>(null)
    private val selectedPreviewSize = MutableStateFlow(
        initialHomeWidgets.lastOrNull()?.size ?: WidgetSize.MEDIUM
    )
    private val activeReaderVerseId = MutableStateFlow<String?>(null)

    private data class LocalScreenState(
        val searchQuery: String,
        val libraryFilter: LibraryFilter,
        val selectedThemeFilter: VerseTheme?,
        val selectedPreviewSize: WidgetSize,
        val activeReaderVerseId: String?
    )

    private val localStateFlow = combine(
        searchQuery,
        libraryFilter,
        selectedThemeFilter,
        selectedPreviewSize,
        activeReaderVerseId
    ) { query, filter, theme, previewSize, readerId ->
        LocalScreenState(query, filter, theme, previewSize, readerId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val syncedVerse = repository.preferencesFlow
        .distinctUntilChangedBy {
            listOf(it.syncToday, it.widgetFullBible, it.widgetWords, it.widgetWordShare, it.rotationMinutes, it.translation)
        }
        .transformLatest<SelahPreferences, DailyVerse?> { prefs ->
            if (!prefs.syncToday) {
                emit(null)
            } else {
                while (true) {
                    emit(WidgetVerses.pick(getApplication(), prefs))
                    delay(WidgetVerses.millisToNextChange(prefs.rotationMinutes) + 1000)
                }
            }
        }
        .onStart { emit(null) }

    val uiState: StateFlow<SelahUiState> = combine(
        repository.preferencesFlow,
        localStateFlow,
        syncedVerse
    ) { prefs, local, synced ->
        SelahUiState(
            todayVerse = synced ?: BibleCorpus.getDailyVerse(),
            todayDateFull = BibleCorpus.formattedDateFull(language = prefs.appLanguage),
            todayDateShort = BibleCorpus.formattedDateShort(language = prefs.appLanguage),
            preferences = prefs,
            allVerses = BibleCorpus.verses,
            searchQuery = local.searchQuery,
            libraryFilter = local.libraryFilter,
            selectedThemeFilter = local.selectedThemeFilter,
            selectedPreviewSize = local.selectedPreviewSize,
            activeReaderVerseId = local.activeReaderVerseId
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SelahUiState(selectedPreviewSize = selectedPreviewSize.value)
    )

    init {
        DailyVerseScheduler.scheduleDailyRefresh(application.applicationContext)
        SelahWidgetUpdater.updateAllWidgetsAsync(application.applicationContext)
        if (initialHomeWidgets.isEmpty()) {
            viewModelScope.launch {
                val savedSize = repository.getSnapshot().lastPreviewSize
                if (savedSize != null && !userManuallySelectedSize) {
                    selectedPreviewSize.value = savedSize
                }
            }
        }
    }

    /**
     * Keeps Widget Studio's selected size aligned with whatever Selah widget(s) are currently
     * placed (or resized) on the user's home screen whenever the user returns to the app.
     */
    fun syncPreviewSizeWithHomeScreen() {
        val activeWidgets = SelahWidgetUpdater.detectActiveHomeWidgets(getApplication())
        if (activeWidgets.isEmpty()) {
            lastActiveHomeWidgets = emptyList()
            return
        }
        val distinctSizes = activeWidgets.map { it.size }.distinct()
        val current = selectedPreviewSize.value
        val resolved = when {
            distinctSizes.size == 1 -> distinctSizes.first()
            current in distinctSizes && activeWidgets == lastActiveHomeWidgets -> current
            else -> activeWidgets.maxBy { it.widgetId }.size
        }
        lastActiveHomeWidgets = activeWidgets
        if (current != resolved) {
            selectedPreviewSize.value = resolved
            viewModelScope.launch {
                repository.setWidgetPreviewSize(resolved)
            }
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            repository.setAppLanguage(language, autoSwitchTranslation = true)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    fun selectTranslation(translation: BibleTranslation) {
        viewModelScope.launch {
            repository.setTranslation(translation)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    fun toggleFavorite(verseId: String, onResult: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            val added = repository.toggleFavorite(verseId)
            onResult?.invoke(added)
        }
    }

    fun setWidgetShape(shape: WidgetShape) {
        viewModelScope.launch {
            repository.setWidgetShape(shape)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    fun setWidgetColorStyle(style: WidgetColorStyle) {
        viewModelScope.launch {
            repository.setWidgetColorStyle(style)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    fun setWidgetFontStyle(style: WidgetFontStyle) {
        viewModelScope.launch {
            repository.setWidgetFontStyle(style)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    fun setWidgetTextScale(scale: WidgetTextScale) {
        viewModelScope.launch {
            repository.setWidgetTextScale(scale)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    fun setAppThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            repository.setAppThemeMode(mode)
        }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            repository.setUseDynamicColor(enabled)
        }
    }

    fun selectPreviewSize(size: WidgetSize) {
        userManuallySelectedSize = true
        selectedPreviewSize.value = size
        viewModelScope.launch {
            repository.setWidgetPreviewSize(size)
        }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectLibraryFilter(filter: LibraryFilter) {
        libraryFilter.value = filter
        selectedThemeFilter.value = null
    }

    fun selectThemeFilter(theme: VerseTheme) {
        libraryFilter.value = LibraryFilter.ALL
        selectedThemeFilter.value = if (selectedThemeFilter.value == theme) null else theme
    }

    fun openReader(verseId: String) {
        if (verseId.startsWith(WidgetVerses.PREFIX)) {
            viewModelScope.launch {
                WidgetVerses.restore(getApplication(), verseId)
                activeReaderVerseId.value = verseId
            }
        } else {
            activeReaderVerseId.value = verseId
        }
    }

    fun setRotation(minutes: Int, syncToday: Boolean) {
        viewModelScope.launch {
            repository.setRotation(minutes, syncToday)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
            DailyVerseScheduler.scheduleDailyRefresh(getApplication())
        }
    }

    fun setWidgetVerseRule(fullBible: Boolean, words: String, share: Int) {
        viewModelScope.launch {
            repository.setWidgetVerseRule(fullBible, words, share)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    fun closeReader() {
        activeReaderVerseId.value = null
    }
}
