package com.unsupportedpastels.mercury.core.composer

/**
 * One transcript block a question is attached to.
 *
 * [messageId] is the renderer's stable row identity, [blockIndex] is the block's
 * position inside that message's parsed markdown, and [quote] is the block text
 * captured at tap time — the host never renders the quote, the client does.
 */
data class AnnotatedBlock(
    val messageId: String,
    val blockIndex: Int,
    val quote: String,
) {
    val key: String get() = "$messageId#$blockIndex"
}

/** A question attached to one block; [question] is empty until it is typed. */
data class BlockAnnotation(
    val block: AnnotatedBlock,
    val question: String = "",
)

/**
 * Block-level annotation shared by both clients.
 *
 * A submission carries every annotation as `> quote` lines followed by the
 * question, one block after another, then the typed draft. Chips are the only
 * client-side state; the host receives plain prompt text.
 */
object BlockAnnotationPolicy {
    const val MAX_QUOTE_LINES = 6
    const val MAX_QUOTE_CHARS = 480

    fun upsert(
        existing: List<BlockAnnotation>,
        block: AnnotatedBlock,
        question: String,
    ): List<BlockAnnotation> {
        val annotation = BlockAnnotation(block, question.trim())
        val index = existing.indexOfFirst { it.block.key == block.key }
        if (index < 0) return existing + annotation
        return existing.toMutableList().also { it[index] = annotation }
    }

    fun remove(existing: List<BlockAnnotation>, key: String): List<BlockAnnotation> =
        existing.filterNot { it.block.key == key }

    fun annotationFor(existing: List<BlockAnnotation>, key: String): BlockAnnotation? =
        existing.firstOrNull { it.block.key == key }

    fun annotatedBlockIndices(existing: List<BlockAnnotation>, messageId: String): Set<Int> =
        existing.filter { it.block.messageId == messageId }
            .mapTo(mutableSetOf()) { it.block.blockIndex }

    /** `> quote` + question per annotation, annotations separated by a blank line. */
    fun compose(annotations: List<BlockAnnotation>): String =
        annotations.mapNotNull(::composeOne).joinToString("\n\n")

    /** Annotations first, then the typed draft; an empty draft leaves them alone. */
    fun composeDraft(annotations: List<BlockAnnotation>, typed: String): String {
        val annotationsText = compose(annotations)
        val typedText = typed.trim()
        return when {
            annotationsText.isEmpty() -> typed
            typedText.isEmpty() -> annotationsText
            else -> "$annotationsText\n\n$typedText"
        }
    }

    private fun composeOne(annotation: BlockAnnotation): String? {
        val quote = quoteLines(annotation.block.quote)
        val question = annotation.question.trim()
        return when {
            question.isEmpty() -> null
            quote.isEmpty() -> question
            else -> "$quote\n$question"
        }
    }

    /** Quote marks every kept line so the host sees the block as quoted prompt text. */
    fun quoteLines(quote: String): String =
        quote.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(MAX_QUOTE_LINES)
            .joinToString("\n") { "> " + it.take(MAX_QUOTE_CHARS) }
}
