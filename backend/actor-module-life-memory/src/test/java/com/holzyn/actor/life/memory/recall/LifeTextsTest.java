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

package com.holzyn.actor.life.memory.recall;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文本规整：运输前缀、说话人拆分、第三方转述、自述承诺去重。
 */
class LifeTextsTest {

    @Test
    @DisplayName("剥掉事件回写的运输前缀，只留人话")
    void stripsTransportPrefix() {
        assertEquals("玩家：我明日要去镇上",
                LifeTexts.stripTransport("【事件经历】对话 · 沈氏祠堂：玩家：我明日要去镇上"));
        assertEquals("密谈：深夜密谈达成了口头约定。",
                LifeTexts.stripTransport("【事件经历】密谈：深夜密谈达成了口头约定。"));
    }

    @Test
    @DisplayName("识别对话事件包装（写入侧据此让监听器接管）")
    void detectsDialogueTransport() {
        assertTrue(LifeTexts.isDialogueTransport("【事件经历】对话 · 沈氏祠堂：玩家：我明日要去镇上"));
        assertFalse(LifeTexts.isDialogueTransport("【事件经历】密谈：深夜密谈达成了口头约定。"));
        assertFalse(LifeTexts.isDialogueTransport("收到了「张三」给的 1 件铜钱"));
    }

    @Test
    @DisplayName("第三方转述不当作本人承诺")
    void detectsThirdPartySummary() {
        assertTrue(LifeTexts.isThirdPartySummary("与青禾行者：玩家托沈砚秋送药给沈砚"));
        assertFalse(LifeTexts.isThirdPartySummary("我答应你，明日送到沈砚那儿"));
    }

    @Test
    @DisplayName("按说话人拆行，动作描写并入上一句")
    void parsesDialogueLines() {
        List<LifeTexts.DialogueLine> lines = LifeTexts.parseDialogue(
                "玩家：我明日要去镇上。\n沈砚秋：（抬眼看了看天色）不算忙。\n（语气顿了顿）你有话直说。");
        assertEquals(2, lines.size());
        assertEquals("玩家", lines.get(0).speaker());
        assertEquals("沈砚秋", lines.get(1).speaker());
        assertTrue(lines.get(1).text().contains("你有话直说"), lines.get(1).text());
    }

    @Test
    @DisplayName("承诺句去掉自述开头，避免『我答应过你：我答应你』")
    void stripsSelfCommitment() {
        assertEquals("明日送到沈砚那儿", LifeTexts.stripSelfCommitment("我答应你，明日送到沈砚那儿"));
        assertEquals("明日送到沈砚那儿", LifeTexts.stripSelfCommitment("我答应过你，明日送到沈砚那儿"));
        assertEquals("明日送到沈砚那儿", LifeTexts.stripSelfCommitment("一定，明日送到沈砚那儿"));
        assertEquals("明日送到沈砚那儿", LifeTexts.stripSelfCommitment("明日送到沈砚那儿"));
    }
}
