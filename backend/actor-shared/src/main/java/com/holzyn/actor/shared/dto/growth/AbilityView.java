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

package com.holzyn.actor.shared.dto.growth;

import java.util.List;

/**
 * 能力视图（档案 ⑥ ability 的扁平读面；能力簇）。
 *
 * <p><b>它是什么</b>：一个角色「会什么、觉得自己多会什么、怎么评价自己」。
 * 这三件事决定了决策链里的「敢不敢接这件事」和提示词里的「【能力自评】」段。</p>
 *
 * <p><b>为什么只给三样</b>：能力子结构里还有 {@code knowledgeDomains}/{@code knowledgeBlindSpots}/
 * {@code literacy}/{@code languages}/{@code talents}/{@code cognitiveCeiling}——
 * 它们各自的权威在别的段落（知识模块、身份维），并且已经被 {@code PersonaPort} 的
 * 渲染面覆盖。把整棵 ability 倒出来等于让调用方有权拼一份「另一个版本的档案」。**只开真实被读的三项。**</p>
 *
 * <p><b>为什么 {@code selfComment} 单独一项而不是塞进自评列表</b>：它是「一句话整体评价」，
 * 不是某个领域的评分（列表里没有它的位置），而提示词里它是独立一句。</p>
 *
 * @param skills 技能熟练度（按档案内顺序；无档案返回空列表）
 *
 * @param selfEfficacy 能力自评（按档案内顺序；无档案返回空列表）
 *
 * @param selfComment 一句话整体自评（可空）
 */
public record AbilityView(List<SkillEntryView> skills, List<SelfEfficacyEntryView> selfEfficacy,
                          String selfComment) {

    /** 空能力（无档案/解析失败）。 */
    public static final AbilityView EMPTY = new AbilityView(List.of(), List.of(), null);

    /**
     * 规范构造：两个列表归一成不可 null 的列表。
     *
     * @param skills 技能熟练度（可空）
     *
     * @param selfEfficacy 能力自评（可空）
     *
     * @param selfComment 整体自评（可空）
     */
    public AbilityView {
        skills = skills == null ? List.of() : List.copyOf(skills);
        selfEfficacy = selfEfficacy == null ? List.of() : List.copyOf(selfEfficacy);
    }
}
