package com.example.offline

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.SelahPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflineBibleScreen(
    viewModel: OfflineBibleViewModel,
    preferences: SelahPreferences,
    onClose: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val bible = state.bible
    val language = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language
    val systemLanguage = android.content.res.Resources.getSystem().configuration.locales[0].language
    val brackets = preferences.bibleBracketMode
    val favorites = preferences.offlineFavoriteIds
    var canon by rememberSaveable { mutableStateOf(CanonFilter.ALL) }
    var bookId by rememberSaveable { mutableStateOf<String?>(null) }
    var chapterNumber by rememberSaveable { mutableStateOf<Int?>(null) }
    var targetVerse by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val book = bible?.books?.find { it.id == bookId }
    val chapter = book?.chapters?.find { it.number == chapterNumber }
    val editionTitle = bible?.edition?.let { stringResource(it.titleRes) }

    fun back() {
        when {
            chapterNumber != null -> { chapterNumber = null; targetVerse = null }
            bookId != null -> bookId = null
            else -> onClose()
        }
    }

    BackHandler { back() }
    LaunchedEffect(viewModel) { viewModel.open(if (language == "en") systemLanguage else language) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            bookId = null
            chapterNumber = null
            canon = CanonFilter.ALL
            viewModel.importUsfm(uri)
        }
    }
    val favoriteImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importFavorites(uri)
    }
    val favoriteExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportFavorites(uri, favorites)
    }
    val matches by produceState<List<OfflineHit>?>(null, bible, query, canon, brackets, savedOnly, favorites, book) {
        value = null
        if (bible != null && book == null && (savedOnly || query.trim().length >= 2)) {
            value = withContext(Dispatchers.Default) {
                if (savedOnly) bible.saved(favorites).filter {
                    canon.includes(it.book) && (query.isBlank() || it.book.title.contains(query.trim(), true) ||
                        brackets.apply(it.verse.text).contains(query.trim(), true))
                }.toList() else bible.search(query, canon, brackets)
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("offline_bible_screen"),
        topBar = {
            TopAppBar(
                title = { Text(book?.let { if (chapter == null) it.title else "${it.title} ${chapter.number}" } ?: stringResource(R.string.bible_full_title)) },
                navigationIcon = {
                    IconButton(onClick = ::back) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.reader_back))
                    }
                },
                actions = {
                    TextButton(onClick = { menu = true }, enabled = !state.busy) { Text(stringResource(R.string.bible_options)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        OfflineEdition.entries.filter { it != OfflineEdition.IMPORTED || state.hasImported }.forEach { edition ->
                            DropdownMenuItem(text = { Text(stringResource(edition.titleRes)) }, onClick = {
                                menu = false
                                bookId = null
                                chapterNumber = null
                                canon = CanonFilter.ALL
                                viewModel.select(edition)
                            })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.bible_import_usfm)) }, onClick = {
                            menu = false
                            importer.launch(arrayOf("*/*"))
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.bible_favorites_import)) }, onClick = {
                            menu = false
                            favoriteImporter.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.bible_favorites_export)) }, onClick = {
                            menu = false
                            favoriteExporter.launch("slovo-favorites.json")
                        }, enabled = favorites.isNotEmpty())
                        BibleBracketMode.entries.forEach { mode ->
                            DropdownMenuItem(text = { Text((if (mode == brackets) "✓ " else "") + stringResource(mode.titleRes)) }, onClick = {
                                menu = false
                                viewModel.setBracketMode(mode)
                            })
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.message?.let { Text(stringResource(it), Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            if (bible != null) {
                when {
                    book != null && chapter != null -> {
                        val listState = rememberLazyListState()
                        LaunchedEffect(book.id, chapter.number, targetVerse) {
                            val index = chapter.verses.indexOfFirst { it.number == targetVerse }
                            if (index >= 0) listState.scrollToItem(index)
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            items(chapter.verses, key = { it.number }) { verse ->
                                val id = bible.favoriteId(book, chapter, verse)
                                OfflineVerseRow(verse.number, brackets.apply(verse.text), id in favorites,
                                    onFavorite = { viewModel.toggleFavorite(id) }, highlighted = verse.number == targetVerse)
                            }
                        }
                    }
                    book != null -> LazyColumn(Modifier.fillMaxSize()) {
                        items(book.chapters, key = { it.number }) { entry ->
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.bible_chapter_number, entry.number)) },
                                modifier = Modifier.clickable { targetVerse = null; chapterNumber = entry.number }
                            )
                        }
                    }
                    else -> {
                        editionTitle?.let { Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium) }
                        OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            label = { Text(stringResource(R.string.bible_search)) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FilterChip(selected = savedOnly, onClick = { savedOnly = !savedOnly }, label = { Text(stringResource(R.string.library_filter_saved)) }) }
                            items(CanonFilter.entries) { filter ->
                                FilterChip(selected = canon == filter, onClick = { canon = filter }, label = { Text(stringResource(filter.titleRes)) })
                            }
                        }
                        val visibleBooks = remember(bible, canon, query) {
                            bible.books.filter { canon.includes(it) && it.title.contains(query.trim(), ignoreCase = true) }
                        }
                        val hits = matches
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                            if (!savedOnly) items(visibleBooks, key = { "book:${it.id}" }) { entry ->
                                ListItem(headlineContent = { Text(entry.title) }, modifier = Modifier.clickable { bookId = entry.id })
                            }
                            if (hits != null) {
                                items(hits, key = { "hit:${it.book.id}:${it.chapter.number}:${it.verse.number}" }) { hit ->
                                    val id = bible.favoriteId(hit.book, hit.chapter, hit.verse)
                                    OfflineVerseRow("${hit.book.title} ${hit.chapter.number}:${hit.verse.number}", brackets.apply(hit.verse.text), id in favorites,
                                        onFavorite = { viewModel.toggleFavorite(id) }, onClick = {
                                            bookId = hit.book.id
                                            chapterNumber = hit.chapter.number
                                            targetVerse = hit.verse.number
                                        })
                                }
                            }
                            if (((savedOnly || visibleBooks.isEmpty()) && hits?.isEmpty() == true) ||
                                (!savedOnly && visibleBooks.isEmpty() && query.trim().length < 2)) {
                                item { Text(stringResource(R.string.bible_no_results), Modifier.padding(16.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineVerseRow(
    reference: String,
    text: String,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onClick: (() -> Unit)? = null,
    highlighted: Boolean = false
) {
    ListItem(
        colors = if (highlighted) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            else ListItemDefaults.colors(),
        headlineContent = { Text(reference, style = MaterialTheme.typography.labelLarge) },
        supportingContent = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        trailingContent = {
            IconButton(onClick = onFavorite) {
                Icon(if (favorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    stringResource(if (favorite) R.string.action_favorite_remove else R.string.action_favorite_add))
            }
        },
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    )
}
