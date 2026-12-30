package com.example.offline

import com.example.ui.components.appLocaleValues
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AppLanguage
import com.example.model.SelahPreferences
import com.example.ui.theme.bodySansFontFamily
import com.example.ui.theme.editorialSerifFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflineBibleScreen(
    viewModel: OfflineBibleViewModel,
    preferences: SelahPreferences,
    onCopyText: (String) -> Unit = {},
    onShareText: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val bible = state.bible
    val language = LocalConfiguration.current.locales[0].language
    val systemLanguage = android.content.res.Resources.getSystem().configuration.locales[0].language
    val brackets = preferences.bibleBracketMode
    val favorites = preferences.offlineFavoriteIds

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMsg = stringResource(R.string.snackbar_copied)
    val savedMsg = stringResource(R.string.snackbar_saved)
    val removedMsg = stringResource(R.string.snackbar_removed)

    var canon by rememberSaveable { mutableStateOf(CanonFilter.ALL) }
    var bookId by rememberSaveable { mutableStateOf<String?>(null) }
    var chapterNumber by rememberSaveable { mutableStateOf<Int?>(null) }
    var targetVerse by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var showOptionsSheet by remember { mutableStateOf(false) }

    val book = bible?.books?.find { it.id == bookId }
    val chapterIndex = book?.chapters?.indexOfFirst { it.number == chapterNumber } ?: -1
    val chapter = if (chapterIndex >= 0) book?.chapters?.get(chapterIndex) else null
    val editionTitle = bible?.edition?.let { stringResource(it.titleRes) }
    val scriptLang = if (bible?.edition?.usesCyrillicScript == true) AppLanguage.BULGARIAN else AppLanguage.ENGLISH
    val editionSans = bodySansFontFamily(scriptLang)
    val editionSerif = editorialSerifFontFamily(scriptLang)
    val uiSans = bodySansFontFamily(preferences.appLanguage)

    fun back() {
        when {
            chapterNumber != null -> {
                chapterNumber = null
                targetVerse = null
            }
            bookId != null -> bookId = null
            else -> onClose()
        }
    }

    BackHandler { back() }
    LaunchedEffect(viewModel) { viewModel.open(if (language == "en") systemLanguage else language) }

    val statusMessageText = state.message?.let { stringResource(it) }
    LaunchedEffect(statusMessageText) {
        if (statusMessageText != null) {
            snackbarHostState.showSnackbar(statusMessageText)
        }
    }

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

    val savedCountInEdition by produceState(0, bible, favorites) {
        value = if (bible == null || favorites.isEmpty()) 0 else withContext(Dispatchers.Default) {
            bible.saved(favorites).count()
        }
    }

    fun toggleFavoriteWithFeedback(id: String) {
        val wasSaved = id in favorites
        viewModel.toggleFavorite(id)
        scope.launch { snackbarHostState.showSnackbar(if (wasSaved) removedMsg else savedMsg) }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("offline_bible_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (book != null) {
                        Text(
                            text = if (chapter == null) book.title else "${book.title} ${chapter.number}",
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = editionSans),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::back) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back)
                        )
                    }
                },
                actions = {
                    if (bible != null) {
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(enabled = !state.busy) { showOptionsSheet = true }
                                .testTag("offline_edition_chip"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = bible.edition.shortCode,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = editionSans),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = stringResource(R.string.cd_change_translation),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { showOptionsSheet = true },
                        enabled = !state.busy,
                        modifier = Modifier.testTag("offline_options_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.bible_options)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            if (book != null && chapter != null && book.chapters.size > 1) {
                val prevChapter = book.chapters.getOrNull(chapterIndex - 1)
                val nextChapter = book.chapters.getOrNull(chapterIndex + 1)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (prevChapter != null) {
                                    chapterNumber = prevChapter.number
                                    targetVerse = null
                                }
                            },
                            enabled = prevChapter != null,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = prevChapter?.let { stringResource(R.string.bible_chapter_short, it.number) }
                                    ?: stringResource(R.string.bible_prev_chapter),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "${chapter.number} / ${book.chapters.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                if (nextChapter != null) {
                                    chapterNumber = nextChapter.number
                                    targetVerse = null
                                }
                            },
                            enabled = nextChapter != null,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = nextChapter?.let { stringResource(R.string.bible_chapter_short, it.number) }
                                    ?: stringResource(R.string.bible_next_chapter),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
            ) {
                if (state.busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (bible != null) {
                    when {
                        // View 3: Chapter Reader
                        book != null && chapter != null -> {
                            val listState = rememberLazyListState()
                            var selectedVerseNumber by rememberSaveable(book.id, chapter.number, targetVerse) {
                                mutableStateOf(targetVerse)
                            }

                            LaunchedEffect(book.id, chapter.number, targetVerse) {
                                val index = chapter.verses.indexOfFirst { it.number == targetVerse }
                                if (index >= 0) {
                                    // Offset by 1 because item 0 is the editorial chapter header.
                                    listState.scrollToItem(index + 1)
                                } else {
                                    listState.scrollToItem(0)
                                }
                            }

                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item(key = "chapter_header") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = bible.edition.shortCode,
                                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = editionSans),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                                )
                                            }
                                            editionTitle?.let {
                                                Text(
                                                    text = it,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = editionSans),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        Text(
                                            text = "${book.title} ${chapter.number}",
                                            style = MaterialTheme.typography.displaySmall.copy(fontFamily = editionSerif),
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                }

                                items(chapter.verses, key = { it.number }) { verse ->
                                    val id = bible.favoriteId(book, chapter, verse)
                                    val displayText = brackets.apply(verse.text)
                                    val isFavorite = id in favorites
                                    val isHighlighted = verse.number == selectedVerseNumber
                                    val formattedShare = "\"$displayText\"\n— ${book.title} ${chapter.number}:${verse.number} (${bible.edition.shortCode})"

                                    ReaderVerseItem(
                                        verseNumber = verse.number,
                                        text = displayText,
                                        language = scriptLang,
                                        isFavorite = isFavorite,
                                        isHighlighted = isHighlighted,
                                        onToggleHighlight = {
                                            selectedVerseNumber = if (isHighlighted) null else verse.number
                                        },
                                        onToggleFavorite = { toggleFavoriteWithFeedback(id) },
                                        onCopy = {
                                            onCopyText(formattedShare)
                                            scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
                                        },
                                        onShare = { onShareText(formattedShare) }
                                    )
                                }

                                item(key = "chapter_footer_spacer") {
                                    Spacer(modifier = Modifier.height(24.dp))
                                }
                            }
                        }

                        // View 2: Chapter Grid Picker
                        book != null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .padding(top = 4.dp, bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = book.title,
                                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = editionSerif),
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = buildString {
                                        append(stringResource(R.string.bible_chapters_count, book.chapters.size))
                                        editionTitle?.let { append(" · $it") }
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = uiSans),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 64.dp),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(book.chapters, key = { it.number }) { entry ->
                                    Surface(
                                        modifier = Modifier
                                            .height(54.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .clickable {
                                                targetVerse = null
                                                chapterNumber = entry.number
                                            },
                                        shape = RoundedCornerShape(18.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                        )
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = entry.number.toString(),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // View 1: Books & Search
                        else -> {
                            val canonCounts = remember(bible) {
                                CanonFilter.entries.associateWith { filter ->
                                    bible.books.count(filter::includes)
                                }
                            }
                            val showCanonFilters = bible.books.size > 66 || (canonCounts[CanonFilter.EXTRA] ?: 0) > 0

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .padding(top = 4.dp, bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = stringResource(R.string.bible_full_title),
                                        style = MaterialTheme.typography.displaySmall,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    if (editionTitle != null) {
                                        Surface(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable { showOptionsSheet = true },
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ) {
                                            Text(
                                                text = "$editionTitle · ${stringResource(R.string.bible_books_count, bible.books.size)}",
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = editionSans),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.bible_search),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = stringResource(R.string.cd_search_scriptures)
                                        )
                                    },
                                    trailingIcon = {
                                        if (query.isNotEmpty()) {
                                            IconButton(onClick = { query = "" }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.cd_clear_search)
                                                )
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = CircleShape,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                item {
                                    FilterChip(
                                        selected = savedOnly,
                                        onClick = { savedOnly = !savedOnly },
                                        label = {
                                            val label = if (savedCountInEdition > 0) {
                                                "${stringResource(R.string.library_filter_saved)} ($savedCountInEdition)"
                                            } else {
                                                stringResource(R.string.library_filter_saved)
                                            }
                                            Text(label)
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (savedOnly) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        shape = CircleShape
                                    )
                                }
                                if (showCanonFilters) {
                                    items(CanonFilter.entries.filter { (canonCounts[it] ?: 0) > 0 }) { filter ->
                                        val count = canonCounts[filter] ?: 0
                                        FilterChip(
                                            selected = !savedOnly && canon == filter,
                                            onClick = {
                                                savedOnly = false
                                                canon = filter
                                            },
                                            label = { Text("${stringResource(filter.titleRes)} ($count)") },
                                            shape = CircleShape
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            val trimmedQuery = query.trim()
                            val visibleBooks = remember(bible, canon, trimmedQuery) {
                                bible.books.filter {
                                    canon.includes(it) && it.title.contains(trimmedQuery, ignoreCase = true)
                                }
                            }
                            val groupedBooks = remember(visibleBooks) {
                                val sections = linkedMapOf<BookSection, MutableList<OfflineBook>>()
                                for (entry in visibleBooks) {
                                    sections.getOrPut(sectionOfBook(entry)) { mutableListOf() }.add(entry)
                                }
                                sections.toList()
                            }
                            val hits = matches
                            val isEmpty = ((savedOnly || visibleBooks.isEmpty()) && hits?.isEmpty() == true) ||
                                (!savedOnly && visibleBooks.isEmpty() && trimmedQuery.length < 2)

                            if (isEmpty) {
                                OfflineEmptyState(
                                    isSavedEmpty = savedOnly && trimmedQuery.isBlank()
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!savedOnly) {
                                        val showHeaders = groupedBooks.size > 1
                                        groupedBooks.forEach { (section, sectionBooks) ->
                                            if (showHeaders) {
                                                item(key = "section:${section.name}") {
                                                    Text(
                                                        text = stringResource(section.titleRes),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(
                                                            start = 6.dp,
                                                            top = 10.dp,
                                                            bottom = 2.dp
                                                        )
                                                    )
                                                }
                                            }
                                            items(sectionBooks, key = { "book:${it.id}" }) { entry ->
                                                BookIndexCard(
                                                    book = entry,
                                                    fontFamily = editionSans,
                                                    onClick = { bookId = entry.id }
                                                )
                                            }
                                        }
                                    }

                                    if (hits != null && hits.isNotEmpty()) {
                                        items(hits, key = { "hit:${it.book.id}:${it.chapter.number}:${it.verse.number}" }) { hit ->
                                            val id = bible.favoriteId(hit.book, hit.chapter, hit.verse)
                                            OfflineHitCard(
                                                reference = "${hit.book.title} ${hit.chapter.number}:${hit.verse.number}",
                                                text = brackets.apply(hit.verse.text),
                                                editionCode = bible.edition.shortCode,
                                                language = scriptLang,
                                                isFavorite = id in favorites,
                                                onFavorite = { toggleFavoriteWithFeedback(id) },
                                                onClick = {
                                                    bookId = hit.book.id
                                                    chapterNumber = hit.chapter.number
                                                    targetVerse = hit.verse.number
                                                }
                                            )
                                        }
                                    }

                                    item(key = "list_bottom_spacer") {
                                        Spacer(modifier = Modifier.height(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showOptionsSheet) {
        val hostContext = LocalContext.current
        val hostConfig = LocalConfiguration.current
        OfflineBibleOptionsSheet(
            hostContext = hostContext,
            hostConfig = hostConfig,
            selectedEdition = bible?.edition,
            hasImported = state.hasImported,
            selectedBracketMode = brackets,
            canExportFavorites = favorites.isNotEmpty(),
            onSelectEdition = { edition ->
                showOptionsSheet = false
                bookId = null
                chapterNumber = null
                targetVerse = null
                canon = CanonFilter.ALL
                viewModel.select(edition)
            },
            onSelectBracketMode = { mode -> viewModel.setBracketMode(mode) },
            onImportUsfm = {
                showOptionsSheet = false
                importer.launch(arrayOf("*/*"))
            },
            onImportFavorites = {
                showOptionsSheet = false
                favoriteImporter.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
            },
            onExportFavorites = {
                showOptionsSheet = false
                favoriteExporter.launch("slovo-favorites.json")
            },
            onDismiss = { showOptionsSheet = false }
        )
    }
}

@Composable
private fun BookIndexCard(
    book: OfflineBook,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = fontFamily),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.bible_chapters_count, book.chapters.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ReaderVerseItem(
    verseNumber: String,
    text: String,
    language: AppLanguage,
    isFavorite: Boolean,
    isHighlighted: Boolean,
    onToggleHighlight: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit
) {
    val sans = bodySansFontFamily(language)
    val serif = editorialSerifFontFamily(language)
    val numberColor = if (isHighlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    }
    val bodyColor = if (isHighlighted) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
    }

    val annotated = remember(verseNumber, text, language, isHighlighted, numberColor, bodyColor) {
        buildAnnotatedString {
            withStyle(
                SpanStyle(
                    fontFamily = sans,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = numberColor,
                    baselineShift = BaselineShift.Superscript
                )
            ) {
                append("$verseNumber  ")
            }
            withStyle(
                SpanStyle(
                    fontFamily = serif,
                    fontSize = 19.sp,
                    fontWeight = if (isHighlighted) FontWeight.Medium else FontWeight.Normal,
                    color = bodyColor
                )
            ) {
                append(text)
            }
        }
    }

    if (isHighlighted) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable(onClick = onToggleHighlight),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.5.dp)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = annotated,
                        lineHeight = 31.sp,
                        modifier = Modifier.weight(1f)
                    )
                }

                AnimatedVisibility(visible = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VerseActionPill(
                            icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            label = stringResource(if (isFavorite) R.string.action_saved else R.string.action_save),
                            selected = isFavorite,
                            onClick = onToggleFavorite,
                            modifier = Modifier.weight(1f)
                        )
                        VerseActionPill(
                            icon = Icons.Outlined.ContentCopy,
                            label = stringResource(R.string.action_copy),
                            selected = false,
                            onClick = onCopy,
                            modifier = Modifier.weight(1f)
                        )
                        VerseActionPill(
                            icon = Icons.Outlined.Share,
                            label = stringResource(R.string.action_share),
                            selected = false,
                            onClick = onShare,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onToggleHighlight)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = annotated,
                lineHeight = 31.sp,
                modifier = Modifier.weight(1f)
            )
            if (isFavorite) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = stringResource(R.string.action_saved),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun VerseActionPill(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OfflineHitCard(
    reference: String,
    text: String,
    editionCode: String,
    language: AppLanguage,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = reference,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = bodySansFontFamily(language)),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = editionCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = onFavorite, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.action_favorite_remove else R.string.action_favorite_add
                        ),
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = editorialSerifFontFamily(language),
                    fontSize = 17.sp,
                    lineHeight = 26.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
    }
}

@Composable
private fun OfflineEmptyState(isSavedEmpty: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isSavedEmpty) Icons.Rounded.BookmarkBorder else Icons.Rounded.SearchOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(
                if (isSavedEmpty) R.string.library_empty_saved_title else R.string.library_empty_search_title
            ),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(
                if (isSavedEmpty) R.string.bible_empty_saved_body else R.string.bible_no_results
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineBibleOptionsSheet(
    hostContext: android.content.Context,
    hostConfig: android.content.res.Configuration,
    selectedEdition: OfflineEdition?,
    hasImported: Boolean,
    selectedBracketMode: BibleBracketMode,
    canExportFavorites: Boolean,
    onSelectEdition: (OfflineEdition) -> Unit,
    onSelectBracketMode: (BibleBracketMode) -> Unit,
    onImportUsfm: () -> Unit,
    onImportFavorites: () -> Unit,
    onExportFavorites: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val appLocale = appLocaleValues()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) { CompositionLocalProvider(*appLocale) {
        // Re-provide the host activity's localized Context & Configuration inside the sheet window
        // so in-app language overrides persist inside the modal popup (fixing Bug #3).
        CompositionLocalProvider(
            LocalContext provides hostContext,
            LocalConfiguration provides hostConfig
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.bible_options_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.bible_options_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stringResource(R.string.bible_section_editions),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                OfflineEdition.entries
                    .filter { it != OfflineEdition.IMPORTED || hasImported }
                    .forEach { edition ->
                        val isSelected = edition == selectedEdition
                        val itemFont = bodySansFontFamily(
                            if (edition.usesCyrillicScript) AppLanguage.BULGARIAN else AppLanguage.ENGLISH
                        )
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { onSelectEdition(edition) }
                                .testTag("offline_edition_option_${edition.asset}"),
                            shape = RoundedCornerShape(22.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            border = if (isSelected) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    }
                                ) {
                                    Text(
                                        text = edition.shortCode,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = itemFont),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(edition.titleRes),
                                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = itemFont),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = stringResource(edition.subtitleRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }

                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = stringResource(R.string.cd_selected),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.bible_section_brackets),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    BibleBracketMode.entries.forEachIndexed { index, mode ->
                        val shortLabel = when (mode) {
                            BibleBracketMode.ORIGINAL -> R.string.bible_brackets_short_original
                            BibleBracketMode.HIDE_MARKS -> R.string.bible_brackets_short_marks
                            BibleBracketMode.HIDE_CONTENT -> R.string.bible_brackets_short_content
                        }
                        SegmentedButton(
                            selected = selectedBracketMode == mode,
                            onClick = { onSelectBracketMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = BibleBracketMode.entries.size
                            )
                        ) {
                            Text(
                                text = stringResource(shortLabel),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.bible_section_import_backup),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                SheetActionRow(
                    icon = Icons.Rounded.UploadFile,
                    label = stringResource(R.string.bible_import_usfm),
                    enabled = true,
                    onClick = onImportUsfm
                )
                SheetActionRow(
                    icon = Icons.Rounded.Download,
                    label = stringResource(R.string.bible_favorites_import),
                    enabled = true,
                    onClick = onImportFavorites
                )
                SheetActionRow(
                    icon = Icons.Rounded.Upload,
                    label = stringResource(R.string.bible_favorites_export),
                    enabled = canExportFavorites,
                    onClick = onExportFavorites
                )
            }
        }
    } }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (enabled) 1f else 0.5f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.7f else 0.3f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
