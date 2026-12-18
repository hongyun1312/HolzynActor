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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 关系动力学契约（P101）。
 *
 * <p><b>它是什么</b>：关系状态（亲密/信任 → {@code 亲近}/{@code 疏离} 标签）的判定口径，
 * 以及「人工改了关系表之后要往事件总线补一条事件」的副作用。这两件事都属于 agent 的关系学习域，
 * 而关系表的写者只有一个（npc）。</p>
 *
 * <p><b>为什么把「状态标签」也放进契约</b>：它是<b>唯一口径</b>——同一条关系的状态字符串在
 * 关系图、提示词、事件正文里都要一致。让 npc 自己写一份 switch，就会出现「提示词说亲近、
 * 关系图说友好」的双源漂移（本仓已出现过同类事故：两处各算一份聚落半径）。</p>
 *
 * <p><b>为什么事件发布收「关系行快照」而不是 {@code relationId}</b>：关系删除后按 id 已经查不到行，
 * 而删除恰恰最需要发事件（另一个标签页的关系图要立刻少一条边）。早先按 id 重读的实现里，
 * 删除路径静默不发事件——「实时刷新」在删除上一直是坏的。收快照则三个动作（新增/修改/删除）
 * 都能发出完整正文，也顺带把「谁在读这张表」收敛到只有 npc 一个读者。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P101；B7 替代 npc 直接注入 RelationDynamicsService")
public interface AgentRelationPort {

    /**
     * 亲密度 + 信任度 → 关系状态标签（唯一口径）。
     *
     * @param affinity 亲密度
     *
     * @param trust 信任度
     *
     * @return 状态标签（永不 {@code null}）
     */
    String stateOf(int affinity, int trust);

    /**
     * 关系状态标签 → 中文展示名。
     *
     * @param state 状态标签（可空）
     *
     * @return 展示名（未知/空返回原值或兜底文案，永不 {@code null}）
     */
    String stateLabel(String state);

    /**
     * 人工改关系后补发一条关系事件（{@code create} / {@code update} / {@code delete}）。
     *
     * @param projectId 项目 ID
     *
     * @param relation 关系行快照（写/删之前的那一份，可空=不发）
     *
     * @param action 动作（{@code create} / {@code update} / {@code delete}）
     */
    void publishManualRelationEvent(long projectId, CharacterRelationView relation, String action);

    /**
 * 双向叠加一次「成对互动」的好感增量（补：空间触发判定的固定增量回退）。
     *
     * <p><b>为什么不是两次 {@link #updateRelation}</b>：成对增量必须先把两个方向的行
     * 按镜像基线建好再统一叠加。直接调两次 {@code updateRelation}，第二次会把「同一次互动」
     * 既算进镜像基线、又再加一次增量（正向 1 → 反向继承 1 再 +1 = 2），一次群聊轮被记成
     * 两次互动。这条口径（{@code seedDirection} × 2 → {@code updateRelation} × 2）只存在于
     * 提供方的 {@code RelationDynamicsService#applyDialogPairDelta} 里，调用方不该重写。</p>
     *
     * @param projectId 项目 ID
     *
     * @param refA 一方角色引用（{@code npc:{id}} / {@code player:{id}}）
     *
     * @param refB 另一方角色引用（与 {@code refA} 相同或为空时无操作）
     *
     * @param delta 好感增量（提供方钳制到 -100~100；{@code 0} 仍会刷新互动时间，调用方自行决定是否跳过）
     *
     * @param reason 变更原因（可空）
     */
    void applyDialogPairDelta(Long projectId, String refA, String refB, int delta, String reason);
}
