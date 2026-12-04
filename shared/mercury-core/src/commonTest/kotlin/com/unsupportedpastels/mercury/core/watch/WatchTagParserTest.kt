package com.unsupportedpastels.mercury.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchTagParserTest {

    @Test
    fun parsesGitHubRunById() {
        val scan = WatchTagParser.parse(
            """Done.
<!-- ariel:watch {"v":1,"type":"github_run","repo":"nkrrpp/ariel","run_id":46773905943,"note":"CI"} -->
""",
        )
        assertFalse(scan.truncated)
        assertEquals(1, scan.requests.size)
        val request = scan.requests.single()
        assertEquals(WatchConditionType.GitHubRun, request.type)
        assertEquals("nkrrpp/ariel", request.repo)
        assertEquals(46_773_905_943L, request.runId)
        assertEquals("CI", request.note)
        assertNull(request.atEpochMillis)
    }

    @Test
    fun parsesReminderWithKoreanOffset() {
        val scan = WatchTagParser.parse(
            """<!-- ariel:watch {"type":"remind_at","at":"2026-12-05T09:00:00+09:00","note":"standup"} -->""",
        )
        val request = scan.requests.single()
        assertEquals(WatchConditionType.RemindAt, request.type)
        // 2026-12-05T00:00:00Z
        assertEquals(1_796_428_800_000L, request.atEpochMillis)
    }

    @Test
    fun parsesReminderFromEpochMillis() {
        val scan = WatchTagParser.parse(
            """<!-- ariel:watch {"type":"remind_at","epoch_ms":1796428800000} -->""",
        )
        assertEquals(1_796_428_800_000L, scan.requests.single().atEpochMillis)
    }

    @Test
    fun rejectsMalformedAndIncompleteTags() {
        val text = """
            <!-- ariel:watch not json -->
            <!-- ariel:watch {"type":"github_run","repo":"no-slash"} -->
            <!-- ariel:watch {"type":"remind_at"} -->
            <!-- ariel:watch {"type":"unknown"} -->
            <!-- ariel:watch {"v":2,"type":"remind_at","epoch_ms":1} -->
        """.trimIndent()
        assertTrue(WatchTagParser.parse(text).requests.isEmpty())
    }

    @Test
    fun ignoresUnrelatedHtmlComments() {
        val text = "before <!-- note --> after <!-- ariel:other {} -->"
        assertTrue(WatchTagParser.parse(text).requests.isEmpty())
    }

    @Test
    fun capsTagsPerMessage() {
        val text = (1..5).joinToString("\n") { index ->
            """<!-- ariel:watch {"type":"remind_at","epoch_ms":${1796428800000 + index}} -->"""
        }
        val scan = WatchTagParser.parse(text)
        assertEquals(WatchTagParser.MAX_TAGS_PER_MESSAGE, scan.requests.size)
        assertTrue(scan.truncated)
    }

    @Test
    fun identicalTagsInOneMessageCollapse() {
        val tag = """<!-- ariel:watch {"type":"remind_at","epoch_ms":1796428800000} -->"""
        assertEquals(1, WatchTagParser.parse("$tag\n$tag").requests.size)
    }

    @Test
    fun canonicalKeyMakesDuplicatesIdempotent() {
        val first = WatchTagParser.parse(
            """<!-- ariel:watch {"type":"github_run","repo":"a/b","run_id":7,"note":"first"} -->""",
        ).requests.single()
        val second = WatchTagParser.parse(
            """<!-- ariel:watch {"type":"github_run","repo":"a/b","run_id":7,"note":"different note"} -->""",
        ).requests.single()
        assertEquals(first.canonicalKey("s1"), second.canonicalKey("s1"))
    }

    @Test
    fun stripRemovesOnlyWatchTags() {
        val text = """
            Before
            <!-- ariel:watch {"type":"remind_at","epoch_ms":1796428800000} -->
            After
            <!-- keep me -->
        """.trimIndent()
        assertEquals(
            """
            Before
            After
            <!-- keep me -->
            """.trimIndent(),
            WatchTagParser.strip(text),
        )
    }

    @Test
    fun stripLeavesPlainTextAlone() {
        assertEquals("no tags here", WatchTagParser.strip("no tags here"))
    }
}

class IsoInstantTest {

    @Test
    fun parsesUtcAndOffsets() {
        assertEquals(0L, IsoInstant.parseToEpochMillis("1970-01-01T00:00:00Z"))
        assertEquals(1_796_428_800_000L, IsoInstant.parseToEpochMillis("2026-12-05T09:00:00+09:00"))
        assertEquals(
            1_796_428_800_000L,
            IsoInstant.parseToEpochMillis("2026-12-05T09:00+0900"),
        )
        assertEquals(
            1_796_428_800_000L,
            IsoInstant.parseToEpochMillis("2026-12-05T00:00:00"),
        )
    }

    @Test
    fun handlesLeapDaysAndSeconds() {
        assertEquals(
            IsoInstant.parseToEpochMillis("2024-03-01T00:00:00Z"),
            IsoInstant.parseToEpochMillis("2024-02-29T23:59:60Z"),
        )
    }

    @Test
    fun rejectsInvalidDates() {
        assertNull(IsoInstant.parseToEpochMillis("2026-02-30T00:00:00Z"))
        assertNull(IsoInstant.parseToEpochMillis("2026-13-01T00:00:00Z"))
        assertNull(IsoInstant.parseToEpochMillis("2026-12-05"))
        assertNull(IsoInstant.parseToEpochMillis("yesterday"))
    }
}

class GitHubRunPayloadTest {

    @Test
    fun parsesCompletedRun() {
        val body = """
            {"id":42,"name":"CI","status":"completed","conclusion":"success",
             "head_branch":"main","html_url":"https://github.com/a/b/actions/runs/42"}
        """.trimIndent()
        val run = GitHubRunPayload.parseRun(body)!!
        assertTrue(run.isCompleted)
        assertEquals("success", run.terminalConclusion)
        assertEquals("CI #42", run.label())
    }

    @Test
    fun runningRunHasNoConclusion() {
        val run = GitHubRunPayload.parseRun("""{"id":7,"status":"in_progress","conclusion":null}""")!!
        assertFalse(run.isCompleted)
        assertNull(run.terminalConclusion)
    }

    @Test
    fun parsesLatestWorkflowRun() {
        val body = """
            {"total_count":2,"workflow_runs":[
              {"id":9,"status":"completed","conclusion":"failure"},
              {"id":8,"status":"completed","conclusion":"success"}
            ]}
        """.trimIndent()
        val run = GitHubRunPayload.parseLatestRun(body)!!
        assertEquals(9L, run.id)
        assertEquals("failure", run.terminalConclusion)
    }

    @Test
    fun malformedBodiesReturnNull() {
        assertNull(GitHubRunPayload.parseRun("not json"))
        assertNull(GitHubRunPayload.parseLatestRun("""{"workflow_runs":[]}"""))
    }
}

class WatchScheduleTest {

    @Test
    fun intervalGrowsAndCaps() {
        assertEquals(WatchSchedule.FIRST_CHECK_MILLIS, WatchSchedule.nextCheckIntervalMillis(0))
        assertEquals(WatchSchedule.FIRST_CHECK_MILLIS * 2, WatchSchedule.nextCheckIntervalMillis(1))
        assertEquals(
            WatchSchedule.MAX_INTERVAL_MILLIS,
            WatchSchedule.nextCheckIntervalMillis(20),
        )
    }

    @Test
    fun expiryUsesAgeCap() {
        val created = 1_000_000L
        assertFalse(WatchSchedule.expired(created, created + WatchSchedule.MAX_WATCH_AGE_MILLIS - 1))
        assertTrue(WatchSchedule.expired(created, created + WatchSchedule.MAX_WATCH_AGE_MILLIS))
    }
}
