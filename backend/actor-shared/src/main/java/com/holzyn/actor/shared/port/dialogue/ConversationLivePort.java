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

package com.holzyn.actor.shared.port.dialogue;

import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * In-process subscription to live conversation messages (P74).
 *
 * Provider: the agent plugin, which broadcasts a message right after it is persisted. Consumer: the
 * sandbox SSE hub in map, which turns every NPC line into a sandbox bubble ({@code npc:talk}).
 *
 * The payload is three scalars rather than a map because the original broadcast carried
 * {@code Map<String,Object>} (messageId/characterId/role/type/content/gameTimeText) while consumers
 * read only two keys. Pinning a map into the contract would both break the no-map rule and turn
 * "which keys exist" into an invisible contract; with three scalars, adding a field only touches the
 * provider.
 *
 * There is no unsubscribe: the sandbox hub is a singleton that lives as long as the process, so a
 * removal method would only invite request-scoped objects to register and leak.
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B6; in-process live conversation subscription, the only source of the npc:talk sandbox bubble")
public interface ConversationLivePort {

    /**
     * Registers a listener for live messages.
     *
     * @param listener listener, must not be {@code null}
     */
    void addListener(Listener listener);

    /**
     * Callback invoked once per persisted NPC message.
     *
     * It is a nested contract rather than a standalone port: the only thing it can do is be handed
     * to {@link #addListener}, so counting it as a separate capability would inflate the port
     * budget with a type nobody can implement on its own.
     *
     * Single abstract method on purpose: in-process broadcast has no connection lifecycle, so
     * {@code onClosed}/{@code onError} would only force consumers to write empty bodies while the
     * transport layer owns disconnects.
     */
    @FunctionalInterface
    @FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
            note = "R3-B6; callback shape of ConversationLivePort#addListener")
    interface Listener {

        /**
         * Called after one NPC message is persisted. System narration (no character) is filtered
         * out by the provider before this callback.
         *
         * @param conversationId conversation id
         * @param characterId    speaking character id
         * @param content        message text, never blank
         */
        void onMessage(long conversationId, long characterId, String content);
    }
}
