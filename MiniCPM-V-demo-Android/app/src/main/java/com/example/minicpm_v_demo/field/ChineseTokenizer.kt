package com.example.minicpm_v_demo.field

/**
 * Deterministic CJK bigram/trigram + ASCII tokenizer matching build_fpack.py.
 * Keeps PC-side indexing and Android-side querying 100% consistent without requiring
 * native ICU or FTS5 extensions on older Android / HarmonyOS SQLite builds.
 */
object ChineseTokenizer {

    private val cjkRunRegex = Regex("[\\u4e00-\\u9fff]+")
    private val asciiWordRegex = Regex("[a-z0-9_+-]{2,}", RegexOption.IGNORE_CASE)

    fun tokenize(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val seen = LinkedHashSet<String>()

        fun addToken(raw: String) {
            val norm = raw.trim().lowercase()
            if (norm.isNotEmpty()) {
                seen.add(norm)
            }
        }

        for (match in cjkRunRegex.findAll(text)) {
            val run = match.value
            if (run.length == 1) {
                addToken(run)
            } else {
                if (run.length <= 12) {
                    addToken(run)
                }
                for (i in 0 until run.length - 1) {
                    addToken(run.substring(i, i + 2))
                }
                if (run.length >= 3) {
                    for (i in 0 until run.length - 2) {
                        addToken(run.substring(i, i + 3))
                    }
                }
            }
        }

        for (match in asciiWordRegex.findAll(text)) {
            addToken(match.value)
        }

        return seen.toList()
    }
}
