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
    private const val MAX_BOOKS = 120
    private const val MAX_VERSES_PER_IMPORT = 60_000
    private const val MAX_TITLE_LENGTH = 120
    private val marker = Regex("(?m)^[ \\t]*\\\\(id|c|v)[ \\t]+([^\\s]+)[ \\t]*")
    private val verseNumber = Regex("[0-9]+[a-z]?(?:-[0-9]+[a-z]?)?")
    private val bookId = Regex("[A-Z0-9]{3}")
    private val title = Regex("(?m)^\\\\(?:h|toc1)[ \\t]+([^\\r\\n]+)")
    private val blockTags = listOf("fig", "fe", "va", "vp", "f", "x")
    private val word = Regex("\\\\\\+?w[ \\t]+([^|\\\\]+)(?:\\|[^\\\\]*)?\\\\\\+?w\\*")
    private val structural = Regex("(?m)^[ \\t]*\\\\(?:s[0-9]*|ms[0-9]*|r|sr|sp|cl|h|toc[0-9]*|rem)[ \\t].*$")
    private val markup = Regex("\\\\\\+?[A-Za-z0-9]+\\*?")
    private val whitespace = Regex("\\s+")

    fun read(input: InputStream, zip: Boolean): List<OfflineBook> {
        val books = if (zip) readZip(input) else parse(readBounded(input, MAX_ENTRY).toString(Charsets.UTF_8))
        require(books.isNotEmpty()) { "No USFM books found" }
        val distinct = books.distinctBy { it.id }
        require(distinct.size <= MAX_BOOKS) { "Too many books" }
        val totalVerses = distinct.sumOf { b -> b.chapters.sumOf { it.verses.size } }
        require(totalVerses <= MAX_VERSES_PER_IMPORT) { "Too many verses" }
        return distinct
    }

    private fun readZip(input: InputStream): List<OfflineBook> = ZipInputStream(input).use { zip ->
        val preferred = mutableListOf<OfflineBook>()
        val other = mutableListOf<OfflineBook>()
        var files = 0
        var remaining = MAX_EXPANDED_ZIP
        var totalPreferredVerses = 0
        var totalOtherVerses = 0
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
                "/rst78/" in path -> {
                    val parsed = parse(bytes.toString(Charsets.UTF_8))
                    preferred.addAll(parsed)
                    require(preferred.size <= MAX_BOOKS) { "Too many books" }
                    totalPreferredVerses += parsed.sumOf { b -> b.chapters.sumOf { it.verses.size } }
                    require(totalPreferredVerses <= MAX_VERSES_PER_IMPORT) { "Too many verses" }
                }
                "/rst66/" in path || "/rst81/" in path -> Unit
                else -> {
                    val parsed = parse(bytes.toString(Charsets.UTF_8))
                    other.addAll(parsed)
                    require(other.size <= MAX_BOOKS) { "Too many books" }
                    totalOtherVerses += parsed.sumOf { b -> b.chapters.sumOf { it.verses.size } }
                    require(totalOtherVerses <= MAX_VERSES_PER_IMPORT) { "Too many verses" }
                }
            }
            zip.closeEntry()
        }
        preferred.ifEmpty { other }
    }

    fun parse(source: String): List<OfflineBook> {
        val normalized = source.removePrefix("\uFEFF")
        val markers = marker.findAll(normalized).toList()
        val result = mutableListOf<OfflineBook>()
        var totalVerses = 0
        var id = ""
        var name = ""
        var chapter = 0
        var chapters = linkedMapOf<Int, MutableMap<String, OfflineVerse>>()
        fun flush() {
            if (bookId.matches(id) && chapters.isNotEmpty()) {
                require(result.size < MAX_BOOKS) { "Too many books" }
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
                    val rawTitle = title.find(tail)?.groupValues?.get(1)?.trim().orEmpty()
                    name = sanitizeText(whitespace.replace(rawTitle, " ")).trim().take(MAX_TITLE_LENGTH)
                    chapter = 0
                    chapters = linkedMapOf()
                }
                "c" -> chapter = value.toIntOrNull()?.takeIf { it > 0 } ?: 0
                "v" -> if (bookId.matches(id) && chapter > 0 && verseNumber.matches(value)) {
                    val cleaned = clean(tail)
                    if (cleaned.isNotBlank()) {
                        val existing = chapters.getOrPut(chapter) { linkedMapOf() }
                            .putIfAbsent(value, OfflineVerse(value, cleaned))
                        if (existing == null) {
                            totalVerses++
                            require(totalVerses <= MAX_VERSES_PER_IMPORT) { "Too many verses" }
                        }
                    }
                }
            }
        }
        flush()
        return result
    }

    private fun clean(raw: String): String {
        val noStructural = structural.replace(raw, " ")
        val noBlocks = stripBlocks(noStructural)
        val noWords = word.replace(noBlocks, "$1")
        val noMarkup = markup.replace(noWords, " ")
        val collapsed = whitespace.replace(noMarkup, " ").trim()
        return sanitizeText(collapsed).trim()
    }

    /** Linear-time O(N) replacement for paired USFM note/figure blocks without regex backtracking. */
    private fun stripBlocks(raw: String): String {
        if ('\\' !in raw) return raw
        val sb = StringBuilder(raw.length)
        val noMoreClose = BooleanArray(blockTags.size)
        var i = 0
        val n = raw.length
        while (i < n) {
            if (raw[i] == '\\') {
                var matched = false
                for (tIdx in blockTags.indices) {
                    val tag = blockTags[tIdx]
                    val endTag = i + 1 + tag.length
                    if (endTag < n && raw.regionMatches(i + 1, tag, 0, tag.length)) {
                        val next = raw[endTag]
                        val isWordBoundary = !next.isLetterOrDigit() && next != '_'
                        if (isWordBoundary && next != '*') {
                            if (!noMoreClose[tIdx]) {
                                val closeMarker = "\\$tag*"
                                val closeIdx = raw.indexOf(closeMarker, endTag)
                                if (closeIdx >= 0) {
                                    sb.append(' ')
                                    i = closeIdx + closeMarker.length
                                    matched = true
                                    break
                                } else {
                                    noMoreClose[tIdx] = true
                                }
                            }
                        }
                    }
                }
                if (matched) continue
            }
            sb.append(raw[i])
            i++
        }
        return sb.toString()
    }

    /** Strips ASCII control characters and Unicode Bidi overrides to prevent spoofing/UI corruption. */
    private fun sanitizeText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val code = ch.code
            val isControl = code < 0x20 || code == 0x7F
            val isBidi = ch in '\u202A'..'\u202E' ||
                ch in '\u2066'..'\u2069' ||
                ch == '\u200E' || ch == '\u200F' || ch == '\u061C'
            if (!isControl && !isBidi) sb.append(ch)
        }
        return sb.toString()
    }

    fun readBounded(input: InputStream, max: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= max) { "Input exceeds the size limit" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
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
