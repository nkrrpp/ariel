package com.unsupportedpastels.hermesandroid.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchStoreTest {

    private class FakeStorage(var value: String? = null) : WatchStorage {
        var writes = 0
        override fun read(): String? = value
        override fun write(value: String) {
            writes++
            this.value = value
        }
    }

    private fun watch(
        id: String,
        sessionId: String = "session-1",
        finished: Boolean = false,
        wakeSent: Boolean = false,
        createdAt: Long = 1_000L,
    ) = StoredWatch(
        id = id,
        sessionId = sessionId,
        type = "github_run",
        repo = "owner/repo",
        runId = 7,
        createdAtMillis = createdAt,
        finished = finished,
        wakeSent = wakeSent,
    )

    @Test
    fun addPersistsAndSurvivesReload() {
        val storage = FakeStorage()
        val store = WatchStore(storage)
        val added = store.addAll(listOf(watch("a"), watch("b")))
        assertEquals(2, added.size)
        assertTrue(storage.writes > 0)

        val reloaded = WatchStore(storage)
        assertEquals(listOf("a", "b"), reloaded.all().map { it.id }.sorted())
    }

    @Test
    fun duplicateIdsAreIgnored() {
        val store = WatchStore(FakeStorage())
        store.addAll(listOf(watch("a")))
        val second = store.addAll(listOf(watch("a"), watch("b")))
        assertEquals(listOf("b"), second.map { it.id })
        assertEquals(2, store.all().size)
    }

    @Test
    fun activeExcludesFinishedWatches() {
        val store = WatchStore(FakeStorage())
        store.addAll(listOf(watch("a"), watch("b", finished = true)))
        assertEquals(listOf("a"), store.active().map { it.id })
    }

    @Test
    fun removeDropsOneWatch() {
        val store = WatchStore(FakeStorage())
        store.addAll(listOf(watch("a"), watch("b")))
        assertTrue(store.remove("a"))
        assertFalse(store.remove("missing"))
        assertEquals(listOf("b"), store.all().map { it.id })
    }

    @Test
    fun updatePersistsFields() {
        val storage = FakeStorage()
        val store = WatchStore(storage)
        store.addAll(listOf(watch("a")))
        store.update("a") { it.copy(wakeAttempts = 2, error = "boom") }
        val reloaded = WatchStore(storage).all().single()
        assertEquals(2, reloaded.wakeAttempts)
        assertEquals("boom", reloaded.error)
    }

    @Test
    fun finishedWatchWithoutWakeIsKept() {
        val store = WatchStore(FakeStorage())
        store.addAll(listOf(watch("a", finished = true)))
        store.pruneFinished(nowMillis = 2_000L)
        assertEquals(1, store.all().size)
    }

    @Test
    fun deliveredFinishedWatchIsPrunedAfterADay() {
        val store = WatchStore(FakeStorage())
        store.addAll(listOf(watch("a", finished = true, wakeSent = true)))
        store.pruneFinished(nowMillis = 1_000L + 25 * 60 * 60 * 1_000L)
        assertTrue(store.all().isEmpty())
    }

    @Test
    fun malformedStorageFailsClosed() {
        val storage = FakeStorage("{not a list")
        val store = WatchStore(storage)
        assertTrue(store.all().isEmpty())
        store.addAll(listOf(watch("a")))
        assertEquals(1, WatchStore(storage).all().size)
    }

    @Test
    fun notificationIdIsStablePerWatch() {
        val first = watch("a").notificationId
        val second = watch("a").notificationId
        assertEquals(first, second)
        assertTrue(first in 47_000..(47_000 + 0x0FFF))
    }
}

class WatchFactoryTest {

    @Test
    fun buildsOneWatchPerTag() {
        val text = """
            CI is running.
            <!-- ariel:watch {"type":"github_run","repo":"nkrrpp/ariel","run_id":42,"note":"CI"} -->
            <!-- ariel:watch {"type":"remind_at","at":"2026-12-05T09:00:00+09:00","note":"standup"} -->
        """.trimIndent()
        val watches = WatchFactory.fromAssistantMessage(
            sessionId = "s1",
            sessionTitle = "Ariel build",
            text = text,
            nowMillis = 10L,
        )
        assertEquals(2, watches.size)
        assertEquals("s1", watches.first().sessionId)
        assertEquals("Ariel build", watches.first().sessionTitle)
        assertEquals(42L, watches.first().runId)
        assertEquals(1_796_428_800_000L, watches.last().atEpochMillis)
    }

    @Test
    fun sameConditionInRepeatedMessagesMapsToSameId() {
        val text = """
            <!-- ariel:watch {"type":"github_run","repo":"a/b","run_id":9} -->
        """.trimIndent()
        val first = WatchFactory.fromAssistantMessage("s", "t", text, 1L).single()
        val second = WatchFactory.fromAssistantMessage("s", "t", text, 2L).single()
        assertEquals(first.id, second.id)
    }

    @Test
    fun plainMessageRegistersNothing() {
        assertTrue(
            WatchFactory.fromAssistantMessage("s", "t", "All done.", 1L).isEmpty(),
        )
    }

    @Test
    fun registeredWatchIsDeduplicatedThroughStore() {
        val store = WatchStore(object : WatchStorage {
            var value: String? = null
            override fun read(): String? = value
            override fun write(value: String) {
                this.value = value
            }
        })
        val text = """<!-- ariel:watch {"type":"github_run","repo":"a/b","run_id":9} -->"""
        val first = store.addAll(WatchFactory.fromAssistantMessage("s", "t", text, 1L))
        val second = store.addAll(WatchFactory.fromAssistantMessage("s", "t", text, 2L))
        assertEquals(1, first.size)
        assertTrue(second.isEmpty())
    }
}
