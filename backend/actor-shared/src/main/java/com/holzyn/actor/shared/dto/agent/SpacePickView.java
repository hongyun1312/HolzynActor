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
 * 空间候选挑选的结果（{@link com.holzyn.actor.shared.port.agent.SpaceDecisionPort#pickSpace}）。
 *
 * <p><b>为什么要带 {@code considered} 与 {@code candidateCount}</b>：调用方要把这次判定写进
 * 决策轨迹（「候选 N 项 → 选中 X」）并给执行链留一份「本次考虑过哪些行动」的前瞻快照。
 * 只返回选中项，调用方就得自己再跑一遍候选组装去凑这两个数——那等于把「候选池怎么装」
 * 复制回调用方，正是这一批要消掉的耦合。</p>
 *
 * @param chosen 选中项（{@code null}=候选不足/判定未采纳，调用方回退）
 *
 * @param considered 本次考虑过的候选行动原文（无候选为空列表）
 *
 * @param candidateCount 候选池规模（判定时实际入池的条数）
 */
public record SpacePickView(SpaceChoiceView chosen, List<String> considered, int candidateCount) {

    /** 未采纳（候选不足/判定失败）。 */
    public static final SpacePickView EMPTY = new SpacePickView(null, List.of(), 0);

    /**
     * 规范构造：候选行动表归一成不可 null 的列表。
     *
     * @param chosen 选中项
     *
     * @param considered 本次考虑过的候选行动原文（可空）
     *
     * @param candidateCount 候选池规模
     */
    public SpacePickView {
        considered = considered == null ? List.of() : List.copyOf(considered);
    }
}
