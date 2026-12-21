package com.valortube.android.data.update

enum class ReleaseNoteKind { Heading, Bullet, Detail, Paragraph }

data class ReleaseNoteBlock(
    val kind: ReleaseNoteKind,
    val text: String,
)

/**
 * Normalises the Markdown release notes published on GitHub Releases so the
 * updater can show one compact entry for the release being offered.
 */
object ReleaseNotes {
    private val SECTION_HEADING = Regex("""^##\s+(.+)$""")
    private val HEADING_LINE = Regex("""^#{1,6}\s+(.+)$""")
    private val VERSION_NUMBER = Regex("""\d+\.\d+""")
    private val NUMBERED_BULLET = Regex("""^\d+[.)]\s+(.+)$""")
    private val BULLET_MARKERS = listOf("- ", "* ", "• ")
    private val INLINE_MARKDOWN = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\*(.+?)\*|\[([^\]]+)]\([^)]*\)""")
    private val WHITESPACE = Regex("""\s+""")

    /**
     * Keeps only the release-notes section for [version] when a release body
     * carries several `##` version sections (older releases embedded the whole
     * release-notes file). Plain and single-section notes are returned as-is.
     */
    fun forVersion(notes: String, version: String): String {
        val normalized = normalize(notes)
        if (normalized.isEmpty()) return ""

        val lines = normalized.lines()
        val headingIndices = lines.indices.filter { SECTION_HEADING.matches(lines[it].trimEnd()) }
        if (headingIndices.isEmpty()) return normalized

        val sections = headingIndices.mapIndexed { index, start ->
            val end = headingIndices.getOrElse(index + 1) { lines.size }
            val heading = SECTION_HEADING.find(lines[start].trimEnd())?.groupValues?.getOrNull(1).orEmpty()
            heading to lines.subList(start + 1, end).joinToString("\n").trim()
        }

        val target = version.trim().trimStart('v', 'V')
        if (target.isNotEmpty()) {
            val token = Regex("""(?<![0-9.])${Regex.escape(target)}(?![0-9.])""")
            sections.firstOrNull { token.containsMatchIn(it.first) }?.let { return it.second }
        }
        if (sections.size == 1) return sections.first().second
        // A versioned multi-section body without a matching heading still
        // starts with the newest release, so prefer that over dumping history.
        if (sections.any { VERSION_NUMBER.containsMatchIn(it.first) }) return sections.first().second
        return normalized
    }

    fun blocks(notes: String): List<ReleaseNoteBlock> {
        val normalized = normalize(notes)
        if (normalized.isEmpty()) return emptyList()

        val result = mutableListOf<ReleaseNoteBlock>()
        val paragraph = StringBuilder()
        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                result += ReleaseNoteBlock(ReleaseNoteKind.Paragraph, paragraph.toString())
                paragraph.clear()
            }
        }

        for (raw in normalized.lines()) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || isDownloadBoilerplate(trimmed)) {
                flushParagraph()
                continue
            }
            val heading = HEADING_LINE.matchEntire(trimmed)?.groupValues?.getOrNull(1)?.trim()
            if (heading != null) {
                flushParagraph()
                if (heading.isNotEmpty()) result += ReleaseNoteBlock(ReleaseNoteKind.Heading, heading)
                continue
            }
            val markerLength = BULLET_MARKERS.firstOrNull { trimmed.startsWith(it) }?.length
            val numbered = if (markerLength == null) NUMBERED_BULLET.matchEntire(trimmed) else null
            val bulletText = when {
                markerLength != null -> trimmed.drop(markerLength).trim()
                numbered != null -> numbered.groupValues[1].trim()
                else -> null
            }
            if (bulletText != null) {
                flushParagraph()
                if (bulletText.isNotEmpty()) {
                    val indent = raw.length - raw.trimStart().length
                    val kind = if (indent >= 2) ReleaseNoteKind.Detail else ReleaseNoteKind.Bullet
                    result += ReleaseNoteBlock(kind, bulletText)
                }
            } else {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(trimmed)
            }
        }
        flushParagraph()
        return result
    }

    /** One-line plain-text preview for the compact update dialog. */
    fun preview(notes: String, version: String): String {
        val body = blocks(forVersion(notes, version)).filter { it.kind != ReleaseNoteKind.Heading }
        val text = when {
            body.isEmpty() -> plainText(notes)
            body.size >= 2 && body[0].kind == ReleaseNoteKind.Bullet && body[1].kind == ReleaseNoteKind.Detail ->
                plainText(body[0].text) + " — " + plainText(body[1].text)
            else -> plainText(body.first().text)
        }
        return text.ifBlank { plainText(notes) }
    }

    fun plainText(text: String): String =
        INLINE_MARKDOWN.replace(normalize(text)) { match ->
            match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()
        }.replace(WHITESPACE, " ").trim()

    private fun normalize(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n').trim()

    private fun isDownloadBoilerplate(line: String): Boolean =
        line.startsWith("Download **") && line.contains(".apk**", ignoreCase = true)
}
