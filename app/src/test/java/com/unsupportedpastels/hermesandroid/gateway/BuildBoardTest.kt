package com.unsupportedpastels.hermesandroid.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The activity sheet renders whatever the host publishes, so the parse must survive junk. */
class BuildBoardTest {

    private val hostJson = """
        {
          "updated": 1796186857,
          "runs": [
            {"repo": "nkrrpp/ariel-build", "run_id": 46810703984, "workflow": "Fork APK",
             "status": "in_progress", "runner": "pc-build", "step": "Build the debug APK",
             "label": "Ariel APK", "html_url": "https://github.com/nkrrpp/ariel-build/actions/runs/46810703984"},
            {"repo": "nkrrpp/CursorPortal", "run_id": 46806048628, "workflow": "build-installer",
             "status": "completed", "conclusion": "failure", "runner": "pc-build"},
            {"repo": "nkrrpp/Ttokttak", "run_id": 46796646169, "status": "completed", "conclusion": "success"}
          ]
        }
    """.trimIndent()

    @Test
    fun activeRunsComeFirstAndKeepTheirDetail() {
        val board = parseBuildBoard(hostJson)

        assertEquals(3, board.runs.size)
        assertEquals(1, board.active.size)
        assertTrue(board.hasActive)
        val live = board.active.single()
        assertEquals("nkrrpp/ariel-build", live.repo)
        assertEquals("pc-build", live.runner)
        assertEquals("Build the debug APK", live.step)
        assertEquals("Ariel APK", live.label)
        assertTrue(live.isActive)
        assertFalse(live.isFailure)
    }

    @Test
    fun conclusionsAreClassified() {
        val board = parseBuildBoard(hostJson)
        val failed = board.runs.first { it.runId == 46806048628L }
        val succeeded = board.runs.first { it.runId == 46796646169L }

        assertTrue(failed.isFailure)
        assertFalse(failed.isActive)
        assertFalse(succeeded.isFailure)
        assertFalse(succeeded.isActive)
    }

    @Test
    fun junkIsAnEmptyBoardRatherThanACrash() {
        assertEquals(0, parseBuildBoard("").runs.size)
        assertEquals(0, parseBuildBoard("not json").runs.size)
        assertEquals(0, parseBuildBoard("""{"runs":[{"repo":"nkrrpp/x"}]}""").runs.size)
    }
}
