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

import com.holzyn.actor.shared.dto.world.WorldEvolutionTurnView;
import com.holzyn.actor.shared.dto.world.WorldSceneView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界演化（场景 + 演化拍）读写端口（P54）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_scene} / {@code actor_evolution_turn}
 * 两张表的写入口 {@code SceneService} / {@code WorldEvolutionMechanismService}）。
 * <b>谁消费</b>：agent（角色扮演的场景选择、场景背景组装、演化历史注入与本拍落库）。</p>
 *
 * <p><b>为什么写也在同一个端口</b>：演化拍的写入方原本有两处（world 的演化机制与 agent 的
 * 角色扮演），但只有一张表——按「单一写入口」（§8.1.4），写入必须收口到 world。
 * 端口提供 {@link #appendEvolutionTurn} 后，扮演层不再自己 {@code new} 实体再 {@code save}，
 * 而是把「这一拍是什么」描述给 world，由 world 决定落库形状。</p>
 *
 * <p><b>为什么场景读有两个方法</b>：{@code scenesOfProject} 是「列出候选给 AI 选角」，
 * 顺序是「启用优先」（world 的排序口径，调用方不该自己排）；{@link #scene} 是「按已选 ID
 * 取回背景设定」。合成一个「全量再自己找」会让组装场景背景时多拉一次全表。</p>
 *
 * <p><b>事务边界</b>：读方法不开事务；{@link #appendEvolutionTurn} <b>不开事务</b>（§5.4 T2），
 * 写入落在调用方事务里——扮演层本来就在自己的事务里逐拍落库，适配器再开一层会改变回滚边界。</p>
 *
 * <p><b>空语义</b>：列表方法返回空列表，不为 {@code null}；{@link #scene} 未命中返回 {@code null}。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P54；演化场景与演化拍的读写入口（扮演层不再直连两张表）")
public interface WorldEvolutionPort {

    /**
     * 项目下全部演化场景（启用优先，同序按 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 场景视图列表（无场景时为空列表，不为 {@code null}）
     */
    List<WorldSceneView> scenesOfProject(long projectId);

    /**
     * 按 ID 取一个场景。
     *
     * @param sceneId 场景 ID（可空）
     *
     * @return 场景视图；不存在/入参空时 {@code null}
     */
    WorldSceneView scene(Long sceneId);

    /**
     * 一次演化会话的全部拍（按 ID 升序，即时间顺序）。
     *
     * @param evolutionId 演化会话 ID
     *
     * @return 拍视图列表（无拍时为空列表，不为 {@code null}）
     */
    List<WorldEvolutionTurnView> evolutionTurns(Long evolutionId);

    /**
     * 追加一拍（扮演层本拍落库的唯一入口）。
     *
     * @param evolutionId 演化会话 ID
     *
     * @param characterId 发言角色 ID（可空=系统旁白）
     *
     * @param role 消息角色（{@code assistant}/{@code system}；可空）
     *
     * @param type 拍类型（{@code text}/{@code action}/{@code system}；可空）
     *
     * @param content 内容文本
     */
    void appendEvolutionTurn(Long evolutionId, Long characterId, String role,
                             String type, String content);
}
