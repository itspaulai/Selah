package com.example.offline

import androidx.annotation.StringRes
import com.example.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal enum class OfflineEdition(
    val asset: String,
    val shortCode: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val usesWesternVersification: Boolean = true,
    val usesCyrillicScript: Boolean = false
) {
    ENGLISH("en", "KJV", R.string.bible_edition_en, R.string.bible_edition_en_desc),
    FRENCH_SBL("fr", "SBL", R.string.bible_edition_fr, R.string.bible_edition_fr_desc),
    FRENCH_LSG("fr_lsg", "LSG", R.string.bible_edition_fr_lsg, R.string.bible_edition_fr_lsg_desc),
    BULGARIAN("bg", "ББ40", R.string.bible_edition_bg, R.string.bible_edition_bg_desc, usesWesternVersification = true, usesCyrillicScript = true),
    SPANISH("es", "RV09", R.string.bible_edition_es, R.string.bible_edition_es_desc),
    RUSSIAN("ru", "SYN", R.string.bible_edition_ru, R.string.bible_edition_ru_desc, usesWesternVersification = false, usesCyrillicScript = true),
    IMPORTED("custom", "USFM", R.string.bible_edition_imported, R.string.bible_edition_imported_desc, usesWesternVersification = false)
}

internal enum class BookSection(@StringRes val titleRes: Int) {
    OLD_TESTAMENT(R.string.bible_section_ot),
    DEUTEROCANON(R.string.bible_section_dc),
    NEW_TESTAMENT(R.string.bible_section_nt)
}

internal enum class CanonFilter(@StringRes val titleRes: Int) {
    ALL(R.string.bible_canon_all),
    PROTESTANT(R.string.bible_canon_protestant),
    ORTHODOX(R.string.bible_canon_orthodox),
    EXTRA(R.string.bible_canon_extra);

    fun includes(book: OfflineBook): Boolean = when (this) {
        ALL -> true
        ORTHODOX -> book.id in common66 || book.id in orthodoxAdditional11
        PROTESTANT -> book.id in common66
        EXTRA -> book.id !in common66 && book.id !in orthodoxAdditional11
    }
}

// Slovo's navigation groups; they do not redefine the contents of any edition.
private val otBooks = ("GEN EXO LEV NUM DEU JOS JDG RUT 1SA 2SA 1KI 2KI 1CH 2CH " +
    "EZR NEH EST JOB PSA PRO ECC SNG ISA JER LAM EZK DAN HOS JOL AMO OBA JON MIC NAM HAB ZEP " +
    "HAG ZEC MAL").split(' ').toSet()
private val ntBooks = ("MAT MRK LUK JHN ACT ROM 1CO 2CO GAL EPH PHP COL 1TH 2TH 1TI 2TI TIT PHM HEB " +
    "JAS 1PE 2PE 1JN 2JN 3JN JUD REV").split(' ').toSet()
private val common66 = otBooks + ntBooks
private val orthodoxAdditional11 = "1ES TOB JDT WIS SIR LJE BAR 1MA 2MA 3MA 2ES".split(' ').toSet()

internal fun sectionOfBook(book: OfflineBook): BookSection = when (book.id) {
    in otBooks -> BookSection.OLD_TESTAMENT
    in ntBooks -> BookSection.NEW_TESTAMENT
    else -> BookSection.DEUTEROCANON
}

internal data class OfflineVerse(val number: String, val text: String)
internal data class OfflineChapter(val number: Int, val verses: List<OfflineVerse>)
internal data class OfflineBook(val id: String, val title: String, val chapters: List<OfflineChapter>)
internal data class OfflineHit(val book: OfflineBook, val chapter: OfflineChapter, val verse: OfflineVerse)

internal class OfflineBible(val edition: OfflineEdition, val books: List<OfflineBook>, numbering: Map<String, String> = emptyMap()) {
    // Slovo stores favorites in Synodal versification. Western-numbered editions share this table.
    private val toSynodal = if (edition.usesWesternVersification) {
        numbering.entries.associate { (synodal, western) -> western to synodal }
    } else emptyMap()

    private val mappedSynodal = toSynodal.values.toHashSet()

    fun favoriteId(book: OfflineBook, chapter: OfflineChapter, verse: OfflineVerse): String {
        val ref = "${book.id}:${chapter.number}:${verse.number}"
        // Imported USFM may use any versification, so never merge its IDs with bundled editions.
        if (edition == OfflineEdition.IMPORTED) return "usfm:$ref"
        val synodal = toSynodal[ref] ?: ref
        // Prevent a mapped and an unmapped verse from sharing a key within the same edition.
        return if (ref !in toSynodal && ref in mappedSynodal) "${edition.asset}:$ref" else "bible:$synodal"
    }

    fun saved(ids: Set<String>): Sequence<OfflineHit> = matches { book, chapter, verse ->
        favoriteId(book, chapter, verse) in ids
    }

    fun search(query: String, canon: CanonFilter, brackets: BibleBracketMode, limit: Int = 150): List<OfflineHit> {
        val needle = query.trim()
        if (needle.length < 2) return emptyList()
        return matches { book, _, verse ->
            canon.includes(book) && brackets.apply(verse.text).contains(needle, ignoreCase = true)
        }.take(limit).toList()
    }

    private fun matches(predicate: (OfflineBook, OfflineChapter, OfflineVerse) -> Boolean): Sequence<OfflineHit> = sequence {
        for (book in books) for (chapter in book.chapters) for (verse in chapter.verses) {
            if (predicate(book, chapter, verse)) yield(OfflineHit(book, chapter, verse))
        }
    }
}

internal object OfflineBibleFormat {
    fun decode(raw: String): List<OfflineBook> = JSONArray(raw).mapObjects { book ->
        OfflineBook(book.getString("id"), book.getString("name"), book.getJSONArray("chapters").mapObjects { chapter ->
            OfflineChapter(chapter.getInt("n"), chapter.getJSONArray("v").mapObjects { verse ->
                OfflineVerse(verse.getString("n"), verse.getString("t"))
            })
        })
    }

    fun encode(books: List<OfflineBook>): String = JSONArray(books.map { book ->
        JSONObject().put("id", book.id).put("name", book.title).put("chapters", JSONArray(book.chapters.map { chapter ->
            JSONObject().put("n", chapter.number).put("v", JSONArray(chapter.verses.map { verse ->
                JSONObject().put("n", verse.number).put("t", verse.text)
            }))
        }))
    }).toString()

    fun numbering(raw: String): Map<String, String> = JSONObject(raw).let { obj ->
        obj.keys().asSequence().associateWith(obj::getString)
    }
}

internal object OfflineFavoritesFormat {
    private const val MAX_FAVORITES = 10_000
    private val reference = Regex("(?:bible|usfm|en|es|fr|fr_lsg|bg):[0-9A-Z]{3}:[1-9][0-9]{0,2}:[0-9]{1,3}[a-z]?(?:-[0-9]{1,3}[a-z]?)?")

    fun export(ids: Set<String>): String = JSONObject().put("format", "slovo-favorites").put("version", 1)
        .put("favorites", JSONArray(ids.sorted().map { id ->
            val parts = id.split(':')
            val chapter = parts.getOrNull(2)?.toIntOrNull()
            if (parts.size == 4 && parts[0] == "bible" && chapter != null && chapter in 1..999) {
                JSONObject().put("book", parts[1]).put("chapter", chapter).put("verse", parts[3])
            } else {
                JSONObject().put("id", id)
            }
        })).toString(2)

    fun import(raw: String): Set<String> {
        val root = JSONObject(raw.removePrefix("\uFEFF"))
        require(root.optString("format") == "slovo-favorites" && root.optInt("version") == 1)
        val array = root.getJSONArray("favorites")
        val result = linkedSetOf<String>()
        for (i in 0 until array.length()) {
            if (result.size >= MAX_FAVORITES) break
            val item = array.optJSONObject(i) ?: continue
            val candidate = if (item.has("id")) {
                item.optString("id")
            } else {
                val book = item.optString("book").uppercase(Locale.ROOT)
                val chapter = item.optInt("chapter", -1)
                val verse = item.optString("verse")
                if (book.isEmpty() || chapter !in 1..999 || verse.isEmpty()) continue
                "bible:$book:$chapter:$verse"
            }
            if (reference.matches(candidate)) {
                result.add(candidate)
            }
        }
        return result
    }
}

private inline fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> =
    (0 until length()).map { transform(getJSONObject(it)) }
