package com.example.offline

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/** Imports verse text, not arbitrary USFM markup. ZIP members are never extracted to disk. */
internal object SlovoUsfm {
    private const val MAX_ENTRY = 3 * 1024 * 1024
    private const val MAX_EXPANDED_ZIP = 32 * 1024 * 1024
    private const val MAX_FILES = 400
    private val marker = Regex("(?m)^\\s*\\\\(id|c|v)[ \\t]+([^\\s]+)[ \\t]*")
    private val verseNumber = Regex("[0-9]+[a-z]?(?:-[0-9]+[a-z]?)?")
    private val bookId = Regex("[A-Z0-9]{3}")
    private val title = Regex("(?m)^\\\\(?:h|toc1)[ \\t]+([^\\r\\n]+)")
    private val blocks = Regex("(?s)\\\\(f|x|fig|va|vp)\\b.*?\\\\\\1\\*")
    private val word = Regex("\\\\\\+?w[ \\t]+([^|\\\\]+)(?:\\|[^\\\\]*)?\\\\\\+?w\\*")
    private val structural = Regex("(?m)^\\s*\\\\(?:s[0-9]*|ms[0-9]*|r|sr|sp|cl|h|toc[0-9]*|rem)[ \\t].*$")
    private val markup = Regex("\\\\\\+?[A-Za-z0-9]+\\*?")
    private val whitespace = Regex("\\s+")

    fun read(input: InputStream, zip: Boolean): List<OfflineBook> {
        val books = if (zip) readZip(input) else parse(readBounded(input, MAX_ENTRY).toString(Charsets.UTF_8))
        require(books.isNotEmpty()) { "No USFM books found" }
        return books.distinctBy { it.id }
    }

    private fun readZip(input: InputStream): List<OfflineBook> = ZipInputStream(input).use { zip ->
        val preferred = mutableListOf<OfflineBook>()
        val other = mutableListOf<OfflineBook>()
        var files = 0
        var remaining = MAX_EXPANDED_ZIP
        while (true) {
            val entry = zip.nextEntry ?: break
            require(++files <= MAX_FILES) { "Too many ZIP members" }
            // Bound even ignored members: closeEntry() would otherwise inflate them unbounded.
            val name = entry.name.replace('\\', '/').lowercase(Locale.ROOT)
            val isText = !entry.isDirectory && name.substringAfterLast('.') in setOf("usfm", "sfm", "txt")
            if (!isText) {
                remaining -= skipBounded(zip, minOf(MAX_ENTRY, remaining))
                zip.closeEntry()
                continue
            }
            val bytes = readBounded(zip, minOf(MAX_ENTRY, remaining))
            remaining -= bytes.size
            val path = "/$name"
            when {
                "/rst78/" in path -> preferred.addAll(parse(bytes.toString(Charsets.UTF_8)))
                "/rst66/" in path || "/rst81/" in path -> Unit
                else -> other.addAll(parse(bytes.toString(Charsets.UTF_8)))
            }
            zip.closeEntry()
        }
        preferred.ifEmpty { other }
    }

    fun parse(source: String): List<OfflineBook> {
        val normalized = source.removePrefix("\uFEFF")
        val markers = marker.findAll(normalized).toList()
        val result = mutableListOf<OfflineBook>()
        var id = ""
        var name = ""
        var chapter = 0
        var chapters = linkedMapOf<Int, MutableMap<String, OfflineVerse>>()
        fun flush() {
            if (bookId.matches(id) && chapters.isNotEmpty()) {
                result += OfflineBook(id, name.ifBlank { id }, chapters.map { (n, verses) -> OfflineChapter(n, verses.values.toList()) })
            }
        }
        for ((i, token) in markers.withIndex()) {
            val end = markers.getOrNull(i + 1)?.range?.first ?: normalized.length
            val value = token.groupValues[2]
            val tail = normalized.substring(token.range.last + 1, end)
            when (token.groupValues[1]) {
                "id" -> {
                    flush()
                    id = value.uppercase(Locale.ROOT)
                    // Read the original header; structural headings must not become verse text.
                    name = title.find(tail)?.groupValues?.get(1)?.trim().orEmpty()
                    chapter = 0
                    chapters = linkedMapOf()
                }
                "c" -> chapter = value.toIntOrNull()?.takeIf { it > 0 } ?: 0
                "v" -> if (bookId.matches(id) && chapter > 0 && verseNumber.matches(value)) {
                    val cleaned = clean(tail)
                    if (cleaned.isNotBlank()) chapters.getOrPut(chapter) { linkedMapOf() }
                        .putIfAbsent(value, OfflineVerse(value, cleaned))
                }
            }
        }
        flush()
        return result
    }

    private fun clean(raw: String): String = whitespace.replace(
        markup.replace(word.replace(blocks.replace(structural.replace(raw, " "), " "), "$1"), " "), " "
    ).trim()

    fun readBounded(input: InputStream, max: Int, keep: Boolean = true): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= max) { "Input exceeds the size limit" }
            if (keep) output.write(buffer, 0, count)
        }
        return if (keep) output.toByteArray() else ByteArray(total)
    }

    private fun skipBounded(input: InputStream, max: Int): Int {
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= max) { "Input exceeds the size limit" }
        }
        return total
    }
}
