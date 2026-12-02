package com.unsupportedpastels.hermesandroid.gateway

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Broadcasts one connection's events to every collector.
 *
 * The gateway used to expose a single-consumer [Channel]; once two sessions shared
 * one socket the second collector stole events from the first. Each subscriber now
 * gets its own bounded channel, so a slow collector drops its own intermediate
 * deltas without affecting the others.
 *
 * Events that arrive while nobody is listening are buffered and handed to the next
 * subscriber, which preserves the old "channel buffers until collected" behaviour
 * (startup and the gateway tests rely on it). Once a subscriber exists, events go
 * only to the live subscribers, so a later collector never re-reads events that
 * somebody already consumed.
 */
internal class ChatEventFanOut(private val capacity: Int) {
    private val lock = Any()
    private val buffered = ArrayDeque<HermesChatEvent>()
    private val subscribers = mutableSetOf<Channel<HermesChatEvent>>()
    private var closed = false

    val events: Flow<HermesChatEvent> = flow {
        val channel = Channel<HermesChatEvent>(capacity, BufferOverflow.DROP_OLDEST)
        val replay: List<HermesChatEvent>? = synchronized(lock) {
            if (closed) {
                null
            } else {
                val pending = if (subscribers.isEmpty()) {
                    buffered.toList().also { buffered.clear() }
                } else {
                    emptyList()
                }
                subscribers += channel
                pending
            }
        }
        if (replay == null) return@flow
        try {
            replay.forEach { emit(it) }
            for (event in channel) emit(event)
        } finally {
            synchronized(lock) { subscribers.remove(channel) }
            channel.close()
        }
    }

    fun publish(event: HermesChatEvent) {
        synchronized(lock) {
            if (!closed) {
                if (subscribers.isEmpty()) {
                    buffered.addLast(event)
                    while (buffered.size > capacity) buffered.removeFirst()
                } else {
                    subscribers.forEach { it.trySend(event) }
                }
            }
        }
    }

    fun close() {
        val pending = synchronized(lock) {
            if (closed) {
                emptyList()
            } else {
                closed = true
                val current = subscribers.toList()
                subscribers.clear()
                buffered.clear()
                current
            }
        }
        pending.forEach { it.close() }
    }
}
