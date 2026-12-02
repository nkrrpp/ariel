package com.unsupportedpastels.mercury.core.transcript

/** One rendered line of a unified diff. */
enum class DiffLineKind { FILE_HEADER, HUNK_HEADER, ADDITION, REMOVAL, CONTEXT, META }

data class DiffLine(val kind: DiffLineKind, val text: String)

/**
 * Decides whether a tool result is a unified diff and how each line should be
 * painted. Both clients show file edits inline, so the classification lives
 * here and the platform only supplies colors.
 *
 * A result is a diff only when it carries diff structure — a hunk header, or
 * both `---` and `+++` file markers. Ordinary output that merely starts lines
 * with `+` or `-` (prose, tables, ASCII art) must stay plain text.
 */
object ToolResultDiffPolicy {
    const val MAX_LINES = 400

    fun isDiff(text: String): Boolean = parse(text) != null

    /** Parsed diff lines, or null when [text] is not diff-shaped. */
    fun parse(text: String): List<DiffLine>? {
        if (text.isEmpty()) return null
        val lines = text.lines()
        val hasHunk = lines.any { it.startsWith("@@") }
        val hasFileMarkers = lines.any { it.startsWith("--- ") } &&
            lines.any { it.startsWith("+++ ") }
        if (!hasHunk && !hasFileMarkers) return null
        return lines.take(MAX_LINES).map { line ->
            DiffLine(classify(line), line)
        }
    }

    private fun classify(line: String): DiffLineKind = when {
        line.startsWith("diff --git") || line.startsWith("index ") ||
            line.startsWith("new file mode") || line.startsWith("deleted file mode") ||
            line.startsWith("similarity index") || line.startsWith("rename from") ||
            line.startsWith("rename to") || line == "\\ No newline at end of file" -> DiffLineKind.META
        line.startsWith("@@") -> DiffLineKind.HUNK_HEADER
        line.startsWith("--- ") || line.startsWith("+++ ") -> DiffLineKind.FILE_HEADER
        line.startsWith("+") -> DiffLineKind.ADDITION
        line.startsWith("-") -> DiffLineKind.REMOVAL
        else -> DiffLineKind.CONTEXT
    }
}
