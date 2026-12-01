package com.unsupportedpastels.mercury.core.transcript

import kotlin.test.Test
import kotlin.test.assertEquals

class TranscriptRowDedupeTest {
    @Test
    fun keepsTheLastRowOfEachRepeatedUid() {
        assertEquals(listOf(2, 3, 4, 5), TranscriptRowDedupe.keepLastPerUid(listOf("a", "b", "a", "b", "c", null)))
    }

    @Test
    fun keepsEveryRowWhenNoUidRepeats() {
        assertEquals(listOf(0, 1, 2), TranscriptRowDedupe.keepLastPerUid(listOf("a", "b", null)))
        assertEquals(listOf(0, 1, 2), TranscriptRowDedupe.keepLastPerUid(listOf(null, "", " ")))
    }
}
