package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Build
import android.os.PowerManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BibleTranslation
import com.example.model.DailyVerse
import com.example.model.WidgetSize
import com.example.offline.OfflineBibleScreen
import com.example.offline.OfflineBibleViewModel
import com.example.ui.SelahViewModel
import com.example.ui.components.AboutSelahDialog
import com.example.ui.components.TranslationPickerSheet
import com.example.ui.screens.ChapterReaderScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.screens.WidgetStudioScreen
import com.example.ui.theme.SelahTheme
import com.example.widget.SelahWidgetUpdater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: SelahViewModel by viewModels()
    private val offlineBibleViewModel: OfflineBibleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleWidgetDeepLink(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val appLanguage = uiState.preferences.appLanguage
            val baseContext = LocalContext.current
            val localizedContext = remember(baseContext, appLanguage) {
                val config = Configuration(baseContext.resources.configuration).apply {
                    setLocale(appLanguage.locale)
                }
                baseContext.createConfigurationContext(config)
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity
            ) {
                SelahTheme(
                    themeMode = uiState.preferences.appThemeMode,
                    dynamicColor = uiState.preferences.useDynamicColor,
                    language = appLanguage
                ) {
                    SelahApp(
                        viewModel = viewModel,
                        offlineBibleViewModel = offlineBibleViewModel,
                        activityContext = this@MainActivity
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncPreviewSizeWithHomeScreen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetDeepLink(intent)
    }

    private fun handleWidgetDeepLink(intent: Intent?) {
        val widgetSize = WidgetSize.fromId(intent?.getStringExtra(SelahWidgetUpdater.EXTRA_WIDGET_SIZE))
        if (widgetSize != null) {
            viewModel.selectPreviewSize(widgetSize)
        }
        val openChapter = intent?.getBooleanExtra(SelahWidgetUpdater.EXTRA_OPEN_CHAPTER, false) ?: false
        val verseId = intent?.getStringExtra(SelahWidgetUpdater.EXTRA_VERSE_ID)
        if (openChapter && !verseId.isNullOrBlank()) {
            viewModel.openReader(verseId)
        }
    }
}

private enum class SelahDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    TODAY(
        labelRes = R.string.nav_today,
        selectedIcon = Icons.Rounded.WbSunny,
        unselectedIcon = Icons.Outlined.WbSunny,
        tag = "nav_tab_today"
    ),
    WIDGET(
        labelRes = R.string.nav_widget,
        selectedIcon = Icons.Rounded.Widgets,
        unselectedIcon = Icons.Outlined.Widgets,
        tag = "nav_tab_widget"
    ),
    LIBRARY(
        labelRes = R.string.nav_library,
        selectedIcon = Icons.AutoMirrored.Rounded.MenuBook,
        unselectedIcon = Icons.AutoMirrored.Outlined.MenuBook,
        tag = "nav_tab_library"
    )
}

@Composable
private fun SelahApp(
    viewModel: SelahViewModel,
    offlineBibleViewModel: OfflineBibleViewModel,
    activityContext: Context
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by rememberSaveable { mutableStateOf(SelahDestination.TODAY) }
    var showOfflineBible by rememberSaveable { mutableStateOf(false) }
    var showTranslationSheet by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showBatteryDialog by remember { mutableStateOf(false) }

    // Ask once on the first app launch. The user can always change this later
    // from Widget Studio; declining never blocks the app.
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = activityContext.getSystemService(PowerManager::class.java)
            val prefs = activityContext.getSharedPreferences("selah_runtime", Context.MODE_PRIVATE)
            if (powerManager?.isIgnoringBatteryOptimizations(activityContext.packageName) != true &&
                !prefs.getBoolean("battery_prompt_seen", false)
            ) {
                showBatteryDialog = true
            }
        }
    }

    val copiedMsg = stringResource(R.string.snackbar_copied)
    val savedMsg = stringResource(R.string.snackbar_saved)
    val removedMsg = stringResource(R.string.snackbar_removed)
    val pinRequestedMsg = stringResource(R.string.widget_pin_requested)
    val shareChooserTitle = stringResource(R.string.share_chooser_title)

    fun copyVerseToClipboard(verse: DailyVerse, translation: BibleTranslation) {
        val clipboard = activityContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val formatted = "\"${uiState.preferences.bibleBracketMode.apply(verse.textFor(translation))}\"\n— ${verse.referenceFor(translation)} (${translation.code})"
        clipboard?.setPrimaryClip(ClipData.newPlainText("Daily Bible Verse", formatted))
        scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
    }

    fun shareVerse(verse: DailyVerse, translation: BibleTranslation) {
        val formatted = "\"${uiState.preferences.bibleBracketMode.apply(verse.textFor(translation))}\"\n— ${verse.referenceFor(translation)} (${translation.code})"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, formatted)
        }
        activityContext.startActivity(Intent.createChooser(shareIntent, shareChooserTitle))
    }

    fun toggleFavoriteWithFeedback(verseId: String) {
        viewModel.toggleFavorite(verseId) { added ->
            scope.launch {
                snackbarHostState.showSnackbar(if (added) savedMsg else removedMsg)
            }
        }
    }

    val activeReaderVerse = uiState.activeReaderVerse
    if (showOfflineBible && activeReaderVerse == null) {
        OfflineBibleScreen(
            viewModel = offlineBibleViewModel,
            preferences = uiState.preferences,
            onCopyText = { text ->
                val clipboard = activityContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Bible Verse", text))
            },
            onShareText = { text ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                activityContext.startActivity(Intent.createChooser(shareIntent, shareChooserTitle))
            },
            onClose = { showOfflineBible = false }
        )
    } else if (activeReaderVerse != null) {
        ChapterReaderScreen(
            verse = activeReaderVerse,
            translation = uiState.preferences.translation,
            appLanguage = uiState.preferences.appLanguage,
            bracketMode = uiState.preferences.bibleBracketMode,
            isFavorite = activeReaderVerse.id in uiState.preferences.favoriteVerseIds,
            onBack = { viewModel.closeReader() },
            onOpenTranslationPicker = { showTranslationSheet = true },
            onToggleFavorite = { toggleFavoriteWithFeedback(activeReaderVerse.id) },
            onCopyVerse = { copyVerseToClipboard(activeReaderVerse, uiState.preferences.translation) },
            onShareVerse = { shareVerse(activeReaderVerse, uiState.preferences.translation) }
        )
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            SelahDestination.entries.forEach { dest ->
                                val selected = currentTab == dest
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag(dest.tag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            SelahDestination.entries.forEach { dest ->
                                val selected = currentTab == dest
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag(dest.tag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "main_tab_transition"
                        ) { destination ->
                            when (destination) {
                                SelahDestination.TODAY -> TodayScreen(
                                    uiState = uiState,
                                    onOpenTranslationPicker = { showTranslationSheet = true },
                                    onReadChapter = { viewModel.openReader(it) },
                                    onToggleFavorite = { toggleFavoriteWithFeedback(it) },
                                    onCopyVerse = {
                                        copyVerseToClipboard(
                                            uiState.todayVerse,
                                            uiState.preferences.translation
                                        )
                                    },
                                    onShareVerse = {
                                        shareVerse(
                                            uiState.todayVerse,
                                            uiState.preferences.translation
                                        )
                                    },
                                    onOpenWidgetStudio = { currentTab = SelahDestination.WIDGET },
                                    onOpenAbout = { showAboutDialog = true }
                                )

                                SelahDestination.WIDGET -> WidgetStudioScreen(
                                    uiState = uiState,
                                    onSelectPreviewSize = viewModel::selectPreviewSize,
                                    onRequestPinWidget = { size ->
                                        val ok = SelahWidgetUpdater.requestPinWidget(activityContext, size)
                                        if (ok) {
                                            scope.launch { snackbarHostState.showSnackbar(pinRequestedMsg) }
                                        }
                                        ok
                                    },
                                    onSelectShape = viewModel::setWidgetShape,
                                    onSelectColorStyle = viewModel::setWidgetColorStyle,
                                    onSelectFontStyle = viewModel::setWidgetFontStyle,
                                    onSelectTextScale = viewModel::setWidgetTextScale,
                                    onSelectThemeMode = viewModel::setAppThemeMode,
                                    onToggleDynamicColor = viewModel::setUseDynamicColor,
                                    onOpenReader = { viewModel.openReader(it) },
                                    onOpenAbout = { showAboutDialog = true }
                                )

                                SelahDestination.LIBRARY -> LibraryScreen(
                                    uiState = uiState,
                                    onSearchQueryChange = viewModel::updateSearchQuery,
                                    onSelectFilter = viewModel::selectLibraryFilter,
                                    onSelectTheme = viewModel::selectThemeFilter,
                                    onOpenOfflineBible = { showOfflineBible = true },
                                    onOpenVerse = { viewModel.openReader(it) },
                                    onToggleFavorite = { toggleFavoriteWithFeedback(it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBatteryDialog) {
        AlertDialog(
            onDismissRequest = {
                activityContext.getSharedPreferences("selah_runtime", Context.MODE_PRIVATE)
                    .edit().putBoolean("battery_prompt_seen", true).apply()
                showBatteryDialog = false
            },
            title = { Text(stringResource(R.string.battery_prompt_title)) },
            text = { Text(stringResource(R.string.battery_prompt_body)) },
            confirmButton = {
                TextButton(onClick = {
                    activityContext.getSharedPreferences("selah_runtime", Context.MODE_PRIVATE)
                        .edit().putBoolean("battery_prompt_seen", true).apply()
                    showBatteryDialog = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val request = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${activityContext.packageName}")
                        )
                        activityContext.startActivity(request)
                    }
                }) { Text(stringResource(R.string.battery_allow_button)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    activityContext.getSharedPreferences("selah_runtime", Context.MODE_PRIVATE)
                        .edit().putBoolean("battery_prompt_seen", true).apply()
                    showBatteryDialog = false
                }) { Text(stringResource(R.string.battery_later_button)) }
            }
        )
    }

    if (showTranslationSheet) {
        TranslationPickerSheet(
            selectedLanguage = uiState.preferences.appLanguage,
            selected = uiState.preferences.translation,
            onSelectLanguage = { viewModel.setAppLanguage(it) },
            onSelect = { viewModel.selectTranslation(it) },
            onDismiss = { showTranslationSheet = false }
        )
    }

    if (showAboutDialog) {
        AboutSelahDialog(onDismiss = { showAboutDialog = false })
    }
}