package com.unsupportedpastels.hermesandroid.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatEventFanOutTest {
    private val runtime = RuntimeSessionId("runtime-1")

    @Test
    fun bothCollectorsSeeEveryEventOnOneConnection() = runTest {
        val hub = ChatEventFanOut(capacity = 8)
        val first = mutableListOf<HermesChatEvent>()
        val second = mutableListOf<HermesChatEvent>()
        val firstJob = launch { hub.events.take(2).toList(first) }
        val secondJob = launch { hub.events.take(2).toList(second) }
        testScheduler.runCurrent()

        hub.publish(HermesChatEvent.MessageStart(runtime, "draft"))
        hub.publish(HermesChatEvent.MessageDelta(runtime, "hi"))

        firstJob.join()
        secondJob.join()
        assertEquals(listOf<HermesChatEvent>(
            HermesChatEvent.MessageStart(runtime, "draft"),
            HermesChatEvent.MessageDelta(runtime, "hi"),
        ), first)
        assertEquals(first, second)
    }

    @Test
    fun eventsPublishedBeforeSubscriptionAreReplayed() = runTest {
        val hub = ChatEventFanOut(capacity = 8)
        hub.publish(HermesChatEvent.MessageComplete(runtime, "done", "ok", null))

        val collected = hub.events.take(1).toList()

        assertEquals(listOf<HermesChatEvent>(HermesChatEvent.MessageComplete(runtime, "done", "ok", null)), collected)
    }

    @Test
    fun closeCompletesEverySubscriber() = runTest {
        val hub = ChatEventFanOut(capacity = 8)
        var firstDone = false
        var secondDone = false
        val firstJob = launch { hub.events.collect { }; firstDone = true }
        val secondJob = launch { hub.events.collect { }; secondDone = true }
        testScheduler.runCurrent()

        hub.close()
        firstJob.join()
        secondJob.join()

        assertTrue(firstDone && secondDone)
        assertTrue(hub.events.take(1).toList().isEmpty())
    }

    @Test
    fun backlogIsBoundedByCapacity() = runTest {
        val hub = ChatEventFanOut(capacity = 2)
        repeat(3) { index -> hub.publish(HermesChatEvent.MessageDelta(runtime, "d$index")) }

        val collected = hub.events.take(2).toList()

        assertEquals(listOf<HermesChatEvent>(
            HermesChatEvent.MessageDelta(runtime, "d1"),
            HermesChatEvent.MessageDelta(runtime, "d2"),
        ), collected)
    }

    @Test
    fun aLaterSubscriberDoesNotRereadConsumedEvents() = runTest {
        val hub = ChatEventFanOut(capacity = 8)
        val first = launch { hub.events.take(1).toList() }
        testScheduler.runCurrent()
        hub.publish(HermesChatEvent.MessageDelta(runtime, "only-once"))
        first.join()

        // Buffered-while-idle events are handed over once; a new collector must not
        // see them again (that is what the sequential `events.first()` callers need).
        hub.publish(HermesChatEvent.MessageDelta(runtime, "second"))
        val collected = hub.events.take(1).toList()

        assertEquals(listOf<HermesChatEvent>(HermesChatEvent.MessageDelta(runtime, "second")), collected)
    }
}
