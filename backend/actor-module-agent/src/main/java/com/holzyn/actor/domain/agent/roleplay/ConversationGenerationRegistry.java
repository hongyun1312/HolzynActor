/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.domain.agent.roleplay;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-flight dialogue generations, one stop line per conversation.
 *
 * <p>Why this exists: generation used to be reachable from three places (the player stream, the headless
 * group round, an auto-play beat) and each carried its own {@code AtomicBoolean} for "should I keep
 * going". The player stream wired that flag to the SSE connection, so leaving the page aborted the turn
 * and stamped it {@code failed} - the same status a real model error got. A user-initiated stop had no
 * entry point at all, and no surface could tell "the player cut it" from "the model broke".</p>
 *
 * <p>So the flag moved here: a ticket is opened when a generation starts, bound to the message row it is
 * writing, and cancelled by the stop endpoint. Connection loss never touches it - a closed page must not
 * throw away a reply the user already paid for.</p>
 *
 * <p>This is not the concurrency guard. {@code RoleplayService} still keeps its own per-conversation
 * mutex because auto-play beats deliberately run outside it; sharing a means-one-thing flag for both
 * would bring back exactly the conflation this class removes.</p>
 */
@Slf4j
@Component
public class ConversationGenerationRegistry {

    /** What kind of work is streaming, so the stop response can say what it stopped. */
    public enum Kind {
        /** A player-facing single-chat reply. */
        SINGLE,
        /** A group round, several characters in a row. */
        GROUP,
        /** One headless beat of an auto-play performance. */
        BEAT
    }

    /** Stop response payload: what was running and which row it was writing. */
    public record Snapshot(long conversationId, Kind kind, Long turnId, Long characterId, long startedAt) {
    }

    /** Live tickets by conversation. A conversation has none while it is idle. */
    private final Map<Long, Set<Ticket>> active = new ConcurrentHashMap<>();

    /**
     * Opens a generation and returns its ticket.
     *
     * <p>The caller must close it in a finally block; closing a ticket twice is harmless.</p>
     *
     * @param conversationId conversation being generated for
     * @param kind kind of work, reported back by the stop endpoint
     * @return the ticket for this generation
     */
    public Ticket open(long conversationId, Kind kind) {
        Ticket ticket = new Ticket(conversationId, kind);
        active.compute(conversationId, (key, live) -> {
            Set<Ticket> set = live == null ? Collections.synchronizedSet(new LinkedHashSet<>()) : live;
            set.add(ticket);
            return set;
        });
        return ticket;
    }

    /**
     * Cancels every generation of one conversation and reports the one worth telling the page about.
     *
     * @param conversationId conversation to stop
     * @return the generation that owned a message row, or null when nothing was running
     */
    public Snapshot requestStop(long conversationId) {
        Set<Ticket> live = active.get(conversationId);
        if (live == null) {
            return null;
        }
        Snapshot snapshot = null;
        synchronized (live) {
            for (Ticket ticket : live) {
                ticket.cancelled.set(true);
                // Prefer the ticket that already bound a row: that is the line the page is watching
                if (snapshot == null || (snapshot.turnId() == null && ticket.turnId != null)) {
                    snapshot = ticket.snapshot();
                }
            }
        }
        if (snapshot != null) {
            log.info("[对话] 收到停止请求：会话={} 类型={} 消息={} 角色={}",
                    conversationId, snapshot.kind(), snapshot.turnId(), snapshot.characterId());
        }
        return snapshot;
    }

    /**
     * Whether a stop was requested for this conversation.
     *
     * <p>Loops probe by conversation instead of holding the ticket so that a helper several calls deep
     * does not have to thread one more parameter through its signature.</p>
     *
     * @param conversationId conversation to probe
     * @return true when any live generation of it was asked to stop
     */
    public boolean cancelled(long conversationId) {
        Set<Ticket> live = active.get(conversationId);
        if (live == null) {
            return false;
        }
        synchronized (live) {
            for (Ticket ticket : live) {
                if (ticket.cancelled.get()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Binds a message row to the newest ticket of a conversation.
     *
     * <p>Group rounds open one ticket for the whole round but write several rows, one speaker at a time,
     * so the row cannot be bound by the caller that opened the ticket.</p>
     *
     * @param conversationId conversation being generated for
     * @param turnId placeholder message id
     * @param characterId speaking character
     */
    public void bindTurn(long conversationId, long turnId, Long characterId) {
        Set<Ticket> live = active.get(conversationId);
        if (live == null) {
            return;
        }
        Ticket newest = null;
        synchronized (live) {
            for (Ticket ticket : live) {
                newest = ticket;
            }
        }
        if (newest != null) {
            newest.bind(turnId, characterId);
        }
    }

    /** Whether any generation is running for this conversation. */
    public boolean busy(long conversationId) {
        Set<Ticket> live = active.get(conversationId);
        return live != null && !live.isEmpty();
    }

    /** Live generation count across all conversations, for the health surface. */
    public int activeCount() {
        int total = 0;
        for (Set<Ticket> live : active.values()) {
            total += live.size();
        }
        return total;
    }

    /** Drops a finished ticket; the map entry goes away with the last one. */
    private void release(Ticket ticket) {
        active.computeIfPresent(ticket.conversationId, (key, live) -> {
            synchronized (live) {
                live.remove(ticket);
            }
            return live.isEmpty() ? null : live;
        });
    }

    /**
     * One generation's stop line.
     *
     * <p>{@code bind} is called as soon as the placeholder row exists, so a stop that lands before the
     * first token still knows which row to mark.</p>
     */
    public final class Ticket implements AutoCloseable {

        private final long conversationId;
        private final Kind kind;
        private final long startedAt = System.currentTimeMillis();
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private volatile Long turnId;
        private volatile Long characterId;

        private Ticket(long conversationId, Kind kind) {
            this.conversationId = conversationId;
            this.kind = kind;
        }

        /** The conversation this generation belongs to. */
        public long conversationId() {
            return conversationId;
        }

        /** What kind of work is running. */
        public Kind kind() {
            return kind;
        }

        /**
         * Records the message row being written.
         *
         * @param turnId placeholder message id
         * @param characterId speaking character, null when the row is not a character line yet
         */
        public void bind(long turnId, Long characterId) {
            this.turnId = turnId;
            this.characterId = characterId;
        }

        /** True once the stop endpoint asked this generation to unwind. */
        public boolean cancelled() {
            return cancelled.get();
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                release(this);
            }
        }

        private Snapshot snapshot() {
            return new Snapshot(conversationId, kind, turnId, characterId, startedAt);
        }
    }
}
