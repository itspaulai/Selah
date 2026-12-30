package com.example.widget

import android.content.Context
import com.example.data.BibleCorpus
import com.example.model.BibleTranslation
import com.example.model.ChapterVerse
import com.example.model.DailyVerse
import com.example.model.SelahPreferences
import com.example.model.VerseTheme
import com.example.offline.OfflineBible
import com.example.offline.OfflineBibleRepository
import com.example.offline.OfflineEdition
import java.util.TimeZone
import kotlin.random.Random
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Стих дня для виджета: из подборки или из всей Библии, с учётом любимых слов. */
object WidgetVerses {
    const val PREFIX = "rnd:"
    val cache = ConcurrentHashMap<String, DailyVerse>()

    suspend fun pick(context: Context, prefs: SelahPreferences): DailyVerse = withContext(Dispatchers.Default) {
        val daily = BibleCorpus.getDailyVerse()
        val terms = prefs.widgetWords.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (!prefs.widgetFullBible && terms.isEmpty() && prefs.rotationMinutes == 1440) return@withContext daily

        // Начало слова плюс до двух букв окончания: «Бог» найдёт «Бога», «Богом».
        val regex = if (terms.isEmpty()) null else Regex(
            "(?<!\\p{L})(" + terms.joinToString("|") { Regex.escape(it) } + ")\\p{L}{0,2}(?!\\p{L})",
            RegexOption.IGNORE_CASE
        )
        val random = Random(slot(prefs.rotationMinutes) * 31 + prefs.widgetWords.hashCode() + prefs.widgetWordShare)
        val wantMatch = regex != null && random.nextInt(100) < prefs.widgetWordShare

        fun <T> choose(all: List<T>, text: (T) -> String): T? {
            val matched = if (wantMatch) all.filter { regex!!.containsMatchIn(text(it)) } else emptyList()
            val pool = matched.ifEmpty { all }
            return if (pool.isEmpty()) null else pool[random.nextInt(pool.size)]
        }

        if (!prefs.widgetFullBible) {
            return@withContext choose(BibleCorpus.verses) { it.textFor(prefs.translation) } ?: daily
        }
        runCatching {
            val bible = load(context, prefs.translation)
            val refs = ArrayList<Triple<Int, Int, Int>>()
            bible.books.forEachIndexed { b, book ->
                book.chapters.forEachIndexed { c, chapter ->
                    chapter.verses.forEachIndexed { v, verse ->
                        if (verse.text.length in 25..320) refs.add(Triple(b, c, v))
                    }
                }
            }
            choose(refs) { bible.books[it.first].chapters[it.second].verses[it.third].text }
                ?.let { build(prefs.translation, bible, it.first, it.second, it.third) }
        }.getOrNull() ?: daily
    }

    private fun localMillis(): Long {
        val now = System.currentTimeMillis()
        return now + TimeZone.getDefault().getOffset(now)
    }

    private fun slot(minutes: Int): Long = localMillis() / (minutes * 60_000L)

    fun millisToNextChange(minutes: Int): Long = minutes * 60_000L - localMillis() % (minutes * 60_000L)

    /** Восстанавливает стих по id, если процесс был перезапущен до нажатия на виджет. */
    suspend fun restore(context: Context, id: String) = withContext(Dispatchers.Default) {
        if (!cache.containsKey(id)) runCatching {
            val (name, b, c, v) = id.removePrefix(PREFIX).split(':')
            val translation = BibleTranslation.valueOf(name)
            build(translation, load(context, translation), b.toInt(), c.toInt(), v.toInt())
        }
        Unit
    }

    // Чтобы при смене раз в минуту не разбирать всю Библию заново.
    private var cachedBible: Pair<String, OfflineBible>? = null

    private fun load(context: Context, translation: BibleTranslation): OfflineBible {
        val asset = translation.offlineAsset
        cachedBible?.let { if (it.first == asset) return it.second }
        return OfflineBibleRepository(context.applicationContext)
            .load(OfflineEdition.entries.first { it.asset == asset })
            .also { cachedBible = asset to it }
    }

    private fun build(translation: BibleTranslation, bible: OfflineBible, b: Int, c: Int, v: Int): DailyVerse {
        val book = bible.books[b]
        val chapter = book.chapters[c]
        val verse = chapter.verses[v]
        val passage = chapter.verses.map {
            ChapterVerse(it.number.takeWhile(Char::isDigit).toIntOrNull() ?: 0, it.text, it === verse)
        }
        val id = "$PREFIX${translation.name}:$b:$c:$v"
        return DailyVerse(
            id = id,
            book = book.title,
            chapter = chapter.number,
            verseRange = verse.number,
            theme = VerseTheme.entries.first(),
            chapterHeading = "${book.title} ${chapter.number}",
            translations = BibleTranslation.entries.associateWith { verse.text },
            chapterPassages = BibleTranslation.entries.associateWith { passage }
        ).also { cache[id] = it }
    }
}
