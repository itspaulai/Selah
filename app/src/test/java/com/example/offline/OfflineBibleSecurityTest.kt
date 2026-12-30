package com.example.offline

import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class OfflineBibleSecurityTest {

    @Test
    fun manifestRequestsNoNetworkOrStoragePermissions() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toSet()
        val forbidden = setOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.MANAGE_EXTERNAL_STORAGE"
        )
        assertTrue("Unexpected forbidden permissions: ${requested intersect forbidden}", (requested intersect forbidden).isEmpty())
val allowed = setOf(
    "${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
    "android.permission.SCHEDULE_EXACT_ALARM",
    "android.permission.RECEIVE_BOOT_COMPLETED"
)

assertTrue(
    "Unexpected extra permissions: ${requested - allowed}",
    (requested - allowed).isEmpty()
)
    }

    @Test
    fun rejectsZipBombSingleEntryExceedingLimit() {
        val oversized = ByteArray(3 * 1024 * 1024 + 512 * 1024) { 'A'.code.toByte() }
        val zipBytes = createZip(listOf("GEN.usfm" to oversized))
        assertThrows(IllegalArgumentException::class.java) {
            SlovoUsfm.read(ByteArrayInputStream(zipBytes), zip = true)
        }
    }

    @Test
    fun rejectsZipBombIgnoredBinaryMember() {
        val oversizedBin = ByteArray(3 * 1024 * 1024 + 512 * 1024) { 0x42 }
        val validUsfm = "\\id GEN\n\\h Genesis\n\\c 1\n\\v 1 Hello.\n".toByteArray(Charsets.UTF_8)
        val zipBytes = createZip(listOf("GEN.usfm" to validUsfm, "bomb.bin" to oversizedBin))
        assertThrows(IllegalArgumentException::class.java) {
            SlovoUsfm.read(ByteArrayInputStream(zipBytes), zip = true)
        }
    }

    @Test
    fun rejectsZipBombTotalExpandedSizeExceeded() {
        val entryPayload = ByteArray(2_700_000) { 'A'.code.toByte() }
        // 13 * 2.7 MB = 35.1 MB > 32 MB limit
        val entries = (1..13).map { i -> "book$i.bin" to entryPayload }
        val zipBytes = createZip(entries)
        assertThrows(IllegalArgumentException::class.java) {
            SlovoUsfm.read(ByteArrayInputStream(zipBytes), zip = true)
        }
    }

    @Test
    fun rejectsZipWithTooManyMembers() {
        val tiny = "x".toByteArray(Charsets.UTF_8)
        val entries = (1..401).map { i -> "f$i.bin" to tiny }
        val zipBytes = createZip(entries)
        assertThrows(IllegalArgumentException::class.java) {
            SlovoUsfm.read(ByteArrayInputStream(zipBytes), zip = true)
        }
    }

    @Test
    fun zipSlipTraversalEntriesNeverWriteOutsideAppStorage() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val validUsfm = "\\id GEN\n\\h Genesis\n\\c 1\n\\v 1 Safe verse.\n".toByteArray(Charsets.UTF_8)
        val zipBytes = createZip(
            listOf(
                "../../../tmp/zipslip_evil.usfm" to validUsfm,
                "..\\..\\evil.usfm" to validUsfm,
                "../slovo-imported-bible.json" to "{}".toByteArray(Charsets.UTF_8)
            )
        )
        val evilTmp = File("/tmp/zipslip_evil.usfm")
        val evilParent = File(app.filesDir.parentFile, "slovo-imported-bible.json")
        evilTmp.delete()
        evilParent.delete()

        val books = SlovoUsfm.read(ByteArrayInputStream(zipBytes), zip = true)
        assertEquals(1, books.size)
        assertEquals("GEN", books.single().id)
        assertFalse("Zip Slip wrote to /tmp!", evilTmp.exists())
        assertFalse("Zip Slip wrote outside filesDir!", evilParent.exists())
    }

    @Test
    fun resistsReDoSOnAdversarialUsfmAndBrackets() {
        val unclosedF = "\\id GEN\n\\h Genesis\n\\c 1\n\\v 1 " + "\\f ".repeat(15_000) + "end."
        val blankLines = "\\id GEN\n\\h Genesis\n\\c 1\n" + "\n".repeat(20_000) + "\\v 1 Ok."
        val unclosedW = "\\id GEN\n\\h Genesis\n\\c 1\n\\v 1 " + "\\w ".repeat(10_000) + "end."
        val nestedBrackets = "[".repeat(5_000) + "inside" + "]".repeat(5_000) + " tail."

        val startUsfm = System.currentTimeMillis()
        val fBooks = SlovoUsfm.parse(unclosedF)
        val bBooks = SlovoUsfm.parse(blankLines)
        val wBooks = SlovoUsfm.parse(unclosedW)
        val usfmElapsed = System.currentTimeMillis() - startUsfm
        assertTrue("USFM parsing took too long: ${usfmElapsed}ms", usfmElapsed < 2_000L)
        assertEquals("Ok.", bBooks.single().chapters.single().verses.single().text)
        assertTrue(fBooks.single().chapters.single().verses.single().text.endsWith("end."))
        assertTrue(wBooks.single().chapters.single().verses.single().text.endsWith("end."))

        val startBracket = System.currentTimeMillis()
        val stripped = BibleBracketMode.HIDE_CONTENT.apply(nestedBrackets)
        val bracketElapsed = System.currentTimeMillis() - startBracket
        assertTrue("Bracket stripping took too long: ${bracketElapsed}ms", bracketElapsed < 2_000L)
        assertTrue(stripped.endsWith("tail."))
    }

    @Test
    fun stripsControlCharsAndBidiOverridesFromImportedUsfm() {
        val longTitle = "G\u202E" + "e".repeat(300) + "\u0000\u001B"
        val source = "\\id GEN\n\\h $longTitle\n\\c 1\n\\v 1 Hello\u0000\u001B\u202E\u2066\u200E\u061C world\u007F.\n"
        val book = SlovoUsfm.parse(source).single()
        assertEquals(120, book.title.length)
        assertTrue(book.title.none { it.code < 0x20 || it.code == 0x7F || it == '\u202E' })
        val verseText = book.chapters.single().verses.single().text
        assertEquals("Hello world.", verseText)
    }

    @Test
    fun favoritesImportRejectsOverflowingNumbersMalformedItemsAndCapsCount() {
        val manyValid = (1..12_000).joinToString(",") { i ->
            val ch = ((i - 1) / 100) + 1
            val v = ((i - 1) % 100) + 1
            """{"book":"PSA","chapter":$ch,"verse":"$v"}"""
        }
        val raw = """
            {"format":"slovo-favorites","version":1,"favorites":[
              {"id":"bible:GEN:9999999999999:1"},
              {"id":"file:///etc/passwd"},
              {"id":"javascript:alert(1)"},
              {"id":"prayer:test"},
              {"id":123},
              {"id":null},
              123,
              null,
              "string",
              {},
              {"book":"GEN","chapter":0,"verse":"1"},
              {"book":"GEN","chapter":1000,"verse":"1"},
              $manyValid
            ]}
        """.trimIndent()
        val imported = OfflineFavoritesFormat.import(raw)
        assertEquals(10_000, imported.size)
        assertFalse(imported.any { "9999999999999" in it || "file:" in it || "javascript:" in it || "prayer:" in it })

        // Exporting a malformed legacy ID must not throw NumberFormatException.
        val exported = OfflineFavoritesFormat.export(setOf("bible:GEN:notanumber:1", "bible:PSA:22:1"))
        assertTrue(exported.contains("\"bible:GEN:notanumber:1\""))
        assertTrue(exported.contains("\"chapter\": 22"))
    }

    @Test
    fun failedUsfmImportPreservesExistingAtomicFile() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = OfflineBibleRepository(app)
        val resolver = shadowOf(app.contentResolver)

        val validUri = Uri.parse("content://com.example.test/valid.usfm")
        val invalidUri = Uri.parse("content://com.example.test/invalid.usfm")
        val validBytes = "\\id GEN\n\\h Genesis\n\\c 1\n\\v 1 Preserved verse.\n".toByteArray(Charsets.UTF_8)
        val invalidBytes = "not valid usfm at all".toByteArray(Charsets.UTF_8)
        resolver.registerInputStream(validUri, ByteArrayInputStream(validBytes))
        resolver.registerInputStream(invalidUri, ByteArrayInputStream(invalidBytes))

        val first = repo.importUsfm(validUri)
        assertEquals("Preserved verse.", first.books.single().chapters.single().verses.single().text)
        assertTrue(repo.hasImported)

        assertThrows(IllegalArgumentException::class.java) {
            repo.importUsfm(invalidUri)
        }
        val reloaded = repo.load(OfflineEdition.IMPORTED)
        assertEquals("Preserved verse.", reloaded.books.single().chapters.single().verses.single().text)
    }

    private fun createZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
