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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link NarrativeTexts} 单元测试（纯静态，无装配）。
 *
 * <p>守的是三条口径：实现层文案可识别、清理后仍读得懂、记忆只收「真的发生过的事」。
 * 这些判据一旦放宽，玩家可见文本就会重新出现「确定性兜底」「程序化骨架（0 AI）」。</p>
 */
class NarrativeTextsTest {

    @Test
    @DisplayName("实现层标记：兜底/骨架/降级来源都能识别")
    void detectsEngineeringLeak() {
        assertTrue(NarrativeTexts.isEngineeringLeak("米行被占用，确定性兜底：改道去粮行"));
        assertTrue(NarrativeTexts.isEngineeringLeak("发育阶段行为（童年×上午），程序化骨架（0 AI）"));
        assertTrue(NarrativeTexts.isEngineeringLeak("原因：TARGET_NOT_FOUND"));
        assertTrue(NarrativeTexts.isEngineeringLeak("source=engine_tick"));
        assertFalse(NarrativeTexts.isEngineeringLeak("赵秀娘扶着腰慢走到孙茂林的药铺"));
        assertFalse(NarrativeTexts.isEngineeringLeak(null));
    }

    @Test
    @DisplayName("清理：只删「怎么算出来的」，保留「发生了什么」")
    void scrubsOnlyImplementationNoise() {
        assertEquals("米行被占用，改道去粮行",
                NarrativeTexts.scrub("米行被占用，确定性兜底：改道去粮行"));
        assertEquals("他问了一圈，镇上并没有这个去处",
                NarrativeTexts.scrub("他问了一圈，镇上并没有这个去处。原因：TARGET_NOT_FOUND"));
        assertEquals("去集市买盐", NarrativeTexts.scrub("去集市买盐（AI 润色）"));
        // 整句都是实现层时清完为空——调用方据此跳过，而不是把工程话写进叙事
        assertEquals("", NarrativeTexts.scrub("确定性兜底"));
        assertNull(NarrativeTexts.scrub(null));
    }

    @Test
    @DisplayName("motive: an echo of the action or an engine annotation is not a reason")
    void dropsEchoAndEngineeringMotive() {
        // The programmatic space path wrote "此刻想" + action, so the timeline read
        // 「清理水渠 理由：此刻想清理水渠」: same words twice, no motive.
        assertEquals("", NarrativeTexts.cleanMotive("清理水渠", "此刻想清理水渠"));
        // Even without the prefix, a reason that repeats the action explains nothing.
        assertEquals("", NarrativeTexts.cleanMotive("去半山集市赶集", "去半山集市赶集"));
        // Source annotation of the developmental gate, shown to players as a motive.
        assertEquals("", NarrativeTexts.cleanMotive("清理水渠", "发育阶段行为（老年期×白天）"));
        assertEquals("", NarrativeTexts.cleanMotive("清理水渠", "程序化兜底"));
        assertEquals("", NarrativeTexts.cleanMotive("清理水渠", null));
        // A real motive survives untouched.
        assertEquals("想买把新镰刀，旧的卷了刃",
                NarrativeTexts.cleanMotive("去集市", "想买把新镰刀，旧的卷了刃"));
    }

    @Test
    @DisplayName("thought: a JSON action is unwrapped and a useless reason disappears")
    void composesDecisionThought() {
        // The model wrapped the action in {"sentence": …}; the bubble used to show the braces.
        assertEquals("我打算跟后生讲从前贩盐的事",
                NarrativeTexts.decisionThought("{\"sentence\": \"跟后生讲从前贩盐的事\"}", null, null));
        // The engine annotation is not a motive, so the sentence ends at the action.
        assertEquals("我打算清理水渠",
                NarrativeTexts.decisionThought("清理水渠", "", "发育阶段行为（老年期×白天）"));
        assertEquals("我打算清理水渠", NarrativeTexts.decisionThought("清理水渠", null, "此刻想清理水渠"));
        // A goal that the action already states is not repeated.
        assertEquals("我打算去集市买盐",
                NarrativeTexts.decisionThought("去集市买盐", "集市", null));
        // A real reason survives.
        assertEquals("我打算去集市，因为想买把新镰刀",
                NarrativeTexts.decisionThought("去集市", "集市", "想买把新镰刀"));
        // Nothing readable → no bubble at all.
        assertEquals("", NarrativeTexts.decisionThought("{\"foo\": 1}", null, null));
        assertEquals("", NarrativeTexts.decisionThought(null, null, null));
    }

    @Test
    @DisplayName("第一人称：句首主语换掉，句中代词不动")
    void convertsLeadingSubjectOnly() {
        assertEquals("我扶着腰慢走到药铺", NarrativeTexts.toFirstPerson("他扶着腰慢走到药铺", "赵秀娘"));
        assertEquals("我去集市买盐", NarrativeTexts.toFirstPerson("赵秀娘去集市买盐", "赵秀娘"));
        assertEquals("我家的门没关", NarrativeTexts.toFirstPerson("赵秀娘家的门没关", "赵秀娘"));
        // 句中「他」可能指别人：不能改
        assertEquals("我去药铺找他", NarrativeTexts.toFirstPerson("我去药铺找他", "赵秀娘"));
    }

    @Test
    @DisplayName("非经历：规划 JSON、未成事件、意图句、设定原文都不写进记忆")
    void rejectsNonExperience() {
        assertTrue(NarrativeTexts.isNonExperience("{\"action\":\"去集市\"}"));
        assertTrue(NarrativeTexts.isNonExperience("去集市买盐（未成）"));
        assertTrue(NarrativeTexts.isNonExperience("打算明天去码头找活"));
        assertTrue(NarrativeTexts.isNonExperience("性格：泼辣，嘴上不饶人"));
        assertTrue(NarrativeTexts.isNonExperience("程序化骨架（0 AI）"));
        assertTrue(NarrativeTexts.isNonExperience("想做「离开河神祠，沿主渠往镇西头婶娘家走」：他问了一圈，镇上并没有「婶娘家」这个地方。"));
        assertFalse(NarrativeTexts.isNonExperience("我在集市上卖完了两筐青菜"));
    }

    @Test
    @DisplayName("感知想法：事件标题改写成第一人称短句，世界帧不入气泡")
    void composesPerceptionThought() {
        assertEquals("方才，李二牛在路上碰见钱秀英",
                NarrativeTexts.perceptionThought("李二牛：途中交互（钱秀英）"));
        assertEquals("方才，林大山在找人说说话",
                NarrativeTexts.perceptionThought("林大山：找人说说话"));
        assertEquals("方才，消息传到了上流水渠",
                NarrativeTexts.perceptionThought("消息传到了上流水渠"));
        // 事件正文用冒号串起「动作：台词」，进气泡后只留一个冒号，其余降级为逗号
        assertEquals("方才，赵铁柱在路上碰见钱老六，停下与钱老六搭话，钱老六，上集去啊？",
                NarrativeTexts.perceptionThought("赵铁柱：途中交互（钱老六）：停下与钱老六搭话：钱老六，上集去啊？"));
        assertEquals("", NarrativeTexts.perceptionThought("世界帧·第377715日"));
        assertEquals("", NarrativeTexts.perceptionThought(null));
        assertFalse(NarrativeTexts.perceptionThought("王桂芬：跟婆婆说一声").contains("我注意到"));
    }

    @Test
    @DisplayName("决策想法：已是第一人称整句时不再套「我打算」")
    void keepsFirstPersonDecisionWhole() {
        assertEquals("我打算烧水沏茶", NarrativeTexts.decisionThought("烧水沏茶", null, null));
        // 模型用第三人称叙述自己，「我打算」会把整句变成病句
        assertEquals("我坐檐下，眯眼笑看孙辈。",
                NarrativeTexts.decisionThought("我坐檐下，眯眼笑看孙辈。", null, null));
        // 第三人称整句是场景叙述而非意图：整条丢弃，不硬套句式
        assertEquals("", NarrativeTexts.decisionThought("亥时，郑老伯在粮行后屋早早歇下，睡得浅。", null, null));
    }

    @Test
    @DisplayName("取第一行：多行正文只留第一句")
    void takesFirstLine() {
        assertEquals("第一句", NarrativeTexts.firstLine("第一句\n第二句"));
        assertEquals("只有一句", NarrativeTexts.firstLine("只有一句"));
        assertEquals("", NarrativeTexts.firstLine(null));
    }

    @Test
    @DisplayName("记忆正文：剥掉事件回写的运输标记与标题，只留记得的那句话")
    void stripsMemoryTransport() {
        assertEquals("停下与周春妮搭话：春妮，婶子腰上不得劲，先歇会儿。",
                NarrativeTexts.memoryText("【事件经历】途中交互（周春妮）：停下与周春妮搭话：春妮，婶子腰上不得劲，先歇会儿。"));
        assertEquals("玩家与陈桂香说话：我带了小半袋海盐样品。",
                NarrativeTexts.memoryText("【事件经历】对话 · 河神祠：玩家与陈桂香说话：我带了小半袋海盐样品。"));
        assertEquals("密谈：深夜密谈达成了口头约定。",
                NarrativeTexts.memoryText("【事件经历】密谈：深夜密谈达成了口头约定。"));
        // 说话人标签包在运输标记外层（实跑形态：沈伯年：途中交互（周春妮）：…）
        assertEquals("停下与周春妮搭话：春妮，这么晚了还往祠里来？",
                NarrativeTexts.memoryText("沈伯年：途中交互（周春妮）：停下与周春妮搭话：春妮，这么晚了还往祠里来？"));
        // 普通事件标题是内容的一部分，不能剥
        assertEquals("集市争执：起因是货物价格。",
                NarrativeTexts.memoryText("集市争执：起因是货物价格。"));
        assertEquals("", NarrativeTexts.memoryText(null));
    }
}
