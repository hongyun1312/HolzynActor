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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.npc.physio.PhysioNeedService;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.port.character.PhysioPort;

/**
 * {@link PhysioPort} 的过渡实现。
 *
 * <p>legacy 的 {@code dangerDecision(projectId, ActorCharacter)} 要求调用方先自己查角色——
 * 适配器把这一步收回：查不到角色（不存在 / 不属于该项目）一律 false（fail-open），
 * 与注入侧「没有信号就当不危险」的口径一致。</p>
 */
public class PhysioPortAdapter implements PhysioPort {

    private final PhysioNeedService physioNeedService;
    private final ActorCharacterRepository characterRepository;

    /**
     * 构造。
     *
     * @param physioNeedService 生理需求服务（可空：未装配时一律不危险）
     *
     * @param characterRepository 角色仓储
     */
    public PhysioPortAdapter(PhysioNeedService physioNeedService, ActorCharacterRepository characterRepository) {
        this.physioNeedService = physioNeedService;
        this.characterRepository = characterRepository;
    }

    @Override
    public boolean inDanger(long projectId, long characterId) {
        if (physioNeedService == null) {
            return false;
        }
        ActorCharacter ch = characterRepository.findByIdAndProjectId(characterId, projectId).orElse(null);
        if (ch == null) {
            return false;
        }
        return physioNeedService.hasDangerNeed(projectId, ch);
    }

    @Override
    public java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> dangerCandidates(long projectId,
                                                                                          long characterId) {
        ActorCharacter ch = characterOf(projectId, characterId);
        if (physioNeedService == null || ch == null) {
            return java.util.List.of();
        }
        java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> out =
                physioNeedService.dangerCandidates(projectId, ch);
        return out == null ? java.util.List.of() : out;
    }

    @Override
    public java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> injectableCandidates(long projectId,
                                                                                              long characterId) {
        ActorCharacter ch = characterOf(projectId, characterId);
        if (physioNeedService == null || ch == null) {
            return java.util.List.of();
        }
        java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> out =
                physioNeedService.injectableCandidates(projectId, ch);
        return out == null ? java.util.List.of() : out;
    }

    @Override
    public boolean suppressLight(long projectId, long characterId) {
        ActorCharacter ch = characterOf(projectId, characterId);
        if (physioNeedService == null || ch == null) {
            return false;
        }
        return physioNeedService.suppressLight(projectId, ch);
    }

    /** 取角色（不存在/不属于该项目 → null）。 */
    private ActorCharacter characterOf(long projectId, long characterId) {
        if (characterRepository == null) {
            return null;
        }
        return characterRepository.findByIdAndProjectId(characterId, projectId).orElse(null);
    }
}
