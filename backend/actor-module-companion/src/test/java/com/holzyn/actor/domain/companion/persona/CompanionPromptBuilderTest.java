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

package com.holzyn.actor.domain.companion.persona;

import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.rhythm.CompanionRhythmSettings;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 设定卡的骨架：分节、底线、补充设定、称呼。
 *
 * <p>设定卡是整段会话里唯一逐字不变的开头，它同时承担两件事——把人设定住（模型别滑回通用助手）
 * 和把前缀缓存钉住（每轮必须字节一致）。这两件事都不会报错，只会表现成"她越来越像客服"与
 * "缓存命中率一直是 0"。</p>
 */
class CompanionPromptBuilderTest {

    private static final CompanionRhythmSettings RHYTHM = new CompanionRhythmSettings(
            5, 900, 9000, 0.25, 600, 1600, 15000, 2.5, 8.0, 1200, 3, true, CompanionRhythmSettings.READ_ON_SEEN);

    private final CompanionPromptBuilder builder = new CompanionPromptBuilder();

    @Test
    @DisplayName("设定卡：分节给全（你是谁 / 怎么说话 / 底线），底线逐条接在底线段")
    void settingCardHasFixedSections() {
        String card = builder.settingCard(profile(templatePersona(), null), RHYTHM);

        assertTrue(card.startsWith("【角色设定｜这段只给你自己看，回复里不复述】"), card);
        assertTrue(card.contains("你是「鲸鲸」，对方希望你这样称呼他：「主人」。"), card);
        assertTrue(card.contains("# 你是谁"), card);
        assertTrue(card.contains("- 身份："), card);
        assertTrue(card.contains("# 你怎么说话"), card);
        assertTrue(card.contains("最多 3 条"), "连发上限来自节奏参数，不能写死");
        assertTrue(card.contains("# 你的底线"), card);
        assertTrue(card.contains("- 不假装有真实的物理身体：可以想，但不把「我摸到你的手了」说成发生过的事"),
                "用户档案里的底线要逐条进底线段：" + card);
        assertFalse(card.contains("# 补充设定"), "没有补充设定时不能留一个空标题");
    }

    @Test
    @DisplayName("设定卡：补充设定附在末尾，与各维同等重要")
    void settingCardAppendsSupplement() {
        String card = builder.settingCard(profile(templatePersona(), "她怕打雷，打雷的时候话会变少。"), RHYTHM);

        assertTrue(card.contains("# 补充设定"), card);
        assertTrue(card.endsWith("她怕打雷，打雷的时候话会变少。"), "补充设定在末尾，前面的分节顺序不受影响：" + card);
    }

    @Test
    @DisplayName("设定卡：称呼换了，标签规则跟着换（不然她会被教成对主人以外的名字说话）")
    void settingCardUsesCallSignInTagRule() {
        CompanionProfile profile = profile(templatePersona(), null);
        profile.setCallSign("先生");

        String card = builder.settingCard(profile, RHYTHM);

        assertTrue(card.contains("「先生」"), card);
        assertTrue(card.contains("<先生 时间=…>"), card);
        assertFalse(card.contains("<主人 时间=…>"), card);
    }

    @Test
    @DisplayName("设定卡：同一角色逐字不变（前缀缓存的前提）")
    void settingCardIsStable() {
        CompanionProfile profile = profile(templatePersona(), null);

        assertEquals(builder.settingCard(profile, RHYTHM), builder.settingCard(profile, RHYTHM));
    }

    @Test
    @DisplayName("设定卡：人设 JSON 坏掉时退回自述，不让「格式错」变成「她不能说话」")
    void settingCardFallsBackWhenPersonaBroken() {
        String card = builder.settingCard(profile("{\"identity\":", null), RHYTHM);

        assertTrue(card.contains("小鲸鱼"), "兜底自述要真的写进来：" + card);
        assertTrue(card.contains("# 你怎么说话"), "人设坏了也要保住说话方式与底线：" + card);
    }

    @Test
    @DisplayName("设定卡：称呼为空时用模板默认称呼")
    void settingCardFallsBackToTemplateCallSign() {
        CompanionProfile profile = profile(templatePersona(), null);
        profile.setCallSign("  ");

        assertTrue(builder.settingCard(profile, RHYTHM).contains("「主人」"));
    }

    /** 一份可用的角色主档（人设取内置模板原文，测试不自己编人设）。 */
    private CompanionProfile profile(String personaJson, String systemPrompt) {
        CompanionProfile profile = new CompanionProfile();
        profile.setId(1L);
        profile.setName("鲸鲸");
        profile.setCallSign("主人");
        profile.setTemplateKey(CompanionTemplateCatalog.defaultKey());
        profile.setPersonaJson(personaJson);
        profile.setSystemPrompt(systemPrompt);
        profile.setTimezone("Asia/Shanghai");
        profile.setStatus(1);
        return profile;
    }

    /** 内置模板的人设原文。 */
    private String templatePersona() {
        return CompanionTemplateCatalog.require(CompanionTemplateCatalog.defaultKey()).personaJson();
    }
}
