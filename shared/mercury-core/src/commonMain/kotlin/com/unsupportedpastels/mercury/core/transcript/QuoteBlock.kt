package com.unsupportedpastels.mercury.core.transcript

/**
 * What a reply carries from the message it quotes: the message itself, and — when the person picked a
 * stretch of it — where that stretch is.
 *
 * @param text the quoted message, whole. A span on its own loses its subject: "그거", "이 부분" have
 * nothing to point at once the rest of the sentence is gone.
 * @param selectionStart first character of the picked stretch, or null when the whole message was quoted.
 * @param selectionEnd one past the last character of the picked stretch.
 */
data class QuoteReference(
    val text: String,
    val selectionStart: Int? = null,
    val selectionEnd: Int? = null,
) {
    val hasSelection: Boolean
        get() = selectionStart != null && selectionEnd != null && selectionEnd > selectionStart
}

/** Turns a quoted message into the block that goes in front of what the person typed. */
object QuoteBlock {
    /** Longest quote that travels whole; past this the message is cut to the picked stretch's paragraph. */
    const val MaxWholeCharacters = 1_500

    private const val Marker = "[인용된 부분]"

    /**
     * The quote as the model should read it: the message verbatim, then one line naming the stretch that
     * was picked.
     *
     * The whole message is kept up to [MaxWholeCharacters]. A longer one is cut to the paragraph holding the
     * selection (or its first paragraphs), and says so — a quote that quietly drops half its text is worse
     * than a shorter one that admits it.
     */
    fun format(reference: QuoteReference): String {
        require(reference.text.isNotBlank()) { "A quote needs a message." }

        val (body, truncated) = wholeOrCut(reference)
        val quoted = body.lineSequence().joinToString("\n") { line -> if (line.isEmpty()) ">" else "> $line" }

        val notice = if (truncated) "\n> (메시지가 길어 일부만 인용)" else ""

        if (!reference.hasSelection) {
            return "$quoted$notice"
        }

        val picked = reference.text
            .substring(reference.selectionStart!!, reference.selectionEnd!!)
            .replace('\n', ' ')
            .trim()
            .take(200)

        return "$quoted$notice\n> $Marker $picked"
    }

    /** The text to quote, and whether it had to be cut. */
    private fun wholeOrCut(reference: QuoteReference): Pair<String, Boolean> {
        if (reference.text.length <= MaxWholeCharacters) {
            return reference.text to false
        }

        if (!reference.hasSelection) {
            return reference.text.take(MaxWholeCharacters) to true
        }

        // The paragraph around the selection, then the one before it: a picked word needs the sentence it
        // sits in, and that sentence needs the one it follows.
        val start = reference.selectionStart!!
        val paragraphStart = reference.text.lastIndexOf("\n\n", start).let { if (it < 0) 0 else it + 2 }
        val previousStart = reference.text.lastIndexOf("\n\n", paragraphStart - 1).let { if (it < 0) 0 else it + 2 }

        val slice = reference.text.substring(previousStart, reference.text.length)
        return slice.take(MaxWholeCharacters) to true
    }
}
