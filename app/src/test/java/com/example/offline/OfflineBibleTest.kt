package com.example.offline

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class OfflineBibleTest {
    @Test fun bundledEditionsAndCanonFilters() {
        val repository = OfflineBibleRepository(RuntimeEnvironment.getApplication())
        val russian = repository.load(OfflineEdition.RUSSIAN)
        assertEquals(78, russian.books.size)
        assertEquals(77, russian.books.count(CanonFilter.ORTHODOX::includes))
        assertEquals(66, russian.books.count(CanonFilter.PROTESTANT::includes))
        assertEquals(listOf("MAN"), russian.books.filter(CanonFilter.EXTRA::includes).map { it.id })
        for (edition in listOf(OfflineEdition.ENGLISH, OfflineEdition.SPANISH)) {
            val bible = repository.load(edition)
            assertEquals(66, bible.books.size)
            val psalm = bible.books.first { it.id == "PSA" }
            val chapter = psalm.chapters.first { it.number == 23 }
            assertEquals("bible:PSA:22:1", bible.favoriteId(psalm, chapter, chapter.verses.first()))
            val ids = bible.books.flatMap { b -> b.chapters.flatMap { c -> c.verses.map { bible.favoriteId(b, c, it) } } }
            assertEquals(ids.size, ids.toSet().size)
        }
        val frenchSbl = repository.load(OfflineEdition.FRENCH_SBL)
        assertEquals(81, frenchSbl.books.size)
        assertEquals(76, frenchSbl.books.count(CanonFilter.ORTHODOX::includes))
        assertEquals(66, frenchSbl.books.count(CanonFilter.PROTESTANT::includes))
        assertEquals(listOf("ESG", "MAN", "PS2", "4MA", "DAG"), frenchSbl.books.filter(CanonFilter.EXTRA::includes).map { it.id })
        val frPsalm = frenchSbl.books.first { it.id == "PSA" }
        val frChapter = frPsalm.chapters.first { it.number == 23 }
        assertEquals("bible:PSA:22:1", frenchSbl.favoriteId(frPsalm, frChapter, frChapter.verses.first()))
        val frIds = frenchSbl.books.flatMap { b -> b.chapters.flatMap { c -> c.verses.map { frenchSbl.favoriteId(b, c, it) } } }
        assertEquals(frIds.size, frIds.toSet().size)
        assertTrue(frenchSbl.search("Le SEIGNEUR est mon berger", CanonFilter.ALL, BibleBracketMode.ORIGINAL).any { it.book.id == "PSA" })

        val frenchLsg = repository.load(OfflineEdition.FRENCH_LSG)
        assertEquals(66, frenchLsg.books.size)
        assertEquals(66, frenchLsg.books.count(CanonFilter.PROTESTANT::includes))
        assertTrue(frenchLsg.books.none(CanonFilter.EXTRA::includes))
        val lsgPsalm = frenchLsg.books.first { it.id == "PSA" }
        assertEquals("Psaumes", lsgPsalm.title)
        val lsgChapter = lsgPsalm.chapters.first { it.number == 23 }
        assertEquals("bible:PSA:22:1", frenchLsg.favoriteId(lsgPsalm, lsgChapter, lsgChapter.verses.first()))
        val lsgIds = frenchLsg.books.flatMap { b -> b.chapters.flatMap { c -> c.verses.map { frenchLsg.favoriteId(b, c, it) } } }
        assertEquals(lsgIds.size, lsgIds.toSet().size)
        assertTrue(frenchLsg.search("L’Éternel est mon berger", CanonFilter.ALL, BibleBracketMode.ORIGINAL).any { it.book.id == "PSA" })

        val bulgarian = repository.load(OfflineEdition.BULGARIAN)
        assertEquals(66, bulgarian.books.size)
        assertEquals(66, bulgarian.books.count(CanonFilter.PROTESTANT::includes))
        assertTrue(bulgarian.books.none(CanonFilter.EXTRA::includes))
        val bgPsalm = bulgarian.books.first { it.id == "PSA" }
        assertEquals("Псалми", bgPsalm.title)
        val bgChapter = bgPsalm.chapters.first { it.number == 23 }
        assertEquals("bible:PSA:22:1", bulgarian.favoriteId(bgPsalm, bgChapter, bgChapter.verses.first()))
        val bgIds = bulgarian.books.flatMap { b -> b.chapters.flatMap { c -> c.verses.map { bulgarian.favoriteId(b, c, it) } } }
        assertEquals(bgIds.size, bgIds.toSet().size)
        assertTrue(bulgarian.search("Господ е Пастир мой", CanonFilter.ALL, BibleBracketMode.ORIGINAL).any { it.book.id == "PSA" })

        assertTrue(russian.search("В начале сотворил", CanonFilter.ALL, BibleBracketMode.ORIGINAL).any { it.book.id == "GEN" })
    }

    @Test fun bracketsAffectSearchButDoNotChangeSourceText() {
        val verse = OfflineVerse("1", "Start [hidden words] end.")
        val bible = OfflineBible(OfflineEdition.ENGLISH, listOf(OfflineBook("GEN", "Genesis", listOf(OfflineChapter(1, listOf(verse))))))
        assertEquals("Start [hidden words] end.", BibleBracketMode.ORIGINAL.apply(verse.text))
        assertEquals("Start hidden words end.", BibleBracketMode.HIDE_MARKS.apply(verse.text))
        assertEquals("Start end.", BibleBracketMode.HIDE_CONTENT.apply(verse.text))
        assertEquals(1, bible.search("hidden", CanonFilter.ALL, BibleBracketMode.HIDE_MARKS).size)
        assertTrue(bible.search("hidden", CanonFilter.ALL, BibleBracketMode.HIDE_CONTENT).isEmpty())
    }

    @Test fun readsUsfmAndPrefersRst78InZip() {
        val example = """
            \id GEN
            \h Genesis
            \c 1
            \p
            \v 1 Text \w word|lemma="test"\w* \f + \ft note\f* continues.
            \s1 A heading, not a verse
            \v 2-3 More text.
        """.trimIndent()
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((path, text) in listOf("usfm/rst66/GEN.usfm" to example.replace("continues", "wrong"), "usfm/rst78/GEN.usfm" to example)) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        val parsed = SlovoUsfm.read(bytes.toByteArray().inputStream(), true)
        assertEquals("Genesis", parsed.single().title)
        assertEquals(listOf(OfflineVerse("1", "Text word continues."), OfflineVerse("2-3", "More text.")), parsed.single().chapters.single().verses)
        assertEquals(parsed, OfflineBibleFormat.decode(OfflineBibleFormat.encode(parsed)))
    }

    @Test fun importsAndExportsSlovoFavoritesWithoutNonBibleItems() {
        val raw = """{"format":"slovo-favorites","version":1,"favorites":[{"book":"psa","chapter":22,"verse":"1"},{"id":"prayer:example"},{"book":"PSA","chapter":22,"verse":"1"},{"id":"fr_lsg:PSA:23:1"},{"id":"fr:PSA:23:1"},{"id":"bg:PSA:23:1"}]}"""
        val ids = OfflineFavoritesFormat.import(raw)
        assertEquals(setOf("bible:PSA:22:1", "fr_lsg:PSA:23:1", "fr:PSA:23:1", "bg:PSA:23:1"), ids)
        assertEquals(ids, OfflineFavoritesFormat.import(OfflineFavoritesFormat.export(ids)))
    }

    @Test fun rejectsOversizedInputInsteadOfParsingIt() {
        assertThrows(IllegalArgumentException::class.java) {
            SlovoUsfm.readBounded(ByteArray(16).inputStream(), 15)
        }
    }
}
