package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import com.example.MainActivity
import com.example.R
import com.example.data.BibleCorpus
import com.example.data.SelahPreferencesRepository
import com.example.model.DailyVerse
import com.example.model.SelahPreferences
import com.example.model.WidgetColorStyle
import com.example.model.WidgetSize
import com.example.util.WidgetTextRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object SelahWidgetUpdater {

    const val EXTRA_VERSE_ID = "com.example.EXTRA_VERSE_ID"
    const val EXTRA_OPEN_CHAPTER = "com.example.EXTRA_OPEN_CHAPTER"
    const val EXTRA_WIDGET_SIZE = "com.example.EXTRA_WIDGET_SIZE"

    data class ActiveHomeWidget(
        val widgetId: Int,
        val size: WidgetSize
    )

    /**
     * Inspects all currently placed Selah widgets on the user's home screen and resolves each
     * widget's true current [WidgetSize] (including widgets the user manually resized).
     */
    fun detectActiveHomeWidgets(context: Context): List<ActiveHomeWidget> {
        val appContext = context.applicationContext
        val manager = runCatching { AppWidgetManager.getInstance(appContext) }.getOrNull()
            ?: return emptyList()
        val providers = listOf(
            DailyVerseSmallWidgetProvider::class.java to WidgetSize.SMALL,
            DailyVerseMediumWidgetProvider::class.java to WidgetSize.MEDIUM,
            DailyVerseLargeWidgetProvider::class.java to WidgetSize.LARGE
        )
        val active = ArrayList<ActiveHomeWidget>()
        for ((providerClass, defaultSize) in providers) {
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(appContext, providerClass))
            }.getOrNull() ?: continue
            for (id in ids) {
                val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
                val resolvedSize = resolveSizeFromOptions(appContext, options, defaultSize)
                active.add(ActiveHomeWidget(widgetId = id, size = resolvedSize))
            }
        }
        return active.sortedBy { it.widgetId }
    }

    internal fun resolveSizeFromOptions(
        context: Context,
        options: Bundle?,
        fallbackSize: WidgetSize
    ): WidgetSize {
        if (options == null) return fallbackSize
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val reportedSizes = BundleCompat.getParcelableArrayList(
                options,
                AppWidgetManager.OPTION_APPWIDGET_SIZES,
                SizeF::class.java
            )?.filter { it.width >= 80f && it.height >= 80f }.orEmpty()

            if (reportedSizes.isNotEmpty()) {
                val chosen = if (reportedSizes.size == 1) {
                    reportedSizes.first()
                } else if (isLandscape) {
                    reportedSizes.maxBy { it.width / it.height }
                } else {
                    reportedSizes.minBy { it.width / it.height }
                }
                return classifySize(chosen.width, chosen.height, fallbackSize)
            }
        }

        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)

        val w = if (isLandscape && maxW >= 80) maxW else minW
        val h = if (isLandscape && minH >= 80) minH else if (maxH >= 80) maxH else minH
        return if (w >= 80 && h >= 80) {
            classifySize(w.toFloat(), h.toFloat(), fallbackSize)
        } else {
            fallbackSize
        }
    }

    fun updateAllWidgetsAsync(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            updateAllWidgets(appContext)
        }
    }

    suspend fun updateAllWidgets(context: Context) {
        val appContext = context.applicationContext
        BibleCorpus.ensureLoaded(appContext)
        val manager = AppWidgetManager.getInstance(appContext)
        val repo = SelahPreferencesRepository(appContext)
        val prefs = repo.getSnapshot()
        val dailyVerse = WidgetVerses.pick(appContext, prefs)

        updateProvider(appContext, manager, DailyVerseSmallWidgetProvider::class.java, WidgetSize.SMALL, dailyVerse, prefs)
        updateProvider(appContext, manager, DailyVerseMediumWidgetProvider::class.java, WidgetSize.MEDIUM, dailyVerse, prefs)
        updateProvider(appContext, manager, DailyVerseLargeWidgetProvider::class.java, WidgetSize.LARGE, dailyVerse, prefs)
    }

    suspend fun updateSpecificWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        defaultSize: WidgetSize
    ) {
        val appContext = context.applicationContext
        BibleCorpus.ensureLoaded(appContext)
        val repo = SelahPreferencesRepository(appContext)
        val prefs = repo.getSnapshot()
        val dailyVerse = WidgetVerses.pick(appContext, prefs)

        for (widgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(widgetId)
            val views = buildResponsiveRemoteViews(
                context = appContext,
                verse = dailyVerse,
                prefs = prefs,
                options = options,
                fallbackSize = defaultSize
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    suspend fun updateWidgetWithOptions(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        options: Bundle?,
        defaultSize: WidgetSize
    ) {
        val appContext = context.applicationContext
        BibleCorpus.ensureLoaded(appContext)
        val repo = SelahPreferencesRepository(appContext)
        val prefs = repo.getSnapshot()
        val dailyVerse = WidgetVerses.pick(appContext, prefs)
        val resolvedOptions = options ?: appWidgetManager.getAppWidgetOptions(appWidgetId)
        val views = buildResponsiveRemoteViews(
            context = appContext,
            verse = dailyVerse,
            prefs = prefs,
            options = resolvedOptions,
            fallbackSize = defaultSize
        )
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun updateProvider(
        context: Context,
        manager: AppWidgetManager,
        providerClass: Class<*>,
        defaultSize: WidgetSize,
        verse: DailyVerse,
        prefs: SelahPreferences
    ) {
        val component = ComponentName(context, providerClass)
        val ids = manager.getAppWidgetIds(component)
        if (ids.isEmpty()) return
        for (id in ids) {
            val options = manager.getAppWidgetOptions(id)
            val views = buildResponsiveRemoteViews(context, verse, prefs, options, defaultSize)
            manager.updateAppWidget(id, views)
        }
    }

    fun requestPinWidget(context: Context, size: WidgetSize): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false

        val providerClass = when (size) {
            WidgetSize.SMALL -> DailyVerseSmallWidgetProvider::class.java
            WidgetSize.MEDIUM -> DailyVerseMediumWidgetProvider::class.java
            WidgetSize.LARGE -> DailyVerseLargeWidgetProvider::class.java
        }
        val component = ComponentName(context, providerClass)
        return manager.requestPinAppWidget(component, null, null)
    }

    private fun buildResponsiveRemoteViews(
        context: Context,
        verse: DailyVerse,
        prefs: SelahPreferences,
        options: Bundle?,
        fallbackSize: WidgetSize
    ): RemoteViews {
        val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val maxW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
        val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
        val maxH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val reportedSizes = options?.let {
                BundleCompat.getParcelableArrayList(
                    it,
                    AppWidgetManager.OPTION_APPWIDGET_SIZES,
                    SizeF::class.java
                )
            }
                ?.filter { it.width >= 80f && it.height >= 80f }
                ?.distinctBy { it.width.roundToInt() to it.height.roundToInt() }
                .orEmpty()

            when {
                reportedSizes.size == 1 -> {
                    val exact = reportedSizes.first()
                    val category = classifySize(exact.width, exact.height, fallbackSize)
                    buildSingleSizeViews(
                        context = context,
                        verse = verse,
                        prefs = prefs,
                        size = category,
                        widthDp = exact.width,
                        heightDp = exact.height
                    )
                }

                reportedSizes.size > 1 -> {
                    val sizeMap = LinkedHashMap<SizeF, RemoteViews>()
                    for (reported in reportedSizes.take(4)) {
                        val category = classifySize(reported.width, reported.height, fallbackSize)
                        sizeMap[reported] = buildSingleSizeViews(
                            context = context,
                            verse = verse,
                            prefs = prefs,
                            size = category,
                            widthDp = reported.width,
                            heightDp = reported.height
                        )
                    }
                    RemoteViews(sizeMap)
                }

                minW >= 80 && (maxH >= 80 || minH >= 80) -> {
                    // Android contract: portrait is (MIN_WIDTH, MAX_HEIGHT), landscape is (MAX_WIDTH, MIN_HEIGHT).
                    val portraitW = minW.toFloat()
                    val portraitH = (if (maxH >= 80) maxH else minH).toFloat()
                    val landscapeW = (if (maxW >= 80) maxW else minW).toFloat()
                    val landscapeH = (if (minH >= 80) minH else maxH).toFloat()

                    val portraitCategory = classifySize(portraitW, portraitH, fallbackSize)
                    val portraitViews = buildSingleSizeViews(
                        context = context,
                        verse = verse,
                        prefs = prefs,
                        size = portraitCategory,
                        widthDp = portraitW,
                        heightDp = portraitH
                    )

                    if (abs(landscapeW - portraitW) > 16f || abs(landscapeH - portraitH) > 16f) {
                        val landscapeCategory = classifySize(landscapeW, landscapeH, fallbackSize)
                        val landscapeViews = buildSingleSizeViews(
                            context = context,
                            verse = verse,
                            prefs = prefs,
                            size = landscapeCategory,
                            widthDp = landscapeW,
                            heightDp = landscapeH
                        )
                        val sizeMap = LinkedHashMap<SizeF, RemoteViews>()
                        sizeMap[SizeF(portraitW, portraitH)] = portraitViews
                        sizeMap[SizeF(landscapeW, landscapeH)] = landscapeViews
                        RemoteViews(sizeMap)
                    } else {
                        portraitViews
                    }
                }

                else -> {
                    // Initial layout before launcher reports host bounds; onAppWidgetOptionsChanged
                    // immediately refreshes with exact dimensions once placed.
                    buildSingleSizeViews(
                        context = context,
                        verse = verse,
                        prefs = prefs,
                        size = fallbackSize,
                        widthDp = defaultWidthDp(fallbackSize),
                        heightDp = defaultHeightDp(fallbackSize)
                    )
                }
            }
        } else {
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val rawW = if (isLandscape && maxW >= 80) maxW else minW
            val rawH = if (isLandscape && minH >= 80) minH else if (maxH >= 80) maxH else minH
            val w = if (rawW >= 80) rawW.toFloat() else defaultWidthDp(fallbackSize)
            val h = if (rawH >= 80) rawH.toFloat() else defaultHeightDp(fallbackSize)
            val resolvedSize = classifySize(w, h, fallbackSize)
            buildSingleSizeViews(context, verse, prefs, resolvedSize, w, h)
        }
    }

    internal fun classifySize(widthDp: Float, heightDp: Float, fallback: WidgetSize): WidgetSize {
        if (widthDp <= 0f || heightDp <= 0f) return fallback
        return when {
            widthDp > heightDp * 1.38f -> WidgetSize.MEDIUM
            widthDp >= 205f && heightDp < 200f -> WidgetSize.MEDIUM
            min(widthDp, heightDp) >= 200f -> WidgetSize.LARGE
            widthDp < 205f && heightDp < 225f -> WidgetSize.SMALL
            else -> WidgetSize.LARGE
        }
    }

    private fun defaultWidthDp(size: WidgetSize): Float = when (size) {
        WidgetSize.SMALL -> 168f
        WidgetSize.MEDIUM -> 336f
        WidgetSize.LARGE -> 336f
    }

    private fun defaultHeightDp(size: WidgetSize): Float = when (size) {
        WidgetSize.SMALL -> 168f
        WidgetSize.MEDIUM -> 168f
        WidgetSize.LARGE -> 336f
    }

    private fun buildSingleSizeViews(
        context: Context,
        verse: DailyVerse,
        prefs: SelahPreferences,
        size: WidgetSize,
        widthDp: Float,
        heightDp: Float
    ): RemoteViews {
        val layoutRes = when (size) {
            WidgetSize.SMALL -> R.layout.widget_daily_verse_small
            WidgetSize.MEDIUM -> R.layout.widget_daily_verse_medium
            WidgetSize.LARGE -> R.layout.widget_daily_verse_large
        }
        val views = RemoteViews(context.packageName, layoutRes)

        val verseText = prefs.bibleBracketMode.apply(verse.textFor(prefs.translation))
        val localizedRef = verse.referenceFor(prefs.translation)
        val palette = resolvePalette(context, prefs.widgetColorStyle)

        // Clear root background so the borderless Material 3 Expressive shape renders directly
        // over the user's wallpaper with zero rectangular backing or border lines.
        views.setInt(R.id.widget_root, "setBackgroundColor", Color.TRANSPARENT)

        // Render both the exact Material 3 Expressive shape fill and typography into a single
        // transparent PNG so Home Screen and Widget Studio match 100% pixel-for-pixel across
        // all 29 shapes and every Android launcher.
        val density = context.resources.displayMetrics.density
        val verseTypeface = WidgetTextRenderer.loadVerseTypeface(
            context,
            prefs.widgetFontStyle,
            prefs.translation.language
        )
        val refTypeface = WidgetTextRenderer.loadReferenceTypeface(
            context,
            prefs.translation.language
        )
        val pngBytes = WidgetTextRenderer.renderWidgetCompositePng(
            verseText = verseText,
            referenceText = localizedRef,
            widthDp = widthDp,
            heightDp = heightDp,
            deviceDensity = density,
            shape = prefs.widgetShape,
            size = size,
            textScale = prefs.widgetTextScale,
            containerColor = palette.containerColor,
            primaryTextColor = palette.primaryTextColor,
            secondaryTextColor = palette.secondaryTextColor,
            verseTypeface = verseTypeface,
            referenceTypeface = refTypeface
        )

        views.setViewVisibility(R.id.widget_content_container, View.GONE)
        views.setViewVisibility(R.id.widget_text_overlay, View.VISIBLE)
        views.setImageViewIcon(
            R.id.widget_text_overlay,
            Icon.createWithData(pngBytes, 0, pngBytes.size)
        )
        views.setContentDescription(R.id.widget_text_overlay, "$verseText — $localizedRef")

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_VERSE_ID, verse.id)
            putExtra(EXTRA_OPEN_CHAPTER, true)
            putExtra(EXTRA_WIDGET_SIZE, size.name)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            size.ordinal + 100,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

        return views
    }

    private data class ResolvedWidgetPalette(
        val containerColor: Int,
        val primaryTextColor: Int,
        val secondaryTextColor: Int
    )

    private fun resolvePalette(context: Context, style: WidgetColorStyle): ResolvedWidgetPalette {
        return when (style) {
            WidgetColorStyle.DYNAMIC_TONAL -> ResolvedWidgetPalette(
                containerColor = ContextCompat.getColor(context, R.color.widget_bg_tonal),
                primaryTextColor = ContextCompat.getColor(context, R.color.widget_text_primary),
                secondaryTextColor = ContextCompat.getColor(context, R.color.widget_text_secondary)
            )
            WidgetColorStyle.DYNAMIC_EXPRESSIVE -> ResolvedWidgetPalette(
                containerColor = ContextCompat.getColor(context, R.color.widget_bg_expressive),
                primaryTextColor = ContextCompat.getColor(context, R.color.widget_expressive_text),
                secondaryTextColor = ContextCompat.getColor(context, R.color.widget_expressive_secondary)
            )
            WidgetColorStyle.HIGH_CONTRAST -> ResolvedWidgetPalette(
                containerColor = ContextCompat.getColor(context, R.color.widget_bg_contrast),
                primaryTextColor = ContextCompat.getColor(context, R.color.widget_contrast_text),
                secondaryTextColor = ContextCompat.getColor(context, R.color.widget_contrast_secondary)
            )
            WidgetColorStyle.SOFT_GLASS -> ResolvedWidgetPalette(
                containerColor = ContextCompat.getColor(context, R.color.widget_bg_translucent),
                primaryTextColor = ContextCompat.getColor(context, R.color.widget_text_primary),
                secondaryTextColor = ContextCompat.getColor(context, R.color.widget_text_secondary)
            )
        }
    }
}
