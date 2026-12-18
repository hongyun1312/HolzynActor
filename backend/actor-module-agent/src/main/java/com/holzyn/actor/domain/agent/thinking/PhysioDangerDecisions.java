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

package com.holzyn.actor.domain.agent.thinking;

import com.holzyn.actor.shared.dto.agent.SpaceCandidateView;

import java.util.List;
import java.util.Map;

/**
 * 生理危险候选 → 内部规范决策 Map。
 *
 * <p><b>为什么单独一个类</b>：决策 Map 是<b>决策层自己的规范形状</b>——新键+旧键双写、
 * 与 ReAct 解析产物同构，下游执行链按这个形状读。它此前由 npc 的
 * {@code PhysioNeedService.dangerDecision} 直接调 growth 的 {@code SpaceChoiceMapper} 生成，
 * 代价是 {@code npc -> growth} 那条边（npc 只该回答「他非做不可的是什么、去哪里」）。
 * 现在拆成两步：npc 给候选（{@link SpaceCandidateView}），决策层翻成决策 Map——
 * 转换只此一处，三个消费方（思考管线两条 + 生理打断适配器一条）共用。</p>
 *
 * <p><b>语义保持</b>：与 legacy 的 {@code dangerDecision} 完全一致——同一条
 * {@code SpaceChoiceMapper} 映射、同样的 priority/urgency 抬到 5（健康告急优先），
 * 0 AI。</p>
 */
public final class PhysioDangerDecisions {

    /** 危险需求的决策优先级/紧急度（5=最高档，健康告急）。 */
    private static final int DANGER_PRIORITY = 5;

    /** 工具类禁止实例化。 */
    private PhysioDangerDecisions() {
    }

    /**
     * 把一个危险候选翻成内部规范决策 Map。
     *
     * @param danger 危险候选（npc 侧产出，0/1 项；可空=无危险）
     *
     * @param currentActivity 当前活动文本（continue 的描述背景；可空）
     *
     * @return 决策 Map；无候选返回 {@code null}（调用方走原决策链）
     */
    public static Map<String, Object> of(List<SpaceCandidateView> danger, String currentActivity) {
        if (danger == null || danger.isEmpty()) {
            return null;
        }
        SpaceCandidateView v = danger.get(0);
        if (v == null) {
            return null;
        }
        // 与 growth 的候选池共用同一个映射器（唯一实现在 shared.util.DecisionTexts），
        // 这里只把契约视图拆成映射器的入参
        Map<String, Object> decision = com.holzyn.actor.shared.util.DecisionTexts.spaceDecision(
                v.key(), v.action(), v.target(), v.generic(), currentActivity,
                v.action() == null ? List.of() : List.of(v.action()));
        if (decision == null) {
            return null;
        }
        decision.put("priority", DANGER_PRIORITY);
        decision.put("urgency", DANGER_PRIORITY);
        return decision;
    }
}
