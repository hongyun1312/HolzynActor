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

import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.npc.profile.repository.ActorAgentProfileRepository;
import com.holzyn.actor.shared.dto.character.AgentProfileView;
import com.holzyn.actor.shared.port.character.AgentProfilePort;

/**
 * {@link AgentProfilePort} 的过渡实现（agent 侧脑力配置收口）。
 *
 * <p><b>为什么建行缺省值由调用方传</b>：见契约注释——默认档位是策略（special→full、
 * ordinary→light），策略归消费方；这里只负责「有没有行」和「怎么把行落下去」。</p>
 *
 * <p><b>为什么 {@code ensureProfile} 不加 {@code @Transactional}</b>：与其余端口一致（§5.4 T2）。
 * 唯一键冲突由仓储层的短事务兜底：并发建行时后到的一方会抛约束异常，调用方按「不建行不阻断业务」
 * 继续——这条语义在迁移前也是同样的（启动补行逐条 try 隔离）。</p>
 */
public class AgentProfilePortAdapter implements AgentProfilePort {

    private final ActorAgentProfileRepository profileRepository;

    /**
     * 构造。
     *
     * @param profileRepository 脑力配置行仓储
     */
    public AgentProfilePortAdapter(ActorAgentProfileRepository profileRepository) {
        this.profileRepository = profileRepository;
    }

    @Override
    public AgentProfileView profileOf(String agentType, long refId) {
        if (agentType == null || agentType.isBlank()) {
            return null;
        }
        return profileRepository.findByAgentTypeAndAgentRefId(agentType, refId)
                .map(AgentProfilePortAdapter::toView).orElse(null);
    }

    @Override
    public AgentProfileView ensureProfile(String agentType, long refId, String brainLevel, String modelTier,
                                          String decisionFrequency, int thinkingEnabled, int planningEnabled,
                                          int reflectionEnabled) {
        if (agentType == null || agentType.isBlank()) {
            return null;
        }
        return profileRepository.findByAgentTypeAndAgentRefId(agentType, refId)
                .map(AgentProfilePortAdapter::toView)
                .orElseGet(() -> {
                    ActorAgentProfile p = new ActorAgentProfile();
                    p.setAgentType(agentType);
                    p.setAgentRefId(refId);
                    p.setBrainLevel(brainLevel);
                    p.setModelTier(modelTier);
                    p.setDecisionFrequency(decisionFrequency);
                    p.setThinkingEnabled(thinkingEnabled);
                    p.setPlanningEnabled(planningEnabled);
                    p.setReflectionEnabled(reflectionEnabled);
                    // memory_budget / ai_budget_per_tick 保持 null（继承全局/项目）
                    return toView(profileRepository.save(p));
                });
    }

    @Override
    public void applyReflectCounter(long profileId, long gameDay, int count) {
        ActorAgentProfile p = profileRepository.findById(profileId).orElse(null);
        if (p == null) {
            return;
        }
        p.setLastReflectGameDay(gameDay);
        p.setReflectCountToday(Math.max(1, count));
        profileRepository.save(p);
    }

    /** 实体 → 视图（只搬契约声明的列；实体本身不出这层）。 */
    private static AgentProfileView toView(ActorAgentProfile p) {
        return new AgentProfileView(p.getId(), p.getAgentType(), p.getAgentRefId(),
                p.getBrainLevel(), p.getModelTier(), p.getDecisionFrequency(),
                p.getThinkingEnabled(), p.getPlanningEnabled(), p.getReflectionEnabled(),
                p.getLastReflectGameDay(), p.getReflectCountToday(),
                p.getMemoryBudget(), p.getAiBudgetPerTick());
    }
}
