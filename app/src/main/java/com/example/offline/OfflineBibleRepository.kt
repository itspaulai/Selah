package com.example.offline

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.BufferedInputStream
import java.io.File
import java.util.zip.GZIPInputStream

internal class OfflineBibleRepository(private val context: Context) {
    private val imported = AtomicFile(File(context.filesDir, "slovo-imported-bible.json"))
    private val numbering by lazy { OfflineBibleFormat.numbering(asset("map")) }
    val hasImported: Boolean get() = imported.baseFile.exists()

    fun load(edition: OfflineEdition): OfflineBible {
        val raw = if (edition == OfflineEdition.IMPORTED) {
            imported.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        } else asset(edition.asset)
        val books = OfflineBibleFormat.decode(raw)
        require(books.isNotEmpty())
        return OfflineBible(edition, books, if (edition == OfflineEdition.RUSSIAN || edition == OfflineEdition.IMPORTED) emptyMap() else numbering)
    }

    fun importUsfm(uri: Uri): OfflineBible {
        val books = open(uri).use { stream ->
            stream.mark(4)
            val zip = stream.read() == 'P'.code && stream.read() == 'K'.code
            stream.reset()
            SlovoUsfm.read(stream, zip)
        }
        val bytes = OfflineBibleFormat.encode(books).toByteArray(Charsets.UTF_8)
        val file = imported.startWrite()
        try {
            file.write(bytes)
            imported.finishWrite(file)
        } catch (e: Exception) {
            imported.failWrite(file)
            throw e
        }
        return OfflineBible(OfflineEdition.IMPORTED, books)
    }

    fun importFavorites(uri: Uri): Set<String> = open(uri).use {
        OfflineFavoritesFormat.import(SlovoUsfm.readBounded(it, 4 * 1024 * 1024).toString(Charsets.UTF_8))
    }

    fun exportFavorites(uri: Uri, ids: Set<String>) {
        val stream = requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
        stream.bufferedWriter(Charsets.UTF_8).use { it.write(OfflineFavoritesFormat.export(ids)) }
    }

    private fun asset(name: String): String {
        val stream = try {
            context.assets.open("slovo/$name.json")
        } catch (_: java.io.FileNotFoundException) {
            context.assets.open("slovo/$name.json.gz")
        }
        return BufferedInputStream(stream).use { input ->
            input.mark(2)
            val b0 = input.read()
            val b1 = input.read()
            input.reset()
            val decoded = if (b0 == 0x1f && b1 == 0x8b) GZIPInputStream(input) else input
            decoded.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }

    private fun open(uri: Uri) = BufferedInputStream(requireNotNull(context.contentResolver.openInputStream(uri)))
}
