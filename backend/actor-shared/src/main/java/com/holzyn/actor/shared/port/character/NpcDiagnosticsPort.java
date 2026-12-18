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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.dto.character.AgentProfileDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcGoalDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;

import com.holzyn.actor.shared.port.CharacterQueryPort;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * NPC 诊断只读契约（入边批次；P108）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件。 <b>谁消费</b>：{@code ops} 的调试/开发/评估/可观测五个包
 * （开发者模式控制台、NPC 全息详情、Agent 总览、漂移指标、评估采样与状态聚合、时间审计、全局检索）。</p>
 *
 * <p><b>为什么叫「诊断」而不是叫 {@code NpcQueryPort}</b>：这批方法的共同点不是「查角色」——
 * 查角色早就有 {@link CharacterQueryPort}（P01）了——而是「把一行数据按<b>数据库列</b>原样交出去，
 * 让人核对」。读者只有调试台一类：它们不参与任何业务判断，也不该反过来影响世界。
 * 把它和 P01 分开，是为了让「判断面」永远不会顺手拿到 27 列档案再加几个 if——
 * P01 的裁剪是靠读者划的，诊断面同样按读者划。</p>
 *
 * <p><b>为什么本端口不提供任何写方法</b>：调试台的只读约束是 的验收项（L4）。写入口留在
 * 各自的领域服务（{@code NpcStatePort#markLastAction} / {@code CharacterCommandPort} …），
 * 本端口连一个 {@code save} 都没有，是「观测页面绝不能改变被观测的世界」的静态保证。</p>
 *
 * <p><b>为什么计数不在这里</b>：角色数、按类型计数已经在 {@link CharacterQueryPort}
 * （{@code countOfProject} 三个口径）里，重复提供只会让「哪个才是页面口径」变成猜谜。</p>
 *
 * <p><b>可空参数的约定</b>：本项目里「过滤条件」一律用可空参数而不是方法重载
 * （同 {@link CharacterQueryPort#profilesOfProject(long, Long, String)} 的裁定）——
 * 一个方法只有一种错法。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P108；调试台的按列投影面，只读、不参与业务判断")
public interface NpcDiagnosticsPort {

    /**
     * 项目内全部未删除角色（按 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 角色列表（无角色为空列表，永不 {@code null}）
     */
    List<NpcDiagnosticView> charactersOfProject(long projectId);

    /**
     * 项目内指定类型、未删除的角色（按 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @param type 角色类型（{@code special}/{@code common}；{@code null}=不按类型过滤）
     *
     * @return 角色列表（空时为空列表）
     */
    List<NpcDiagnosticView> charactersOfProject(long projectId, String type);

    /**
     * 全局未删除角色（跨项目，按 ID 升序）。
     *
     * <p>只服务「Agent 总览」那一档：该页面没有项目范围时要把所有项目的角色建成
     * {@code id → 角色} 索引（脑力档案表是全库的）。</p>
     *
     * @return 角色列表（空时为空列表）
     */
    List<NpcDiagnosticView> charactersNotDeleted();

    /**
     * 按 ID 取角色（<b>含软删行</b>）。
     *
     * <p><b>为什么含软删</b>：调试台要能看见「这行已经删了但还有状态残留」这类脏数据；
     * 视图里带 {@code deleted} 列，调用方自己判断。需要「只取活着的」时用
     * {@link CharacterQueryPort#profileInProject(long, long)} 或 {@link #characterInProject}。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 角色；不存在返回 {@code null}
     */
    NpcDiagnosticView characterOf(long characterId);

    /**
     * 按「ID + 项目」取未删除角色。
     *
     * @param characterId 角色 ID
     *
     * @param projectId 项目 ID
     *
     * @return 角色；不存在、不属于该项目或已软删返回 {@code null}
     */
    NpcDiagnosticView characterInProject(long characterId, long projectId);

    /**
     * 按关键词检索角色的五个文本列（{@code name/title/detail/occupation/affiliation}）。
     *
     * @param projectId 项目 ID
     *
     * @param keyword 关键词
     *
     * @param limit 最大条数（{@code <=0} 按 1 处理）
     *
     * @return 命中列表（空时为空列表）
     */
    List<NpcDiagnosticView> searchCharacters(long projectId, String keyword, int limit);

    /**
     * 项目内全部角色的运行态（按角色 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 状态列表（无状态行为空列表）
     */
    List<NpcStateDiagnosticView> statesOfProject(long projectId);

    /**
     * 单个角色的运行态。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @return 状态；无状态行返回 {@code null}
     */
    NpcStateDiagnosticView stateOf(long projectId, String npcRef);

    /**
     * 单个角色的全部目标（<b>含 done/abandoned</b>，按 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @param agentRef 角色引用
     *
     * @return 目标列表（空时为空列表）
     */
    List<NpcGoalDiagnosticView> goalsOf(long projectId, String agentRef);

    /**
     * 目标诊断查询（可用于「一致率」这类分布统计）。
     *
     * <p><b>为什么两个条件都可空</b>：漂移指标页有三个入口——按角色（只给 characterId）、
     * 按项目（只给 projectId）、全局（都不给）。一个方法 + 两个可空条件，
     * 与 {@link CharacterQueryPort#profilesOfProject(long, Long, String)} 同口径。</p>
     *
     * @param projectId 项目 ID（{@code null}=全库）
     *
     * @param characterId 角色 ID（{@code null}=不按角色过滤）
     *
     * @return 目标列表（空时为空列表）
     */
    List<NpcGoalDiagnosticView> goals(Long projectId, Long characterId);

    /**
     * 全局脑力档案（跨项目，按 ID 升序）。
     *
     * @return 档案列表（空时为空列表）
     */
    List<AgentProfileDiagnosticView> agentProfiles();
}
