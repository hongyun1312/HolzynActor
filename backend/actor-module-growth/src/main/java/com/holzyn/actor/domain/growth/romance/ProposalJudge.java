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

import com.holzyn.actor.shared.dto.ChoiceVerdictView;
import com.holzyn.actor.shared.port.DecisionGatePort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 求婚意愿的判定层初判（从 {@code ai.decision.gate.ProposalJudge} 迁入）。
 *
 * <p>候选键 {@link #CHOICE_PROPOSE} 等与判定层题面里的候选一致；「propose 时把候选首位作为
 * 求婚目标」是成长域的语义（恋爱中唯一 ROMANTIC 对象），留在这里。</p>
 */
@Slf4j
@Component
public class ProposalJudge {

    /** choice 候选键：求婚 */
    public static final String CHOICE_PROPOSE = "propose";

    /** choice 候选键：再等等 */
    public static final String CHOICE_WAIT = "wait";

    /** choice 候选键：放弃 */
    public static final String CHOICE_GIVE_UP = "give_up";

    /** 判定层端口（字段注入保持构造器不变；null=未装配直接回退 Qwen） */
    @Autowired(required = false)
    private DecisionGatePort decisionGate;

    /**
     * 决策模型 求婚判定。
     *
     * @param ctx 求婚判定输入
     *
     * @return 判定结果（采纳时）；null=未启用/升级/失败（调用方回退 Qwen）
     */
    public RomanceDecisions.ProposalDecision decide(RomanceDecisions.ProposalContext ctx) {
        if (ctx == null || ctx.npcRef() == null || decisionGate == null) {
            return null;
        }
        try {
            String stateText = (ctx.npcName() == null ? "该角色" : ctx.npcName())
                    + "已恋爱" + ctx.romanceGameDays() + "游戏日。"
                    + "候选对象：" + (ctx.candidatesSummary() == null || ctx.candidatesSummary().isBlank()
                    ? "（无候选摘要）" : ctx.candidatesSummary().trim());
            ChoiceVerdictView out = decisionGate.judgeProposal(ctx.projectId(),
                    NpcRefs.idOf(ctx.npcRef()), stateText);
            if (out == null || !out.adopted() || out.chosen() == null || out.chosen().isBlank()) {
                return null;
            }
            boolean propose = CHOICE_PROPOSE.equals(out.chosen());
            // 目标：propose 时取候选列表首位（恋爱中唯一 ROMANTIC 对象；候选空=程序化校验不通过）
            String targetRef = propose && ctx.candidateRefs() != null && !ctx.candidateRefs().isEmpty()
                    ? ctx.candidateRefs().get(0) : null;
            log.info("[决策模型判定] 求婚：{} chosen={}（恋爱 {} 日）", ctx.npcName(), out.chosen(),
                    ctx.romanceGameDays());
            return RomanceDecisions.ProposalDecision.of(propose, targetRef,
                    "决策模型 判定（proposal：" + out.chosen() + "）", "decision");
        } catch (Exception e) {
            log.warn("[决策模型判定] 求婚判定异常（回退 Qwen）: {} : {}", ctx.npcName(), e.getMessage());
            return null;
        }
    }
}
