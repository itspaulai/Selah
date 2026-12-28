package com.example.offline

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.SelahPreferencesRepository
import com.example.widget.SelahWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class OfflineBibleViewModel(app: Application) : AndroidViewModel(app) {
    private val source = OfflineBibleRepository(app)
    private val prefs = SelahPreferencesRepository(app)
    private val mutableState = MutableStateFlow(OfflineBibleState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null

    fun open(language: String) {
        if (loadJob?.isActive == true || state.value.bible != null) return
        loadJob = viewModelScope.launch {
            attempt(R.string.bible_load_failed) {
                val saved = prefs.getSnapshot().offlineBibleEdition
                val initial = OfflineEdition.entries.firstOrNull { it.asset == saved } ?: when (language) {
                    "ru" -> OfflineEdition.RUSSIAN
                    "es" -> OfflineEdition.SPANISH
                    "fr" -> OfflineEdition.FRENCH_SBL
                    "bg" -> OfflineEdition.BULGARIAN
                    else -> OfflineEdition.ENGLISH
                }
                load(if (initial == OfflineEdition.IMPORTED && !source.hasImported) OfflineEdition.ENGLISH else initial)
            }
        }
    }

    fun select(edition: OfflineEdition) = runIfIdle(R.string.bible_load_failed) { load(edition) }

    fun importUsfm(uri: Uri) = runIfIdle(R.string.bible_import_failed) {
        val bible = withContext(Dispatchers.IO) { source.importUsfm(uri) }
        prefs.setOfflineBibleEdition(bible.edition.asset)
        mutableState.update { it.copy(bible = bible, hasImported = true, message = R.string.bible_import_done) }
    }

    fun importFavorites(uri: Uri) = runIfIdle(R.string.bible_favorites_import_failed) {
        val ids = withContext(Dispatchers.IO) { source.importFavorites(uri) }
        if (ids.isNotEmpty()) prefs.mergeOfflineFavorites(ids)
        mutableState.update { it.copy(message = if (ids.isEmpty()) R.string.bible_favorites_empty_file else R.string.bible_favorites_import_done) }
    }

    fun exportFavorites(uri: Uri, ids: Set<String>) = runIfIdle(R.string.bible_favorites_export_failed) {
        withContext(Dispatchers.IO) { source.exportFavorites(uri, ids) }
        mutableState.update { it.copy(message = R.string.bible_favorites_export_done) }
    }

    fun toggleFavorite(id: String) { viewModelScope.launch { prefs.toggleOfflineFavorite(id) } }
    fun setBracketMode(mode: BibleBracketMode) {
        viewModelScope.launch {
            prefs.setBibleBracketMode(mode)
            SelahWidgetUpdater.updateAllWidgets(getApplication())
        }
    }

    private suspend fun load(edition: OfflineEdition) {
        val bible = withContext(Dispatchers.IO) { source.load(edition) }
        prefs.setOfflineBibleEdition(edition.asset)
        mutableState.update { it.copy(bible = bible, hasImported = source.hasImported) }
    }

    private fun runIfIdle(error: Int, block: suspend () -> Unit) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch { attempt(error, block) }
    }

    private suspend fun attempt(error: Int, block: suspend () -> Unit) {
        mutableState.update { it.copy(busy = true, message = null) }
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mutableState.update { it.copy(message = error) }
        } finally {
            mutableState.update { it.copy(busy = false) }
        }
    }
}

internal data class OfflineBibleState(
    val bible: OfflineBible? = null,
    val hasImported: Boolean = false,
    val busy: Boolean = false,
    val message: Int? = null
)
