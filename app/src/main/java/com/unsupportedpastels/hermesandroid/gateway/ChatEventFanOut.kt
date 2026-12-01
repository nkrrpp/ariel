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
 * Events that arrive before anyone subscribes are kept in a bounded backlog and
 * replayed to each subscription; that preserves the old "buffered until collected"
 * behaviour which startup and the gateway tests rely on. Consumers filter by
 * runtime session id, so replaying the backlog to a newcomer cannot leak another
 * session's rows.
 */
internal class ChatEventFanOut(private val capacity: Int) {
    private val lock = Any()
    private val backlog = ArrayDeque<HermesChatEvent>()
    private val subscribers = mutableSetOf<Channel<HermesChatEvent>>()
    private var closed = false

    val events: Flow<HermesChatEvent> = flow {
        val channel = Channel<HermesChatEvent>(capacity, BufferOverflow.DROP_OLDEST)
        val replay: List<HermesChatEvent>? = synchronized(lock) {
            if (closed) {
                null
            } else {
                subscribers += channel
                backlog.toList()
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
                backlog.addLast(event)
                while (backlog.size > capacity) backlog.removeFirst()
                subscribers.forEach { it.trySend(event) }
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
                current
            }
        }
        pending.forEach { it.close() }
    }
}
