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

import com.holzyn.actor.domain.agent.learning.service.RelationDynamicsService;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.port.agent.AgentRelationPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 关系动力学端口的过渡实现（随 agent 构件收口）。
 *
 * <p><b>为什么状态标签也走适配器</b>：{@code stateOf}/{@code stateLabel} 是纯静态函数，
 * 但它们与「事件发布」是同一套领域口径（关系状态只有一个真源）。只搬静态部分会让端口变成
 * 「一个方法 + 一个静态调用」的混合体，反而更难在 收口。</p>
 *
 * <p><b>为什么不再持有关系仓储</b>：早先按 {@code relationId} 重读关系行，而删除路径是
 * 「先删行、再发事件」——重读必然取不到，删除事件一直是静默丢失的（另一个标签页的关系图
 * 删完不消失）。改为由 npc 侧随事件一起递上关系行快照后，这个适配器不再需要读别人的表，
 * 也就少了一条指向 {@code npc} 的实体依赖。</p>
 */
public class AgentRelationPortAdapter implements AgentRelationPort {

    private final ObjectProvider<RelationDynamicsService> dynamicsProvider;

    /**
     * 构造器。
     *
     * @param dynamicsProvider 关系动力学服务（可能不存在）
     */
    public AgentRelationPortAdapter(ObjectProvider<RelationDynamicsService> dynamicsProvider) {
        this.dynamicsProvider = dynamicsProvider;
    }

    @Override
    public String stateOf(int affinity, int trust) {
        return RelationDynamicsService.stateOf(affinity, trust);
    }

    @Override
    public String stateLabel(String state) {
        return RelationDynamicsService.stateLabel(state);
    }

    @Override
    public void publishManualRelationEvent(long projectId, CharacterRelationView relation, String action) {
        RelationDynamicsService service = dynamicsProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        service.publishManualRelationEvent(projectId, relation, action);
    }

    @Override
    public void applyDialogPairDelta(Long projectId, String refA, String refB, int delta, String reason) {
        RelationDynamicsService service = dynamicsProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        service.applyDialogPairDelta(projectId, refA, refB, delta, reason);
    }
}
