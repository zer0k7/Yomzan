package io.yomzan.app.core.updater

data class ReleaseNotes(val features: List<String>, val fixes: List<String>) {
    companion object {
        private const val MAX_ITEMS = 3
        private const val MAX_LENGTH = 160
        private val heading = Regex("^#{1,6}\\s+(.+)")
        private val bullet = Regex("^(?:[-*+]|[0-9]+[.)])\\s+(.+)")
        private val link = Regex("""!?\[([^]]+)]\([^)]+\)""")
        private val markup = Regex("""<[^>]+>|\*\*|__|`|~~""")

        // Read only the two editorial lists. GitHub owns tables, markup and technical details.
        fun parse(markdown: String): ReleaseNotes {
            val features = mutableListOf<String>()
            val fixes = mutableListOf<String>()
            val fallback = mutableListOf<String>()
            var section: MutableList<String>? = fallback
            var fence: String? = null
            var details = false
            for (raw in markdown.lineSequence()) {
                val line = raw.trim()
                if (fence != null) {
                    if (line.startsWith(fence)) fence = null
                    continue
                }
                if (line.startsWith("```") || line.startsWith("~~~")) {
                    fence = line.take(3)
                    continue
                }
                if (line.startsWith("<details", true)) details = true
                if (details) {
                    if (line.contains("</details>", true)) details = false
                    continue
                }
                val title = heading.matchEntire(line)?.groupValues?.get(1)
                if (title != null) {
                    section = when (title.lowercase().replace('’', '\'').replace("&amp;", "&").trim('*', ' ', ':')) {
                        "what's new", "new features", "features" -> features
                        "improvements & fixes", "fixes", "bug fixes", "improvements" -> fixes
                        else -> null
                    }
                    continue
                }
                val target = section ?: continue
                if (target.size >= MAX_ITEMS || line.isBlank() || line.first() in "|<>#") continue
                val item = bullet.matchEntire(line)?.groupValues?.get(1)
                    ?: if (target === fallback && line.first().isLetterOrDigit()) line else continue
                val text = markup.replace(link.replace(item, "$1"), "").replace("&amp;", "&").trim()
                if (text.isNotBlank()) {
                    target += if (text.length <= MAX_LENGTH) text
                        else text.take(MAX_LENGTH).substringBeforeLast(' ') + "…"
                }
            }
            return if (features.isEmpty() && fixes.isEmpty()) ReleaseNotes(fallback, emptyList())
                else ReleaseNotes(features, fixes)
        }
    }
}
