package com.example.data

import androidx.datastore.preferences.core.intPreferencesKey
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.BibleTranslation
import com.example.model.SelahPreferences
import com.example.model.WidgetColorStyle
import com.example.model.WidgetFontStyle
import com.example.model.WidgetShape
import com.example.model.WidgetSize
import com.example.model.WidgetTextScale
import com.example.offline.BibleBracketMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.selahDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "selah_preferences"
)

class SelahPreferencesRepository(private val context: Context) {

    private object Keys {
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val TRANSLATION = stringPreferencesKey("translation")
        val FAVORITE_IDS = stringSetPreferencesKey("favorite_verse_ids")
        val WIDGET_SHAPE = stringPreferencesKey("widget_shape")
        val WIDGET_COLOR_STYLE = stringPreferencesKey("widget_color_style")
        val WIDGET_FONT_STYLE = stringPreferencesKey("widget_font_style_v2")
        val WIDGET_TEXT_SCALE = stringPreferencesKey("widget_text_scale")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val BIBLE_BRACKETS = stringPreferencesKey("bible_bracket_mode")
        val OFFLINE_EDITION = stringPreferencesKey("offline_bible_edition")
        val OFFLINE_FAVORITES = stringSetPreferencesKey("offline_bible_favorites")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val WIDGET_PREVIEW_SIZE = stringPreferencesKey("widget_preview_size")
        val WIDGET_FULL_BIBLE = booleanPreferencesKey("widget_full_bible")
        val WIDGET_WORDS = stringPreferencesKey("widget_words")
        val WIDGET_WORD_SHARE = intPreferencesKey("widget_word_share")
        val WIDGET_ROTATION = intPreferencesKey("widget_rotation_minutes")
        val SYNC_TODAY = booleanPreferencesKey("sync_today_with_widget")
    }

    val preferencesFlow: Flow<SelahPreferences> = context.selahDataStore.data.map { prefs ->
        val language = AppLanguage.fromId(prefs[Keys.APP_LANGUAGE])
        SelahPreferences(
            appLanguage = language,
            translation = BibleTranslation.fromCode(prefs[Keys.TRANSLATION], language),
            favoriteVerseIds = prefs[Keys.FAVORITE_IDS] ?: emptySet(),
            widgetShape = WidgetShape.fromId(prefs[Keys.WIDGET_SHAPE]),
            widgetColorStyle = WidgetColorStyle.fromId(prefs[Keys.WIDGET_COLOR_STYLE]),
            widgetFontStyle = WidgetFontStyle.fromId(prefs[Keys.WIDGET_FONT_STYLE]),
            widgetTextScale = WidgetTextScale.fromId(prefs[Keys.WIDGET_TEXT_SCALE]),
            appThemeMode = AppThemeMode.fromId(prefs[Keys.APP_THEME_MODE]),
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: true,
            lastPreviewSize = WidgetSize.fromId(prefs[Keys.WIDGET_PREVIEW_SIZE]),
            bibleBracketMode = BibleBracketMode.fromId(prefs[Keys.BIBLE_BRACKETS]),
            widgetFullBible = prefs[Keys.WIDGET_FULL_BIBLE] ?: false,
            widgetWords = prefs[Keys.WIDGET_WORDS] ?: "",
            widgetWordShare = prefs[Keys.WIDGET_WORD_SHARE] ?: 75,
            rotationMinutes = (prefs[Keys.WIDGET_ROTATION] ?: 1440).coerceAtLeast(15),
            syncToday = prefs[Keys.SYNC_TODAY] ?: false,
            offlineBibleEdition = prefs[Keys.OFFLINE_EDITION],
            offlineFavoriteIds = prefs[Keys.OFFLINE_FAVORITES].orEmpty()
        )
    }

    suspend fun getSnapshot(): SelahPreferences = preferencesFlow.first()

    suspend fun setAppLanguage(language: AppLanguage, autoSwitchTranslation: Boolean = true) {
        context.selahDataStore.edit { prefs ->
            prefs[Keys.APP_LANGUAGE] = language.id
            if (autoSwitchTranslation) {
                val current = BibleTranslation.fromCode(prefs[Keys.TRANSLATION], language)
                if (current.language != language) {
                    prefs[Keys.TRANSLATION] = language.defaultTranslation.name
                    prefs[Keys.OFFLINE_EDITION] = language.defaultTranslation.offlineAsset
                }
            }
        }
    }

    suspend fun setTranslation(translation: BibleTranslation) {
        context.selahDataStore.edit {
            it[Keys.TRANSLATION] = translation.name
            it[Keys.APP_LANGUAGE] = translation.language.id
            it[Keys.OFFLINE_EDITION] = translation.offlineAsset
        }
    }

    suspend fun toggleFavorite(verseId: String): Boolean {
        var added = false
        context.selahDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_IDS]?.toMutableSet() ?: mutableSetOf()
            if (current.contains(verseId)) {
                current.remove(verseId)
                added = false
            } else {
                current.add(verseId)
                added = true
            }
            prefs[Keys.FAVORITE_IDS] = current
        }
        return added
    }

    suspend fun setWidgetShape(shape: WidgetShape) {
        context.selahDataStore.edit { it[Keys.WIDGET_SHAPE] = shape.id }
    }

    suspend fun setWidgetColorStyle(style: WidgetColorStyle) {
        context.selahDataStore.edit { it[Keys.WIDGET_COLOR_STYLE] = style.id }
    }

    suspend fun setWidgetFontStyle(style: WidgetFontStyle) {
        context.selahDataStore.edit { it[Keys.WIDGET_FONT_STYLE] = style.id }
    }

    suspend fun setWidgetVerseRule(fullBible: Boolean, words: String, share: Int) {
        context.selahDataStore.edit {
            it[Keys.WIDGET_FULL_BIBLE] = fullBible
            it[Keys.WIDGET_WORDS] = words
            it[Keys.WIDGET_WORD_SHARE] = share
        }
    }

    suspend fun setRotation(minutes: Int, syncToday: Boolean) {
        context.selahDataStore.edit {
            it[Keys.WIDGET_ROTATION] = minutes.coerceIn(15, 525_600)
            it[Keys.SYNC_TODAY] = syncToday
        }
    }

    suspend fun setWidgetTextScale(scale: WidgetTextScale) {
        context.selahDataStore.edit { it[Keys.WIDGET_TEXT_SCALE] = scale.id }
    }

    suspend fun setAppThemeMode(mode: AppThemeMode) {
        context.selahDataStore.edit { it[Keys.APP_THEME_MODE] = mode.id }
    }

    suspend fun setBibleBracketMode(mode: BibleBracketMode) {
        context.selahDataStore.edit { it[Keys.BIBLE_BRACKETS] = mode.name }
    }

    suspend fun setOfflineBibleEdition(edition: String) {
        context.selahDataStore.edit { it[Keys.OFFLINE_EDITION] = edition }
    }

    /** A Full Bible choice also switches the app language and daily translation. */
    suspend fun followEdition(asset: String) {
        val match = BibleTranslation.entries.firstOrNull { it.offlineAsset == asset } ?: return
        context.selahDataStore.edit {
            it[Keys.TRANSLATION] = match.name
            it[Keys.APP_LANGUAGE] = match.language.id
        }
    }

    suspend fun toggleOfflineFavorite(id: String) {
        context.selahDataStore.edit { prefs ->
            val ids = prefs[Keys.OFFLINE_FAVORITES].orEmpty().toMutableSet()
            if (!ids.add(id)) ids.remove(id)
            prefs[Keys.OFFLINE_FAVORITES] = ids
        }
    }

    suspend fun mergeOfflineFavorites(ids: Set<String>) {
        context.selahDataStore.edit { prefs ->
            prefs[Keys.OFFLINE_FAVORITES] = prefs[Keys.OFFLINE_FAVORITES].orEmpty() + ids
        }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.selahDataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setWidgetPreviewSize(size: WidgetSize) {
        context.selahDataStore.edit { it[Keys.WIDGET_PREVIEW_SIZE] = size.name }
    }
}
