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

package com.holzyn.actor.domain.agent.conversation.api;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.error.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * User-level conversation settings endpoint (reply cap + reply-suggestion switch).
 *
 * <p>Both fields live in the dialogue module's settings table, so the controller goes through
 * P125 instead of holding the repository; one PUT serves both controls and keeps the omitted field
 * at its stored value, so the two settings pages cannot overwrite each other.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class GroupChatConfigController {

    /** Conversation settings (P125; the settings table belongs to the dialogue module). */
    private final com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;

    /** Current user (P16, instead of reaching for CurrentUserProvider directly). */
    private final IdentityPort currentUserProvider;

    /**
     * Read the current user's reply cap and reply-suggestion switch.
     */
    @GetMapping("/group-chat/config")
    public R<Map<String, Object>> get() {
        Long userId = currentUserProvider.currentUserId();
        return R.ok(Map.of(
                "maxReplies", conversationPort.maxRepliesOf(userId),
                "suggestionsEnabled", conversationPort.suggestionsEnabledOf(userId)));
    }

    /**
     * Save the current user's conversation settings; omitted fields keep their stored value.
     *
     * @param body request body: {maxReplies?, suggestionsEnabled?}
     *
     * @return the stored {maxReplies, suggestionsEnabled}
     */
    @PutMapping("/group-chat/config")
    public R<Map<String, Object>> put(@RequestBody Map<String, Object> body) {
        Long userId = currentUserProvider.currentUserId();
        Map<String, Object> safeBody = body == null ? Map.of() : body;
        Integer maxReplies = safeBody.get("maxReplies") instanceof Number n ? n.intValue() : null;
        Boolean suggestionsEnabled = safeBody.get("suggestionsEnabled") instanceof Boolean b ? b : null;
        int savedReplies = maxReplies == null
                ? conversationPort.maxRepliesOf(userId)
                : conversationPort.saveMaxReplies(userId, maxReplies);
        boolean savedEnabled = suggestionsEnabled == null
                ? conversationPort.suggestionsEnabledOf(userId)
                : conversationPort.saveSuggestionsEnabled(userId, suggestionsEnabled);
        return R.ok(Map.of("maxReplies", savedReplies, "suggestionsEnabled", savedEnabled));
    }
}