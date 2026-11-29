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

package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.shared.dto.ScoreVerdictView;
import com.holzyn.actor.shared.port.DecisionGatePort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 生育意愿的判定层初判（从 {@code ai.decision.gate.FertilityJudge} 迁入）。
 *
 * <p><b>为什么搬到 growth</b>：它只被 {@link AiFertilityDecisionSource} 调用，返回的是
 * growth 的 {@code RomanceDecisions.FertilityDecision}——住在 decision 构件里，唯一效果就是
 * 长出 {@code decision -> growth} 与 {@code growth -> decision} 两条边。现在「问哪道题」在端口里，
 * 「情境怎么描述、档位怎么解释」留在本类（这两件事都依赖成长域上下文）。</p>
 *
 * <p><b>档位语义</b>：score 档位 0=意愿弱/不想，≥{@link #WANT_LEVEL_MIN}=想要。阈值留在本类——
 * 那是婚育策略，不是判定层的。</p>
 */
@Slf4j
@Component
public class FertilityJudge {

    /** 「想要」的档位下限（score 档位索引；0=意愿弱不想要，1/2=想要） */
    public static final int WANT_LEVEL_MIN = 1;

    /** 判定层端口（字段注入保持构造器不变；null=未装配直接回退 Qwen） */
    @Autowired(required = false)
    private DecisionGatePort decisionGate;

    /**
     * 决策模型 生育意愿判定。
     *
     * @param ctx 生育意愿判定输入
     *
     * @return 判定结果（采纳时）；null=未启用/升级/失败（调用方回退 Qwen）
     */
    public RomanceDecisions.FertilityDecision decide(RomanceDecisions.FertilityContext ctx) {
        if (ctx == null || ctx.npcRef() == null || decisionGate == null) {
            return null;
        }
        try {
            String stateText = (ctx.npcName() == null ? "该角色" : ctx.npcName())
                    + "已结婚" + ctx.marriageGameDays() + "游戏日，已有子女" + ctx.existingChildren() + "个，"
                    + (ctx.ageSummary() == null || ctx.ageSummary().isBlank()
                    ? "年龄信息缺失" : ctx.ageSummary().trim())
                    + "，聚落人口" + ctx.population() + "。";
            ScoreVerdictView out = decisionGate.judgeFertility(ctx.projectId(),
                    NpcRefs.idOf(ctx.npcRef()), stateText);
            if (out == null || !out.adopted() || out.level() == null || out.level() < 0) {
                return null;
            }
            boolean want = out.level() >= WANT_LEVEL_MIN;
            log.info("[决策模型判定] 生育意愿：{} level={} want={}", ctx.npcName(), out.level(), want);
            return RomanceDecisions.FertilityDecision.of(want,
                    "决策模型 判定（fertility 档位 " + out.level() + "）", "decision");
        } catch (Exception e) {
            log.warn("[决策模型判定] 生育意愿判定异常（回退 Qwen）: {} : {}", ctx.npcName(), e.getMessage());
            return null;
        }
    }
}
