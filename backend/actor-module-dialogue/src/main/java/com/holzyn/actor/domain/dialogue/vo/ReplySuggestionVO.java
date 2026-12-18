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

package com.holzyn.actor.domain.dialogue.vo;

import java.util.List;

/**
 * Player reply candidates generated for one round.
 *
 * <p>{@code messageId} is the turn the batch answers. The client shows a batch only while that
 * turn is still the last message of the conversation, which is the entire invalidation rule: once
 * the player replies, the last message is a user line and the batch stops matching.
 *
 * <p>Options are already normalised, filtered and ordered by tone. The client renders the text
 * only; the tone exists so a regeneration can avoid repeating a direction and so a stored batch
 * can be read back without guessing.
 *
 * @param messageId turn the candidates answer ({@code null} when there is nothing to answer yet)
 *
 * @param options filtered candidates, 0 or 2..3 entries
 */
public record ReplySuggestionVO(Long messageId, List<Option> options) {

    /**
     * One candidate line.
     *
     * @param tone direction: {@code advance} / {@code probe} / {@code retreat}
     *
     * @param text the line the player would say, possibly with one leading action line
     */
    public record Option(String tone, String text) {
    }

    /**
     * Empty batch: no turn to answer, or nothing generated yet.
     *
     * @return a batch with no message and no options
     */
    public static ReplySuggestionVO empty() {
        return new ReplySuggestionVO(null, List.of());
    }
}
