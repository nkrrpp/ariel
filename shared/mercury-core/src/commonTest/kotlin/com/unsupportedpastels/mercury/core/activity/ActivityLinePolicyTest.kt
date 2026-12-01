package com.unsupportedpastels.mercury.core.activity

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ActivityLinePolicyTest {
    private val idle = ActivityLineInput(false, false, "idle", false, false, false,
        emptyList(), null, null, null, false, false, null, 0)
    private fun working(label: String) = ActivityLineState(ActivityLineKind.Working, label, true, true)

    @Test fun priorityAndFlags() {
        var input = idle.copy(isSending = true, isStopping = true, awaitingUser = true,
            connectionLost = true, connectionPhase = "connecting", pendingSubmission = true, activeChildCount = 2)
        fun expect(kind: ActivityLineKind, label: String, animated: Boolean, timer: Boolean = false) {
            assertEquals(ActivityLineState(kind, label, animated, timer), ActivityLinePolicy.decide(input))
        }
        expect(ActivityLineKind.NeedsYou, "Needs you", false)
        input = input.copy(awaitingUser = false)
        expect(ActivityLineKind.Stopping, "Stopping", false)
        input = input.copy(isStopping = false)
        expect(ActivityLineKind.ConnectionLost, "Connection lost", false)
        input = input.copy(connectionLost = false)
        // A cold attach stays silent: showing "Connecting" reads as a reconnect.
        expect(ActivityLineKind.Hidden, "", false)
        input = input.copy(connectionPhase = "reconnecting")
        expect(ActivityLineKind.Reconnecting, "Reconnecting", false)
        input = input.copy(connectionPhase = "submitting", pendingSubmission = false)
        expect(ActivityLineKind.Sending, "Sending", true)
        input = input.copy(connectionPhase = "idle", pendingSubmission = true)
        expect(ActivityLineKind.Sending, "Sending", true)
        input = input.copy(pendingSubmission = false)
        // Nothing has arrived yet, but two child agents are already working: that is the
        // most specific thing this turn can say.
        expect(ActivityLineKind.Delegating, "Delegating to 2 helpers", true, true)
        input = input.copy(isSending = false, connectionLost = true)
        expect(ActivityLineKind.ConnectionLost, "Connection lost", false)
        input = input.copy(connectionLost = false)
        expect(ActivityLineKind.Background, "2 background tasks", true)
        input = input.copy(activeChildCount = 1)
        expect(ActivityLineKind.Background, "1 background task", true)
        input = input.copy(activeChildCount = 0)
        expect(ActivityLineKind.Hidden, "", false)
    }

    @Test fun eachSignalNamesWhatTheTurnIsDoing() {
        // A tool wins over everything else while it runs, and its context is bounded.
        var input = idle.copy(isSending = true, runningToolNames = listOf("terminal"),
            runningToolContext = "  " + "x".repeat(60) + "  ")
        assertEquals(ActivityLineState(ActivityLineKind.Running, "Running · " + "x".repeat(48), true, true),
            ActivityLinePolicy.decide(input))
        input = input.copy(runningToolContext = "  ")
        assertEquals("Running", ActivityLinePolicy.decide(input).label)
        // Answer text streams: an assistant reports.
        input = input.copy(runningToolNames = emptyList(), streamingAnswer = true)
        assertEquals(ActivityLineState(ActivityLineKind.Reporting, "Reporting", true, true),
            ActivityLinePolicy.decide(input))
        // Reasoning streams, with no answer text yet.
        input = input.copy(streamingAnswer = false, streamingReasoning = true)
        assertEquals(ActivityLineState(ActivityLineKind.Thinking, "Thinking it through", true, true),
            ActivityLinePolicy.decide(input))
        // The model is composing a tool call.
        input = input.copy(streamingReasoning = false, statusKind = "tool.generating",
            statusText = "Generating read_file arguments…")
        assertEquals(ActivityLineState(ActivityLineKind.Preparing, "Drafting the read_file call", true, true),
            ActivityLinePolicy.decide(input))
        // Context compression is its own state.
        input = input.copy(statusKind = "status.update", statusText = "Compacting context…")
        assertEquals(ActivityLineState(ActivityLineKind.Compacting, "Tidying the notes", true, true),
            ActivityLinePolicy.decide(input))
        // Any other host status is shown verbatim, bounded.
        input = input.copy(statusKind = "status.update", statusText = "  " + "s".repeat(90) + "  ")
        assertEquals(ActivityLineState(ActivityLineKind.Working, "s".repeat(80), true, true),
            ActivityLinePolicy.decide(input))
        // A milestone stands in for the status when there is none.
        input = input.copy(statusText = " ", inProgressTodo = "t".repeat(90))
        assertEquals(ActivityLineState(ActivityLineKind.Running, "t".repeat(80), true, true),
            ActivityLinePolicy.decide(input))
        // Nothing at all yet: starting, not thinking.
        input = input.copy(inProgressTodo = " ")
        assertEquals(ActivityLineState(ActivityLineKind.Starting, "Getting started", true, true),
            ActivityLinePolicy.decide(input))
    }

    @Test fun aSlowToolIsHeldRatherThanLeftRunning() {
        val running = idle.copy(isSending = true, runningToolNames = listOf("terminal"), quietMillis = 1_000)
        assertEquals(ActivityLineKind.Running, ActivityLinePolicy.decide(running).kind)
        assertEquals(ActivityLineKind.Running,
            ActivityLinePolicy.decide(running.copy(quietMillis = ActivityLinePolicy.TOOL_HOLD_QUIET_MILLIS - 1)).kind)
        val held = ActivityLinePolicy.decide(running.copy(quietMillis = ActivityLinePolicy.TOOL_HOLD_QUIET_MILLIS))
        assertEquals(ActivityLineKind.WaitingForTool, held.kind)
        assertEquals("Holding on terminal", held.label)
    }

    @Test fun localPendingAndReconnectAreNotProofOfServerWork() {
        assertEquals(false, ActivityLinePolicy.decide(idle.copy(pendingSubmission = true)).animated)
        assertEquals(false, ActivityLinePolicy.decide(idle.copy(isSending = true, connectionPhase = "reconnecting")).animated)
        assertEquals(true, ActivityLinePolicy.decide(idle.copy(isSending = true, connectionPhase = "submitting")).animated)
        assertEquals("Reporting", ActivityLinePolicy.decide(idle.copy(isSending = true, streamingAnswer = true,
            statusText = "Old status", statusKind = "status.update")).label)
    }

    @Test fun verbsAreCaseInsensitiveAndCategorized() {
        mapOf(
            "Delegating" to listOf("delegate", "delegate_task", "spawn", "subagent"),
            "Editing" to listOf("write_file", "patch", "edit", "apply_patch", "create_file"),
            "Exploring" to listOf("read_file", "search_files", "glob", "grep", "list", "ls", "find", "web_search", "web_extract", "fetch", "browser"),
            "Running" to listOf("terminal", "shell", "bash", "execute_code", "process", "run"),
            "Planning" to listOf("todo", "todo_list"),
        ).forEach { (verb, names) -> names.forEach { assertEquals(verb, ActivityLinePolicy.toolPresentVerb(it.uppercase())) } }
        assertEquals("Exploring", ActivityLinePolicy.toolPresentVerb("mcp__web_search"))
        assertEquals("Using custom", ActivityLinePolicy.toolPresentVerb("custom"))
    }

    @Test fun elapsedBoundaries() {
        mapOf(-1L to "0s", 0L to "0s", 12L to "12s", 59L to "59s", 60L to "1:00",
            65L to "1:05", 3599L to "59:59", 3600L to "1:00:00", 3723L to "1:02:03")
            .forEach { (seconds, expected) -> assertEquals(expected, ActivityLinePolicy.formatElapsed(seconds)) }
    }

    @Test fun holdQuietWindowAndCandidateReset() {
        val first = working("Thinking")
        val next = working("Running")
        var hold = ActivityLineHold.step(ActivityLineHoldState(null, null, 0), first, 0)
        assertEquals(first, hold.shown)
        hold = ActivityLineHold.step(hold, next, 100)
        assertEquals(first, hold.shown)
        assertEquals(next, hold.candidate)
        hold = ActivityLineHold.step(hold, next, 1299)
        assertEquals(first, hold.shown)
        hold = ActivityLineHold.step(hold, next, 1300)
        assertEquals(next, hold.shown)
        assertNull(hold.candidate)
        hold = ActivityLineHold.step(hold, first, 1400)
        hold = ActivityLineHold.step(hold, working("Editing"), 1500)
        assertEquals(1500, hold.candidateSinceMillis)
        hold = ActivityLineHold.step(hold, next, 1600)
        assertNull(hold.candidate)
        assertEquals(next, hold.shown)
    }

    @Test fun aQuietTurnSaysSoInsteadOfPulsing() {
        val running = idle.copy(isSending = true, quietMillis = null)
        assertEquals(ActivityLineKind.Starting, ActivityLinePolicy.decide(running).kind)
        // Silent but not yet stale: the model is still thinking it over.
        assertEquals(ActivityLineKind.Thinking,
            ActivityLinePolicy.decide(running.copy(quietMillis = ActivityLinePolicy.FIRST_SIGNAL_MILLIS)).kind)
        assertEquals(ActivityLineKind.Thinking, ActivityLinePolicy.decide(running.copy(quietMillis = 7_999)).kind)
        val stale = ActivityLinePolicy.decide(running.copy(quietMillis = 8_000))
        assertEquals(ActivityLineKind.Stale, stale.kind)
        assertEquals("No response", stale.label)
        assertEquals(false, stale.animated)
        assertEquals(true, stale.showTimer)
        // Streaming text or reasoning is itself an event, so it never reads as stale.
        assertEquals(ActivityLineKind.Reporting,
            ActivityLinePolicy.decide(running.copy(quietMillis = 60_000, streamingAnswer = true)).kind)
        assertEquals(ActivityLineKind.Thinking,
            ActivityLinePolicy.decide(running.copy(quietMillis = 60_000, streamingReasoning = true)).kind)
        // A turn that needs the user still says so, stale or not.
        assertEquals(ActivityLineKind.NeedsYou,
            ActivityLinePolicy.decide(running.copy(quietMillis = 60_000, awaitingUser = true)).kind)
    }

    @Test fun kindChangesAndHiddenAdoptImmediately() {
        val shown = ActivityLineHoldState(working("Thinking"), working("Running"), 100)
        for (kind in ActivityLineKind.entries.filterNot(ActivityLineHold::isHeld)) {
            val candidate = ActivityLineState(kind, kind.name, false, false)
            assertEquals(candidate, ActivityLineHold.step(shown, candidate, 101).shown)
            assertEquals(candidate.copy(label = "New"), ActivityLineHold.step(
                ActivityLineHoldState(candidate, null, 0), candidate.copy(label = "New"), 102).shown)
        }
    }
}
