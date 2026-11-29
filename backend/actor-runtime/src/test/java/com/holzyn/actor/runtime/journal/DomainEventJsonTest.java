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

package com.holzyn.actor.runtime.journal;

import com.holzyn.actor.shared.event.DomainEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 域事件 → 账本载荷 JSON（R4a-A3）。
 *
 * <p><b>为什么值得单独测</b>：这是容器里唯一一段「自己写 JSON」的代码。它出错的方式全都
 * 很难看：漏转义会让整行载荷坏掉（回放方解析失败 → 一段回放整体不可读），字段顺序不稳定
 * 会让去重键每次都不同（同一事件落两行），漏一个分量会让回放看到「少了字段的事实」。</p>
 *
 * <p><b>13 个事件必须全过</b>：{@code DomainEvent} 是 sealed 的，新增事件必然改 permits 列表
 * （{@code ContractGuardTest} 会先红）。本测试把「每个事件都能被扁平化成 JSON」变成第二条线——
 * 因为真正会坏的是「有人给事件加了一个嵌套 record 或 List 分量」：那一步 {@code DomainEventJson}
 * 会抛异常（只认标量），而这条用例会立刻告诉你「哪个事件不能再进账本」。</p>
 */
class DomainEventJsonTest {

    /** 世界事件（带 projectId/gameSecond 信封的 11 个）。 */
    private static final List<DomainEvent> WORLD_EVENTS = List.of(
            new DomainEvent.CharacterMoved(1L, 60L, "npc:1", 0.5, 1.5, 2.5, 3.5, "plan"),
            new DomainEvent.ActivityChanged(1L, 120L, "npc:1", "打水", "休息"),
            new DomainEvent.WorldFactAsserted(1L, 180L, "npc:1", "owns", "水桶", "witness"),
            new DomainEvent.MemoryRecorded(1L, 240L, "npc:1", 9L, 4, "episodic"),
            new DomainEvent.DialogueTurnCompleted(1L, 300L, 3L, "npc:1", 2, true),
            new DomainEvent.NpcDied(1L, 360L, "npc:1", "illness"),
            new DomainEvent.MarriageChanged(1L, 420L, "npc:1", "npc:2", true),
            new DomainEvent.ItemTransferred(1L, 480L, "water_bucket", 1, "npc:1", "npc:2", "gift"),
            new DomainEvent.DayAdvanced(1L, 86_400L, 2L),
            new DomainEvent.DecisionMissing(1L, 540L, "npc:1", "action", "ai-disabled"),
            new DomainEvent.WorldTimeRebased(1L, 600L, 300L, "align"));

    /**
     * 容器事件（没有 projectId/gameSecond <b>分量</b>，只有同名访问器）。
     *
     * <p>它们永远不会进账本（D7），但序列化器仍必须能处理——否则「有人在容器事件上调了一次
     * 序列化」就会变成一条异常。</p>
     */
    private static final List<DomainEvent> CONTAINER_EVENTS = List.of(
            new DomainEvent.PluginLoaded("actor-module-world", "1.1.4"),
            new DomainEvent.PluginFailed("actor-module-world", "boom"));

    @Test
    @DisplayName("11 个世界事件都能扁平化成带信封的 JSON 对象")
    void everyWorldEventSerializesToFlatJson() {
        assertEquals(11, WORLD_EVENTS.size(), "世界事件应为 11 个（E01–E10 + E12，共 13 个减去 2 个容器事件）");

        for (DomainEvent event : WORLD_EVENTS) {
            String json = assertDoesNotThrow(() -> DomainEventJson.toJson(event),
                    "事件无法扁平化：" + event.type());
            assertTrue(json.startsWith("{") && json.endsWith("}"), "不是 JSON 对象：" + json);
            assertTrue(json.contains("\"projectId\":"), "缺信封分量 projectId：" + json);
            assertTrue(json.contains("\"gameSecond\":"), "缺信封分量 gameSecond：" + json);
        }
    }

    @Test
    @DisplayName("2 个容器事件也能序列化（它们不落账，但序列化器不该对它们抛异常）")
    void containerEventsSerializeToo() {
        for (DomainEvent event : CONTAINER_EVENTS) {
            String json = assertDoesNotThrow(() -> DomainEventJson.toJson(event));
            assertTrue(json.startsWith("{") && json.endsWith("}"), json);
            assertTrue(json.contains("\"pluginId\":"), json);
        }
    }

    @Test
    @DisplayName("分量顺序 = 声明顺序（去重键的载荷哈希依赖它稳定）")
    void componentOrderFollowsDeclaration() {
        String json = DomainEventJson.toJson(new DomainEvent.ActivityChanged(1L, 120L, "npc:1", "打水", "休息"));

        assertEquals("{\"projectId\":1,\"gameSecond\":120,\"characterRef\":\"npc:1\","
                + "\"activity\":\"打水\",\"previousActivity\":\"休息\"}", json);
    }

    @Test
    @DisplayName("null 分量写成 JSON null（不是空串，也不是 \"null\"）")
    void nullComponentBecomesJsonNull() {
        String json = DomainEventJson.toJson(
                new DomainEvent.ActivityChanged(1L, 120L, "npc:1", "打水", null));

        assertTrue(json.contains("\"previousActivity\":null"), json);
    }

    @Test
    @DisplayName("特殊字符被正确转义（引号/反斜杠/换行/制表符/控制字符）")
    void specialCharactersAreEscaped() {
        String json = DomainEventJson.toJson(new DomainEvent.ActivityChanged(
                1L, 120L, "npc:1", "他说\"走吧\"\\然后\n离开\t了\u0001", null));

        assertTrue(json.contains("\\\"走吧\\\""), "引号未转义：" + json);
        assertTrue(json.contains("\\\\然后"), "反斜杠未转义：" + json);
        assertTrue(json.contains("\\n离开"), "换行未转义：" + json);
        assertTrue(json.contains("\\t了"), "制表符未转义：" + json);
        assertTrue(json.contains("\\u0001"), "控制字符未转义：" + json);
        // 原文里的换行不得出现在载荷里（否则 JSON 里会出现裸换行）
        assertFalse(json.contains("\n"));
    }

    @Test
    @DisplayName("同一事件两次序列化结果完全相同（去重键的确定性前提）")
    void serializationIsDeterministic() {
        DomainEvent event = new DomainEvent.CharacterMoved(1L, 60L, "npc:1", 0.1, 0.2, 0.3, 0.4, "plan");

        assertEquals(DomainEventJson.toJson(event), DomainEventJson.toJson(event));
    }
}
