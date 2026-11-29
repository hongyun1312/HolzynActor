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

package com.holzyn.actor.domain.growth.mask;

import com.holzyn.actor.shared.dto.BooleanVerdictView;
import com.holzyn.actor.shared.port.DecisionGatePort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 面具破绽的判定层初判（从 {@code ai.decision.gate.MaskBreachJudge} 迁入）。
 *
 * <p><b>降幅为什么是常量</b>：命中后的抑制降幅 {@link #DEFAULT_DROP} 是成长域的数值策略
 * （对齐程序化创伤触发物的默认 0.3），判定层只回答「有没有破绽」。</p>
 */
@Slf4j
@Component
public class MaskBreachJudge {

    /** 判定破绽后的默认抑制降幅（对齐程序化创伤触发物默认 0.3） */
    public static final double DEFAULT_DROP = 0.3;

    /** 判定层端口（字段注入保持构造器不变；null=未装配直接回退程序化） */
    @Autowired(required = false)
    private DecisionGatePort decisionGate;

    /**
     * 决策模型 破绽检测。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 本人统一引用（npc:{id}）
     *
     * @param npcName 本人名（可空）
     *
     * @param contextText 检测文本（对话输入/行动文本；可空）
     *
     * @param triggerSummary 触发物摘要（档案 ⑪/⑨ 触发物 + 酒精状态；调用方提取；可空）
     *
     * @return 破绽结果（采纳时）；null=未启用/升级/失败/输入缺失（回退程序化）
     */
    public MaskBreachDecision.BreachResult detect(Long projectId, String npcRef, String npcName,
                                                  String contextText, String triggerSummary) {
        if (npcRef == null || decisionGate == null) {
            return null;
        }
        try {
            StringBuilder sb = new StringBuilder();
            sb.append(npcName == null || npcName.isBlank() ? "该角色" : npcName).append("此刻");
            if (triggerSummary != null && !triggerSummary.isBlank()) {
                sb.append("，其触发物/状态：").append(triggerSummary.trim());
            }
            sb.append("。当前情境/话语：")
                    .append(contextText == null || contextText.isBlank() ? "（无文本）" : contextText.trim());
            BooleanVerdictView out = decisionGate.judgeMaskBreach(projectId, NpcRefs.idOf(npcRef),
                    sb.toString());
            if (out == null || !out.adopted() || out.value() == null) {
                return null;
            }
            if (!out.value()) {
                log.info("[决策模型判定] 面具破绽：{} 无破绽", npcRef);
                return MaskBreachDecision.BreachResult.none();
            }
            log.info("[决策模型判定] 面具破绽：{} 命中（降幅 {}）", npcRef, DEFAULT_DROP);
            return MaskBreachDecision.BreachResult.hit("决策模型 判定命中触发物", DEFAULT_DROP);
        } catch (Exception e) {
            log.warn("[决策模型判定] 面具破绽判定异常（回退程序化）: {} : {}", npcRef, e.getMessage());
            return null;
        }
    }
}
