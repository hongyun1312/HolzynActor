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

package com.holzyn.actor.shared.dto.character;

import java.time.LocalDateTime;

/**
 * 角色关系边的写入草稿（入边批次 · growth 段；{@code CharacterEdgePort#upsertEdge} 的载荷）。
 *
 * <p><b>为什么只给 id 不给 ref/姓名</b>：关系表的 {@code from_ref}/{@code to_ref} 是
 * {@code npc:{id}} 的派生值，{@code from_name}/{@code to_name} 是角色姓名的快照。
 * 让调用方填这三样等于把「引用怎么拼」的规则复制到每个成长服务里；由提供方按 id 反查，
 * 全库只有一处拼法。调用方只需要说清「谁和谁、什么关系」。</p>
 *
 * <p><b>为什么 {@code relationType} 是字符串而不是枚举</b>：库里的类型是历史自由文本
 * （{@code ROMANTIC}/{@code MARRIAGE}/{@code PARENT_CHILD}/{@code SIBLING}/…），
 * 现有数据里还有带中文的描述型类型。引进枚举就等于要求存量数据迁移，
 * 而这一批的目标只是把写入收口，不是清洗数据。</p>
 *
 * <p><b>为什么可空列是「不动」而不是「清空」</b>：{@code relation-state}/{@code affinity}/
 * {@code trust}/{@code description} 在「升级关系」时只改其中一两列（恋爱 → 结婚只改 type 与 state），
 * 其余应保留原值。要清空就显式传空串——与 {@code NpcNeedDraft} 同一条纪律。</p>
 *
 * @param projectId 项目 ID
 *
 * @param fromCharacterId 起点角色 ID（非空）
 *
 * @param toCharacterId 终点角色 ID（非空）
 *
 * @param relationType 关系类型（非空，如 {@code ROMANTIC}/{@code MARRIAGE}/{@code PARENT_CHILD}）
 *
 * @param relationState 关系状态（{@code intimate} 等；{@code null}=不动）
 *
 * @param description 关系描述（{@code null}=不动）
 *
 * @param affinity 好感（{@code null}=不动）
 *
 * @param trust 信任（{@code null}=不动）
 *
 * @param lastInteractionAt 最近互动时间（{@code null}=不动；只有动态关系写面会用到——
 *        结构边（婚配/亲子）没有「互动时刻」这回事，所以它留在尾部且可空）
 */
public record CharacterEdgeDraft(
        long projectId,
        long fromCharacterId,
        long toCharacterId,
        String relationType,
        String relationState,
        String description,
        Integer affinity,
        Integer trust,
        LocalDateTime lastInteractionAt
) {

    /**
     * 八参兼容构造（结构边用：不带互动时间）。
     *
     * <p><b>为什么留这个构造器</b>：成长域的建边/升级（恋爱、婚配、出生、丧偶）在
     * {@code lastInteractionAt} 出现之前就已经在用八参形态，它们要的是「结构边」，
     * 永远不填互动时间。加一个缺省构造器，比让十几个调用点各自补一个 {@code null} 更不容易写错。</p>
     *
     * @param projectId 项目 ID
     *
     * @param fromCharacterId 起点角色 ID
     *
     * @param toCharacterId 终点角色 ID
     *
     * @param relationType 关系类型
     *
     * @param relationState 关系状态（{@code null}=不动）
     *
     * @param description 关系描述（{@code null}=不动）
     *
     * @param affinity 好感（{@code null}=不动）
     *
     * @param trust 信任（{@code null}=不动）
     */
    public CharacterEdgeDraft(long projectId, long fromCharacterId, long toCharacterId, String relationType,
                              String relationState, String description, Integer affinity, Integer trust) {
        this(projectId, fromCharacterId, toCharacterId, relationType, relationState, description, affinity, trust,
                null);
    }
}
