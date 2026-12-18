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

package com.holzyn.actor.shared.util;

import com.holzyn.actor.shared.dto.world.WorldSettingView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the invariants that keep a world's era from being dropped on its way to a prompt.
 *
 * The defects these tests pin down all shipped once: a map drawn in an older age than the world
 * declared, characters who did not recognise the world's own technology, and the same world described
 * differently by two stages. Each is expressed here as a property of the renderer rather than of one
 * call site, so a new consumer inherits the guarantee instead of re-earning it.
 */
class WorldSettingDigestTest {

    /** Marker the profile block opens with, repeated here so the test fails loudly if it is renamed. */
    private static final String PROFILE = WorldProfile.HEADER;

    @Test
    @DisplayName("声明了时代档案的世界，在任何预算档下都带着它抵达提示词")
    void declaredProfileSurvivesEveryBudget() {
        WorldSettingView ws = modernSetting();
        for (WorldSettingDigest.Budget budget : WorldSettingDigest.Budget.values()) {
            String text = WorldSettingDigest.render(ws, budget);
            assertTrue(text.contains(PROFILE), budget + " 档丢了时代档案：" + text);
            assertTrue(text.contains("tech_level: modern"), budget + " 档丢了技术档位");
            assertTrue(text.contains("tone: warm"), budget + " 档丢了世界基调");
            assertTrue(text.contains("technology: 手机与电梯。"), budget + " 档丢了技术说明");
            assertTrue(text.contains("era: 现代·东南沿海"), budget + " 档丢了时代行");
        }
    }

    @Test
    @DisplayName("头段单独渲染时包含身份行与时代档案，且不含正文章节")
    void headCarriesProfileWithoutSections() {
        String head = WorldSettingDigest.head(modernSetting());
        assertTrue(head.startsWith("name: 汐屿镇"), "身份行在最前：" + head);
        assertTrue(head.contains("genre: 都市"));
        assertTrue(head.contains("era: 现代·东南沿海"));
        assertTrue(head.contains(PROFILE));
        assertFalse(head.contains(PromptSections.GEOGRAPHY), "头段不应带正文章节");
    }

    @Test
    @DisplayName("英文世界的题材行是英文标签，中文世界逐字不变")
    void genreLineFollowsTheWorldLanguage() {
        String english = WorldSettingDigest.head(new WorldSettingView(1L, 1L, 1, "Saltmere", "奇幻", "normal",
                "en-US", "Late medieval", "Tidal marsh.", null, null, null, null, null,
                null, null, null, null, null, null));
        assertTrue(english.contains("genre: Fantasy"), "英文世界的题材行：" + english);

        String chinese = WorldSettingDigest.head(modernSetting());
        assertTrue(chinese.contains("genre: 都市"), "中文世界保持原样：" + chinese);
    }

    @Test
    @DisplayName("未声明时代档案时不伪造档位，但时代行照常送达")
    void noProfileIsNotInvented() {
        WorldSettingView ws = new WorldSettingView(1L, 1L, 1, "无名村", "仙侠", "normal", null, "第三纪元",
                "山多。", null, "无秩无序。", "崇道。", "古老。", "此地无电。",
                null, null, null, null, null, null);
        String text = WorldSettingDigest.render(ws, WorldSettingDigest.Budget.COMPACT);
        assertFalse(text.contains(PROFILE), "世界没声明就不该出现档案块：" + text);
        assertTrue(text.contains("era: 第三纪元"), "时代行必须照常送达");
    }

    @Test
    @DisplayName("规则分节里的档案块被提到头段，正文里不再重复")
    void profileBlockIsHoistedNotDuplicated() {
        String text = WorldSettingDigest.render(modernSetting(), WorldSettingDigest.Budget.FULL);
        assertEquals(1, count(text, PROFILE), "档案块只能出现一次：" + text);
        assertTrue(text.contains("焦煤是主要燃料。"), "剥离档案块后，规则正文必须保留");
        assertTrue(text.indexOf(PROFILE) < text.indexOf(PromptSections.RULES),
                "档案块必须在正文章节之前：" + text);
    }

    @Test
    @DisplayName("分节顺序固定：规则在地理之前，地理在势力之前")
    void sectionOrderIsStable() {
        String text = WorldSettingDigest.render(modernSetting(), WorldSettingDigest.Budget.NARRATIVE);
        int rules = text.indexOf(PromptSections.RULES);
        int geography = text.indexOf(PromptSections.GEOGRAPHY);
        int factions = text.indexOf(PromptSections.FACTIONS);
        assertTrue(rules > 0 && geography > rules, "规则应在地理之前：" + text);
        assertTrue(factions > geography, "地理应在势力之前：" + text);
    }

    @Test
    @DisplayName("总预算与单节上限都被遵守，且不切裂代理对")
    void budgetCeilingsAreRespected() {
        String huge = "字".repeat(4000);
        WorldSettingView ws = new WorldSettingView(2L, 1L, 1, "长卷镇", "日常", "normal", null, "长时代",
                huge, huge, huge, huge, huge, huge, null, null, null, null, null, null);
        for (WorldSettingDigest.Budget budget : WorldSettingDigest.Budget.values()) {
            String text = WorldSettingDigest.render(ws, budget);
            assertTrue(text.length() <= budget.totalChars(),
                    budget + " 档超预算：" + text.length() + " > " + budget.totalChars());
        }
        WorldSettingView emoji = new WorldSettingView(3L, 1L, 1, "表情镇", "日常", "normal", null,
                "现代", "a" + "🙂".repeat(800), null, null, null, null, null, null, null, null, null, null, null);
        String rendered = WorldSettingDigest.render(emoji, WorldSettingDigest.Budget.COMPACT);
        assertFalse(rendered.isEmpty());
        assertFalse(Character.isHighSurrogate(rendered.charAt(rendered.length() - 1)),
                "末尾不得留下半个代理对");
    }

    @Test
    @DisplayName("空世界设定渲染为空串而非 null")
    void nullSettingRendersEmpty() {
        assertEquals("", WorldSettingDigest.head(null));
        assertEquals("", WorldSettingDigest.render(null, WorldSettingDigest.Budget.SCENE));
        assertTrue(WorldSettingDigest.render(
                new WorldSettingView(null, 0L, null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null, null, null),
                WorldSettingDigest.Budget.FULL).isEmpty());
    }

    @Test
    @DisplayName("blockOf/stripBlock：取出档案块原文，并从正文里干净移除")
    void profileBlockCanBeExtractedAndStripped() {
        String block = WorldProfile.block("industrial", "plain", "蒸汽机与煤气灯。");
        String rules = "焦煤是主要燃料。\n\n" + block + "\n\n河道用于运煤。";
        assertEquals(block, WorldProfile.blockOf(rules));
        String stripped = WorldProfile.stripBlock(rules);
        assertFalse(stripped.contains(PROFILE));
        assertTrue(stripped.contains("焦煤是主要燃料。"));
        assertTrue(stripped.contains("河道用于运煤。"));
        assertEquals("", WorldProfile.blockOf(null));
        assertEquals("", WorldProfile.blockOf("没有档案块"));
        assertEquals("没有档案块", WorldProfile.stripBlock("没有档案块"));
    }

    /** A modern seaside town: the shape of world the era defect used to bend back into the past. */
    private static WorldSettingView modernSetting() {
        String rules = WorldProfile.block("modern", "warm", "手机与电梯。") + "\n\n焦煤是主要燃料。";
        return new WorldSettingView(1L, 1L, 1, "汐屿镇", "都市", "normal", null, "现代·东南沿海",
                "海边小镇，一条主街。", "镇政府与渔业合作社。", rules, "早市与夜市。",
                "三十年前通桥。", "镇志在文化站。", null, null, null, null, null, null);
    }

    /** Counts non-overlapping occurrences of a marker. */
    private static int count(String text, String marker) {
        int total = 0;
        int from = 0;
        while (true) {
            int at = text.indexOf(marker, from);
            if (at < 0) {
                return total;
            }
            total++;
            from = at + marker.length();
        }
    }
}
