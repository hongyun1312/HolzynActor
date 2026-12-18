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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.dto.world.WorldMesoGroupView;
import com.holzyn.actor.shared.dto.world.WorldMesoMembershipView;

import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 中观组织只读端口（P47）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_meso_group} / {@code actor_meso_membership}
 * 两张表的读侧）。<b>谁消费</b>：character（关系拓扑节点归属解析）。</p>
 *
 * <p><b>为什么读侧单独开端口，而不是复用 {@code WorldSeedPort}</b>：种子端口是<b>生成期写入口</b>
 * （设定/地点/故事规划，同一批事务）；中观组织是<b>运行期</b>由社会演化逐步长出来的行，
 * 节奏与写者都不同（{@code MesoCoordinationService}）。节奏不同就是两个契约（同 P44 判定口径）。</p>
 *
 * <p><b>为什么返回「全量 + 只含生效行」而不是按角色查</b>：消费方要做的是一次性全量解析
 * （一个项目几十个组织、几百条成员关系），逐角色查会变成 N+1；而过滤逻辑（{@code status=active}、
 * 空状态视为生效）属于 world 的写入事实，必须由提供方解释一次，不能每个消费方各写一份
 * {@code "active".equals(...)}——那正是「一半组件看生效、一半看全部」分叉的起点。</p>
 *
 * <p><b>事务边界</b>：只读，实现不开事务（§5.4 T2）；调用方若已在事务里，读参与该事务。</p>
 *
 * <p><b>空语义</b>：无数据返回空列表，不为 {@code null}——消费方在关系拓扑里直接 {@code for}，
 * 不该为「项目还没有组织」写空判断。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P47；中观组织与成员关系的只读投影（关系拓扑归属）")
public interface WorldMesoPort {

    /**
     * 项目下生效的中观组织（按 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 组织列表（无组织时为空列表，不为 {@code null}）
     */
    List<WorldMesoGroupView> activeGroupsOf(long projectId);

    /**
     * 项目下生效的成员关系（按 ID 升序，保证同一数据每次结果稳定）。
     *
     * @param projectId 项目 ID
     *
     * @return 成员关系列表（无关系时为空列表，不为 {@code null}）
     */
    List<WorldMesoMembershipView> activeMembershipsOf(long projectId);

    /**
     * 行动执行后的指令响应回收（特殊角色一次行动 vs 所属组织近期指令 → comply/partial/defy/ignore）。
     *
     * <p><b>为什么写操作也在这个端口</b>：中观组织与成员关系由 {@code MesoCoordinationService}
     * 独占写入（单一写入口），而「响应回收」写的是同一批表的响应列，属于同一个写者。
     * 拆成两个端口会让同一个服务出现在两个契约后面，反而模糊了「谁是中观层的唯一入口」。</p>
     *
     * <p><b>为什么是 {@code void} 且不抛</b>：这是旁路增强——回收失败只该记 warn，
     * 绝不能阻断行动执行主流程（历史事故：旁路挂钩异常导致整条行动链中断）。
     * 实现内部兜住异常，调用方保留自己的 try/catch（双保险），端口不声明受检异常。</p>
     *
     * <p><b>为什么没有返回值</b>：消费方（行动执行）不需要知道回收了几条指令；
     * 需要判定结果的读方走 {@code actor_meso_response} 的报表路径，不在这里。</p>
     *
     * <p><b>事务边界</b>：实现<b>不开事务</b>（§5.4 T2）；写入落在调用方事务里
     * （{@code AgentActionService.execute} 本身是 {@code @Transactional}）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param actorRef 统一角色引用（{@code special:{id}} 口径）
     *
     * @param actorId 角色表主键
     *
     * @param actionText 行动文本
     *
     * @param actionType 行动类型（可空）
     *
     * @param gameSecond 行动发生的游戏秒（可空：由实现按世界时钟取）
     */
    void recordActionResponse(Long projectId, String actorRef, Long actorId, String actionText,
                              String actionType, Long gameSecond);
}
