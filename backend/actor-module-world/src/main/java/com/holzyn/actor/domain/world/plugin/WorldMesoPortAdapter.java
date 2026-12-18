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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.entity.ActorMesoGroup;
import com.holzyn.actor.domain.world.entity.ActorMesoMembership;
import com.holzyn.actor.domain.world.repository.ActorMesoGroupRepository;
import com.holzyn.actor.domain.world.repository.ActorMesoMembershipRepository;
import com.holzyn.actor.domain.world.service.MesoCoordinationService;
import com.holzyn.actor.shared.dto.world.WorldMesoGroupView;
import com.holzyn.actor.shared.dto.world.WorldMesoMembershipView;
import com.holzyn.actor.shared.port.world.WorldMesoPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * {@link WorldMesoPort} 的过渡实现。
 *
 * <p><b>为什么住在 legacy</b>：两张表的仓储虽已迁入 {@code actor-module-world}，但消费方
 * （character 的关系拓扑）仍在 legacy；插件不允许依赖 legacy，胶水只能暂时放这边， 清零。</p>
 *
 * <p><b>行为等价性</b>：与 {@code CharacterRelationMetaResolver} 迁移前的查询逐条对齐——</p>
 * <ul>
 * <li>{@link #activeGroupsOf} 对应 {@code findByProjectIdOrderByIdAsc} + 「{@code status} 为空或
 * {@code active}」过滤。过滤搬到这里是为了让「什么算生效组织」只有一个解释权（契约层承诺
 * 「返回的都是生效组织」，调用方不再判状态）；空状态视为生效，与迁移前完全一致。</li>
 * <li>{@link #activeMembershipsOf} 对应 {@code findByProjectIdAndStatusOrderByIdAsc(projectId, "active")}，
 * 状态值取仓储既有常量口径 {@code active}（与 {@code MesoCoordinationService} 一致）。</li>
 * <li>成员关系不做「每角色取一条主要关系」的收敛——那是消费方的展示口径（组长优先），
 * 不是 world 的事实；契约只给全量生效行。</li>
 * </ul>
 *
 * <p><b>事务</b>：只读方法不开事务；{@link #recordActionResponse} 也不开（§5.4 T2），
 * 写入落在调用方（{@code AgentActionService.execute}）的事务里，与迁移前直调完全一致。</p>
 */
public class WorldMesoPortAdapter implements WorldMesoPort {

    private static final Logger log = LoggerFactory.getLogger(WorldMesoPortAdapter.class);

    /** 成员关系状态：在组（与 {@code MesoCoordinationService} 口径一致） */
    private static final String MEMBER_STATUS_ACTIVE = "active";

    /** 组织状态：生效（空状态视为生效，历史行为） */
    private static final String GROUP_STATUS_ACTIVE = "active";

    private final ActorMesoGroupRepository groupRepository;

    private final ActorMesoMembershipRepository membershipRepository;

    /** 中观协同服务（响应回收的唯一写者；可空：单测可缺席） */
    private final MesoCoordinationService mesoCoordinationService;

    /**
     * 构造适配器。
     *
     * @param groupRepository 中观组织仓储
     *
     * @param membershipRepository 中观成员关系仓储
     *
     * @param mesoCoordinationService 中观协同服务（可空）
     */
    public WorldMesoPortAdapter(ActorMesoGroupRepository groupRepository,
                                ActorMesoMembershipRepository membershipRepository,
                                MesoCoordinationService mesoCoordinationService) {
        this.groupRepository = groupRepository;
        this.membershipRepository = membershipRepository;
        this.mesoCoordinationService = mesoCoordinationService;
    }

    @Override
    public List<WorldMesoGroupView> activeGroupsOf(long projectId) {
        return groupRepository.findByProjectIdOrderByIdAsc(projectId).stream()
                .filter(g -> g.getStatus() == null || GROUP_STATUS_ACTIVE.equals(g.getStatus()))
                .map(WorldMesoPortAdapter::toView)
                .toList();
    }

    @Override
    public List<WorldMesoMembershipView> activeMembershipsOf(long projectId) {
        return membershipRepository.findByProjectIdAndStatusOrderByIdAsc(projectId, MEMBER_STATUS_ACTIVE)
                .stream()
                .filter(m -> m != null && m.getActorId() != null && m.getGroupId() != null)
                .map(WorldMesoPortAdapter::toView)
                .toList();
    }

    @Override
    public void recordActionResponse(Long projectId, String actorRef, Long actorId, String actionText,
                                     String actionType, Long gameSecond) {
        if (mesoCoordinationService == null) {
            return;
        }
        try {
            mesoCoordinationService.recordActionResponse(projectId, actorRef, actorId, actionText,
                    actionType, gameSecond);
        } catch (Exception e) {
            log.warn("[世界中观] 指令响应回收失败（隔离继续）: project={} ref={} : {}",
                    projectId, actorRef, e.getMessage());
        }
    }

    /**
     * 组织实体 → 视图（字段搬运，无换算）。
     *
     * @param group 组织实体
     *
     * @return 组织视图
     */
    private static WorldMesoGroupView toView(ActorMesoGroup group) {
        return new WorldMesoGroupView(group.getId(), group.getName(), group.getType());
    }

    /**
     * 成员关系实体 → 视图（字段搬运，无换算）。
     *
     * @param membership 成员关系实体
     *
     * @return 成员关系视图
     */
    private static WorldMesoMembershipView toView(ActorMesoMembership membership) {
        return new WorldMesoMembershipView(membership.getActorId(), membership.getGroupId(), membership.getRole());
    }
}
