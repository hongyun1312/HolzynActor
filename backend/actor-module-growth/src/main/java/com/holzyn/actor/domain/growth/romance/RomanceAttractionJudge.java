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

import com.holzyn.actor.shared.dto.BooleanVerdictView;
import com.holzyn.actor.shared.port.DecisionGatePort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 心动的判定层初判（从 {@code ai.decision.gate.RomanceAttractionJudge} 迁入）。
 *
 * <p>置信度取判定层给的 {@code top1Prob}（模型最大概率质量）；缺失时退回 0.5——这是「中性置信」，
 * 与程序化兜底的默认值一致，避免把「没记录」当成「很确定」。</p>
 */
@Slf4j
@Component
public class RomanceAttractionJudge {

    /** 置信度缺失时的中性默认值 */
    public static final double DEFAULT_CONFIDENCE = 0.5;

    /** 判定层端口（字段注入保持构造器不变；null=未装配直接回退 Qwen） */
    @Autowired(required = false)
    private DecisionGatePort decisionGate;

    /**
     * 决策模型 心动判定。
     *
     * @param ctx 心动判定输入
     *
     * @return 判定结果（采纳时）；null=未启用/升级/失败（调用方回退 Qwen）
     */
    public RomanceDecisions.AttractionDecision decide(RomanceDecisions.AttractionContext ctx) {
        if (ctx == null || ctx.npcRef() == null || ctx.partnerRef() == null || decisionGate == null) {
            return null;
        }
        try {
            String stateText = (ctx.npcName() == null ? "该角色" : ctx.npcName())
                    + "与" + (ctx.partnerName() == null ? "对方" : ctx.partnerName())
                    + "同村，好感" + ctx.affinity() + "。"
                    + "近期互动：" + (ctx.interactionEvidence() == null || ctx.interactionEvidence().isBlank()
                    ? "（无近期互动记录）" : ctx.interactionEvidence().trim());
            BooleanVerdictView out = decisionGate.judgeRomanceAttraction(ctx.projectId(),
                    NpcRefs.idOf(ctx.npcRef()), stateText);
            if (out == null || !out.adopted() || out.value() == null) {
                return null;
            }
            double conf = out.top1Prob() == null ? DEFAULT_CONFIDENCE : out.top1Prob();
            log.info("[决策模型判定] 心动：{} → {} attracted={} conf={}",
                    ctx.npcName(), ctx.partnerName(), out.value(), Math.round(conf * 1000) / 1000.0);
            return RomanceDecisions.AttractionDecision.of(out.value(), conf,
                    "决策模型 判定（romance_attract）", "decision");
        } catch (Exception e) {
            log.warn("[决策模型判定] 心动判定异常（回退 Qwen）: {} : {}", ctx.npcName(), e.getMessage());
            return null;
        }
    }
}
