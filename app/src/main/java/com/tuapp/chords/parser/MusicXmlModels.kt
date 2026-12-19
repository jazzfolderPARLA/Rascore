fun extractTempoFromWords(words: String): Int? {
        val match = Regex("(?:=|bpm\\s*|tempo\\s*:?\\s*)\\s*(\\d{2,3})", RegexOption.IGNORE_CASE).find(words)
            ?: Regex("^(\\d{2,3})\\s*bpm$", RegexOption.IGNORE_CASE).find(words.trim())
        return match?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 30..320 }
    }
