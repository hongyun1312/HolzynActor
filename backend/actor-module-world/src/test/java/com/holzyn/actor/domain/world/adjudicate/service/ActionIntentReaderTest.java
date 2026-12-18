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

package com.holzyn.actor.domain.world.adjudicate.service;

import com.holzyn.actor.domain.world.adjudicate.model.ActionIntent;
import com.holzyn.actor.domain.world.adjudicate.model.IntentKind;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 意图解读（P4）：三种历史 JSON 形态 + 读取顺序 + 紧急度口径。
 *
 * <p>这一组用例的目的不是「再测一遍正则」，而是把〔动作类型 vs 语义类型〕的读取顺序钉死：
 * 只读 {@code type} 的那个旧 bug 让整条规则链失效了三个月（8 个角色 3 游戏小时零 consume /
 * 零 trade），而它在单测里「看起来完全正常」——因为没人测过生产形状。</p>
 */
class ActionIntentReaderTest {

    private final IntentClassifier classifier = new IntentClassifier();

    @Test
    @DisplayName("生产形状：actionType=start_action + type=rest + actionDetail → REST，动作取 action")
    void productionShapeIsRest() {
        ActionIntent intent = read("{\"actionType\":\"start_action\",\"actionDetail\":\"吃随身的面包充饥\","
                + "\"type\":\"rest\",\"action\":\"吃随身的面包充饥\",\"target\":\"\",\"params\":{}}");
        assertEquals(IntentKind.REST, intent.intent(), "rest 由自由文本「吃」判出，不能被 type=rest 拉去 OTHER");
        assertEquals("start_action", intent.actionType(), "动作类型必须优先读 actionType");
        assertEquals("吃随身的面包充饥", intent.actionText());
        assertEquals("", intent.targetText());
    }

    @Test
    @DisplayName("生产形状：start_action + 买卖文本 → TRADE（词表分类）")
    void productionShapeIsTrade() {
        ActionIntent intent = read("{\"actionType\":\"start_action\",\"type\":\"custom\","
                + "\"action\":\"去米行买两袋面粉\",\"target\":\"码头\"}");
        assertEquals(IntentKind.TRADE, intent.intent());
        assertEquals("码头", intent.targetText());
    }

    @Test
    @DisplayName("旧形态（只有 type、没有 actionType）：词表落空后按自由文本再认一次 → TRADE")
    void legacyShapeFallsBackToActionText() {
        ActionIntent intent = read("{\"type\":\"rest\",\"action\":\"在集市口歇脚，等对方买完再进镇买吃食\","
                + "\"target\":\"码头\",\"params\":{\"move\":{\"to\":\"码头\"}}}");
        assertEquals(IntentKind.TRADE, intent.intent(), "词表分类落空时必须再按自由文本认一次");
        assertEquals("码头", intent.targetText(), "target 缺失时退回 params.move.to");
    }

    @Test
    @DisplayName("显式动作类型直接映射：speak_to → TALK、move_to → TRAVEL、wait → REST")
    void explicitActionTypesMapDirectly() {
        assertEquals(IntentKind.TALK, read("{\"actionType\":\"speak_to\",\"action\":\"找阿苔说话\"}").intent());
        assertEquals(IntentKind.TRAVEL, read("{\"actionType\":\"move_to\",\"action\":\"去码头\"}").intent());
        assertEquals(IntentKind.REST, read("{\"actionType\":\"wait\",\"action\":\"等一会儿\"}").intent());
    }

    @Test
    @DisplayName("P1-4：action 被套成 JSON 字面量时先解包再分类")
    void wrappedActionIsUnwrapped() {
        ActionIntent intent = read("{\"actionType\":\"start_action\","
                + "\"action\":\"{\\\"action\\\":\\\"把麦子卖给码头\\\"}\"}");
        assertEquals(IntentKind.TRADE, intent.intent(), "不解包就会拿整段 JSON 去认买卖词");
        assertEquals("把麦子卖给码头", intent.actionText());
    }

    @Test
    @DisplayName("紧急度：缺省回退角色重要度，越界夹到 1–5")
    void urgencyFallsBackAndClamps() {
        assertEquals(4, read("{\"type\":\"move_to\",\"action\":\"去码头\"}", 4).urgency());
        assertEquals(3, read("{\"type\":\"move_to\",\"action\":\"去码头\"}", null).urgency());
        assertEquals(5, read("{\"type\":\"move_to\",\"action\":\"去码头\",\"urgency\":9}").urgency());
        assertEquals(1, read("{\"type\":\"move_to\",\"action\":\"去码头\",\"urgency\":-2}").urgency());
    }

    @Test
    @DisplayName("坏 JSON / 空计划：不抛异常，退化成 OTHER（规则 fail-open）")
    void brokenJsonDegradesToOther() {
        ActionIntent broken = read("{不是 JSON");
        assertEquals(IntentKind.OTHER, broken.intent());
        assertFalse(broken.hasActionText());
        assertNotNull(broken.decision(), "解码失败也要有底稿，裁决器不能拿到 null");

        ActionIntent empty = ActionIntentReader.of(null, classifier, 2);
        assertEquals(IntentKind.OTHER, empty.intent());
        assertEquals(2, empty.urgency());
        assertTrue(empty.targetText().isEmpty());
    }

    /** 用一条最小计划行跑解读（计划只提供 actionJson）。 */
    private ActionIntent read(String actionJson) {
        return read(actionJson, null);
    }

    private ActionIntent read(String actionJson, Integer fallbackUrgency) {
        ActionPlanView plan = new ActionPlanView(7L, 10L, actionJson, "manual", "planned",
                null, null, LocalDateTime.now());
        return ActionIntentReader.of(plan, classifier, fallbackUrgency);
    }
}
