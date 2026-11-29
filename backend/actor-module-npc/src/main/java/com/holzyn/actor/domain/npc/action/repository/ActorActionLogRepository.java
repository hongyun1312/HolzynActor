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

package com.holzyn.actor.domain.npc.action.repository;

import com.holzyn.actor.domain.npc.action.entity.ActorActionLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * 行动执行日志仓库（actor_action_log）。
 * <p>职责：提供按角色/项目角色集合的日志查询，作为行动时间线数据源之一。</p>
 */
@Repository
public interface ActorActionLogRepository extends JpaRepository<ActorActionLog, Long> {

    /**
     * 按角色查询行动日志（时间倒序）。
     *
     * @param characterId 角色 ID
     *
     * @return 行动日志列表
     */
    List<ActorActionLog> findByCharacterIdOrderByLogTimeDesc(Long characterId);

    /**
     * 查询多个角色（项目内全部角色）的行动日志（时间倒序），用于项目级时间线。
     *
     * @param characterIds 角色 ID 集合
     *
     * @return 行动日志列表
     */
    List<ActorActionLog> findByCharacterIdInOrderByLogTimeDesc(Collection<Long> characterIds);

    /**
     * 按角色 + 决策 ID 查询行动日志（决策详情面板的关联日志）。
     *
     * @param characterId 角色 ID
     *
     * @param planId 决策 ID
     *
     * @return 行动日志列表
     */
    List<ActorActionLog> findByCharacterIdAndPlanIdOrderByLogTimeDesc(Long characterId, Long planId);

    /**
     * 取某角色最近的若干条行动日志（主键倒序）。
     *
     * <p><b>为什么要这个查询（D25）</b>：同一 tick 里同一角色会被写进两三条日志
     * （骨架/决策/主动性各一次），实测 1157 条里有 464 条与同角色另一条同秒并存，
     * 其中大半是<b>同一句话被重复登记</b>。写入口需要"我刚写过什么"来判重，
     * 而按 {@code logTime} 全表倒序取全部是 O(角色全部日志)，不能让每个行动都付这笔钱。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 最近 5 条（新→旧）
     */
    List<ActorActionLog> findTop5ByCharacterIdOrderByIdDesc(Long characterId);
}