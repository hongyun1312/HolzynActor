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

package com.holzyn.actor.domain.conversation.service;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.domain.dialogue.entity.ActorGroupChatConfig;
import com.holzyn.actor.domain.dialogue.repository.ActorGroupChatConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * User-level conversation settings (soc.dialogue_config).
 *
 * <p>Single writer of the table: the group-chat reply cap and the reply-suggestion flag are both
 * read here and saved here, so a second caller never has to know how a missing row is defaulted.
 * Defaults only apply to users without a row; a stored row keeps whatever value it has.
 */
@Service
@RequiredArgsConstructor
public class GroupChatConfigService {

    /** Default reply cap per round (a dozen lines is enough for everyone at the table to speak once). */
    public static final int DEFAULT_MAX_REPLIES = 12;

    /** Settings repository. */
    private final ActorGroupChatConfigRepository repository;

    /**
     * Reply cap for one round.
     *
     * @param userId owning user
     *
     * @return cap in 1..20; the default when the user has no row
     */
    public int getMaxReplies(Long userId) {
        return repository.findByUserId(userId)
                .map(ActorGroupChatConfig::getMaxReplies)
                .filter(v -> v != null && v > 0)
                .orElse(DEFAULT_MAX_REPLIES);
    }

    /**
     * Save the reply cap (upsert).
     *
     * @param userId owning user
     *
     * @param maxReplies desired cap, 1..20
     *
     * @return the stored cap
     */
    public int saveMaxReplies(Long userId, Integer maxReplies) {
        if (maxReplies == null || maxReplies < 1 || maxReplies > 20) {
            throw new BizException(400, "每轮回复上限须在 1~20 之间");
        }
        ActorGroupChatConfig cfg = findOrCreate(userId);
        cfg.setMaxReplies(maxReplies);
        cfg.setUpdatedAt(LocalDateTime.now());
        repository.save(cfg);
        return maxReplies;
    }

    /**
     * Whether reply candidates may be generated automatically after a round.
     *
     * @param userId owning user
     *
     * @return true when the user has no row or the stored flag is true
     */
    public boolean isSuggestionsEnabled(Long userId) {
        return repository.findByUserId(userId)
                .map(ActorGroupChatConfig::getSuggestionsEnabled)
                .orElse(Boolean.TRUE);
    }

    /**
     * Save the reply-suggestion flag (upsert).
     *
     * @param userId owning user
     *
     * @param enabled desired value
     *
     * @return the stored value
     */
    public boolean saveSuggestionsEnabled(Long userId, boolean enabled) {
        ActorGroupChatConfig cfg = findOrCreate(userId);
        cfg.setSuggestionsEnabled(enabled);
        cfg.setUpdatedAt(LocalDateTime.now());
        repository.save(cfg);
        return enabled;
    }

    /** Existing row for the user, or a fresh one with the column defaults. */
    private ActorGroupChatConfig findOrCreate(Long userId) {
        return repository.findByUserId(userId).orElseGet(() -> {
            ActorGroupChatConfig c = new ActorGroupChatConfig();
            c.setUserId(userId);
            return c;
        });
    }
}
