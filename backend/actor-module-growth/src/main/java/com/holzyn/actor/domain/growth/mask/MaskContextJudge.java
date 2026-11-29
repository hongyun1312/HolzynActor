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

import com.holzyn.actor.shared.dto.ChoiceVerdictView;
import com.holzyn.actor.shared.dto.DecisionOptionView;
import com.holzyn.actor.shared.port.DecisionGatePort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 面具情境（面对谁）的判定层初判（从 {@code ai.decision.gate.MaskContextJudge} 迁入）。
 *
 * <p><b>候选为什么由本类给</b>：6 个对象情境码与它们的中文描述都来自
 * {@link MaskContextCode}（成长域词表）。判定层只负责「在这 6 个里选一个」，
 * 不知道也不该知道这些码的含义。</p>
 */
@Slf4j
@Component
public class MaskContextJudge {

    /** 判定对象情境码（与 {@link MaskContextCode} 同源） */
    private static final List<String> OBJECT_CODES = List.of(
            MaskContextCode.BEFORE_AUTHORITY,
            MaskContextCode.BEFORE_PARTNER,
            MaskContextCode.BEFORE_STRANGER,
            MaskContextCode.BEFORE_PEER,
            MaskContextCode.BEFORE_CHILD,
            MaskContextCode.BEFORE_RIVAL);

    /** 判定层端口（字段注入保持构造器不变；null=未装配直接回退程序化） */
    @Autowired(required = false)
    private DecisionGatePort decisionGate;

    /**
     * 决策模型 面具情境识别。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 本人统一引用（npc:{id}）
     *
     * @param npcName 本人名（可空）
     *
     * @param partnerText 对方身份/关系描述（可空=跳过）
     *
     * @return 采纳的对象情境码；null=未启用/升级/失败/输入缺失（回退程序化）
     */
    public String decide(Long projectId, String npcRef, String npcName, String partnerText) {
        if (npcRef == null || partnerText == null || partnerText.isBlank() || decisionGate == null) {
            return null;
        }
        try {
            List<DecisionOptionView> candidates = new ArrayList<>();
            for (String code : OBJECT_CODES) {
                candidates.add(new DecisionOptionView(code, labelOf(code)));
            }
            String stateText = (npcName == null || npcName.isBlank() ? "该角色" : npcName)
                    + "此刻面对：" + partnerText.trim();
            ChoiceVerdictView out = decisionGate.judgeMaskContext(projectId, NpcRefs.idOf(npcRef),
                    stateText, candidates);
            if (out == null || !out.adopted() || out.chosen() == null) {
                return null;
            }
            log.info("[决策模型判定] 面具情境：{} 面对 {} → {}", npcRef, partnerText, out.chosen());
            return out.chosen();
        } catch (Exception e) {
            log.warn("[决策模型判定] 面具情境判定异常（回退程序化）: {} : {}", npcRef, e.getMessage());
            return null;
        }
    }

    /** 对象情境码中文名（候选描述；与 {@link MaskContextCode#labelOf} 同口径）。 */
    private static String labelOf(String code) {
        return switch (code) {
            case MaskContextCode.BEFORE_AUTHORITY -> "面对权威（村长/族长/师父/上官等）";
            case MaskContextCode.BEFORE_PARTNER -> "面对伴侣（配偶/恋人，最放松）";
            case MaskContextCode.BEFORE_STRANGER -> "面对陌生人/外来者（不熟、需提防）";
            case MaskContextCode.BEFORE_PEER -> "面对同伴（同村同辈、相熟邻里）";
            case MaskContextCode.BEFORE_CHILD -> "面对子女/晚辈（需要端着长辈的样子）";
            case MaskContextCode.BEFORE_RIVAL -> "面对仇怨对象（有过节、心里有疙瘩）";
            default -> code;
        };
    }
}
