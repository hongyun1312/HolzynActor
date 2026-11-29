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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 人设渲染、底线抽取与合并语义。
 *
 * <p>这些断言的共同点是"不报错但会悄悄错"：维度顺序变了提示词就每轮不同（前缀缓存全失效）；
 * 旧键不兼容老角色就突然只剩一句话；合并写成替换，用户填一个字段就抹掉模板里的其它维。</p>
 */
class CompanionPersonaTextTest {

    private static final String FALLBACK = "兜底自述";

    @Test
    @DisplayName("渲染：按固定维序输出，每维一行")
    void rendersDimensionsInFixedOrder() {
        String text = CompanionPersonaText.render(
                "{\"personality\":\"嘴硬心软\",\"identity\":\"住在屏幕里的小鲸鱼\"}", FALLBACK);

        assertEquals("- 身份：住在屏幕里的小鲸鱼\n- 性格：嘴硬心软", text,
                "身份在前、性格在后：顺序变了提示词就每轮不同，前缀缓存会一直不命中");
    }

    @Test
    @DisplayName("渲染：旧键照常出（speech_style → 说话方式），老角色不会突然没设定")
    void rendersLegacyKeys() {
        String text = CompanionPersonaText.render(
                "{\"speech_style\":\"短句，一次一两句\",\"notes\":\"她有自己的作息\"}", FALLBACK);

        assertTrue(text.contains("- 说话方式：短句，一次一两句"), text);
        assertTrue(text.contains("- 补充：她有自己的作息"), text);
    }

    @Test
    @DisplayName("渲染：数组维用顿号连接")
    void joinsArrayDimensions() {
        String text = CompanionPersonaText.render(
                "{\"interests\":[\"下雨天\",\"猫\",\"白米饭\"]}", FALLBACK);

        assertEquals("- 喜欢：下雨天、猫、白米饭", text);
    }

    @Test
    @DisplayName("渲染：解析失败或一维都没有时退回自述，不抛异常")
    void fallsBackWhenNothingRenders() {
        assertEquals(FALLBACK, CompanionPersonaText.render(null, FALLBACK));
        assertEquals(FALLBACK, CompanionPersonaText.render("   ", FALLBACK));
        assertEquals(FALLBACK, CompanionPersonaText.render("{\"identity\":", FALLBACK));
        assertEquals(FALLBACK, CompanionPersonaText.render("{}", FALLBACK));
        assertEquals(FALLBACK, CompanionPersonaText.render("[\"数组不是档案\"]", FALLBACK));
    }

    @Test
    @DisplayName("底线：数组逐条、字符串按换行切，不混进「你是谁」正文")
    void extractsBoundaries() {
        List<String> items = CompanionPersonaText.boundaries(
                "{\"identity\":\"小鲸鱼\",\"boundaries\":[\"不假装有身体\",\"不承诺做不到的事\"]}");

        assertEquals(List.of("不假装有身体", "不承诺做不到的事"), items);
        assertEquals(List.of("第一条", "第二条"),
                CompanionPersonaText.boundaries("{\"boundaries\":\"第一条\\n第二条\"}"));
        assertTrue(CompanionPersonaText.boundaries("{\"identity\":\"小鲸鱼\"}").isEmpty());
        assertTrue(CompanionPersonaText.boundaries("不是 JSON").isEmpty());
        assertFalse(CompanionPersonaText.render(
                "{\"identity\":\"小鲸鱼\",\"boundaries\":[\"不假装有身体\"]}", FALLBACK).contains("不假装有身体"),
                "底线单独进设定卡的底线段，混进正文会被当成性格描写");
    }

    @Test
    @DisplayName("合并：只覆盖填了的维，空值不抹掉模板")
    void mergeOverridesOnlyFilledDimensions() {
        String base = "{\"identity\":\"模板身份\",\"personality\":\"模板性格\",\"voice\":\"模板说话\"}";
        String merged = CompanionPersonaText.merge(base,
                "{\"identity\":\"我自己的身份\",\"personality\":\"  \",\"interests\":[]}");

        assertTrue(merged.contains("我自己的身份"), merged);
        assertTrue(merged.contains("模板性格"), "空串不该抹掉模板里的那一维");
        assertTrue(merged.contains("模板说话"), "没填的维必须原样保留");
        assertFalse(merged.contains("interests"), "空数组视为没填");
    }

    @Test
    @DisplayName("合并：用户档案非法时保留模板，不让一次笔误清空人设")
    void mergeKeepsTemplateOnBrokenOverride() {
        String base = "{\"identity\":\"模板身份\"}";
        assertEquals(base, CompanionPersonaText.merge(base, "{\"identity\":"));
        assertEquals(base, CompanionPersonaText.merge(base, null));
    }
}
