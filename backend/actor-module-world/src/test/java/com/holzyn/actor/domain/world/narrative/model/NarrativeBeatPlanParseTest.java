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

package com.holzyn.actor.domain.world.narrative.model;

import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Beat plan parsing: the director must never act on a plan it cannot read.
 */
class NarrativeBeatPlanParseTest {

    @Test
    @DisplayName("合法 JSON：七字段全部读出，目标 ref 规范化")
    void parsesFullPlan() {
        String json = """
                {
                  "beatType": "turn",
                  "intent": "陈老栓想在春汛前清完闸口淤沙",
                  "obstacle": "钱满仓只肯出三个闲汉",
                  "turnHint": "清淤挖出一块旧界碑",
                  "stakes": "下游三十亩田错过春灌",
                  "targets": ["npc:1", "npc:6", "bad-ref", "npc:9"],
                  "scene": "上游分水闸",
                  "payoffCondition": "界碑,镇公所,下游农户"
                }
                """;
        NarrativeBeatPlan plan = NarrativeBeatPlanParse.parse(json);

        assertEquals(NarrativeBeat.TYPE_TURN, plan.normalizedBeatType());
        assertEquals("陈老栓想在春汛前清完闸口淤沙", plan.intent());
        assertEquals(List.of("npc:1", "npc:6", "npc:9"), plan.targetRefs());
        assertEquals("上游分水闸", plan.sceneName());
        assertEquals(List.of("界碑", "镇公所", "下游农户"), plan.payoffKeywords());
    }

    @Test
    @DisplayName("snake_case 字段与中文节拍类型同样接受")
    void parsesSnakeCaseAndChineseType() {
        String json = "{\"beat_type\":\"合\",\"intent\":\"把界碑抬到镇公所\",\"payoff_condition\":\"界碑；镇公所\"}";
        NarrativeBeatPlan plan = NarrativeBeatPlanParse.parse(json);

        assertEquals(NarrativeBeat.TYPE_PAYOFF, plan.normalizedBeatType());
        assertEquals(List.of("界碑", "镇公所"), plan.payoffKeywords());
    }

    @Test
    @DisplayName("缺意图与阻碍、空文本、非对象 JSON 一律返回 null（调用方降级模板）")
    void rejectsUnusableOutput() {
        assertNull(NarrativeBeatPlanParse.parse(null));
        assertNull(NarrativeBeatPlanParse.parse(""));
        assertNull(NarrativeBeatPlanParse.parse("不是 JSON"));
        assertNull(NarrativeBeatPlanParse.parse("{\"beatType\":\"turn\"}"));
        assertNull(NarrativeBeatPlanParse.parse("{\"intent\":\"\",\"obstacle\":\"  \"}"));
    }

    @Test
    @DisplayName("未知节拍类型回退 escalate；目标最多三人")
    void normalizesTypeAndTargets() {
        NarrativeBeatPlan plan = NarrativeBeatPlanParse.parse(
                "{\"intent\":\"做点什么\",\"beatType\":\"whatever\",\"targets\":[\"npc:1\",\"npc:2\",\"npc:3\",\"npc:4\"]}");
        assertEquals(NarrativeBeat.TYPE_ESCALATE, plan.normalizedBeatType());
        assertEquals(3, plan.targetRefs().size());
    }

    @Test
    @DisplayName("模板计划：无 AI 也有意图、阻碍与收束关键词")
    void templatePlanIsUsable() {
        NarrativeThread thread = new NarrativeThread();
        thread.setTitle("分水之争");
        thread.setPremise("上游要筑坝，下游要放水");
        thread.setStakes("三十亩田等水");

        NarrativeBeatPlan plan = NarrativeBeatPlan.template(thread);

        assertEquals(NarrativeBeat.TYPE_ESCALATE, plan.normalizedBeatType());
        assertTrue(plan.intent().contains("上游要筑坝"));
        assertTrue(plan.payoffKeywords().contains("分水之争"));
        assertTrue(plan.situationText().contains("三十亩田等水"));
    }
}
