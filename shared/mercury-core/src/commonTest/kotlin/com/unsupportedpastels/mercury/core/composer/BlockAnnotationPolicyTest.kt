package com.unsupportedpastels.mercury.core.composer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BlockAnnotationPolicyTest {
    private val paragraph = AnnotatedBlock("message:row:1", 0, "First line\nsecond line")
    private val code = AnnotatedBlock("message:row:1", 3, "val x = 1")

    @Test
    fun upsertKeepsOneChipPerBlockAndReplacesItsQuestion() {
        val once = BlockAnnotationPolicy.upsert(emptyList(), paragraph, "  why this?  ")
        assertEquals(1, once.size)
        assertEquals("why this?", once.single().question)

        val twice = BlockAnnotationPolicy.upsert(once, paragraph, "and this instead?")
        assertEquals(1, twice.size)
        assertEquals("and this instead?", twice.single().question)

        val both = BlockAnnotationPolicy.upsert(twice, code, "does it compile?")
        assertEquals(listOf(paragraph.key, code.key), both.map { it.block.key })
    }

    @Test
    fun removeAndLookupAreKeyedByMessageAndBlock() {
        val annotations = BlockAnnotationPolicy.upsert(
            BlockAnnotationPolicy.upsert(emptyList(), paragraph, "a"),
            code,
            "b",
        )
        assertEquals(annotations[1], BlockAnnotationPolicy.annotationFor(annotations, code.key))
        assertNull(BlockAnnotationPolicy.annotationFor(annotations, "message:row:1#9"))

        val remaining = BlockAnnotationPolicy.remove(annotations, paragraph.key)
        assertEquals(listOf(code.key), remaining.map { it.block.key })
        assertEquals(setOf(0, 3), BlockAnnotationPolicy.annotatedBlockIndices(annotations, "message:row:1"))
    }

    @Test
    fun composeQuotesEachBlockThenAsksTheQuestion() {
        val annotations = BlockAnnotationPolicy.upsert(
            BlockAnnotationPolicy.upsert(emptyList(), paragraph, "why this?"),
            code,
            "does it compile?",
        )
        assertEquals(
            "> First line\n> second line\nwhy this?\n\n> val x = 1\ndoes it compile?",
            BlockAnnotationPolicy.compose(annotations),
        )
    }

    @Test
    fun blankQuestionAddsNoTextAndLongQuotesAreCapped() {
        assertEquals("", BlockAnnotationPolicy.compose(listOf(BlockAnnotation(paragraph, "   "))))

        val long = AnnotatedBlock("m", 0, (1..20).joinToString("\n") { "line $it" })
        val composed = BlockAnnotationPolicy.compose(
            listOf(BlockAnnotation(long, "q")),
        )
        assertEquals(
            BlockAnnotationPolicy.MAX_QUOTE_LINES + 1,
            composed.lines().size,
        )
        assertTrue(composed.endsWith("q"))
    }

    @Test
    fun draftGoesAfterTheAnnotationsAndBlankDraftIsAllAnnotations() {
        val annotations = listOf(BlockAnnotation(paragraph, "why this?"))
        assertEquals("> First line\n> second line\nwhy this?\n\nnext step", BlockAnnotationPolicy.composeDraft(annotations, "  next step "))
        assertEquals("> First line\n> second line\nwhy this?", BlockAnnotationPolicy.composeDraft(annotations, "   "))
        assertEquals("plain", BlockAnnotationPolicy.composeDraft(emptyList(), "plain"))
    }
}
