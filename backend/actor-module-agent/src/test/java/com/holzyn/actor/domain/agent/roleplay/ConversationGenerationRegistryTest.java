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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stop line of the running generations.
 *
 * <p>These cases pin the three states the dialogue surfaces depend on: a stop is visible to every loop
 * of one conversation, the response names the row that was being written, and a finished generation
 * leaves nothing behind - otherwise a later stop would report a turn that already ended.</p>
 */
class ConversationGenerationRegistryTest {

    private final ConversationGenerationRegistry registry = new ConversationGenerationRegistry();

    @Test
    @DisplayName("stop reports nothing when the conversation is idle")
    void stopOnIdleConversationReportsNothing() {
        assertNull(registry.requestStop(9L));
        assertFalse(registry.busy(9L));
        assertFalse(registry.cancelled(9L));
    }

    @Test
    @DisplayName("stop cancels the generation and names the row it was writing")
    void stopCancelsAndNamesTheRow() {
        ConversationGenerationRegistry.Ticket ticket =
                registry.open(9L, ConversationGenerationRegistry.Kind.SINGLE);
        ticket.bind(77L, 3L);

        ConversationGenerationRegistry.Snapshot snapshot = registry.requestStop(9L);

        assertNotNull(snapshot);
        assertTrue(ticket.cancelled(), "the running generation must see the stop");
        assertEquals(77L, snapshot.turnId());
        assertEquals(3L, snapshot.characterId());
        assertEquals(ConversationGenerationRegistry.Kind.SINGLE, snapshot.kind());
        assertTrue(registry.cancelled(9L));
    }

    @Test
    @DisplayName("one stop reaches every generation of the conversation but no other conversation")
    void stopReachesEveryGenerationOfThatConversationOnly() {
        ConversationGenerationRegistry.Ticket single =
                registry.open(9L, ConversationGenerationRegistry.Kind.SINGLE);
        ConversationGenerationRegistry.Ticket beat =
                registry.open(9L, ConversationGenerationRegistry.Kind.BEAT);
        ConversationGenerationRegistry.Ticket other =
                registry.open(10L, ConversationGenerationRegistry.Kind.SINGLE);

        registry.requestStop(9L);

        assertTrue(single.cancelled());
        assertTrue(beat.cancelled());
        assertFalse(other.cancelled(), "another conversation must not be stopped");
        assertFalse(registry.cancelled(10L));
    }

    @Test
    @DisplayName("a finished generation leaves no stop line behind")
    void closedTicketDisappears() {
        ConversationGenerationRegistry.Ticket ticket =
                registry.open(9L, ConversationGenerationRegistry.Kind.SINGLE);
        ticket.bind(77L, 3L);

        ticket.close();

        assertFalse(registry.busy(9L));
        assertFalse(registry.cancelled(9L), "a finished turn is not a stopped turn");
        assertNull(registry.requestStop(9L));
        assertEquals(0, registry.activeCount());
    }

    @Test
    @DisplayName("closing twice does not resurrect or remove anything")
    void closeIsIdempotent() {
        ConversationGenerationRegistry.Ticket first =
                registry.open(9L, ConversationGenerationRegistry.Kind.SINGLE);
        first.close();
        ConversationGenerationRegistry.Ticket second =
                registry.open(9L, ConversationGenerationRegistry.Kind.GROUP);

        first.close();

        assertTrue(registry.busy(9L), "a stale close must not drop the newer generation");
        assertEquals(1, registry.activeCount());
        second.close();
    }

    @Test
    @DisplayName("a group round binds each speaker to the round's ticket")
    void bindTurnTargetsTheNewestTicket() {
        ConversationGenerationRegistry.Ticket ticket =
                registry.open(9L, ConversationGenerationRegistry.Kind.GROUP);

        registry.bindTurn(9L, 88L, 4L);

        ConversationGenerationRegistry.Snapshot snapshot = registry.requestStop(9L);
        assertNotNull(snapshot);
        assertEquals(88L, snapshot.turnId(), "the stop response must name the speaker writing right now");
        assertEquals(4L, snapshot.characterId());
        assertTrue(ticket.cancelled());
    }

    @Test
    @DisplayName("a stop lands even before the first row is bound")
    void stopWorksBeforeTheFirstToken() {
        ConversationGenerationRegistry.Ticket ticket =
                registry.open(9L, ConversationGenerationRegistry.Kind.SINGLE);

        ConversationGenerationRegistry.Snapshot snapshot = registry.requestStop(9L);

        assertNotNull(snapshot, "a stop before the first token must still be reported");
        assertNull(snapshot.turnId());
        assertTrue(ticket.cancelled());
    }
}
