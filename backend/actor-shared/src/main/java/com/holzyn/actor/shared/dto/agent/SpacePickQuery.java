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

package com.holzyn.actor.shared.dto.agent;

import java.util.List;

/**
 * 空间候选的一次完整挑选请求（{@link com.holzyn.actor.shared.port.agent.SpaceDecisionPort#pickSpace}）。
 *
 * <p><b>与 {@link SpaceDecisionQuery} 的区别</b>：那个是「人群调度问一句：你现在想做什么」——
 * 调用方什么都不知道，全由提供方推导；本请求是「角色决策链已经准备好情境文本与额外候选，
 * 只差把候选池挑一个」。差别在于<b>判定情境文本由调用方拼</b>：它含「此刻情况/内心念头/需求
 * 低值」这些只有决策链才知道该说什么的部分（同一份文本还要留证给 L6 第三人称事实核对）。</p>
 *
 * <p><b>为什么额外候选要过界传</b>：生理低值候选来自状态模块（npc），由调用方查；
 * 空间候选（文档 {@code possible_actions}）与社交聚集候选由提供方自己装。两侧各出一半，
 * 合并顺序（额外候选在前）本身是语义——所以「额外」是一个显式参数，而不是让提供方去猜。</p>
 *
 * @param projectId 项目 ID
 *
 * @param characterId 角色主键
 *
 * @param gameSecond 决策时刻（游戏秒；{@code null}=按世界时钟当前值）
 *
 * @param currentActivity 当前行动文本（{@code continue} 的描述背景；可空）
 *
 * @param location 此刻所在地点名（社交候选的聚集目标；可空）
 *
 * @param stateText 判定情境文本（调用方拼好；空白则提供方按最小情境兜底）
 *
 * @param extraCandidates 调用方额外候选（可空）
 *
 * @param suppressLight true=抑制通用轻行动（生理低值命中时）
 */
public record SpacePickQuery(
        long projectId,
        long characterId,
        Long gameSecond,
        String currentActivity,
        String location,
        String stateText,
        List<SpaceCandidateView> extraCandidates,
        boolean suppressLight) {

    /**
     * 规范构造：额外候选归一成不可 null 的列表。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色主键
     *
     * @param gameSecond 决策时刻
     *
     * @param currentActivity 当前行动文本
     *
     * @param location 此刻所在地点名
     *
     * @param stateText 判定情境文本
     *
     * @param extraCandidates 额外候选（可空）
     *
     * @param suppressLight 是否抑制通用轻行动
     */
    public SpacePickQuery {
        extraCandidates = extraCandidates == null ? List.of() : List.copyOf(extraCandidates);
    }
}
