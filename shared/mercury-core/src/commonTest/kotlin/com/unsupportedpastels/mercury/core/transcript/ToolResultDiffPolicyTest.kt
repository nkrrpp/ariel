package com.unsupportedpastels.mercury.core.transcript

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ToolResultDiffPolicyTest {
    private val unified = """
        diff --git a/app/Main.kt b/app/Main.kt
        index 1a2b3c4..5d6e7f8 100644
        --- a/app/Main.kt
        +++ b/app/Main.kt
        @@ -1,3 +1,4 @@
         class Main {
        -    val x = 1
        +    val x = 2
        +    val y = 3
         }
    """.trimIndent()

    @Test
    fun parsesUnifiedDiffIntoLineKinds() {
        val lines = ToolResultDiffPolicy.parse(unified) ?: error("expected a diff")
        val kinds = lines.map { it.kind }
        assertEquals(DiffLineKind.META, kinds[0])
        assertEquals(DiffLineKind.META, kinds[1])
        assertEquals(DiffLineKind.FILE_HEADER, kinds[2])
        assertEquals(DiffLineKind.FILE_HEADER, kinds[3])
        assertEquals(DiffLineKind.HUNK_HEADER, kinds[4])
        assertEquals(2, kinds.count { it == DiffLineKind.ADDITION })
        assertEquals(1, kinds.count { it == DiffLineKind.REMOVAL })
    }

    @Test
    fun hunkOnlyDiffIsStillADiff() {
        val hunkOnly = "@@ -1 +1 @@\n-old\n+new"
        assertTrue(ToolResultDiffPolicy.isDiff(hunkOnly))
    }

    @Test
    fun ordinaryOutputWithPlusAndMinusLinesIsNotADiff() {
        assertNull(ToolResultDiffPolicy.parse("+ add a row\n- remove a row\nplain"))
        assertNull(ToolResultDiffPolicy.parse("just some output"))
    }

    @Test
    fun longDiffsAreBounded() {
        val long = buildString {
            appendLine("@@ -1,1 +1,5000 @@")
            repeat(5_000) { appendLine("+line $it") }
        }
        assertEquals(ToolResultDiffPolicy.MAX_LINES, ToolResultDiffPolicy.parse(long)?.size)
    }
}
