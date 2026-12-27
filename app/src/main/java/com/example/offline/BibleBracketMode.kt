package com.example.offline

import com.example.R

enum class BibleBracketMode(val titleRes: Int) {
    ORIGINAL(R.string.bible_brackets_original),
    HIDE_MARKS(R.string.bible_brackets_marks),
    HIDE_CONTENT(R.string.bible_brackets_content);

    fun apply(text: String): String {
        if (this == ORIGINAL || ('[' !in text && ']' !in text)) return text
        val result = when (this) {
            ORIGINAL -> text
            HIDE_MARKS -> text.replace("[", "").replace("]", "")
            HIDE_CONTENT -> text.replace(bracketed, "")
        }
        return result.replace(repeatedSpace, " ").replace(spaceBeforePunctuation, "$1").trim()
    }

    companion object {
        private val bracketed = Regex("\\[[^\\]]*\\]")
        private val repeatedSpace = Regex("\\s{2,}")
        private val spaceBeforePunctuation = Regex(" +([,.;:!?])")
        fun fromId(id: String?): BibleBracketMode = entries.firstOrNull { it.name == id } ?: ORIGINAL
    }
}
