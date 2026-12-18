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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter;
import com.holzyn.actor.domain.agent.brain.strategy.CrowdActionCodec;
import com.holzyn.actor.domain.agent.brain.strategy.DecisionContext;
import com.holzyn.actor.domain.agent.brain.strategy.DecisionOutcome;
import com.holzyn.actor.domain.agent.brain.strategy.NpcKind;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CrowdActionView;
import com.holzyn.actor.shared.port.agent.AgentBrainPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 决策策略链端口的过渡实现（随 agent 构件收口）。
 *
 * <p><b>为什么这里要自己查一次角色实体</b>：{@code DecisionContext} 的第一性入参就是
 * {@code ActorCharacter}（策略链要读类型/地点/脑力档/更新时间十几列）。契约只带
 * {@code characterId}，适配器按主键读一行补上——这是「实体不过边界」的固定代价，
 * 也是本仓 / 各适配器的一致做法。</p>
 *
 * <p><b>为什么 {@code NpcKind.COMMON} 写死</b>：调用点（人群/普通居民的行动决策）本来就是
 * COMMON 档；SPECIAL 档走的是另一条深思链，不经过本端口。把 kind 做成入参只会让调用方
 * 重新决定一次「自己是哪档」，而那正是策略链内部 {@code NpcKind.of(ch)} 的判断。</p>
 */
public class AgentBrainPortAdapter implements AgentBrainPort {

    private final ObjectProvider<BrainStrategyRouter> routerProvider;

    private final ObjectProvider<BrainProfileService> brainProfileProvider;

    private final ObjectProvider<CharacterQueryPort> characterRepositoryProvider;

    /**
     * 构造器。
     *
     * @param routerProvider 策略链路由（可能不存在）
     *
     * @param brainProfileProvider 脑力档位服务（可能不存在）
     *
     * @param characterRepositoryProvider 角色仓储（可能不存在）
     */
    public AgentBrainPortAdapter(ObjectProvider<BrainStrategyRouter> routerProvider,
                                 ObjectProvider<BrainProfileService> brainProfileProvider,
                                 ObjectProvider<CharacterQueryPort> characterRepositoryProvider) {
        this.routerProvider = routerProvider;
        this.brainProfileProvider = brainProfileProvider;
        this.characterRepositoryProvider = characterRepositoryProvider;
    }

    @Override
    public boolean available() {
        return routerProvider.getIfAvailable() != null;
    }

    @Override
    public CrowdActionView decideCrowdAction(long projectId, long characterId, Long gameSecond,
                                             String environmentText) {
        BrainStrategyRouter router = routerProvider.getIfAvailable();
        com.holzyn.actor.shared.port.CharacterQueryPort characters =
                characterRepositoryProvider.getIfAvailable();
        if (router == null || characters == null) {
            return null;
        }
        CharacterProfileView character = characters.profileOf(characterId);
        if (character == null) {
            return null;
        }
        DecisionOutcome outcome = router.decide(new DecisionContext(projectId, character, null,
                NpcKind.COMMON, null, null, gameSecond, environmentText, null));
        if (outcome == null) {
            return null;
        }
        return CrowdActionCodec.fromMap(outcome.decision());
    }

    @Override
    public void ensureProfile(String kind, long characterId) {
        BrainProfileService service = brainProfileProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        // 口径归一：调用方传的是业务词（special/ordinary），服务只认自己的两个常量
        String type = BrainProfileService.TYPE_SPECIAL.equals(kind)
                ? BrainProfileService.TYPE_SPECIAL : BrainProfileService.TYPE_ORDINARY;
        service.ensureProfile(type, characterId);
    }
}
